package rhine.music.database.kotlin.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class AppUpdatePhase {
    IDLE,
    CHECKING,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    FAILED,
}

@Immutable
data class AppUpdateUiState(
    val phase: AppUpdatePhase = AppUpdatePhase.IDLE,
    val latestRelease: UpdateChecker.ReleaseInfo? = null,
    val hasNewerVersion: Boolean = false,
    val statusText: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val sourceLabel: String = "",
    val apkFilePath: String? = null,
    val errorMessage: String? = null,
)

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_UNKNOWN_SOURCES_PERMISSION,
    FILE_MISSING,
    FAILED,
}

sealed class DownloadResult {
    data class Success(
        val file: File,
        val sha256: String,
        val reusedCache: Boolean,
        val sourceLabel: String,
    ) : DownloadResult()

    data class Failure(val message: String) : DownloadResult()
}

/**
 * 应用内 APK 下载、校验与系统安装唤起器。
 *
 * - 支持多候选节点（GitHub 直连 + 国内加速镜像）自动回退；
 * - 流式写入 `.part` 临时文件并同步计算 SHA-256；
 * - 校验 ZIP/APK 魔数（`PK\x03\x04`）、SHA-256 及 Android 包名匹配后才原子替换正式 APK 并清理旧包；
 * - 通过受限 `FileProvider`（仅开放 `cache/updates/`）直接拉起系统覆盖安装界面。
 */
object AppUpdateDownloader {
    private val safeNameRegex = Regex("[^A-Za-z0-9._-]")
    private val hexChars = "0123456789abcdef".toCharArray()
    private val zipMagic = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    private val defaultHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun updatesDir(context: Context): File = File(context.cacheDir, "updates").apply { mkdirs() }

    internal fun sanitizeApkFileName(rawName: String): String {
        val cleaned = rawName.trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(safeNameRegex, "_")
            .trim('.')
        val base = cleaned.ifBlank { "rmdkotlin-update.apk" }
        return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
    }

    internal fun hasZipMagic(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        val header = ByteArray(4)
        val read = FileInputStream(file).use { it.read(header) }
        return read == 4 &&
            header[0] == zipMagic[0] &&
            header[1] == zipMagic[1] &&
            header[2] == zipMagic[2] &&
            header[3] == zipMagic[3]
    }

    internal fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(32 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return toHex(md.digest())
    }

