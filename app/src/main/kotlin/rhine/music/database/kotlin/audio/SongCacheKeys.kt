package rhine.music.database.kotlin.audio

import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack

/**
 * 手动缓存 / 离线播放用的稳定缓存键。
 *
 * 各平台的播放直链都是带时效的临时地址，media3 默认拿 URL 当缓存键，换一次解析结果缓存就失效。
 * 这里统一按「平台 : 歌曲 id : 音质档」生成键，播放与手动下载共用同一个槽位：
 * 手动缓存只是把流式播放本来会写的内容提前写完。
 */
object SongCacheKeys {
    const val PREFIX = "rmd-song"

    /** 稳定缓存键：`rmd-song:<平台>:<歌曲 id>:<音质档>`。 */
    fun key(platform: MusicPlatform, id: String, qualityLevel: String): String =
        "$PREFIX:${platform.id}:${id.trim()}:${qualityLevel.ifBlank { "auto" }}"

    fun key(track: MusicTrack, qualityLevel: String): String = key(track.platform, track.id, qualityLevel)

    /** 曲目身份键（不带音质档），用于判断「这首歌有没有缓存过」。 */
    fun trackKey(platform: MusicPlatform, id: String): String = "${platform.id}:${id.trim()}"

    /** 是否本 App 生成的稳定键（区别于 media3 默认的 URL 键）。 */
    fun isSongKey(key: String): Boolean = key.startsWith("$PREFIX:")
}
