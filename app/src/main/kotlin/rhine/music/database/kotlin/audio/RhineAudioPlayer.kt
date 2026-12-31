package rhine.music.database.kotlin.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/**
 * 连接 RhineMediaService 的纯 Kotlin 播放控制器（支持锁屏/通知栏同步 + 样本级淡入淡出）。
 */
class RhineAudioPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private data class PendingMedia(
        val url: String,
        val title: String,
        val artist: String,
        val album: String,
        val coverUrl: String,
        val cacheKey: String,
        val resumeAtMs: Long,
    )

    private var pendingMedia: PendingMedia? = null
    private var pendingPause: Runnable? = null
    private val nextCallback: () -> Unit = { runCatching { onNextRequested?.invoke() } }
    private val prevCallback: () -> Unit = { runCatching { onPrevRequested?.invoke() } }
    private var volumeValue: Float = 1f

    private fun cancelPendingPause() {
        pendingPause?.let { mainHandler.removeCallbacks(it) }
        pendingPause = null
    }

    /** 最近一次播放错误发生时曲目已播到的位置；同一曲目重试 / 重播从这里续播。 */
    private var errorResumeMs = 0L

    /** 错误中断位置（毫秒）；0 表示没有待续播的位置。 */
    val resumePositionOnErrorMs: Long
        get() = errorResumeMs

    var onStateChanged: ((isPlaying: Boolean) -> Unit)? = null
    var onTrackEnded: (() -> Unit)? = null

    /** 系统媒体按键 / 通知栏按钮触发的「下一首」。 */
    var onNextRequested: (() -> Unit)? = null

    /** 系统媒体按键 / 通知栏按钮触发的「上一首」。 */
    var onPrevRequested: (() -> Unit)? = null

    /** 播放错误（可读文案）。 */
    var onPlaybackError: ((message: String) -> Unit)? = null

    /** 输出音量 0f..1f，作用到播放控制器；USB DAC 直通下钉死 1.0，交给硬件音量。 */
    var volume: Float
        get() = volumeValue
        set(value) {
            volumeValue = value.coerceIn(0f, 1f)
            runCatching { mediaController?.setVolume(effectiveVolume()) }
        }

    private fun effectiveVolume(): Float =
        if (RhineMediaService.directOutputActive) 1f else volumeValue

    val isPlaying: Boolean
        get() = mediaController?.isPlaying == true

    val currentPositionMs: Long
        get() = (mediaController?.currentPosition ?: 0L).coerceAtLeast(0L)

    val durationMs: Long
        get() = (mediaController?.duration ?: 0L).let { if (it < 0L) 0L else it }

    /** 最近一次派发的播放地址。 */
    var currentUrl: String = ""
        private set

    /** 最近一次派发的稳定缓存键（命中手动缓存时非空）。 */
    var currentCacheKey: String = ""
        private set

    init {
        // 系统媒体按键的上一首 / 下一首路由到宿主回调。
        RhineMediaService.onNextRequested = nextCallback
        RhineMediaService.onPrevRequested = prevCallback

        val token = SessionToken(appContext, ComponentName(appContext, RhineMediaService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val ctrl = future.get()
                    mediaController = ctrl
                    ctrl.addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(playing: Boolean) {
                            runCatching { onStateChanged?.invoke(playing) }
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                                errorResumeMs = 0L
                            }
                            if (playbackState == Player.STATE_ENDED) {
                                runCatching { onTrackEnded?.invoke() }
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            // 记下中断位置：网络恢复后重试或用户手动重播都从里续起，而不是回到 0。
                            errorResumeMs = runCatching {
                                ctrl.currentPosition.coerceAtLeast(0L)
                            }.getOrDefault(0L)
                            // 中断的加载会留下半截流式缓存 span，其长度元数据不可信，续播 seek 会被它顶掉。
                            if (currentCacheKey.isBlank()) {
                                RhineMediaService.dropStreamCacheEntry(currentUrl)
                            }
                            val message = describeError(error)
                            runCatching { onPlaybackError?.invoke(message) }
                        }
                    })
                    runCatching { ctrl.setVolume(effectiveVolume()) }
                    pendingMedia?.let { req ->
                        pendingMedia = null
                        dispatchPlay(ctrl, req)
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    fun playTrack(
        url: String,
        title: String,
        artist: String,
        album: String = "",
        coverUrl: String = "",
        cacheKey: String = "",
        resumeAtMs: Long = 0L,
    ) {
        cancelPendingPause()
        currentUrl = url
        currentCacheKey = cacheKey
        val req = PendingMedia(url, title, artist, album, coverUrl, cacheKey, resumeAtMs)
        val ctrl = mediaController
        if (ctrl == null) {
            pendingMedia = req
            return
        }
        dispatchPlay(ctrl, req)
    }

    fun playUrl(url: String) {
        playTrack(url = url, title = "Rhine Lab Audio", artist = "Rhine Terminal")
    }

    private fun dispatchPlay(ctrl: MediaController, req: PendingMedia) {
        cancelPendingPause()
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(req.title)
            .setArtist(req.artist)
            .setAlbumTitle(req.album)
        if (req.coverUrl.startsWith("http")) {
            metaBuilder.setArtworkUri(Uri.parse(req.coverUrl))
        }
        val item = MediaItem.Builder()
            .setUri(req.url)
            .setCustomCacheKey(req.cacheKey.ifBlank { null })
            .setMediaMetadata(metaBuilder.build())
            .build()

        val fadeMs = RhineMediaService.fadeDurationMs.coerceIn(0L, 1000L)
        if (fadeMs > 0L) {
            RhineMediaService.fadeProcessor.triggerFadeIn(fadeMs)
        } else {
            RhineMediaService.fadeProcessor.resetGain()
        }
        runCatching {
            ctrl.setMediaItem(item, req.resumeAtMs.coerceAtLeast(0L))
            ctrl.prepare()
            ctrl.play()
        }
    }

    /** 播放 / 暂停：暂停时先淡出再停，窗口内再次切换则取消暂停并淡入（遵循可配置淡变时长）。 */
    fun togglePlayPause() {
        val ctrl = mediaController ?: return
        val fadeMs = RhineMediaService.fadeDurationMs.coerceIn(0L, 1000L)
        val pending = pendingPause
        if (pending != null) {
            mainHandler.removeCallbacks(pending)
            pendingPause = null
            if (fadeMs > 0L) {
                RhineMediaService.fadeProcessor.triggerFadeIn(fadeMs)
            } else {
                RhineMediaService.fadeProcessor.resetGain()
            }
            if (!ctrl.isPlaying) {
                runCatching { ctrl.play() }
            }
            return
        }
        if (ctrl.isPlaying) {
            if (fadeMs > 0L) {
                RhineMediaService.fadeProcessor.triggerFadeOut(fadeMs)
                val pauseTask = Runnable {
                    pendingPause = null
                    runCatching { mediaController?.pause() }
                }
                pendingPause = pauseTask
                mainHandler.postDelayed(pauseTask, fadeMs + 20L)
            } else {
                runCatching { ctrl.pause() }
            }
        } else if (ctrl.mediaItemCount > 0) {
            // 错误（如网络中断）后手动恢复：取消自动重试，接手恢复动作。
            // 错误时 ExoPlayer 停在中断位置，prepare() 重新准备同一 MediaItem 即从该处续播；
            // 若当前是暂停态（READY），直接 play()。
            PlaybackRetry.cancel()
            if (ctrl.playbackState == Player.STATE_IDLE) {
                runCatching { ctrl.prepare() }
            }
            if (fadeMs > 0L) {
                RhineMediaService.fadeProcessor.triggerFadeIn(fadeMs)
            } else {
                RhineMediaService.fadeProcessor.resetGain()
            }
            runCatching { ctrl.play() }
        }
    }

    fun seekTo(positionMs: Long) {
        val ctrl = mediaController ?: return
        if (ctrl.mediaItemCount > 0) {
            runCatching { ctrl.seekTo(positionMs.coerceAtLeast(0L)) }
        }
    }

    /** 从头重播当前曲目（单曲循环使用）。 */
    fun replayCurrent() {
        cancelPendingPause()
        val ctrl = mediaController ?: return
        if (ctrl.mediaItemCount == 0) return
        val fadeMs = RhineMediaService.fadeDurationMs.coerceIn(0L, 1000L)
        if (fadeMs <= 0L) {
            RhineMediaService.fadeProcessor.resetGain()
        }
        runCatching { ctrl.seekTo(0L) }
        runCatching { ctrl.play() }
    }

    /** 停止播放并清空当前曲目。 */
    fun stop() {
        cancelPendingPause()
        val ctrl = mediaController ?: return
        runCatching { ctrl.stop() }
        runCatching { ctrl.clearMediaItems() }
        currentUrl = ""
        currentCacheKey = ""
        errorResumeMs = 0L
    }

    /** 配置音频流缓存上限（MiB）；0 表示关闭缓存。 */
    fun configureAudioCache(limitMb: Int) {
        runCatching { RhineMediaService.applyCacheLimit(appContext, limitMb) }
    }

    /** 缓存占用字节数。 */
    fun audioCacheBytes(): Long {
        return runCatching { RhineMediaService.cacheSizeBytes() }.getOrDefault(0L)
    }

    /** 清空音频流缓存。 */
    fun clearAudioCache() {
        runCatching { RhineMediaService.clearCache() }
    }

    /** 当前曲目是否已完整缓存。 */
    fun release() {
        cancelPendingPause()
        pendingMedia = null
        if (RhineMediaService.onNextRequested === nextCallback) RhineMediaService.onNextRequested = null
        if (RhineMediaService.onPrevRequested === prevCallback) RhineMediaService.onPrevRequested = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
    }

    private fun describeError(error: PlaybackException): String {
        val code = runCatching { error.errorCodeName }.getOrNull().orEmpty().ifBlank { "PLAYBACK_ERROR" }
        val cause = error.cause?.message?.trim().orEmpty()
        return if (cause.isEmpty()) code else "$code: $cause"
    }

    private companion object {
        const val PAUSE_FADE_DELAY_MS = 180L
    }
}