    private fun toHex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    suspend fun downloadApk(
        targetDir: File,
        fileName: String,
        candidates: List<UpdateChecker.DownloadCandidate>,
        expectedSizeBytes: Long = -1L,
        expectedSha256: String? = null,
        forceRedownload: Boolean = false,
        httpClient: OkHttpClient = defaultHttp,
        apkValidator: ((File) -> String?)? = null,
        onProgress: (downloaded: Long, total: Long, speedBps: Long, sourceLabel: String) -> Unit = { _, _, _, _ -> },
        onVerifying: () -> Unit = {},
    ): DownloadResult = withContext(Dispatchers.IO) {
        if (candidates.isEmpty()) return@withContext DownloadResult.Failure("没有可用的下载地址")
        targetDir.mkdirs()
        val safeName = sanitizeApkFileName(fileName)
        val targetFile = File(targetDir, safeName)
        val partFile = File(targetDir, "$safeName.part")
        val expectedHash = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        // 若本地已有通过完整校验的同版本缓存 APK，直接复用避免重复消耗流量。
        if (!forceRedownload && targetFile.isFile && targetFile.length() > 4L && hasZipMagic(targetFile)) {
            val sizeMatches = expectedSizeBytes <= 0L || targetFile.length() == expectedSizeBytes
            val existingHash = if (expectedHash != null) computeSha256(targetFile) else null
            val hashMatches = expectedHash == null || existingHash == expectedHash
            val apkError = if (sizeMatches && hashMatches) apkValidator?.invoke(targetFile) else null
            if (sizeMatches && hashMatches && apkError == null) {
                cleanupOtherApks(targetDir, keepName = safeName)
                return@withContext DownloadResult.Success(
                    file = targetFile,
                    sha256 = existingHash ?: computeSha256(targetFile),
                    reusedCache = true,
                    sourceLabel = "本地缓存",
                )
            }
        }

        val errors = mutableListOf<String>()
        for (candidate in candidates) {
            currentCoroutineContext().ensureActive()
            partFile.delete()
            val req = Request.Builder()
                .url(candidate.url)
                .header("User-Agent", "RhineMusicDatabase-Android")
                .build()
            val call = httpClient.newCall(req)
            try {
                val attemptResult = call.execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use "HTTP ${response.code}"
                    }
                    val body = response.body ?: return@use "响应体为空"
                    val reportedTotal = body.contentLength()
                    val totalBytes = if (reportedTotal > 0L) reportedTotal else expectedSizeBytes
                    val md = MessageDigest.getInstance("SHA-256")
                    val buf = ByteArray(32 * 1024)
                    var downloaded = 0L
                    var lastEmitMs = System.nanoTime() / 1_000_000L
                    var lastEmitBytes = 0L
                    onProgress(0L, totalBytes, 0L, candidate.label)
                    FileOutputStream(partFile).use { output ->
                        body.byteStream().use { input ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                md.update(buf, 0, n)
                                downloaded += n
                                val nowMs = System.nanoTime() / 1_000_000L
                                val elapsedMs = nowMs - lastEmitMs
                                if (elapsedMs >= 150L) {
                                    val speed = ((downloaded - lastEmitBytes) * 1000L / elapsedMs.coerceAtLeast(1L))
                                        .coerceAtLeast(0L)
                                    onProgress(downloaded, totalBytes, speed, candidate.label)
                                    lastEmitMs = nowMs
                                    lastEmitBytes = downloaded
                                }
                            }
                        }
                    }
                    if (downloaded <= 4L) {
                        return@use "文件为空"
                    }
                    onProgress(downloaded, if (totalBytes > 0L) totalBytes else downloaded, 0L, candidate.label)
                    onVerifying()
                    if (!hasZipMagic(partFile)) {
                        return@use "下载内容不是有效 APK"
                    }
                    val actualSha = toHex(md.digest())
                    if (expectedHash != null && actualSha != expectedHash) {
                        return@use "SHA-256 校验失败"
                    }
                    val apkErr = apkValidator?.invoke(partFile)
                    if (apkErr != null) {
                        return@use apkErr
                    }
                    if (targetFile.exists()) targetFile.delete()
                    if (!partFile.renameTo(targetFile)) {
                        partFile.copyTo(targetFile, overwrite = true)
                        partFile.delete()
                    }
                    cleanupOtherApks(targetDir, keepName = safeName)
                    return@withContext DownloadResult.Success(
                        file = targetFile,
                        sha256 = actualSha,
                        reusedCache = false,
                        sourceLabel = candidate.label,
                    )
                }
                partFile.delete()
                errors += "${candidate.label}: $attemptResult"
            } catch (ce: CancellationException) {
                call.cancel()
                partFile.delete()
                throw ce
            } catch (e: Exception) {
                call.cancel()
                partFile.delete()
                if (!currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive.let { it == true }) {
                    throw CancellationException("下载已取消")
                }
                errors += "${candidate.label}: ${e.message?.take(60) ?: e.javaClass.simpleName}"
            }
        }
        DownloadResult.Failure(errors.joinToString("；").ifBlank { "所有下载节点均失败" })
    }

    private fun cleanupOtherApks(dir: File, keepName: String) {
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name != keepName &&
                (f.name.endsWith(".apk", ignoreCase = true) || f.name.endsWith(".part", ignoreCase = true))
            ) {
                f.delete()
            }
        }
    }

    /** 校验 APK 文件是否可被 Android 解析且包名与当前应用一致（防止误装他包或损坏文件）。 */
    @Suppress("DEPRECATION")
    fun validateAndroidApk(context: Context, file: File): String? {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                pm.getPackageArchiveInfo(file.absolutePath, 0)
            } ?: return@runCatching "APK 无法解析，可能已损坏"
            if (info.packageName != context.packageName) {
                return@runCatching "包名不匹配（${info.packageName}）"
            }
            null
        }.getOrElse { "APK 校验异常：${it.message ?: it.javaClass.simpleName}" }
    }

    /** 直接唤起 Android 系统覆盖安装（未授权未知来源时自动打开系统授权页）。 */
    fun launchApkInstall(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.isFile) return InstallLaunchResult.FILE_MISSING
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(permIntent)
                return@runCatching InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        }.getOrDefault(InstallLaunchResult.FAILED)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "—"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "%.1f KiB".format(kb)
        val mb = kb / 1024.0
        return "%.1f MiB".format(mb)
    }
}
