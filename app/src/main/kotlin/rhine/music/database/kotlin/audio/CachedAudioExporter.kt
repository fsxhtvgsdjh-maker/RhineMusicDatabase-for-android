package rhine.music.database.kotlin.audio

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import rhine.music.database.kotlin.data.CachedSong
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/**
 * 把手动缓存的歌曲导出成独立音频文件。
 *
 * Android 10+ 走 MediaStore，落到公共「音乐/RMDKOTLIN」目录（不需要存储权限）；
 * Android 9 落到应用外部音乐目录（同样免权限）。重复导出同名文件会先删旧条目再写入。
 */
@OptIn(UnstableApi::class)
object CachedAudioExporter {
    const val EXPORT_DIR_NAME = "RMDKOTLIN"
    private const val RELATIVE_PATH = "Music/$EXPORT_DIR_NAME/"

    data class Summary(val exported: Int, val failed: Int, val location: String)

    /**
     * 导出全部已缓存歌曲。[onProgress] 在 IO 线程回调已处理数量（含失败）；
     * 单首失败不中断整批，最后在 [Summary.failed] 里汇总。
     */
    suspend fun exportAll(
        context: Context,
        songs: List<CachedSong>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<Summary> = withContext(Dispatchers.IO) {
        if (songs.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("没有已缓存的歌曲"))
        }
        val cache = SongCacheEngine.ensureCache(context)
            ?: return@withContext Result.failure(IllegalStateException("缓存实例不可用"))
        val okHttp = OkHttpClient()
        var exported = 0
        var failed = 0
        try {
            onProgress(0, songs.size)
            songs.forEachIndexed { index, song ->
                val ok = runCatching {
                    if (!SongCacheEngine.isCached(song.cacheKey)) return@runCatching false
                    val (ext, mime) = guessFormat(song)
                    writeSong(context, cache, song, fileNameFor(song, ext), mime, okHttp)
                    true
                }.getOrDefault(false)
                if (ok) exported++ else failed++
                onProgress(index + 1, songs.size)
            }
        } finally {
            runCatching { okHttp.dispatcher.executorService.shutdown() }
            runCatching { okHttp.connectionPool.evictAll() }
        }
        Result.success(Summary(exported, failed, exportLocation(context)))
    }

    /** 导出后的目标位置（给人看的文案）。 */
    private fun exportLocation(context: Context): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "音乐/$EXPORT_DIR_NAME"
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, EXPORT_DIR_NAME).absolutePath
        }

    private fun writeSong(
        context: Context,
        cache: SimpleCache,
        song: CachedSong,
        name: String,
        mime: String,
        okHttp: OkHttpClient,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writeViaMediaStore(context, cache, song, name, mime, okHttp)
        } else {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
            val dir = File(base, EXPORT_DIR_NAME)
            if (!dir.isDirectory && !dir.mkdirs()) throw IllegalStateException("无法创建导出目录")
            FileOutputStream(File(dir, name)).use { out -> copyCached(context, cache, song, okHttp, out) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeViaMediaStore(
        context: Context,
        cache: SimpleCache,
        song: CachedSong,
        name: String,
        mime: String,
        okHttp: OkHttpClient,
    ) {
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        // 同名旧文件先删掉，否则 MediaStore 会自动改名成「xxx (1)」，重复导出越积越多。
        runCatching {
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(RELATIVE_PATH, name),
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    runCatching { resolver.delete(ContentUris.withAppendedId(collection, id), null, null) }
                }
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.TITLE, song.title)
            put(MediaStore.Audio.Media.ARTIST, song.artist)
            if (song.album.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, song.album)
        }
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("无法创建媒体条目")
        try {
            resolver.openOutputStream(uri)?.use { out -> copyCached(context, cache, song, okHttp, out) }
                ?: throw IllegalStateException("无法写入媒体文件")
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    /** 用手动缓存实例读回整首音频并写入 [out]；已确认缓存完整，不会有网络回源。 */
    private fun copyCached(
        context: Context,
        cache: SimpleCache,
        song: CachedSong,
        okHttp: OkHttpClient,
        out: OutputStream,
    ) {
        val upstream = DefaultDataSource.Factory(
            context,
            OkHttpDataSource.Factory(okHttp).setUserAgent(RhineMediaService.USER_AGENT),
        )
        val source = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
        try {
            val uri = song.streamUrl.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: Uri.EMPTY
            source.open(DataSpec.Builder().setUri(uri).setKey(song.cacheKey).build())
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = source.read(buffer, 0, buffer.size)
                if (read == C.RESULT_END_OF_INPUT) break
                out.write(buffer, 0, read)
            }
        } finally {
            runCatching { source.close() }
        }
    }

    /** 按直链后缀猜容器格式；猜不出按 mp3 处理（播放器一般能自行识别）。 */
    private fun guessFormat(song: CachedSong): Pair<String, String> {
        val url = song.streamUrl.lowercase()
        return when {
            url.contains(".flac") -> "flac" to "audio/flac"
            url.contains(".wav") -> "wav" to "audio/x-wav"
            url.contains(".m4a") || url.contains(".mp4") -> "m4a" to "audio/mp4"
            url.contains(".aac") -> "aac" to "audio/aac"
            url.contains(".ogg") || url.contains(".opus") -> "ogg" to "audio/ogg"
            else -> "mp3" to "audio/mpeg"
        }
    }

    private fun fileNameFor(song: CachedSong, ext: String): String {
        val raw = buildString {
            append(song.title.ifBlank { "未命名歌曲" })
            if (song.artist.isNotBlank()) append(" - ").append(song.artist)
            if (song.qualityTag.isNotBlank()) append(" [").append(song.qualityTag).append(']')
        }
        val safe = raw
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(96)
            .ifBlank { "track" }
        return "$safe.$ext"
    }
}
