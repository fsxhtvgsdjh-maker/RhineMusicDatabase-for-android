package rhine.music.database.kotlin.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import rhine.music.database.kotlin.audio.SongCacheKeys
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 一首已手动缓存的歌曲（落盘元数据，供「已缓存」列表页与离线播放使用）。
 * [streamUrl] 是缓存时解析到的直链：离线播放直接用它命中缓存，不依赖再次解析。
 */
data class CachedSong(
    val platform: MusicPlatform,
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val qualityLevel: String = "",
    val qualityTag: String = "",
    val streamUrl: String = "",
    val sizeBytes: Long = 0L,
    val cachedAtMs: Long = 0L,
) {
    /** 与音频缓存实例里的键一致。 */
    val cacheKey: String get() = SongCacheKeys.key(platform, id, qualityLevel)

    /** 曲目身份键（不带音质档）。 */
    val trackKey: String get() = SongCacheKeys.trackKey(platform, id)
}

/** 清单条目还原成播放用曲目：离线播放直接用它命中缓存，不再依赖在线解析。 */
fun CachedSong.toTrack(): MusicTrack = MusicTrack(
    id = id,
    title = title,
    artist = artist,
    album = album,
    coverUrl = coverUrl,
    durationMs = durationMs,
    platform = platform,
    directAudioUrl = streamUrl,
)

/**
 * 已缓存歌曲的元数据清单：单个 JSON 文件，落在 filesDir 下。
 *
 * 放 filesDir 而不是 cacheDir：系统回收缓存目录时不能把「哪些歌缓存过」的清单一起删掉，
 * 否则音频还在、列表却空了。
 */
class CachedSongsStore(private val file: File) {

    constructor(context: Context) : this(
        File(File(context.applicationContext.filesDir, DIR_NAME), FILE_NAME),
    )

    @Synchronized
    fun load(): List<CachedSong> = runCatching {
        if (!file.isFile) return@runCatching emptyList()
        val text = file.readText(Charsets.UTF_8)
        if (text.isBlank()) return@runCatching emptyList()
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { i -> decode(arr.optJSONObject(i)) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun save(songs: List<CachedSong>) {
        runCatching {
            val parent = file.parentFile
            if (parent != null && !parent.isDirectory) parent.mkdirs()
            val arr = JSONArray()
            songs.forEach { arr.put(encode(it)) }
            val bytes = arr.toString().toByteArray(Charsets.UTF_8)
            val tmp = File(parent, "${file.name}.tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    out.write(bytes)
                    out.flush()
                    runCatching { out.fd.sync() }
                }
                val moved = runCatching {
                    Files.move(
                        tmp.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                    true
                }.recoverCatching {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    true
                }.getOrDefault(false)
                if (!moved && !tmp.renameTo(file)) {
                    if (file.exists()) file.delete()
                    tmp.renameTo(file)
                }
            } finally {
                if (tmp.exists()) runCatching { tmp.delete() }
            }
        }
    }

    /** 写入或替换同一缓存键的条目，返回更新后的完整清单。 */
    @Synchronized
    fun upsert(song: CachedSong): List<CachedSong> {
        val current = load().filterNot { it.cacheKey == song.cacheKey }
        val updated = current + song
        save(updated)
        return updated
    }

    /** 删除指定缓存键的条目，返回更新后的完整清单。 */
    @Synchronized
    fun remove(cacheKey: String): List<CachedSong> {
        val updated = load().filterNot { it.cacheKey == cacheKey }
        save(updated)
        return updated
    }

    /** 按曲目身份键删除（跨音质档），返回更新后的完整清单。 */
    @Synchronized
    fun removeTrack(trackKey: String): List<CachedSong> {
        val updated = load().filterNot { it.trackKey == trackKey }
        save(updated)
        return updated
    }

    @Synchronized
    fun clear(): List<CachedSong> {
        save(emptyList())
        return emptyList()
    }

    fun find(cacheKey: String): CachedSong? = load().firstOrNull { it.cacheKey == cacheKey }

    fun findTrack(trackKey: String): List<CachedSong> = load().filter { it.trackKey == trackKey }

    private fun encode(song: CachedSong): JSONObject = JSONObject()
        .put("platform", song.platform.id)
        .put("id", song.id)
        .put("title", song.title)
        .put("artist", song.artist)
        .put("album", song.album)
        .put("coverUrl", song.coverUrl)
        .put("durationMs", song.durationMs)
        .put("qualityLevel", song.qualityLevel)
        .put("qualityTag", song.qualityTag)
        .put("streamUrl", song.streamUrl)
        .put("sizeBytes", song.sizeBytes)
        .put("cachedAtMs", song.cachedAtMs)

    private fun decode(obj: JSONObject?): CachedSong? {
        if (obj == null) return null
        val id = obj.optString("id")
        if (id.isBlank()) return null
        return CachedSong(
            platform = MusicPlatform.fromId(obj.optString("platform")),
            id = id,
            title = obj.optString("title", "未命名歌曲"),
            artist = obj.optString("artist", "未知艺术家"),
            album = obj.optString("album"),
            coverUrl = obj.optString("coverUrl"),
            durationMs = obj.optLong("durationMs", 0L),
            qualityLevel = obj.optString("qualityLevel"),
            qualityTag = obj.optString("qualityTag"),
            streamUrl = obj.optString("streamUrl"),
            sizeBytes = obj.optLong("sizeBytes", 0L),
            cachedAtMs = obj.optLong("cachedAtMs", 0L),
        )
    }

    private companion object {
        const val DIR_NAME = "song-cache"
        const val FILE_NAME = "cached-songs.json"
    }
}
