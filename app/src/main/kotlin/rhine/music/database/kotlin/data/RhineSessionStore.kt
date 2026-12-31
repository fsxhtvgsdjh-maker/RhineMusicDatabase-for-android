package rhine.music.database.kotlin.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack

/**
 * 会话 / 历史用的精简音轨模型：只保留重建 [MusicTrack] 所需的字段。
 */
data class SessionTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val albumId: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val platform: MusicPlatform = MusicPlatform.NETEASE,
    val lyricUrl: String = "",
    val directAudioUrl: String = "",
    val localCoverSongId: Long = -1L,
    val mediaMid: String = "",
    val albumAudioId: String = "",
) {
    val cacheKey: String get() = "${platform.id}:$id"
}

fun MusicTrack.toSessionTrack(): SessionTrack = SessionTrack(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    coverUrl = coverUrl,
    durationMs = durationMs,
    platform = platform,
    lyricUrl = lyricUrl,
    directAudioUrl = directAudioUrl,
    localCoverSongId = localCoverSongId,
    mediaMid = mediaMid,
    albumAudioId = albumAudioId,
)

fun SessionTrack.toMusicTrack(): MusicTrack = MusicTrack(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    coverUrl = coverUrl,
    durationMs = durationMs,
    platform = platform,
    lyricUrl = lyricUrl,
    directAudioUrl = directAudioUrl,
    localCoverSongId = localCoverSongId,
    mediaMid = mediaMid,
    albumAudioId = albumAudioId,
)

/**
 * 上次退出时的播放会话：队列 + 选中下标 + 进度 + 是否在播。
 */
data class PlaybackSession(
    val tracks: List<SessionTrack>,
    val index: Int,
    val positionMs: Long,
    val wasPlaying: Boolean,
    val savedAtMs: Long,
)

internal fun SessionTrack.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("title", title)
    .put("artist", artist)
    .put("album", album)
    .put("albumId", albumId)
    .put("coverUrl", coverUrl)
    .put("durationMs", durationMs)
    .put("platform", platform.id)
    .put("lyricUrl", lyricUrl)
    .put("directAudioUrl", directAudioUrl)
    .put("localCoverSongId", localCoverSongId)
    .put("mediaMid", mediaMid)
    .put("albumAudioId", albumAudioId)

internal fun sessionTrackFromJson(obj: JSONObject): SessionTrack? {
    val id = obj.optString("id", "")
    if (id.isBlank()) return null
    return SessionTrack(
        id = id,
        title = obj.optString("title", ""),
        artist = obj.optString("artist", ""),
        album = obj.optString("album", ""),
        albumId = obj.optString("albumId", ""),
        coverUrl = obj.optString("coverUrl", ""),
        durationMs = obj.optLong("durationMs", 0L),
        platform = MusicPlatform.fromId(obj.optString("platform", MusicPlatform.NETEASE.id)),
        lyricUrl = obj.optString("lyricUrl", ""),
        directAudioUrl = obj.optString("directAudioUrl", ""),
        localCoverSongId = obj.optLong("localCoverSongId", -1L),
        mediaMid = obj.optString("mediaMid", ""),
        albumAudioId = obj.optString("albumAudioId", ""),
    )
}

internal fun decodePlaybackSessionJson(raw: String): PlaybackSession? = runCatching {
    if (raw.isBlank()) return@runCatching null
    val root = JSONObject(raw)
    val arr = root.optJSONArray("tracks") ?: return@runCatching null
    val savedIndex = root.optInt("index", 0)
    val tracks = ArrayList<SessionTrack>(arr.length())
    var remappedIndex = -1
    for (i in 0 until arr.length()) {
        val decoded = arr.optJSONObject(i)?.let(::sessionTrackFromJson) ?: continue
        if (remappedIndex < 0 && i >= savedIndex) {
            remappedIndex = tracks.size
        }
        tracks += decoded
    }
    if (tracks.isEmpty()) return@runCatching null
    val resolvedIndex = if (remappedIndex >= 0) remappedIndex else tracks.lastIndex
    PlaybackSession(
        tracks = tracks,
        index = resolvedIndex.coerceIn(0, tracks.lastIndex),
        positionMs = root.optLong("positionMs", 0L).coerceAtLeast(0L),
        wasPlaying = root.optBoolean("wasPlaying", false),
        savedAtMs = root.optLong("savedAtMs", 0L),
    )
}.getOrNull()

/**
 * 播放会话持久化（SharedPreferences + JSON）：用于冷启动后恢复队列与进度。
 * 任何读写失败都静默降级，绝不抛出。
 */
class RhineSessionStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("rhine_kotlin_session", Context.MODE_PRIVATE)

    fun save(session: PlaybackSession) {
        runCatching {
            val arr = JSONArray()
            session.tracks.forEach { arr.put(it.toJson()) }
            val root = JSONObject()
                .put("tracks", arr)
                .put("index", session.index)
                .put("positionMs", session.positionMs)
                .put("wasPlaying", session.wasPlaying)
                .put("savedAtMs", session.savedAtMs)
            prefs.edit().putString(KEY_SESSION, root.toString()).apply()
        }
    }

    fun load(): PlaybackSession? = runCatching {
        decodePlaybackSessionJson(prefs.getString(KEY_SESSION, "").orEmpty())
    }.getOrNull()

    fun clear() {
        runCatching { prefs.edit().remove(KEY_SESSION).apply() }
    }

    private companion object {
        const val KEY_SESSION = "playback_session"
    }
}
