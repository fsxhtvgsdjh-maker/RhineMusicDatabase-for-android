package rhine.music.database.kotlin.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import rhine.music.database.kotlin.data.CachedSong
import rhine.music.database.kotlin.protocol.MusicTrack

/** 加载失败后的处理方式（设置项）。 */
enum class PlaybackFailurePolicy(val id: String, val label: String) {
    USE_CACHED("use_cached", "切到已缓存歌曲"),
    KEEP_WAITING("keep_waiting", "继续等待"),
    ;

    companion object {
        fun fromId(id: String?): PlaybackFailurePolicy = entries.firstOrNull { it.id == id } ?: USE_CACHED
    }
}

/**
 * 播放失败重试控制器：加载失败后不立刻切歌，先按固定间隔重试同一首；
 * 约 20 秒仍失败时按设置决定「继续等待」还是「切到已缓存歌曲」。
 *
 * 播放成功或用户主动换歌时调用 [cancel]（[start] 内部也会先取消上一轮）。
 */
object PlaybackRetry {
    /** 每次重试前的等待时长。 */
    private const val RETRY_INTERVAL_MS = 5_000L
    /** 重试窗口内的最大次数（约 20 秒）。 */
    private const val MAX_ATTEMPTS = 4
    /** 单次重试后等待解析结果的上限。 */
    private const val RESOLVE_WAIT_MS = 8_000L

    private var job: Job? = null
    private var generation = 0

    /** 是否有进行中的重试。 */
    fun isActive(): Boolean = job?.isActive == true

    /** 播放成功或用户主动换歌时取消进行中的重试。 */
    fun cancel() {
        generation++
        job?.cancel()
        job = null
    }

    fun start(
        scope: CoroutineScope,
        policy: PlaybackFailurePolicy,
        track: MusicTrack?,
        list: List<MusicTrack>,
        index: Int,
        cachedSongs: List<CachedSong>,
        onRetry: () -> Unit,
        onPlayCached: (CachedSong) -> Unit,
        onMessage: (String) -> Unit,
        onGiveUp: () -> Unit,
    ) {
        cancel()
        val token = generation
        job = scope.launch {
            var attempt = 0
            while (isActive && generation == token) {
                attempt++
                onMessage(
                    if (attempt <= MAX_ATTEMPTS) "加载失败，正在重试（$attempt/$MAX_ATTEMPTS）…" else "加载失败，继续等待…",
                )
                delay(RETRY_INTERVAL_MS)
                if (generation != token) return@launch
                onRetry()
                var waited = 0L
                while (isActive && generation == token && waited < RESOLVE_WAIT_MS) {
                    delay(250)
                    waited += 250
                }
                if (generation != token) return@launch
                if (attempt < MAX_ATTEMPTS) continue
                if (policy == PlaybackFailurePolicy.KEEP_WAITING) {
                    attempt = 0
                    continue
                }
                val entry = cachedEntryFor(track, list, index, cachedSongs)
                if (entry != null) {
                    onPlayCached(entry)
                    onMessage("已切到已缓存歌曲：${entry.title}")
                } else {
                    onGiveUp()
                    onMessage("加载失败，且没有可用的已缓存歌曲")
                }
                return@launch
            }
        }
    }

    /** 先找同一首的已缓存版本，没有就往后找列表里第一首已缓存的。 */
    private fun cachedEntryFor(
        track: MusicTrack?,
        list: List<MusicTrack>,
        index: Int,
        cachedSongs: List<CachedSong>,
    ): CachedSong? {
        val usable = cachedSongs.filter { SongCacheEngine.isCached(it.cacheKey) }
        if (track != null) {
            usable.firstOrNull { it.trackKey == track.cacheKey }?.let { return it }
        }
        if (list.isEmpty()) return null
        for (offset in 1..list.size) {
            val candidate = list[(index + offset).mod(list.size)]
            usable.firstOrNull { it.trackKey == candidate.cacheKey }?.let { return it }
        }
        return null
    }
}