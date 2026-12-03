package rhine.music.database.kotlin.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/**
 * 连接 RhineMediaService 的纯 Kotlin 播放控制器（支持锁屏/通知栏同步 + 样本级淡入淡出）。
 */
class RhineAudioPlayer(context: Context) {
    private val appContext = context.applicationContext
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private data class PendingMedia(
        val url: String,
        val title: String,
        val artist: String,
        val album: String,
        val coverUrl: String,
    )

    private var pendingMedia: PendingMedia? = null

    var onStateChanged: ((isPlaying: Boolean) -> Unit)? = null
    var onTrackEnded: (() -> Unit)? = null

    val isPlaying: Boolean
        get() = mediaController?.isPlaying == true

    val currentPositionMs: Long
        get() = (mediaController?.currentPosition ?: 0L).coerceAtLeast(0L)

    val durationMs: Long
        get() = (mediaController?.duration ?: 0L).let { if (it < 0L) 0L else it }

    init {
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
                            onStateChanged?.invoke(playing)
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED) {
                                onTrackEnded?.invoke()
                            }
                        }
                    })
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
    ) {
        val req = PendingMedia(url, title, artist, album, coverUrl)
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
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(req.title)
            .setArtist(req.artist)
            .setAlbumTitle(req.album)
        if (req.coverUrl.startsWith("http")) {
            metaBuilder.setArtworkUri(Uri.parse(req.coverUrl))
        }
        val item = MediaItem.Builder()
            .setUri(req.url)
            .setMediaMetadata(metaBuilder.build())
            .build()

        RhineMediaService.fadeProcessor.triggerFadeIn(260L)
        ctrl.setMediaItem(item)
        ctrl.prepare()
        ctrl.play()
    }

    fun togglePlayPause() {
        val ctrl = mediaController ?: return
        if (ctrl.isPlaying) {
            ctrl.pause()
        } else if (ctrl.mediaItemCount > 0) {
            RhineMediaService.fadeProcessor.triggerFadeIn(180L)
            ctrl.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val ctrl = mediaController ?: return
        if (ctrl.mediaItemCount > 0) {
            ctrl.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    fun release() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
    }
}
