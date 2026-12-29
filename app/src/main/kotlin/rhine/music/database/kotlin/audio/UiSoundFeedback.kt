package rhine.music.database.kotlin.audio

import android.content.Context
import android.content.res.AssetFileDescriptor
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

    // 走媒体流：部分机型（如 NX733J）默认把系统流（STREAM_SYSTEM）静音，
    // USAGE_ASSISTANCE_SONIFICATION 会路由到系统流导致界面音效无声。
    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val soundIds = HashMap<String, Int>()
    private var lastCueMs = 0L
    private var lastSurfaceCueMs = 0L
    private var startupQuietUntilMs = 0L
    private var lastStartupStreamId = 0
    private var released = false

    // SoundPool.load(AssetFileDescriptor) 是异步解码，描述符必须保持打开到
    // onLoadComplete；提前 close 在部分机型上会让加载失败、播放无声。
    private val loadLock = Any()
    private val pendingLoads = HashMap<Int, AssetFileDescriptor>()
    private val failedLoads = HashSet<Int>()

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            val afd = synchronized(loadLock) {
                if (status != 0) failedLoads.add(sampleId)
                pendingLoads.remove(sampleId)
            }
            runCatching { afd?.close() }
        }
    }

    /** 预加载全部音效（幂等）。 */
    fun preload() {
        if (released) return
        for (name in ASSET_NAMES) {
            val existing = soundIds[name]
            val failed = existing != null && synchronized(loadLock) { failedLoads.contains(existing) }
            if (existing != null && existing != 0 && !failed) continue
            val id = loadSample(name)
            if (id != 0) soundIds[name] = id
        }
    }

    /** 归档列表选中反馈音（音乐播放中、界面开合 280ms 或启动语音 7s 静音期内不触发）。 */
    fun playSelection() {
        if (musicActive) return
        val now = SystemClock.elapsedRealtime()
        if (now < startupQuietUntilMs || (lastSurfaceCueMs > 0L && now - lastSurfaceCueMs < SURFACE_QUIET_MS)) return
        playCue(ASSET_SELECTION, 1f)
    }

    /** 面板打开过渡音（启动语音 7s 静音期内不打断）。 */
    fun playSurfaceOpen() {
        if (musicActive || SystemClock.elapsedRealtime() < startupQuietUntilMs) return
        lastSurfaceCueMs = SystemClock.elapsedRealtime()
        playCue(ASSET_TRANSITION, 1f)
    }

    /** 面板关闭过渡音。 */
    fun playSurfaceClose() {
        if (musicActive || SystemClock.elapsedRealtime() < startupQuietUntilMs) return
        lastSurfaceCueMs = SystemClock.elapsedRealtime()
        playCue(ASSET_TRANSITION, 1f)
    }

    /**
     * 启动语音（对齐上游 v2.3.25 `UiSoundFeedback.cpp`）：
     * - 8 条语音已统一响度，均以正常音量播放；
     * - 概率分布：1/2 号各 35%，3~8 号各 5%；
     * - 触发后保留 7000ms 单声道语音静音保护窗。
     */
    fun playStartupVoice() {
        if (!enabled || released || musicActive) return
        val index = pickStartupVoiceIndex(kotlin.random.Random.nextInt(STARTUP_PROBABILITY_BUCKET_COUNT))
        val streamId = playCue("startup-voice-$index.wav", 1f)
        if (streamId != 0) {
            lastStartupStreamId = streamId
            startupQuietUntilMs = SystemClock.elapsedRealtime() + STARTUP_QUIET_MS
        }
    }

    /** 起播音乐时立即中止启动语音与保护窗。 */
    fun cancelStartupVoice() {
        startupQuietUntilMs = 0L
        val sid = lastStartupStreamId
        lastStartupStreamId = 0
        if (sid != 0 && !released) {
            runCatching { soundPool.stop(sid) }
        }
    }

    /** 释放 SoundPool（幂等）。 */
    fun release() {
        if (released) return
        released = true
        soundIds.clear()
        synchronized(loadLock) {
            for (afd in pendingLoads.values) runCatching { afd.close() }
            pendingLoads.clear()
            failedLoads.clear()
        }
        try {
            soundPool.release()
        } catch (e: Throwable) {
            // 忽略释放异常
        }
    }

    private fun loadSample(name: String): Int {
        return try {
            val afd = appContext.assets.openFd("$ASSET_DIR/$name")
            val id = try {
                soundPool.load(afd, 1)
            } catch (e: Throwable) {
                runCatching { afd.close() }
                return 0
            }
            if (id == 0) {
                runCatching { afd.close() }
                return 0
            }
            synchronized(loadLock) { pendingLoads[id] = afd }
            id
        } catch (e: Throwable) {
            0
        }
    }

    private fun playCue(name: String, volume: Float): Int {
        if (!enabled || released) return 0
        val now = SystemClock.elapsedRealtime()
        if (now - lastCueMs < MIN_CUE_GAP_MS) return 0
        var id = soundIds[name]
        val failed = id != null && synchronized(loadLock) { failedLoads.contains(id) }
        if (id == null || id == 0 || failed) {
            preload()
            id = soundIds[name]
        }
        if (id == null || id == 0) return 0
        if (synchronized(loadLock) { failedLoads.contains(id) }) return 0
        lastCueMs = now
        return try {
            soundPool.play(id, volume, volume, 1, 0, 1f)
        } catch (e: Throwable) {
            0
        }
    }

    companion object {
        internal const val STARTUP_PROBABILITY_BUCKET_COUNT = 100
        private const val ORIGINAL_STARTUP_PROBABILITY_PERCENT = 35
        private const val NEW_STARTUP_PROBABILITY_PERCENT = 5
        private const val SURFACE_QUIET_MS = 280L
        private const val STARTUP_QUIET_MS = 7000L
        private const val ASSET_DIR = "ui-audio"
        private const val ASSET_SELECTION = "archive-select.wav"
        private const val ASSET_TRANSITION = "window-transition.wav"
        private const val MIN_CUE_GAP_MS = 52L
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

        /** 概率桶 [0, 100) → 语音编号 1..8（1/2 号各 35%，3..8 号各 5%）。 */
        internal fun pickStartupVoiceIndex(bucket: Int): Int {
            val b = bucket.coerceIn(0, STARTUP_PROBABILITY_BUCKET_COUNT - 1)
            return when {
                b < ORIGINAL_STARTUP_PROBABILITY_PERCENT -> 1
                b < 2 * ORIGINAL_STARTUP_PROBABILITY_PERCENT -> 2
                else -> 3 + (b - 2 * ORIGINAL_STARTUP_PROBABILITY_PERCENT) / NEW_STARTUP_PROBABILITY_PERCENT
            }
        }
    }
}
