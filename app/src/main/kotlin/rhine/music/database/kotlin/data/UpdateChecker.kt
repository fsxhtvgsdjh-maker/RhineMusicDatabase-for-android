package rhine.music.database.kotlin.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 版本检查：
 * - 原项目（桌面/iOS）：读取 GitHub Releases Atom 订阅（无 API token、不受限流影响）。
 * - 本项目（RMDKOTLIN）：优先读取 `releases/latest` JSON API 获取 APK 直链、大小与 SHA-256，
 *   失败或限流时回退到 Atom 订阅并按约定文件名拼接直链。
 */
object UpdateChecker {

    data class ReleaseInfo(
        val tagName: String,
        val title: String,
        val publishedAt: String,
        val htmlUrl: String,
        val body: String = "",
        val apkAssetName: String? = null,
        val apkDownloadUrl: String? = null,
        val apkSizeBytes: Long = -1L,
        val expectedSha256: String? = null,
    )

    data class DownloadCandidate(
        val label: String,
        val url: String,
    )

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val ENTRY = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
    private val ID = Regex("<id>[^<]*/([^</]+)</id>")
    private val UPDATED = Regex("<updated>([^<]+)</updated>")
    private val LINK = Regex("<link[^>]*href=\"([^\"]+)\"")
    private val TITLE = Regex("<title>([^<]*)</title>")
    private val SHA256_BODY_REGEX = Regex("""SHA-?256\s*[:：]\s*([0-9a-fA-F]{64})""", RegexOption.IGNORE_CASE)
    private val SHA256_HEX_REGEX = Regex("""^[0-9a-fA-F]{64}$""")

    /**
     * 读取 GitHub Atom 订阅返回最新一条 Release。
     * @param repo 形如 "owner/name" 的 GitHub 仓库。
     */
    suspend fun fetchLatestRelease(repo: String): ReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://github.com/$repo/releases.atom"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "RhineMusicDatabase-Android")
                .header("Accept", "application/atom+xml")
                .build()
            val body = http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                response.body?.string().orEmpty()
            }
            parseAtom(body)
        }.getOrNull()
    }

    /**
     * 读取本项目最新 Release（含 APK 资产直链、大小、SHA-256 与更新说明）。
     * 优先走 `api.github.com/repos/{repo}/releases/latest`，失败时回退到 Atom 订阅。
     */
    suspend fun fetchLatestProjectRelease(repo: String): ReleaseInfo? = withContext(Dispatchers.IO) {
        val fromApi = runCatching {
            val url = "https://api.github.com/repos/$repo/releases/latest"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "RhineMusicDatabase-Android")
                .header("Accept", "application/vnd.github+json")
                .build()
            val body = http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                response.body?.string().orEmpty()
            }
            parseGitHubReleaseJson(body)
        }.getOrNull()
        if (fromApi != null) return@withContext fromApi

        val atom = fetchLatestRelease(repo) ?: return@withContext null
        val assetName = "RMDKOTLIN.${atom.tagName}-android-arm64-v8a-signed.apk"
        atom.copy(
            apkAssetName = assetName,
            apkDownloadUrl = "https://github.com/$repo/releases/download/${atom.tagName}/$assetName",
        )
    }

    internal fun parseAtom(body: String): ReleaseInfo? {
        if (body.isBlank()) return null
        val entry = ENTRY.find(body)?.groupValues?.getOrNull(1) ?: return null
        val tag = ID.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (tag.isBlank()) return null
        return ReleaseInfo(
            tagName = tag,
            title = TITLE.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty(),
            publishedAt = UPDATED.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty(),
            htmlUrl = LINK.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty(),
        )
    }

    internal fun parseGitHubReleaseJson(jsonText: String): ReleaseInfo? {
        if (jsonText.isBlank()) return null
        return runCatching {
            val root = JSONObject(jsonText)
            if (root.optBoolean("draft", false)) return@runCatching null
            val tag = root.optString("tag_name").trim()
            if (tag.isBlank()) return@runCatching null
            val body = root.optString("body").trim()
            val assets = root.optJSONArray("assets")
            var chosenName: String? = null
            var chosenUrl: String? = null
            var chosenSize = -1L
            var chosenSha: String? = null
            var fallbackIndex = -1
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").trim()
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    if (fallbackIndex < 0) fallbackIndex = i
                    if (name.contains("arm64-v8a", ignoreCase = true)) {
                        chosenName = name
                        chosenUrl = asset.optString("browser_download_url").trim().takeIf { it.isNotBlank() }
                        chosenSize = asset.optLong("size", -1L)
                        chosenSha = extractDigestSha256(asset.optString("digest"))
                        break
                    }
                }
                if (chosenUrl == null && fallbackIndex >= 0) {
                    val asset = assets.optJSONObject(fallbackIndex)
                    if (asset != null) {
                        chosenName = asset.optString("name").trim().takeIf { it.isNotBlank() }
                        chosenUrl = asset.optString("browser_download_url").trim().takeIf { it.isNotBlank() }
                        chosenSize = asset.optLong("size", -1L)
                        chosenSha = extractDigestSha256(asset.optString("digest"))
                    }
                }
            }
            if (chosenSha == null) {
                chosenSha = SHA256_BODY_REGEX.find(body)?.groupValues?.getOrNull(1)?.lowercase()
            }
            ReleaseInfo(
                tagName = tag,
                title = root.optString("name").trim(),
                publishedAt = root.optString("published_at").trim(),
                htmlUrl = root.optString("html_url").trim(),
                body = body,
                apkAssetName = chosenName,
                apkDownloadUrl = chosenUrl,
                apkSizeBytes = chosenSize,
                expectedSha256 = chosenSha,
            )
        }.getOrNull()
    }

    private fun extractDigestSha256(digest: String?): String? {
        if (digest.isNullOrBlank()) return null
        val candidate = digest.trim().removePrefix("sha256:").removePrefix("SHA256:")
        return if (SHA256_HEX_REGEX.matches(candidate)) candidate.lowercase() else null
    }

    internal fun buildDownloadCandidates(
        directUrl: String,
        useMirrorFallback: Boolean = true,
    ): List<DownloadCandidate> {
        val url = directUrl.trim()
        if (url.isBlank()) return emptyList()
        val list = mutableListOf(DownloadCandidate("GitHub 直连", url))
        if (useMirrorFallback && url.startsWith("https://github.com/")) {
            list += DownloadCandidate("加速节点 1", "https://gh-proxy.org/$url")
            list += DownloadCandidate("加速节点 2", "https://ghfast.top/$url")
        }
        return list
    }
}
