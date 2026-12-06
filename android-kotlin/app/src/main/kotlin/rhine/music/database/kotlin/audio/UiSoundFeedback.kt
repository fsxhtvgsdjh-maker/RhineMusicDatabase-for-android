package rhine.music.database.kotlin.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock

/**
 * 界面音效反馈（对齐原 Qt 工程的 UI 音效开关、启动语音与最小提示间隔）。
 *
 * 全部音效位于 assets/ui-audio（MIT 授权的原工程素材），通过 SoundPool 预加载；
 * 任何失败都静默吞掉，绝不向 UI 层抛出异常。
 */
class UiSoundFeedback(context: Context) {

    /** 总开关：关闭后所有提示音静音。 */
    var enabled: Boolean = true

    /** 正在播放音乐时抑制「选中」反馈音（与原工程一致）。 */
    var musicActive: Boolean = false

    private val appContext: Context = context.applicationContext

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val soundIds = HashMap<String, Int>()
    private var startupVoiceIndex = 0
    private var lastCueMs = 0L
    private var released = false

    /** 预加载全部音效（幂等）。 */
    fun preload() {
        if (released) return
        for (name in ASSET_NAMES) {
            if (soundIds.containsKey(name)) continue
            val id = loadSample(name)
            if (id != 0) soundIds[name] = id
        }
    }

    /** 归档列表选中反馈音（音乐播放中不触发）。 */
    fun playSelection() {
        if (musicActive) return
        playCue(ASSET_SELECTION, 1f)
    }

    /** 面板打开过渡音。 */
    fun playSurfaceOpen() {
        playCue(ASSET_TRANSITION, 1f)
    }

    /** 面板关闭过渡音。 */
    fun playSurfaceClose() {
        playCue(ASSET_TRANSITION, 1f)
    }

    /** 启动语音：1~2 号片段 35% 音量，3~8 号片段 5% 音量。 */
    fun playStartupVoice() {
        val index = nextStartupVoiceIndex()
        val volume = if (index <= 2) 0.35f else 0.05f
        playCue("startup-voice-$index.wav", volume)
    }

    /** 释放 SoundPool（幂等）。 */
    fun release() {
        if (released) return
        released = true
        soundIds.clear()
        try {
            soundPool.release()
        } catch (e: Throwable) {
            // 忽略释放异常
        }
    }

    private fun loadSample(name: String): Int {
        return try {
            val afd = appContext.assets.openFd("$ASSET_DIR/$name")
            try {
                soundPool.load(afd, 1)
            } finally {
                runCatching { afd.close() }
            }
        } catch (e: Throwable) {
            0
        }
    }

    private fun playCue(name: String, volume: Float) {
        if (!enabled || released) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastCueMs < MIN_CUE_GAP_MS) return
        var id = soundIds[name]
        if (id == null || id == 0) {
            preload()
            id = soundIds[name]
        }
        if (id == null || id == 0) return
        lastCueMs = now
        try {
            soundPool.play(id, volume, volume, 1, 0, 1f)
        } catch (e: Throwable) {
            // 忽略播放异常
        }
    }

    private fun nextStartupVoiceIndex(): Int {
        startupVoiceIndex = (startupVoiceIndex % STARTUP_VOICE_COUNT) + 1
        return startupVoiceIndex
    }

    private companion object {
        const val ASSET_DIR = "ui-audio"
        const val ASSET_SELECTION = "archive-select.wav"
        const val ASSET_TRANSITION = "window-transition.wav"
        const val MIN_CUE_GAP_MS = 52L
        const val STARTUP_VOICE_COUNT = 8
        val ASSET_NAMES = arrayOf(
            ASSET_SELECTION,
            ASSET_TRANSITION,
            "startup-voice-1.wav",
            "startup-voice-2.wav",
            "startup-voice-3.wav",
            "startup-voice-4.wav",
            "startup-voice-5.wav",
            "startup-voice-6.wav",
            "startup-voice-7.wav",
            "startup-voice-8.wav",
        )
    }
}
