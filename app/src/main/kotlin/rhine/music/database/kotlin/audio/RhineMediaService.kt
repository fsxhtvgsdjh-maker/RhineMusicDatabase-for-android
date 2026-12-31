package rhine.music.database.kotlin.audio

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import rhine.music.database.kotlin.MainActivity
import java.io.File

/**
 * 纯 Kotlin Media3 后台音频与系统媒体会话服务。
 * 统一承载 ExoPlayer + FadeAudioProcessor，自动注册系统通知栏、锁屏卡片及蓝牙线控；
 * 并提供进程级音频流缓存（SimpleCache + LRU 淘汰）。
 */
@OptIn(UnstableApi::class)
class RhineMediaService : MediaSessionService() {
    companion object {
        val fadeProcessor = FadeAudioProcessor()
        val dspProcessor = RhineDspAudioProcessor()

        /** 当前「手动暂停/恢复与起播」淡入淡出时长（0..1000 ms，对齐上游默认 240 ms）。 */
        @Volatile
        var fadeDurationMs: Long = 240L

        /** 实时 DSP 诊断快照，供设置页与性能面板读取。 */
        val dspStats: StateFlow<DspStatsSnapshot> get() = dspProcessor.stats

        private const val KEY_AUDIO_ENGINE = "audio_engine_mode"
        private const val KEY_DSP_ENABLED_CFG = "dsp_tuning_mode"

        /** 最新内存态 DSP 开关与配置，避免重建播放器时读到尚未落盘的 SharedPreferences.apply()。 */
        @Volatile
        private var latestDspEnabled: Boolean? = null

        @Volatile
        private var latestDspConfig: DspConfig? = null

        fun applyDspState(enabled: Boolean, config: DspConfig) {
            latestDspEnabled = enabled
            latestDspConfig = config
            fadeDurationMs = config.fadeDurationMs.coerceIn(0, 1000).toLong()
            dspProcessor.update(enabled, config)
            mainHandler.post { activeService?.applyReferencePitch(enabled, config) }
        }

        /** 系统媒体按键「下一首」回调（由 RhineAudioPlayer 注册）。 */
        @Volatile
        var onNextRequested: (() -> Unit)? = null

        /** 系统媒体按键「上一首」回调（由 RhineAudioPlayer 注册）。 */
        @Volatile
        var onPrevRequested: (() -> Unit)? = null

        /**
         * 最近一次「准备播放」的时刻（毫秒）。
         * 界面启动时用它判断遗留播放是否早于界面销毁：早于才停，晚于（通知栏新起）不动。
         */
        @Volatile
        var lastPlayReadyAtMs: Long = 0L

        private val mainHandler = Handler(Looper.getMainLooper())

        /** 外部音视频停下来后再等一拍确认音频总线空闲，避免切集、缓冲或拖进度条时抢回焦点闪烁。 */
        private const val LOSS_RESUME_DEBOUNCE_MS = 1200L
        private const val FOREGROUND_RESUME_DELAY_MS = 350L
        private const val LOSS_WATCH_INTERVAL_MS = 600L
        private const val CALL_MODE_RETRY_MS = 1500L
        /** 自身暂停后 AudioFlinger 混音尾部有残留，满该窗口才把 isMusicActive() 当成外部播放器所开。 */
        private const val AUDIO_TAIL_SETTLE_MS = 450L
        /**
         * 外部一直出声时的轮询节奏：前 5 分钟密集，之后放慢但**不再停止**。
         *
         * 原来这里有个 30 分钟硬上限，超时后既不轮询也不清状态，长视频看到一半之后
         * 外部停声就再也等不到恢复（事件回调被进程冻结或系统丢弃时尤其如此）。
         */
        private const val LOSS_WATCH_FAST_MS = 5L * 60L * 1000L
        private const val LOSS_WATCH_SLOW_MS = 5000L
        /** 外部已安静但焦点申请被拒时的重试上限与间隔：打断方停声后释放焦点可能晚一拍。 */
        private const val MAX_RESUME_ATTEMPTS = 12
        private const val RESUME_RETRY_MS = 2500L
        /** USB 插拔后等系统把设备枚举稳定下来再重建音频汇。 */
        private const val USB_SETTLE_MS = 600L

        /**
         * 界面启动时调用：若服务里还留着「界面关闭之前就在播」的播放，直接暂停（带淡出）。
         *
         * 走服务侧而不是界面侧媒体控制器：控制器的曲目数与播放意图是异步同步的，
         * 界面刚连上时常常还读不到真实状态。返回是否真的下了暂停。
         */
        fun pauseLegacyPlayback(uiDestroyedAtMs: Long, uiCreatedAtMs: Long = 0L): Boolean {
            val service = activeService
            val player = service?.mediaSession?.player
            val playing = player?.let { runCatching { it.mediaItemCount > 0 && it.playWhenReady }.getOrDefault(false) } ?: false
            Log.i(
                "RhineStartup",
                "legacyPlayback service=${service != null} player=${player != null} playing=$playing " +
                    "playReadyAt=$lastPlayReadyAtMs uiDestroyedAt=$uiDestroyedAtMs uiCreatedAt=$uiCreatedAtMs",
            )
            if (service == null || player == null) return false
            if (!playing) return false
            if (!shouldPauseLegacyPlayback(lastPlayReadyAtMs, uiDestroyedAtMs, uiCreatedAtMs)) return false
            mainHandler.post {
                fadeProcessor.triggerFadeOut(160L)
                mainHandler.postDelayed({
                    runCatching { service.mediaSession?.player?.pause() }
                }, 180L)
            }
            return true
        }

        const val USER_AGENT = "RhineMusicDatabase-Kotlin/1.3.30"
        const val DEFAULT_CACHE_LIMIT_MB = 512

        private const val PREFS_NAME = "rhine_kotlin_settings"
        private const val KEY_CACHE_LIMIT_MB = "audio_cache_limit_mb"
        private const val KEY_AUDIO_OUTPUT_POLICY = "audio_output_policy"
        private const val POLICY_SOURCE = "source"
        private const val POLICY_USB_DAC = "usb_dac"

        private fun outputPolicyId(context: Context): String = try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_AUDIO_OUTPUT_POLICY, "system").orEmpty()
        } catch (e: Throwable) {
            "system"
        }

        /**
         * 「输出格式」偏好：source / usb_dac 都允许按源格式提交（设备不支持时由 ExoPlayer 协商回退），
         * system 按当前系统混音格式提交。
         */
        fun preferSourceFormat(context: Context): Boolean =
            outputPolicyId(context).let { it == POLICY_SOURCE || it == POLICY_USB_DAC }

        /** 用户选了 USB DAC 直通；是否真的生效还要看有没有插着 DAC（见 [directOutputActive]）。 */
        fun usbDacRequested(context: Context): Boolean = outputPolicyId(context) == POLICY_USB_DAC

        private fun storedVolume(context: Context, fallback: Float): Float = try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getFloat("volume", fallback).coerceIn(0f, 1f)
        } catch (e: Throwable) {
            fallback
        }

        /**
         * 当前音频汇的输出状态。[direct] 为 true 时不挂淡变处理器、音量钉在 1.0，
         * 否则 PCM 会被改写；没插 DAC 时自动退回普通链路。
         */
        data class OutputState(
            val direct: Boolean = false,
            val deviceLabel: String = "",
            val trackLabel: String = "",
        )

        private val _outputState = MutableStateFlow(OutputState())
        val outputState: StateFlow<OutputState> = _outputState

        val directOutputActive: Boolean get() = _outputState.value.direct

        /**
         * 输出格式切换后重建播放器：音频汇在 ExoPlayer 创建时定型，只能换播放器。
         * 保留 MediaSession 与控制器连接，记住曲目和位置后续播。
         */
        fun requestOutputPolicyRebuild() {
            mainHandler.post { activeService?.rebuildPlayerForOutputPolicy() }
        }
        private const val CACHE_DIR_NAME = "audio"

        private val cacheLock = Any()

        /** 进程级共享缓存实例。 */
        @Volatile
        private var audioCache: SimpleCache? = null

        /** 当前正在播放/缓冲的流式缓存键，避免 clearCache 删除在播资源造成 Source error。 */
        @Volatile
        private var activeStreamKey: String = ""

        /** 当前缓存实例对应的上限（MiB）。 */
        @Volatile
        private var cacheLimitMb = 0

        @Volatile
        private var activeService: RhineMediaService? = null

        /** 缓存占用字节数。 */
        fun cacheSizeBytes(): Long {
            val cache = audioCache ?: return 0L
            return try {
                cache.keys.sumOf { key -> cache.getCachedBytes(key, 0L, Long.MAX_VALUE) }
            } catch (e: Throwable) {
                0L
            }
        }

        /** 清空缓存内容（不释放缓存实例；跳过当前在播流式键以免打断正在进行的播放）。 */
        fun clearCache() {
            val cache = audioCache ?: return
            val busy = isPlayerBusy()
            val protectedKey = if (busy) activeStreamKey else ""
            try {
                cache.keys.toList().forEach { key ->
                    if (protectedKey.isNotBlank() && key == protectedKey) return@forEach
                    runCatching { cache.removeResource(key) }
                }
            } catch (e: Throwable) {
                // 忽略清理异常
            }
        }

        /**
         * 丢弃某个流式缓存键的内容。
         *
         * 加载被网络中断时，SimpleCache 会留下一段半截 span，其内容长度元数据与真实文件不符；
         * 之后向该 span 之外的进度续播（seek）会直接报 Source error，必须先丢掉这段坏数据。
         */
        /**
         * 流式缓存是否**完整**。[isCached] 在内容长度元数据缺失时会把半截 span 也算成已缓存，
         * 续播 seek 落到 span 之外就会 Source error，所以重建前要用这个更严的判断。
         */
        private fun isStreamComplete(url: String): Boolean {
            val cache = audioCache ?: return false
            return runCatching {
                val length = cache.getContentMetadata(url).get(ContentMetadata.KEY_CONTENT_LENGTH, -1L)
                length > 0L && cache.getCachedLength(url, 0L, Long.MAX_VALUE) >= length
            }.getOrDefault(false)
        }

        fun dropStreamCacheEntry(url: String) {
            if (url.isBlank()) return
            val cache = audioCache ?: return
            runCatching { cache.removeResource(url) }
        }

        /** 指定 URL（或稳定缓存键）是否已完整缓存。 */
        fun isCached(url: String, key: String = ""): Boolean {
            if (key.isNotBlank() && SongCacheKeys.isSongKey(key)) return SongCacheEngine.isCached(key)
            if (url.isBlank()) return false
            val cache = audioCache ?: return false
            return try {
                val cachedLength = cache.getCachedLength(url, 0L, Long.MAX_VALUE)
                if (cachedLength <= 0L) return false
                val contentLength = cache.getContentMetadata(url)
                    .get(ContentMetadata.KEY_CONTENT_LENGTH, -1L)
                if (contentLength > 0L) cachedLength >= contentLength else cachedLength > 0L
            } catch (e: Throwable) {
                false
            }
        }

        /** 播放器是否正在播放 / 缓冲（手动缓存改上限时据此决定是否立即重建实例）。 */
        fun isPlayerBusy(): Boolean = activeService?.isPlayerIdle() == false

        /**
         * 持久化缓存上限并尽量即时生效。
         * 仅当服务未运行或播放器空闲时重建缓存；否则留待下次创建服务时生效。
         *
         * 注意：CacheDataSource.Factory.setCache 不接受 null（内部 checkNotNull），
         * 因此「关闭缓存」不是靠解绑缓存工厂，而是把播放器的数据源工厂整体换回
         * 直连上游（见 DefaultMediaSourceFactory.setDataSourceFactory）。
         */
        fun applyCacheLimit(context: Context, limitMb: Int) {
            val allowed = normalizeCacheLimitMb(limitMb)
            persistCacheLimitMb(context, allowed)
            val service = activeService ?: return
            if (!service.isPlayerIdle()) return
            service.rebuildDataSourceFactory(context)
        }

        /**
         * 按当前上限建立数据源工厂；缓存不可用或上限为 0 时退回直连上游。
         * 重建缓存会释放旧实例，因此调用方必须确保播放器空闲。
         */
        internal fun createDataSourceFactory(
            context: Context,
            upstream: DataSource.Factory,
        ): DataSource.Factory {
            val limit = readCacheLimitMb(context)
            val streaming: DataSource.Factory? = synchronized(cacheLock) {
                if (limit <= 0) {
                    releaseCacheLocked()
                    null
                } else {
                    ensureCacheLocked(context, limit)?.let { cache ->
                        CacheDataSource.Factory()
                            .setCache(cache)
                            .setUpstreamDataSourceFactory(upstream)
                            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    }
                }
            }
            // 手动缓存是独立实例：稳定键（rmd-song:…）走它，其余键（URL）走流式缓存。
            val manual = SongCacheEngine.dataSourceFactory(context, upstream)
            return SongCacheRoutingFactory(upstream, streaming, manual)
        }

        private fun ensureCacheLocked(context: Context, limitMb: Int): SimpleCache? {
            val existing = audioCache
            if (existing != null && cacheLimitMb == limitMb) return existing
            releaseCacheLocked()
            val created = runCatching { createCacheLocked(context, limitMb) }.getOrNull() ?: return null
            audioCache = created
            cacheLimitMb = limitMb
            return created
        }

        private fun createCacheLocked(context: Context, limitMb: Int): SimpleCache {
            val dir = File(context.cacheDir, CACHE_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            val evictor = LeastRecentlyUsedCacheEvictor(limitMb.toLong() * 1024L * 1024L)
            return SimpleCache(dir, evictor, StandaloneDatabaseProvider(context))
        }

        private fun releaseCacheLocked() {
            val cache = audioCache ?: return
            audioCache = null
            cacheLimitMb = 0
            runCatching { cache.release() }
        }

        private fun readCacheLimitMb(context: Context): Int {
            return try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getInt(KEY_CACHE_LIMIT_MB, DEFAULT_CACHE_LIMIT_MB)
            } catch (e: Throwable) {
                DEFAULT_CACHE_LIMIT_MB
            }
        }

        private fun persistCacheLimitMb(context: Context, limitMb: Int) {
            try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putInt(KEY_CACHE_LIMIT_MB, limitMb)
                    .apply()
            } catch (e: Throwable) {
                // 忽略持久化异常
            }
        }

        /** 归一化到允许档位：0 / 256 / 512 / 1024 / 2048。 */
        private fun normalizeCacheLimitMb(limitMb: Int): Int = when {
            limitMb <= 0 -> 0
            limitMb < 256 -> 256
            limitMb < 512 -> 512
            limitMb < 1024 -> 1024
            else -> 2048
        }
    }

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var upstreamDataSourceFactory: DataSource.Factory? = null
    private var mediaSourceFactory: DefaultMediaSourceFactory? = null

    /**
     * 被外部应用打断后的待恢复状态。
     * ExoPlayer 收到 AUDIOFOCUS_LOSS 后已放弃焦点并暂停，而 B 站这类应用结束时不会再发 GAIN，
     * 所以这里自己盯着外部播放，等它真正停下来再重新申请焦点续播。
     * 状态机与 Qt 版 RhineMediaService.java 保持一致。
     */
    private var interrupted = false
    private var sawExternalPlayback = false
    private var pauseConfirmed = false
    private var foregroundResumePending = false
    private var interruptGeneration = 0L
    private var musicActiveTrustAtMs = 0L
    private var lossStartedAtMs = 0L
    private var quietSinceMs = 0L
    private var playbackCallbackRegistered = false
    private var pendingLossCheck: Runnable? = null
    private var resumeAttempts = 0
    private var activityCallbacks: Application.ActivityLifecycleCallbacks? = null
    private var usbDeviceCallback: android.media.AudioDeviceCallback? = null

    /** 续播用的焦点请求（接受延迟授予：栈里还有别人时系统返回 DELAYED，不会把对方顶掉）。 */
    private var resumeFocusRequest: android.media.AudioFocusRequest? = null
    private val resumeFocusListener = android.media.AudioManager.OnAudioFocusChangeListener { change ->
        // 任何「获得焦点」的通知都立刻评估一次；延迟授予取值 3，公开 API 没有对应常量。
        if (change > 0 && interrupted) mainHandler.post { evaluateLossResume() }
    }

    private val playbackCallback = object : android.media.AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(
            configs: MutableList<android.media.AudioPlaybackConfiguration>,
        ) {
            if (updateLossWatch(configs)) resumeAfterInterruption()
        }
    }

    private var httpClient: OkHttpClient? = null

    override fun onCreate() {
        super.onCreate()
        activeService = this

        val okHttp = OkHttpClient.Builder().build()
        httpClient = okHttp
        val httpFactory = OkHttpDataSource.Factory(okHttp)
            .setUserAgent(USER_AGENT)
        // DefaultDataSource 负责 file/content/asset 等非 http 协议，http(s) 走缓存包装。
        val upstream = DefaultDataSource.Factory(this, httpFactory)
        upstreamDataSourceFactory = upstream
        val dataSourceFactory = createDataSourceFactory(this, upstream)

        val sourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        mediaSourceFactory = sourceFactory

        val exo = buildExoPlayer(sourceFactory)
        exoPlayer = exo
        registerForegroundWatch()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, RhineForwardingPlayer(exo))
            .setSessionActivity(sessionActivity)
            .build()
        registerUsbDeviceWatch()
    }

    /**
     * USB 声卡插拔后重建音频汇：先选模式后插 DAC、或播放中拔掉 DAC，都要重新协商，
     * 否则会一直停在旧的输出链路上。只在选了直通时动作。
     */
    private fun registerUsbDeviceWatch() {
        val am = audioManager() ?: return
        val callback = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) {
                if (addedDevices.any { UsbDacOutput.isUsbOutput(it) }) onUsbOutputChanged()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>) {
                if (removedDevices.any { UsbDacOutput.isUsbOutput(it) }) onUsbOutputChanged()
            }
        }
        runCatching { am.registerAudioDeviceCallback(callback, mainHandler) }
        usbDeviceCallback = callback
    }

    private fun onUsbOutputChanged() {
        if (!usbDacRequested(this)) return
        // 插拔瞬间设备枚举可能还没稳定，等一拍再重建。
        mainHandler.removeCallbacks(usbRebuildTask)
        mainHandler.postDelayed(usbRebuildTask, USB_SETTLE_MS)
    }

    private val usbRebuildTask = Runnable { rebuildPlayerForOutputPolicy() }

    /**
     * 按当前「输出格式」偏好造一个 ExoPlayer。音频汇只能在这里定型，
     * 所以切换偏好时用 [rebuildPlayerForOutputPolicy] 换整个播放器。
     */
    private fun buildExoPlayer(sourceFactory: DefaultMediaSourceFactory): ExoPlayer {
        val preferSource = preferSourceFormat(this)
        val dac = if (usbDacRequested(this)) UsbDacOutput.find(this) else null
        _outputState.value = OutputState(
            direct = dac != null,
            deviceLabel = if (dac != null) UsbDacOutput.describe(dac) else "",
            trackLabel = "",
        )
        Log.i(
            "RhineAudioOut",
            "sink policy=${outputPolicyId(this)} direct=${dac != null} ${_outputState.value.deviceLabel}",
        )
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = buildAudioSinkFor(context, preferSource, dac)
        }
        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(sourceFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        val initConfig = latestDspConfig ?: currentDspConfigSnapshot()
        val initEngineOn = latestDspEnabled ?: (
            getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_AUDIO_ENGINE, "default") == "rhine_dsp"
            )
        fadeDurationMs = initConfig.fadeDurationMs.coerceIn(0, 1000).toLong()
        dspProcessor.update(initEngineOn, initConfig)
        val want432 = initEngineOn && !initConfig.bypass && initConfig.tuning432 && dac == null
        lastApplied432 = want432
        if (want432) {
            val ratio = 432f / 440f
            runCatching { exo.playbackParameters = androidx.media3.common.PlaybackParameters(ratio, ratio) }
        }
        exo.addListener(object : Player.Listener {
            private fun streamKeyOf(item: MediaItem?): String =
                item?.localConfiguration?.let { cfg ->
                    cfg.customCacheKey?.takeIf(String::isNotBlank) ?: cfg.uri.toString()
                }.orEmpty()

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                activeStreamKey = streamKeyOf(mediaItem)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                activeStreamKey = if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                    ""
                } else {
                    streamKeyOf(exo.currentMediaItem)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) lastPlayReadyAtMs = System.currentTimeMillis()
                if (playWhenReady) return
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                    // 被其它应用抢走焦点：ExoPlayer 已放弃焦点请求，而 B 站这类应用结束时不一定把焦点还回来，
                    // 系统也不会再发 AUDIOFOCUS_GAIN，所以这里监听外部播放，等它停下来再重新申请焦点续播。
                    if (!interrupted) {
                        Log.i("RhineFocus", "audio focus lost while playing; watching external playback")
                        armInterruption()
                    }
                } else {
                    // 用户主动暂停 / 拔出耳机 / 播完：都不是「被打断」，不要自动续播。
                    clearInterruption()
                }
            }
        })
        return exo
    }

    /**
     * 普通链路挂淡变处理器；USB DAC 直通不挂任何处理器，并把 AudioTrack 钉到 DAC 上。
     *
     * [AudioCapabilities.getCapabilities] 的 AudioDeviceInfo 重载读的是 DAC 自报能力，
     * DefaultAudioSink 据此按源采样率建轨，避免 AudioFlinger 重采样。
     */
    private fun buildAudioSinkFor(
        context: Context,
        preferSource: Boolean,
        dac: UsbDacOutput.Dac?,
    ): AudioSink {
        if (dac == null) {
            return DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(dspProcessor, fadeProcessor))
                .setEnableFloatOutput(preferSource)
                .build()
        }
        val attributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()
        val capabilities = runCatching {
            AudioCapabilities.getCapabilities(context, attributes, dac.device)
        }.getOrDefault(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
        return DefaultAudioSink.Builder(context)
            .setAudioCapabilities(capabilities)
            .setEnableFloatOutput(true)
            .setAudioTrackProvider { config, _, sessionId ->
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(config.encoding)
                            .setSampleRate(config.sampleRate)
                            .setChannelMask(config.channelConfig)
                            .build(),
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(config.bufferSize)
                    .setSessionId(sessionId)
                    .build()
                track.setPreferredDevice(dac.device)
                val label = UsbDacOutput.trackLabel(config.sampleRate, config.encoding)
                _outputState.value = _outputState.value.copy(trackLabel = label)
                Log.i(
                    "RhineAudioOut",
                    "usb track $label routed=${track.routedDevice?.productName} buf=${config.bufferSize}",
                )
                track
            }
            .build()
    }

    /** 换输出格式：保留会话与控制器连接，重建播放器并从原位置续播。 */
    private fun rebuildPlayerForOutputPolicy() {
        val session = mediaSession ?: return
        val sourceFactory = mediaSourceFactory ?: return
        val old = exoPlayer ?: return
        val item = old.currentMediaItem
        val position = old.currentPosition.coerceAtLeast(0L)
        val playing = old.playWhenReady
        val volume = old.volume
        clearInterruption()
        // 先释放旧播放器，再创建并启动新播放器，避免共享单例 dspProcessor / fadeProcessor
        // 在 old.release() 时被 reset() 清空新播放器的活跃状态。
        runCatching { old.release() }
        val next = runCatching { buildExoPlayer(sourceFactory) }.getOrElse {
            Log.w("RhineAudioOut", "rebuild failed: ${it.message}")
            return
        }
        exoPlayer = next
        session.player = RhineForwardingPlayer(next)
        if (item != null) {
            val uri = item.localConfiguration?.uri?.toString().orEmpty()
            val key = item.localConfiguration?.customCacheKey.orEmpty()
            // 半截流式缓存 span 的长度元数据不可信，续播 seek 会被它顶掉（Mp3Extractor 报
            // Data size mismatch 后 Source error）。没缓存完整就整条丢掉重取；手动缓存不动。
            if (uri.isNotBlank() && !SongCacheKeys.isSongKey(key) && !isStreamComplete(uri)) {
                Log.i("RhineAudioOut", "rebuild drop partial span seek=$position")
                dropStreamCacheEntry(uri)
            }
            runCatching {
                next.setMediaItem(item, position)
                next.prepare()
                next.playWhenReady = playing
            }
        }
        // 直通链路音量必须钉在 1.0，否则 PCM 被改写；退出直通要回到用户存的音量，
        // 而不是直通期间那个 1.0。
        next.volume = if (directOutputActive) 1f else storedVolume(this, volume)
        applyReferencePitch(
            enabled = latestDspEnabled ?: (
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_AUDIO_ENGINE, "default") == "rhine_dsp"
                ),
            config = latestDspConfig ?: currentDspConfigSnapshot(),
        )
        refreshForegroundState()
    }

    private var lastApplied432: Boolean? = null

    private fun currentDspConfigSnapshot(): DspConfig =
        rhine.music.database.kotlin.data.RhineSettingsStore.loadDspConfigSnapshot(this)

    private fun applyReferencePitch(enabled: Boolean, config: DspConfig) {
        val player = exoPlayer ?: return
        val want432 = enabled && !config.bypass && config.tuning432 && !directOutputActive
        if (lastApplied432 == want432) return
        lastApplied432 = want432
        val ratio = if (want432) 432f / 440f else 1f
        runCatching {
            player.playbackParameters = androidx.media3.common.PlaybackParameters(ratio, ratio)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val current = mediaSession?.player
        if (current == null || !current.playWhenReady || current.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        clearInterruption()
        unregisterForegroundWatch()
        mainHandler.removeCallbacks(usbRebuildTask)
        usbDeviceCallback?.let { cb -> runCatching { audioManager()?.unregisterAudioDeviceCallback(cb) } }
        usbDeviceCallback = null
        val session = mediaSession
        mediaSession = null
        if (session != null) {
            runCatching { session.player.release() }
            runCatching { session.release() }
        }
        mediaSourceFactory = null
        upstreamDataSourceFactory = null
        exoPlayer = null
        activeStreamKey = ""
        httpClient?.let { client ->
            runCatching { client.dispatcher.executorService.shutdown() }
            runCatching { client.connectionPool.evictAll() }
        }
        httpClient = null
        activeService = null
        super.onDestroy()
    }

    private fun audioManager(): android.media.AudioManager? =
        getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager

    private fun isCallActive(): Boolean = audioManager()?.mode != android.media.AudioManager.MODE_NORMAL

    /**
     * 这些用途一旦出现在播放配置里就算「外部还在出声」：导航、语音助手、通话、闹钟都不是我们该顶掉的。
     * USAGE_MEDIA / GAME / UNKNOWN 故意跳过 —— B 站视频内暂停后会把 state:paused 的配置留在列表里，
     * 公开 API 区分不出「在播」和「暂停」，这类统一交给 isMusicActive() 判断。
     */
    private fun isNonMusicInterruptingUsage(usage: Int): Boolean = when (usage) {
        android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
        android.media.AudioAttributes.USAGE_ASSISTANT,
        android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION,
        android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING,
        android.media.AudioAttributes.USAGE_ALARM -> true
        else -> false
    }

    private fun hasNonMusicConfig(
        configs: List<android.media.AudioPlaybackConfiguration>?,
    ): Boolean {
        if (configs == null) return false
        return configs.any { cfg ->
            val attrs = runCatching { cfg.audioAttributes }.getOrNull()
            attrs != null && isNonMusicInterruptingUsage(attrs.usage)
        }
    }

    /** 外部是否仍在出声。 */
    private fun isExternalAudioBusy(
        configs: List<android.media.AudioPlaybackConfiguration>?,
        now: Long,
    ): Boolean {
        val am = audioManager() ?: return false
        return isCallActive() ||
            hasNonMusicConfig(configs) ||
            (pauseConfirmed && now >= musicActiveTrustAtMs && runCatching { am.isMusicActive }.getOrDefault(false))
    }

    /**
     * 外部还在出声时的下一次轮询间隔。长时间视频只会把节奏放慢，不会停止等待：
     * 事件回调可能因进程冻结而丢失，轮询是唯一的兜底。
     */
    private fun nextWatchDelayMs(now: Long): Long {
        if (isCallActive()) return CALL_MODE_RETRY_MS
        val elapsed = now - lossStartedAtMs
        if (elapsed in LOSS_WATCH_FAST_MS..(LOSS_WATCH_FAST_MS + LOSS_WATCH_SLOW_MS)) {
            Log.i("RhineFocus", "interruption lasting ${elapsed / 60000}min; slowing watch to ${LOSS_WATCH_SLOW_MS}ms")
        }
        return if (elapsed < LOSS_WATCH_FAST_MS) LOSS_WATCH_INTERVAL_MS else LOSS_WATCH_SLOW_MS
    }

    private fun cancelLossCheck() {
        pendingLossCheck?.let { mainHandler.removeCallbacks(it) }
        pendingLossCheck = null
    }

    private fun scheduleLossCheck(delayMs: Long) {
        cancelLossCheck()
        val expectedGen = interruptGeneration
        val check = Runnable { evaluateLossResume(expectedGen) }
        pendingLossCheck = check
        mainHandler.postDelayed(check, delayMs)
    }

    private fun registerPlaybackCallback() {
        if (playbackCallbackRegistered) return
        val am = audioManager() ?: return
        runCatching { am.registerAudioPlaybackCallback(playbackCallback, mainHandler) }
            .onSuccess { playbackCallbackRegistered = true }
    }

    private fun unregisterPlaybackCallback() {
        if (!playbackCallbackRegistered) return
        playbackCallbackRegistered = false
        audioManager()?.let { am -> runCatching { am.unregisterAudioPlaybackCallback(playbackCallback) } }
    }

    /** 用户主动操作 / 播完 / 拔出耳机：都不是「被打断」，清掉待恢复状态。 */
    private fun clearInterruption() {
        interrupted = false
        sawExternalPlayback = false
        pauseConfirmed = false
        foregroundResumePending = false
        musicActiveTrustAtMs = 0L
        lossStartedAtMs = 0L
        quietSinceMs = 0L
        resumeAttempts = 0
        interruptGeneration += 1
        cancelLossCheck()
        unregisterPlaybackCallback()
        abandonResumeFocus()
        refreshForegroundState()
    }

    /** 进入「被打断，等外部停下来再续播」状态，并开始监听外部播放变化。 */
    private fun armInterruption() {
        val now = SystemClock.elapsedRealtime()
        interrupted = true
        sawExternalPlayback = false
        pauseConfirmed = true
        foregroundResumePending = false
        musicActiveTrustAtMs = now + AUDIO_TAIL_SETTLE_MS
        lossStartedAtMs = now
        quietSinceMs = 0L
        resumeAttempts = 0
        interruptGeneration += 1
        cancelLossCheck()
        registerPlaybackCallback()
        scheduleLossCheck(LOSS_WATCH_INTERVAL_MS)
        refreshForegroundState()
    }

    /**
     * 评估外部音频是否已经安静下来。返回 true 表示可以重新申请焦点续播。
     * 必须先见过外部出声、且安静满 LOSS_RESUME_DEBOUNCE_MS 才放行，避免打断方只是
     * 「申请了一下焦点又立刻放弃」时把声音抢回来。
     */
    private fun updateLossWatch(configs: List<android.media.AudioPlaybackConfiguration>?): Boolean {
        if (!interrupted) {
            unregisterPlaybackCallback()
            return false
        }
        val player = exoPlayer ?: return false
        if (player.isPlaying || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            Log.i("RhineFocus", "no longer interrupted; stop watching")
            clearInterruption()
            return false
        }
        val now = SystemClock.elapsedRealtime()
        if (isExternalAudioBusy(configs, now)) {
            if (!sawExternalPlayback) Log.i("RhineFocus", "external audio playback active after focus loss")
            sawExternalPlayback = true
            foregroundResumePending = false
            quietSinceMs = 0L
            scheduleLossCheck(nextWatchDelayMs(now))
            return false
        }
        if (!foregroundResumePending) {
            if (!sawExternalPlayback) {
                scheduleLossCheck(nextWatchDelayMs(now))
                return false
            }
            if (quietSinceMs == 0L) {
                quietSinceMs = now
                Log.i("RhineFocus", "external audio playback ended; scheduling resume check")
                scheduleLossCheck(LOSS_RESUME_DEBOUNCE_MS)
                return false
            }
            val elapsedQuiet = now - quietSinceMs
            if (elapsedQuiet < LOSS_RESUME_DEBOUNCE_MS) {
                scheduleLossCheck(LOSS_RESUME_DEBOUNCE_MS - elapsedQuiet)
                return false
            }
        }
        return true
    }

    private fun evaluateLossResume(expectedGen: Long = interruptGeneration) {
        pendingLossCheck = null
        if (!interrupted || expectedGen != interruptGeneration) return
        val configs = audioManager()?.let { runCatching { it.activePlaybackConfigurations }.getOrNull() }
        if (updateLossWatch(configs)) resumeAfterInterruption()
    }

    /** 外部已经安静：重新申请焦点，拿到才续播，拿不到绝不硬抢。 */
    private fun resumeAfterInterruption() {
        val player = exoPlayer ?: return
        when (requestResumeFocus()) {
            android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                clearInterruption()
                Log.i("RhineFocus", "focus re-acquired after external playback ended; resuming")
                runCatching { player.play() }
            }
            android.media.AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                // 转成「等系统补发 GAIN」：停止主动轮询，resumeFocusListener 收到后恢复。
                interruptGeneration += 1
                cancelLossCheck()
                unregisterPlaybackCallback()
                Log.i("RhineFocus", "delayed focus granted on resume attempt; waiting AUDIOFOCUS_GAIN")
            }
            else -> {
                // 外部已停声但焦点还没让出来：先密集重试；重试耗尽不放弃待恢复状态，
                // 退回慢速轮询等下一次外部安静窗口 —— 长时间视频结束后打断方可能迟迟不让焦点，
                // 直接 clearInterruption() 会让「之后回来再听」永远等不到恢复。
                if (resumeAttempts < MAX_RESUME_ATTEMPTS) {
                    resumeAttempts += 1
                    Log.i(
                        "RhineFocus",
                        "focus re-acquire failed; retry $resumeAttempts/$MAX_RESUME_ATTEMPTS in ${RESUME_RETRY_MS}ms",
                    )
                    scheduleLossCheck(RESUME_RETRY_MS)
                } else {
                    // 不 clearInterruption()：直接放弃会让「之后回来再听」永远等不到恢复。
                    // 但也不盲目轮询抢焦点 —— 清掉 sawExternalPlayback，等下一次「外部出声→安静」
                    // 的窗口，或用户切回前台（onAppForeground 会绕过这道门）再重新申请。
                    Log.i("RhineFocus", "focus re-acquire exhausted; waiting for next quiet window or app foreground")
                    resumeAttempts = 0
                    quietSinceMs = 0L
                    sawExternalPlayback = false
                    scheduleLossCheck(LOSS_WATCH_SLOW_MS)
                }
            }
        }
    }

    private fun requestResumeFocus(): Int {
        val am = audioManager() ?: return android.media.AudioManager.AUDIOFOCUS_REQUEST_FAILED
        val request = resumeFocusRequest
            ?: android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(resumeFocusListener, mainHandler)
                .build()
                .also { resumeFocusRequest = it }
        return try {
            val result = am.requestAudioFocus(request)
            val musicActive = runCatching { am.isMusicActive }.getOrDefault(false)
            Log.i("RhineFocus", "resume focus request result=$result mode=${am.mode} musicActive=$musicActive")
            result
        } catch (t: Throwable) {
            Log.w("RhineFocus", "resume focus request threw ${t.javaClass.simpleName}: ${t.message}")
            android.media.AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }
    }

    /** 放弃续播用的焦点，避免在栈里留下多余条目。 */
    private fun abandonResumeFocus() {
        val am = audioManager() ?: return
        resumeFocusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
    }

    /** 应用回到前台时立刻评估一次：用户切回来了，没理由再等 debounce。 */
    private fun onAppForeground() {
        if (!interrupted || !pauseConfirmed) return
        Log.i("RhineFocus", "app foregrounded while interrupted; scheduling resume check")
        foregroundResumePending = true
        scheduleLossCheck(FOREGROUND_RESUME_DELAY_MS)
    }

    /**
     * 被打断等待外部停声期间保持前台服务。
     *
     * Android 15 起，targetSdk >= 35 的应用只有在「顶层应用」或「正在运行前台服务」时才能请求音频焦点，
     * 否则 requestAudioFocus() 直接返回 AUDIOFOCUS_REQUEST_FAILED。media3 在播放暂停后会 stopForeground，
     * 于是后台自动续播永远拿不到焦点；这里在被打断期间把 startInForegroundRequired 钉成 true。
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        super.onUpdateNotification(session, startInForegroundRequired || interrupted)
    }

    /** 让 media3 按当前「是否被打断」重新决定前台服务状态（暂停期间保留前台通知，结束后交回默认判断）。 */
    private fun refreshForegroundState() {
        val session = mediaSession ?: return
        mainHandler.post { runCatching { onUpdateNotification(session, interrupted) } }
    }

    private fun registerForegroundWatch() {
        val app = applicationContext as? Application ?: return
        val callbacks = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) = onAppForeground()
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        activityCallbacks = callbacks
    }

    private fun unregisterForegroundWatch() {
        val app = applicationContext as? Application ?: return
        activityCallbacks?.let { app.unregisterActivityLifecycleCallbacks(it) }
        activityCallbacks = null
    }

    /** 播放器是否空闲（无播放、无缓冲）；只有空闲时才允许重建缓存。 */
    internal fun isPlayerIdle(): Boolean {
        val current = exoPlayer ?: return true
        if (current.mediaItemCount > 0 &&
            (current.isPlaying || current.playbackState == Player.STATE_BUFFERING)
        ) {
            return false
        }
        return true
    }

    /** 缓存上限变化后重新指向数据源工厂（调用方须保证播放器空闲）。 */
    internal fun rebuildDataSourceFactory(context: Context) {
        val upstream = upstreamDataSourceFactory ?: return
        val factory = runCatching { createDataSourceFactory(context, upstream) }.getOrNull() ?: return
        runCatching { mediaSourceFactory?.setDataSourceFactory(factory) }
    }

    /**
     * 包装 ExoPlayer：向系统暴露「上一首 / 下一首」命令，
     * 并把 seekToNext / seekToPrevious 路由到宿主回调（系统媒体按键、通知栏按钮）。
     *
     * Media3 的 DefaultMediaNotificationProvider 依据 player.getAvailableCommands()
     * 决定通知栏是否显示上一首/下一首按钮，因此这里必须补齐对应命令。
     */
    private inner class RhineForwardingPlayer(player: Player) : ForwardingPlayer(player) {

        override fun getAvailableCommands(): Player.Commands {
            return Player.Commands.Builder()
                .addAll(super.getAvailableCommands())
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .build()
        }

        override fun hasNext(): Boolean {
            return RhineMediaService.onNextRequested != null || super.hasNext()
        }

        override fun seekToNext() {
            val callback = RhineMediaService.onNextRequested
            if (callback != null) callback.invoke() else super.seekToNext()
        }

        override fun seekToNextMediaItem() {
            val callback = RhineMediaService.onNextRequested
            if (callback != null) callback.invoke() else super.seekToNextMediaItem()
        }

        override fun seekToPrevious() {
            val callback = RhineMediaService.onPrevRequested
            if (callback != null) callback.invoke() else super.seekToPrevious()
        }

        override fun seekToPreviousMediaItem() {
            val callback = RhineMediaService.onPrevRequested
            if (callback != null) callback.invoke() else super.seekToPreviousMediaItem()
        }
    }
}

/**
 * 判定服务内是否还留着「上次界面关闭/被杀前就在播」的遗留播放，供冷启动时暂停使用（顶层纯函数以便 JVM 单测）。
 * - 正常销毁：仅当起播早于 [uiDestroyedAtMs] 时暂停，保留用户在通知栏新起的播放；
 * - 进程被系统/强停直接终止（[uiDestroyedAtMs] 为 0）：早于本次界面创建时刻 [uiCreatedAtMs] 的播放视为遗留。
 */
internal fun shouldPauseLegacyPlayback(
    lastPlayReadyAtMs: Long,
    uiDestroyedAtMs: Long,
    uiCreatedAtMs: Long,
): Boolean {
    if (lastPlayReadyAtMs <= 0L) return false
    if (uiDestroyedAtMs > 0L) return lastPlayReadyAtMs <= uiDestroyedAtMs
    return uiCreatedAtMs > 0L && lastPlayReadyAtMs <= uiCreatedAtMs
}
