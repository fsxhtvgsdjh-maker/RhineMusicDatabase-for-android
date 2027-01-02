package rhine.music.database.kotlin.data

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import rhine.music.database.kotlin.audio.AutoEqParser
import rhine.music.database.kotlin.audio.DspConfig
import rhine.music.database.kotlin.audio.DspCrossfeedMode
import rhine.music.database.kotlin.audio.DspEqPreset
import rhine.music.database.kotlin.audio.DspSpaceMode
import rhine.music.database.kotlin.audio.DspTuningMode
import rhine.music.database.kotlin.audio.PlaybackFailurePolicy
import rhine.music.database.kotlin.audio.SongCacheEngine
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.protocol.AnimationSpeed
import rhine.music.database.kotlin.protocol.ArchiveTheme
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.ArchiveSearchSlotMode
import rhine.music.database.kotlin.protocol.AudioEngineMode
import rhine.music.database.kotlin.protocol.AudioOutputPolicy
import rhine.music.database.kotlin.protocol.BootAnimationStyle
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.protocol.MotionMode
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.NeteaseAccount
import rhine.music.database.kotlin.protocol.PlaylistTrackOrder
import rhine.music.database.kotlin.protocol.SinglePlayMode
import rhine.music.database.kotlin.protocol.SoundQuality
import rhine.music.database.kotlin.protocol.ThemeMode
import rhine.music.database.kotlin.ui.PlaybackMode
import kotlin.math.roundToInt

data class RhineAppSettings(
    val platform: MusicPlatform = MusicPlatform.NETEASE,
    val neteaseCookie: String = "",
    val neteaseAccount: NeteaseAccount? = null,
    val qqCookie: String = "",
    val kugouCookie: String = "",
    val bodianCookie: String = "",
    val soundQuality: SoundQuality = SoundQuality.LOSSLESS,
    val audioOutputPolicy: AudioOutputPolicy = AudioOutputPolicy.SYSTEM,
    /** 音频处理引擎：默认 Media3，可选上游同步自研声学引擎（Rhine DSP）。 */
    val audioEngineMode: AudioEngineMode = AudioEngineMode.DEFAULT,
    /** Rhine DSP 声学调音参数。 */
    val dspConfig: DspConfig = DspConfig(),
    val alternateSource: Boolean = false,
    /** 加载失败后的处理方式：自动重试约 20 秒仍失败时，是继续等待还是切到已缓存歌曲。 */
    val playbackFailurePolicy: PlaybackFailurePolicy = PlaybackFailurePolicy.USE_CACHED,
    val singlePlayMode: SinglePlayMode = SinglePlayMode.REPLACE,
    /** 播放方式：顺序 / 列表循环 / 单曲循环 / 随机。持久化，重启后保持上次选择。 */
    val playbackMode: PlaybackMode = PlaybackMode.ORDER,
    /** 打开歌单时曲目的排列方向。 */
    val playlistTrackOrder: PlaylistTrackOrder = PlaylistTrackOrder.ASC,
    /** 界面整体缩放（百分比，无级调节）。 */
    val uiScalePercent: Int = 100,
    /** 横竖屏自动旋转：开启时跟随手机系统自动旋转（系统关闭时保持不旋转）；关闭则锁定竖屏。 */
    val autoRotate: Boolean = true,
    /** CD 盒正面图集分辨率：true = 高（2048²），false = 低（1024²）。 */
    val archiveAtlasHighRes: Boolean = false,
    /** CD 盒侧面（封条）显示歌曲标题。 */
    val spineTitle: Boolean = false,
    /** 首次启动是否已完成设备性能检测并自动选择画面设置。 */
    val autoPerformanceTuned: Boolean = false,
    val detailAutoplay: Boolean = false,
    val keepListOnSwitch: Boolean = false,
    val showLikedTab: Boolean = true,
    val lane2Mode: ArchiveLane2Mode = ArchiveLane2Mode.DAILY,
    /** 歌单语境：载入歌单后第 2 栏按「我的歌单」呈现（只在内存生效，不写回设置）。 */
    val playlistContext: Boolean = false,
    val lane3Mode: ArchiveLane3Mode = ArchiveLane3Mode.RADAR,
    val showAlbumsTab: Boolean = true,
    /** 搜索栏内容：搜索结果 / 当前歌单 / 隐藏。 */
    val searchSlotMode: ArchiveSearchSlotMode = ArchiveSearchSlotMode.SEARCH,
    /** 进入歌单/专辑目录时自动打开「选择专辑」俯瞰（默认关闭，避免发现页切换标签时意外跳出 3D 俯瞰）。 */
    val autoCollectionOverview: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** 资料库歌曲滑动边界：true = 首尾循环，false = 滑到底停住。 */
    val archiveTrackLoop: Boolean = true,
    /** 竖屏资料库底部播放队列高度（dp，默认 176，可通过拖动边界实时调节）。 */
    val archiveTrackListHeightDp: Int = DEFAULT_ARCHIVE_TRACK_LIST_HEIGHT_DP,
    /** 归档 3D 场景主题（莱茵 / 透明）；与 themeMode 相互独立。 */
    val archiveTheme: ArchiveTheme = ArchiveTheme.RHINE,
    /** 透明主题 CD 盒透明度（百分比）：数值越高盒体越通透，60 为默认观感。 */
    val glassBoxTransparencyPercent: Int = 60,
    val isDark: Boolean = false,
    /** 右侧画面遮罩（对齐上游默认 0 · 关闭，不压暗 3D 资料库右侧画面）。 */
    val archiveMaskPercent: Int = 0,
    val startupAnimation: Boolean = true,
    /** 开屏动画版本：默认完整版（约 22 秒，对齐上游 v2.3.25），可选简短版（约 3 秒）。 */
    val bootAnimationStyle: BootAnimationStyle = BootAnimationStyle.FULL,
    /** 完整开屏动画连续点击「ENTER SYSTEM ↗」跳过次数，达到阈值提示可切换简短版。 */
    val bootSkipCount: Int = 0,
    val vsyncEnabled: Boolean = true,
    val renderScalePercent: Int = 85,
    /** 可变分辨率：运动中按输出百分比绘制 3D 场景，停稳后恢复上限。 */
    val dynamicResolution: Boolean = true,
    /** 可变分辨率运动档倍率（百分比，越低越省电、画面越软）。 */
    val dynamicResolutionPercent: Int = 60,
    val aaMode: AaMode = AaMode.OFF,
    val aaScalePercent: Int = 125,
    /** FSR 的 RCAS 锐化强度（百分比，0 = 不锐化，100 = 最锐）。 */
    val fsrSharpnessPercent: Int = 50,
    val cdDetailScope: CdDetailScope = CdDetailScope.EXTENDED,
    val motionMode: MotionMode = MotionMode.FULL,
    val animationSpeed: Float = AnimationSpeed.DEFAULT_ANIMATION_SPEED,
    val cdRotationSpeed: Float = AnimationSpeed.DEFAULT_CD_ROTATION_SPEED,
    /** 3D CD 呼吸跃动幅度（百分比：0 = 关闭，100 = 默认增强幅度，最高 300）。 */
    val cdBreathingAmplitudePercent: Int = DEFAULT_CD_BREATHING_AMPLITUDE_PERCENT,
    val discRotation: Boolean = true,
    val showPerformanceHud: Boolean = false,
    /** 渲染剖析：每段绘制后 glFinish 计时并输出到 logcat（会拖慢帧率，仅测量用）。 */
    val renderProfiling: Boolean = false,
    val checkUpdateOnStartup: Boolean = true,
    val uiSounds: Boolean = true,
    val audioCacheLimitMb: Int = 512,
    /** 手动缓存（已缓存歌曲）独立上限；不提供「关闭」，由独立配额保证不被播放缓存挤掉。 */
    val songCacheLimitMb: Int = SongCacheEngine.DEFAULT_LIMIT_MB,
    val volume: Float = 1f,
    val lyricsTranslation: Boolean = true,
    val lyricsWordHighlight: Boolean = true,
    /** 在 3D 资料库中隐藏的歌单/专辑 key（格式：`平台:pl|album:id`）。 */
    val hiddenArchiveCollections: Set<String> = emptySet(),
) {
    fun credentialFor(platform: MusicPlatform): String = when (platform) {
        MusicPlatform.NETEASE -> neteaseCookie
        MusicPlatform.QQ -> qqCookie
        MusicPlatform.KUGOU -> kugouCookie
        MusicPlatform.BODIAN -> bodianCookie
        else -> ""
    }

    fun resolveDark(systemDark: Boolean): Boolean = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    fun resolveRequestedOrientation(): Int = requestedOrientationFor(autoRotate)

    companion object {
        const val DEFAULT_ARCHIVE_TRACK_LIST_HEIGHT_DP = 176
        const val MIN_ARCHIVE_TRACK_LIST_HEIGHT_DP = 88
        const val MAX_ARCHIVE_TRACK_LIST_HEIGHT_DP = 460
        const val DEFAULT_CD_BREATHING_AMPLITUDE_PERCENT = 100
        const val MIN_CD_BREATHING_AMPLITUDE_PERCENT = 0
        const val MAX_CD_BREATHING_AMPLITUDE_PERCENT = 300
        private const val CD_BREATHING_AMPLITUDE_STEP = 5

        fun normalizeCdBreathingAmplitudePercent(percent: Int): Int {
            val clamped = percent.coerceIn(MIN_CD_BREATHING_AMPLITUDE_PERCENT, MAX_CD_BREATHING_AMPLITUDE_PERCENT)
            return ((clamped + CD_BREATHING_AMPLITUDE_STEP / 2) / CD_BREATHING_AMPLITUDE_STEP * CD_BREATHING_AMPLITUDE_STEP)
                .coerceIn(MIN_CD_BREATHING_AMPLITUDE_PERCENT, MAX_CD_BREATHING_AMPLITUDE_PERCENT)
        }

        fun cdBreathingAmplitudeFromFraction(fraction: Float): Int =
            normalizeCdBreathingAmplitudePercent(
                (fraction.coerceIn(0f, 1f) * MAX_CD_BREATHING_AMPLITUDE_PERCENT).roundToInt(),
            )

        fun cdBreathingAmplitudeToFraction(percent: Int): Float =
            (percent.coerceIn(MIN_CD_BREATHING_AMPLITUDE_PERCENT, MAX_CD_BREATHING_AMPLITUDE_PERCENT).toFloat() /
                MAX_CD_BREATHING_AMPLITUDE_PERCENT).coerceIn(0f, 1f)

        fun formatCdBreathingAmplitudeLabel(percent: Int): String =
            when (val v = normalizeCdBreathingAmplitudePercent(percent)) {
                0 -> "0% · 关闭"
                DEFAULT_CD_BREATHING_AMPLITUDE_PERCENT -> "$v% · 默认"
                else -> "$v%"
            }

        /** 根据屏幕可用高度裁剪资料库播放队列高度（保留顶部标题与 3D 展示区）。 */
        fun clampArchiveTrackListHeightDp(
            rawDp: Float,
            maxAvailableDp: Float = MAX_ARCHIVE_TRACK_LIST_HEIGHT_DP.toFloat(),
        ): Int {
            val upper = maxAvailableDp.roundToInt()
                .coerceIn(MIN_ARCHIVE_TRACK_LIST_HEIGHT_DP, MAX_ARCHIVE_TRACK_LIST_HEIGHT_DP)
            return rawDp.roundToInt().coerceIn(MIN_ARCHIVE_TRACK_LIST_HEIGHT_DP, upper)
        }

        /**
         * 开启时使用 SCREEN_ORIENTATION_USER（跟随系统自动旋转设置：系统开则横竖屏自动旋转，系统关则保持不自动旋转）；
         * 关闭时使用 SCREEN_ORIENTATION_PORTRAIT 锁定竖屏。
         */
        fun requestedOrientationFor(autoRotate: Boolean): Int =
            if (autoRotate) ActivityInfo.SCREEN_ORIENTATION_USER else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    fun restoredDefaults(): RhineAppSettings = RhineAppSettings(
        platform = platform,
        neteaseCookie = neteaseCookie,
        neteaseAccount = neteaseAccount,
        qqCookie = qqCookie,
        kugouCookie = kugouCookie,
        bodianCookie = bodianCookie,
        songCacheLimitMb = songCacheLimitMb,
        checkUpdateOnStartup = checkUpdateOnStartup,
        volume = volume,
        hiddenArchiveCollections = hiddenArchiveCollections,
        // 恢复默认只重置画面设置，不重新触发「首次启动自动检测」。
        autoPerformanceTuned = true,
    )
}

/**
 * SharedPreferences 多平台配置与会话持久化：
 * 按平台隔离各音乐源凭据，并完整保留「02-11」全部终端/音频/播放/资料库/渲染配置。
 */
class RhineSettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val vault = CredentialVault(context)
    private val undecryptableKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private fun loadCredential(key: String): String {
        val raw = prefs.getString(key, "").orEmpty()
        return when (val outcome = vault.decryptWithStatus(raw)) {
            is CredentialVault.DecryptOutcome.Success -> {
                undecryptableKeys.remove(key)
                outcome.value
            }
            CredentialVault.DecryptOutcome.Failed -> {
                // Keystore 瞬时不可用时记下该键，后续无关设置 save() 禁止用空串覆盖原密文。
                undecryptableKeys.add(key)
                ""
            }
        }
    }

    private fun putCredential(editor: SharedPreferences.Editor, key: String, value: String) {
        if (value.isBlank() && undecryptableKeys.contains(key)) return
        undecryptableKeys.remove(key)
        editor.putString(key, vault.encrypt(value))
    }

    fun load(): RhineAppSettings {
        val uid = prefs.getLong(KEY_UID, 0L)
        val nick = prefs.getString(KEY_NICKNAME, "").orEmpty()
        val avatar = prefs.getString(KEY_AVATAR, "").orEmpty()
        val account = if (uid > 0L) NeteaseAccount(uid, nick, avatar) else null
        val storedThemeMode = prefs.getString(KEY_THEME_MODE, null)
        val legacyDark = prefs.getBoolean(KEY_DARK, false)
        val themeMode = when {
            storedThemeMode != null -> ThemeMode.fromId(storedThemeMode)
            prefs.contains(KEY_DARK) -> if (legacyDark) ThemeMode.DARK else ThemeMode.LIGHT
            else -> ThemeMode.SYSTEM
        }

        return RhineAppSettings(
            platform = MusicPlatform.fromId(prefs.getString(KEY_PLATFORM, MusicPlatform.NETEASE.id)),
            neteaseCookie = loadCredential(KEY_COOKIE),
            neteaseAccount = account,
            qqCookie = loadCredential(KEY_QQ_COOKIE),
            kugouCookie = loadCredential(KEY_KUGOU_COOKIE),
            bodianCookie = loadCredential(KEY_BODIAN_COOKIE),
            soundQuality = SoundQuality.fromLevel(prefs.getString(KEY_QUALITY, SoundQuality.LOSSLESS.apiLevel)),
            audioOutputPolicy = AudioOutputPolicy.fromId(prefs.getString(KEY_AUDIO_OUTPUT, AudioOutputPolicy.SYSTEM.id)),
            audioEngineMode = AudioEngineMode.fromId(prefs.getString(KEY_AUDIO_ENGINE, AudioEngineMode.DEFAULT.id)),
            dspConfig = loadDspConfig(prefs),
            alternateSource = prefs.getBoolean(KEY_ALTERNATE_SOURCE, false),
            playbackFailurePolicy = PlaybackFailurePolicy.fromId(
                prefs.getString(KEY_PLAYBACK_FAILURE_POLICY, PlaybackFailurePolicy.USE_CACHED.id),
            ),
            singlePlayMode = SinglePlayMode.fromId(prefs.getString(KEY_SINGLE_PLAY_MODE, SinglePlayMode.REPLACE.id)),
            playbackMode = PlaybackMode.fromId(prefs.getString(KEY_PLAYBACK_MODE, PlaybackMode.ORDER.id)),
            playlistTrackOrder = PlaylistTrackOrder.fromId(prefs.getString(KEY_PLAYLIST_TRACK_ORDER, PlaylistTrackOrder.ASC.id)),
            uiScalePercent = prefs.getInt(KEY_UI_SCALE, 100).coerceIn(70, 150),
            autoRotate = prefs.getBoolean(KEY_AUTO_ROTATE, true),
            archiveAtlasHighRes = prefs.getBoolean(KEY_ARCHIVE_ATLAS_HI, false),
            spineTitle = prefs.getBoolean(KEY_SPINE_TITLE, false),
            autoPerformanceTuned = prefs.getBoolean(KEY_AUTO_PERFORMANCE_TUNED, false),
            detailAutoplay = prefs.getBoolean(KEY_DETAIL_AUTOPLAY, false),
            keepListOnSwitch = prefs.getBoolean(KEY_KEEP_LIST_ON_SWITCH, false),
            showLikedTab = prefs.getBoolean(KEY_SHOW_LIKED, true),
            lane2Mode = ArchiveLane2Mode.fromId(prefs.getString(KEY_LANE2, ArchiveLane2Mode.DAILY.id)),
            lane3Mode = ArchiveLane3Mode.fromId(prefs.getString(KEY_LANE3, ArchiveLane3Mode.RADAR.id)),
            showAlbumsTab = prefs.getBoolean(KEY_SHOW_ALBUMS, true),
            autoCollectionOverview = prefs.getBoolean(KEY_AUTO_COLLECTION_OVERVIEW, false),
            archiveTrackLoop = prefs.getBoolean(KEY_ARCHIVE_TRACK_LOOP, true),
            archiveTrackListHeightDp = prefs.getInt(
                KEY_ARCHIVE_TRACK_LIST_HEIGHT,
                RhineAppSettings.DEFAULT_ARCHIVE_TRACK_LIST_HEIGHT_DP,
            ).coerceIn(
                RhineAppSettings.MIN_ARCHIVE_TRACK_LIST_HEIGHT_DP,
                RhineAppSettings.MAX_ARCHIVE_TRACK_LIST_HEIGHT_DP,
            ),
            // 旧版只存了「显示 / 隐藏」布尔值，首次读取时迁移到三态。
            searchSlotMode = prefs.getString(KEY_SEARCH_SLOT_MODE, null)?.let { ArchiveSearchSlotMode.fromId(it) }
                ?: if (prefs.getBoolean(KEY_SHOW_SEARCH, true)) {
                    ArchiveSearchSlotMode.SEARCH
                } else {
                    ArchiveSearchSlotMode.OFF
                },
            themeMode = themeMode,
            archiveTheme = ArchiveTheme.fromId(prefs.getString(KEY_ARCHIVE_THEME, ArchiveTheme.RHINE.id)),
            glassBoxTransparencyPercent = prefs.getInt(KEY_GLASS_BOX_TRANSPARENCY, 60).coerceIn(0, 100),
            isDark = legacyDark,
            archiveMaskPercent = prefs.getInt(KEY_ARCHIVE_MASK, 0).coerceIn(0, 100),
            startupAnimation = prefs.getBoolean(KEY_STARTUP_ANIMATION, true),
            bootAnimationStyle = BootAnimationStyle.fromId(
                prefs.getString(KEY_BOOT_ANIMATION_STYLE, BootAnimationStyle.FULL.id),
            ),
            bootSkipCount = prefs.getInt(KEY_BOOT_SKIP_COUNT, 0).coerceAtLeast(0),
            vsyncEnabled = prefs.getBoolean(KEY_VSYNC, true),
            renderScalePercent = prefs.getInt(KEY_RENDER_SCALE, 85).coerceIn(50, 100),
            dynamicResolution = prefs.getBoolean(KEY_DYNAMIC_RESOLUTION, true),
            dynamicResolutionPercent = prefs.getInt(KEY_DYNAMIC_RESOLUTION_PERCENT, 60).coerceIn(40, 90),
            aaMode = AaMode.fromId(prefs.getString(KEY_AA_MODE, AaMode.OFF.id)),
            aaScalePercent = prefs.getInt(KEY_AA_SCALE, 125).coerceIn(100, 200),
            fsrSharpnessPercent = prefs.getInt(KEY_FSR_SHARPNESS, 50).coerceIn(0, 100),
            cdDetailScope = CdDetailScope.fromId(prefs.getString(KEY_CD_DETAIL_SCOPE, CdDetailScope.EXTENDED.id)),
            motionMode = MotionMode.fromId(prefs.getString(KEY_MOTION_MODE, MotionMode.FULL.id)),
            animationSpeed = if (prefs.contains(KEY_ANIMATION_SPEED_SCALE)) {
                AnimationSpeed.normalize(prefs.getFloat(KEY_ANIMATION_SPEED_SCALE, AnimationSpeed.DEFAULT_ANIMATION_SPEED))
            } else {
                AnimationSpeed.parseLegacyOrFloat(
                    prefs.getString(KEY_ANIMATION_SPEED, null),
                    AnimationSpeed.DEFAULT_ANIMATION_SPEED,
                )
            },
            cdRotationSpeed = if (prefs.contains(KEY_CD_ROTATION_SPEED_SCALE)) {
                AnimationSpeed.normalize(prefs.getFloat(KEY_CD_ROTATION_SPEED_SCALE, AnimationSpeed.DEFAULT_CD_ROTATION_SPEED))
            } else {
                AnimationSpeed.parseLegacyOrFloat(
                    prefs.getString(KEY_CD_ROTATION_SPEED, null),
                    AnimationSpeed.DEFAULT_CD_ROTATION_SPEED,
                )
            },
            discRotation = prefs.getBoolean(KEY_DISC_ROTATION, true),
            cdBreathingAmplitudePercent = RhineAppSettings.normalizeCdBreathingAmplitudePercent(
                prefs.getInt(KEY_CD_BREATHING_AMPLITUDE, RhineAppSettings.DEFAULT_CD_BREATHING_AMPLITUDE_PERCENT),
            ),
            showPerformanceHud = prefs.getBoolean(KEY_PERFORMANCE_HUD, false),
            renderProfiling = prefs.getBoolean(KEY_RENDER_PROFILING, false),
            checkUpdateOnStartup = prefs.getBoolean(KEY_CHECK_UPDATE, true),
            uiSounds = prefs.getBoolean(KEY_UI_SOUNDS, true),
            audioCacheLimitMb = prefs.getInt(KEY_AUDIO_CACHE_LIMIT, 512).coerceIn(0, 4096),
            songCacheLimitMb = SongCacheEngine.normalizeLimitMb(
                prefs.getInt(KEY_SONG_CACHE_LIMIT, SongCacheEngine.DEFAULT_LIMIT_MB),
            ),
            volume = prefs.getFloat(KEY_VOLUME, 1f).coerceIn(0f, 1f),
            lyricsTranslation = prefs.getBoolean(KEY_LYRICS_TRANSLATION, true),
            lyricsWordHighlight = prefs.getBoolean(KEY_LYRICS_WORD_HIGHLIGHT, true),
            hiddenArchiveCollections = prefs.getStringSet(KEY_HIDDEN_ARCHIVE_COLLECTIONS, emptySet())
                ?.toSet()
                .orEmpty(),
        )
    }

    fun save(settings: RhineAppSettings) {
        prefs.edit()
            .putString(KEY_PLATFORM, settings.platform.id)
            .also { putCredential(it, KEY_COOKIE, settings.neteaseCookie) }
            .putLong(KEY_UID, settings.neteaseAccount?.uid ?: 0L)
            .putString(KEY_NICKNAME, settings.neteaseAccount?.nickname.orEmpty())
            .putString(KEY_AVATAR, settings.neteaseAccount?.avatarUrl.orEmpty())
            .also { putCredential(it, KEY_QQ_COOKIE, settings.qqCookie) }
            .also { putCredential(it, KEY_KUGOU_COOKIE, settings.kugouCookie) }
            .also { putCredential(it, KEY_BODIAN_COOKIE, settings.bodianCookie) }
            .putString(KEY_QUALITY, settings.soundQuality.apiLevel)
            .putString(KEY_AUDIO_OUTPUT, settings.audioOutputPolicy.id)
            .putString(KEY_AUDIO_ENGINE, settings.audioEngineMode.id)
            .putString(KEY_DSP_TUNING_MODE, settings.dspConfig.tuningMode.id)
            .putBoolean(KEY_DSP_BYPASS, settings.dspConfig.bypass)
            .putString(KEY_DSP_EQ, settings.dspConfig.eqPreset.id)
            .putString(KEY_DSP_BANDS, settings.dspConfig.bandGainsDb.joinToString(","))
            .putInt(KEY_DSP_PREAMP, settings.dspConfig.preampDb)
            .putInt(KEY_DSP_LOW, settings.dspConfig.lowDb)
            .putInt(KEY_DSP_MID, settings.dspConfig.midDb)
            .putInt(KEY_DSP_HIGH, settings.dspConfig.highDb)
            .putString(KEY_DSP_CROSSFEED, settings.dspConfig.crossfeed.id)
            .putString(KEY_DSP_SPACE, settings.dspConfig.spaceMode.id)
            .putFloat(KEY_DSP_BALANCE, settings.dspConfig.balance)
            .putFloat(KEY_DSP_WIDTH, settings.dspConfig.width)
            .putFloat(KEY_DSP_ROOM_MIX, settings.dspConfig.roomMix)
            .putFloat(KEY_DSP_DELAY_MS, settings.dspConfig.delayMs)
            .putFloat(KEY_DSP_DAMP, settings.dspConfig.damp)
            .putFloat(KEY_DSP_FILTER_HZ, settings.dspConfig.filterHz)
            .putFloat(KEY_DSP_ROOM_SIZE, settings.dspConfig.roomSize)
            .putFloat(KEY_DSP_FEEDBACK, settings.dspConfig.feedback)
            .putBoolean(KEY_DSP_COMPRESSOR, settings.dspConfig.compressor)
            .putFloat(KEY_DSP_THRESHOLD, settings.dspConfig.thresholdDb)
            .putFloat(KEY_DSP_RATIO, settings.dspConfig.ratio)
            .putFloat(KEY_DSP_ATTACK, settings.dspConfig.attackMs)
            .putFloat(KEY_DSP_RELEASE, settings.dspConfig.releaseMs)
            .putFloat(KEY_DSP_MAKEUP, settings.dspConfig.makeupDb)
            .putBoolean(KEY_DSP_LIMITER, settings.dspConfig.limiter)
            .putBoolean(KEY_DSP_ANTI_CLIP, settings.dspConfig.antiClipping)
            .putFloat(KEY_DSP_INPUT_DB, settings.dspConfig.inputDb)
            .putFloat(KEY_DSP_CEILING_DB, settings.dspConfig.ceilingDb)
            .putFloat(KEY_DSP_RECOVERY_MS, settings.dspConfig.recoveryMs)
            .putInt(KEY_DSP_BOOST, settings.dspConfig.boostPercent)
            .putBoolean(KEY_DSP_432, settings.dspConfig.tuning432)
            .putInt(KEY_DSP_FADE_MS, settings.dspConfig.fadeDurationMs)
            .putString(KEY_DSP_AUTOEQ_BANDS, AutoEqParser.encodeBands(settings.dspConfig.autoEqBands))
            .putFloat(KEY_DSP_AUTOEQ_PREAMP, settings.dspConfig.autoEqPreampDb)
            .putString(KEY_DSP_AUTOEQ_NAME, settings.dspConfig.autoEqName)
            .putBoolean(KEY_ALTERNATE_SOURCE, settings.alternateSource)
            .putString(KEY_PLAYBACK_FAILURE_POLICY, settings.playbackFailurePolicy.id)
            .putString(KEY_SINGLE_PLAY_MODE, settings.singlePlayMode.id)
            .putString(KEY_PLAYBACK_MODE, settings.playbackMode.id)
            .putString(KEY_PLAYLIST_TRACK_ORDER, settings.playlistTrackOrder.id)
            .putInt(KEY_UI_SCALE, settings.uiScalePercent)
            .putBoolean(KEY_AUTO_ROTATE, settings.autoRotate)
            .putBoolean(KEY_ARCHIVE_ATLAS_HI, settings.archiveAtlasHighRes)
            .putBoolean(KEY_SPINE_TITLE, settings.spineTitle)
            .putBoolean(KEY_AUTO_PERFORMANCE_TUNED, settings.autoPerformanceTuned)
            .putBoolean(KEY_DETAIL_AUTOPLAY, settings.detailAutoplay)
            .putBoolean(KEY_KEEP_LIST_ON_SWITCH, settings.keepListOnSwitch)
            .putBoolean(KEY_SHOW_LIKED, settings.showLikedTab)
            .putString(KEY_LANE2, settings.lane2Mode.id)
            .putString(KEY_LANE3, settings.lane3Mode.id)
            .putBoolean(KEY_SHOW_ALBUMS, settings.showAlbumsTab)
            .putBoolean(KEY_AUTO_COLLECTION_OVERVIEW, settings.autoCollectionOverview)
            .putBoolean(KEY_ARCHIVE_TRACK_LOOP, settings.archiveTrackLoop)
            .putInt(KEY_ARCHIVE_TRACK_LIST_HEIGHT, settings.archiveTrackListHeightDp)
            .putString(KEY_SEARCH_SLOT_MODE, settings.searchSlotMode.id)
            .putString(KEY_THEME_MODE, settings.themeMode.id)
            .putString(KEY_ARCHIVE_THEME, settings.archiveTheme.id)
            .putInt(KEY_GLASS_BOX_TRANSPARENCY, settings.glassBoxTransparencyPercent)
            .putBoolean(KEY_DARK, settings.isDark)
            .putInt(KEY_ARCHIVE_MASK, settings.archiveMaskPercent)
            .putBoolean(KEY_STARTUP_ANIMATION, settings.startupAnimation)
            .putString(KEY_BOOT_ANIMATION_STYLE, settings.bootAnimationStyle.id)
            .putInt(KEY_BOOT_SKIP_COUNT, settings.bootSkipCount)
            .putBoolean(KEY_VSYNC, settings.vsyncEnabled)
            .putInt(KEY_RENDER_SCALE, settings.renderScalePercent)
            .putBoolean(KEY_DYNAMIC_RESOLUTION, settings.dynamicResolution)
            .putInt(KEY_DYNAMIC_RESOLUTION_PERCENT, settings.dynamicResolutionPercent)
            .putString(KEY_AA_MODE, settings.aaMode.id)
            .putInt(KEY_AA_SCALE, settings.aaScalePercent)
            .putInt(KEY_FSR_SHARPNESS, settings.fsrSharpnessPercent)
            .putString(KEY_CD_DETAIL_SCOPE, settings.cdDetailScope.id)
            .putString(KEY_MOTION_MODE, settings.motionMode.id)
            .putFloat(KEY_ANIMATION_SPEED_SCALE, AnimationSpeed.normalize(settings.animationSpeed))
            .putFloat(KEY_CD_ROTATION_SPEED_SCALE, AnimationSpeed.normalize(settings.cdRotationSpeed))
            .putBoolean(KEY_DISC_ROTATION, settings.discRotation)
            .putInt(
                KEY_CD_BREATHING_AMPLITUDE,
                RhineAppSettings.normalizeCdBreathingAmplitudePercent(settings.cdBreathingAmplitudePercent),
            )
            .putBoolean(KEY_PERFORMANCE_HUD, settings.showPerformanceHud)
            .putBoolean(KEY_RENDER_PROFILING, settings.renderProfiling)
            .putBoolean(KEY_CHECK_UPDATE, settings.checkUpdateOnStartup)
            .putBoolean(KEY_UI_SOUNDS, settings.uiSounds)
            .putInt(KEY_AUDIO_CACHE_LIMIT, settings.audioCacheLimitMb)
            .putInt(KEY_SONG_CACHE_LIMIT, settings.songCacheLimitMb)
            .putFloat(KEY_VOLUME, settings.volume)
            .putBoolean(KEY_LYRICS_TRANSLATION, settings.lyricsTranslation)
            .putBoolean(KEY_LYRICS_WORD_HIGHLIGHT, settings.lyricsWordHighlight)
            .putStringSet(KEY_HIDDEN_ARCHIVE_COLLECTIONS, settings.hiddenArchiveCollections.toSet())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "rhine_kotlin_settings"
        private const val KEY_AUTO_ROTATE = "auto_rotate"
        private const val KEY_PLATFORM = "platform"
        private const val KEY_COOKIE = "netease_cookie"
        private const val KEY_UID = "netease_uid"
        private const val KEY_NICKNAME = "netease_nickname"
        private const val KEY_AVATAR = "netease_avatar"
        private const val KEY_QQ_COOKIE = "qq_cookie"
        private const val KEY_KUGOU_COOKIE = "kugou_cookie"
        private const val KEY_BODIAN_COOKIE = "bodian_cookie"
        private const val KEY_QUALITY = "sound_quality"
        private const val KEY_AUDIO_OUTPUT = "audio_output_policy"
        private const val KEY_AUDIO_ENGINE = "audio_engine_mode"
        private const val KEY_DSP_TUNING_MODE = "dsp_tuning_mode"
        private const val KEY_DSP_BYPASS = "dsp_bypass"
        private const val KEY_DSP_EQ = "dsp_eq"
        private const val KEY_DSP_BANDS = "dsp_bands"
        private const val KEY_DSP_PREAMP = "dsp_preamp"
        private const val KEY_DSP_LOW = "dsp_low"
        private const val KEY_DSP_MID = "dsp_mid"
        private const val KEY_DSP_HIGH = "dsp_high"
        private const val KEY_DSP_CROSSFEED = "dsp_crossfeed"
        private const val KEY_DSP_SPACE = "dsp_space"
        private const val KEY_DSP_BALANCE = "dsp_fx_balance"
        private const val KEY_DSP_WIDTH = "dsp_fx_width"
        private const val KEY_DSP_ROOM_MIX = "dsp_fx_mix"
        private const val KEY_DSP_DELAY_MS = "dsp_fx_delay"
        private const val KEY_DSP_DAMP = "dsp_fx_damp"
        private const val KEY_DSP_FILTER_HZ = "dsp_fx_filter"
        private const val KEY_DSP_ROOM_SIZE = "dsp_fx_size"
        private const val KEY_DSP_FEEDBACK = "dsp_fx_feedback"
        private const val KEY_DSP_COMPRESSOR = "dsp_compressor"
        private const val KEY_DSP_THRESHOLD = "dsp_threshold"
        private const val KEY_DSP_RATIO = "dsp_ratio"
        private const val KEY_DSP_ATTACK = "dsp_attack"
        private const val KEY_DSP_RELEASE = "dsp_release"
        private const val KEY_DSP_MAKEUP = "dsp_makeup"
        private const val KEY_DSP_LIMITER = "dsp_limiter"
        private const val KEY_DSP_ANTI_CLIP = "dsp_protect"
        private const val KEY_DSP_INPUT_DB = "dsp_input"
        private const val KEY_DSP_CEILING_DB = "dsp_ceiling"
        private const val KEY_DSP_RECOVERY_MS = "dsp_recovery"
        private const val KEY_DSP_BOOST = "dsp_boost"
        private const val KEY_DSP_432 = "dsp_432"
        private const val KEY_DSP_FADE_MS = "dsp_fade_ms"
        private const val KEY_DSP_AUTOEQ_BANDS = "dsp_autoeq_bands"
        private const val KEY_DSP_AUTOEQ_PREAMP = "dsp_autoeq_preamp"
        private const val KEY_DSP_AUTOEQ_NAME = "dsp_autoeq_name"
        private const val KEY_ALTERNATE_SOURCE = "alternate_source"
        private const val KEY_PLAYBACK_FAILURE_POLICY = "playback_failure_policy"
        private const val KEY_SINGLE_PLAY_MODE = "single_play_mode"
        private const val KEY_PLAYBACK_MODE = "playback_mode"
        private const val KEY_PLAYLIST_TRACK_ORDER = "playlist_track_order"
        private const val KEY_UI_SCALE = "ui_scale_percent"
        private const val KEY_ARCHIVE_ATLAS_HI = "archive_atlas_high_res"
        private const val KEY_SPINE_TITLE = "cd_spine_title"
        private const val KEY_AUTO_PERFORMANCE_TUNED = "auto_performance_tuned"
        private const val KEY_DETAIL_AUTOPLAY = "detail_autoplay"
        private const val KEY_KEEP_LIST_ON_SWITCH = "keep_list_on_switch"
        private const val KEY_SHOW_LIKED = "archive_show_liked"
        private const val KEY_LANE2 = "archive_lane2"
        private const val KEY_LANE3 = "archive_lane3"
        private const val KEY_SHOW_ALBUMS = "archive_show_albums"
        private const val KEY_SHOW_SEARCH = "archive_show_search"
        private const val KEY_SEARCH_SLOT_MODE = "archive_search_slot_mode"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ARCHIVE_THEME = "archive_scene_theme"
        private const val KEY_GLASS_BOX_TRANSPARENCY = "glass_box_transparency_percent"
        private const val KEY_DARK = "theme_dark"
        private const val KEY_ARCHIVE_MASK = "archive_mask_percent"
        private const val KEY_STARTUP_ANIMATION = "startup_animation"
        private const val KEY_BOOT_ANIMATION_STYLE = "boot_animation_style"
        private const val KEY_BOOT_SKIP_COUNT = "boot_skip_count"
        private const val KEY_VSYNC = "vsync_enabled"
        private const val KEY_RENDER_SCALE = "render_scale_percent"
        private const val KEY_DYNAMIC_RESOLUTION = "dynamic_resolution"
        private const val KEY_DYNAMIC_RESOLUTION_PERCENT = "dynamic_resolution_percent"
        private const val KEY_AUTO_COLLECTION_OVERVIEW = "auto_collection_overview"
        private const val KEY_ARCHIVE_TRACK_LOOP = "archive_track_loop"
        private const val KEY_ARCHIVE_TRACK_LIST_HEIGHT = "archive_track_list_height_dp"
        private const val KEY_AA_MODE = "aa_mode"
        private const val KEY_AA_SCALE = "aa_scale_percent"
        private const val KEY_FSR_SHARPNESS = "fsr_sharpness_percent"
        private const val KEY_CD_DETAIL_SCOPE = "cd_detail_scope"
        private const val KEY_MOTION_MODE = "motion_mode"
        private const val KEY_ANIMATION_SPEED = "animation_speed"
        private const val KEY_ANIMATION_SPEED_SCALE = "animation_speed_scale"
        private const val KEY_CD_ROTATION_SPEED = "cd_rotation_speed"
        private const val KEY_CD_ROTATION_SPEED_SCALE = "cd_rotation_speed_scale"
        private const val KEY_DISC_ROTATION = "disc_rotation"
        private const val KEY_CD_BREATHING_AMPLITUDE = "cd_breathing_amplitude_percent"
        private const val KEY_PERFORMANCE_HUD = "performance_hud"
        private const val KEY_RENDER_PROFILING = "render_profiling"
        private const val KEY_CHECK_UPDATE = "check_update_on_startup"
        private const val KEY_UI_SOUNDS = "ui_sounds"
        private const val KEY_AUDIO_CACHE_LIMIT = "audio_cache_limit_mb"
        private const val KEY_SONG_CACHE_LIMIT = "song_cache_limit_mb"
        private const val KEY_VOLUME = "volume"
        private const val KEY_LYRICS_TRANSLATION = "lyrics_translation"
        private const val KEY_LYRICS_WORD_HIGHLIGHT = "lyrics_word_highlight"
        private const val KEY_HIDDEN_ARCHIVE_COLLECTIONS = "hidden_archive_collections"

        fun loadAutoRotate(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_ROTATE, true)

        fun loadArchiveAtlasHighRes(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ARCHIVE_ATLAS_HI, false)

        fun loadDspConfigSnapshot(context: Context): DspConfig =
            loadDspConfig(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

        private fun loadDspConfig(prefs: SharedPreferences): DspConfig {
            val rawBands = prefs.getString(KEY_DSP_BANDS, "").orEmpty()
            val parsedBands = if (rawBands.isBlank()) {
                List(10) { 0 }
            } else {
                val parts = rawBands.split(',')
                List(10) { i -> parts.getOrNull(i)?.toIntOrNull()?.coerceIn(-20, 20) ?: 0 }
            }
            return DspConfig(
                tuningMode = DspTuningMode.fromId(prefs.getString(KEY_DSP_TUNING_MODE, DspTuningMode.BASIC.id)),
                bypass = prefs.getBoolean(KEY_DSP_BYPASS, false),
                eqPreset = DspEqPreset.fromId(prefs.getString(KEY_DSP_EQ, DspEqPreset.OFF.id)),
                bandGainsDb = parsedBands,
                preampDb = prefs.getInt(KEY_DSP_PREAMP, 0).coerceIn(-24, 24),
                lowDb = prefs.getInt(KEY_DSP_LOW, 0).coerceIn(-20, 20),
                midDb = prefs.getInt(KEY_DSP_MID, 0).coerceIn(-20, 20),
                highDb = prefs.getInt(KEY_DSP_HIGH, 0).coerceIn(-20, 20),
                crossfeed = DspCrossfeedMode.fromId(prefs.getString(KEY_DSP_CROSSFEED, DspCrossfeedMode.OFF.id)),
                spaceMode = DspSpaceMode.fromId(prefs.getString(KEY_DSP_SPACE, DspSpaceMode.OFF.id)),
                balance = prefs.getFloat(KEY_DSP_BALANCE, 0f).coerceIn(-1f, 1f),
                width = prefs.getFloat(KEY_DSP_WIDTH, 1f).coerceIn(0f, 2f),
                roomMix = prefs.getFloat(KEY_DSP_ROOM_MIX, 0.25f).coerceIn(0f, 1f),
                delayMs = prefs.getFloat(KEY_DSP_DELAY_MS, 240f).coerceIn(10f, 1600f),
                damp = prefs.getFloat(KEY_DSP_DAMP, 0.35f).coerceIn(0f, 1f),
                filterHz = prefs.getFloat(KEY_DSP_FILTER_HZ, 6800f).coerceIn(200f, 18000f),
                roomSize = prefs.getFloat(KEY_DSP_ROOM_SIZE, 0.55f).coerceIn(0f, 1f),
                feedback = prefs.getFloat(KEY_DSP_FEEDBACK, 0.35f).coerceIn(0f, 0.95f),
                compressor = prefs.getBoolean(KEY_DSP_COMPRESSOR, false),
                thresholdDb = prefs.getFloat(KEY_DSP_THRESHOLD, -18f).coerceIn(-48f, 0f),
                ratio = prefs.getFloat(KEY_DSP_RATIO, 3f).coerceIn(1f, 20f),
                attackMs = prefs.getFloat(KEY_DSP_ATTACK, 12f).coerceIn(1f, 100f),
                releaseMs = prefs.getFloat(KEY_DSP_RELEASE, 140f).coerceIn(20f, 500f),
                makeupDb = prefs.getFloat(KEY_DSP_MAKEUP, 0f).coerceIn(-20f, 24f),
                limiter = prefs.getBoolean(KEY_DSP_LIMITER, false),
                antiClipping = prefs.getBoolean(KEY_DSP_ANTI_CLIP, false),
                inputDb = prefs.getFloat(KEY_DSP_INPUT_DB, 0f).coerceIn(0f, 12f),
                ceilingDb = prefs.getFloat(KEY_DSP_CEILING_DB, -0.8f).coerceIn(-12f, 0f),
                recoveryMs = prefs.getFloat(KEY_DSP_RECOVERY_MS, 80f).coerceIn(5f, 500f),
                boostPercent = prefs.getInt(KEY_DSP_BOOST, 100).coerceIn(100, 200),
                tuning432 = prefs.getBoolean(KEY_DSP_432, false),
                fadeDurationMs = prefs.getInt(KEY_DSP_FADE_MS, 240).coerceIn(0, 1000),
                autoEqBands = AutoEqParser.decodeBands(prefs.getString(KEY_DSP_AUTOEQ_BANDS, "").orEmpty()),
                autoEqPreampDb = prefs.getFloat(KEY_DSP_AUTOEQ_PREAMP, 0f).coerceIn(-24f, 24f),
                autoEqName = prefs.getString(KEY_DSP_AUTOEQ_NAME, "").orEmpty(),
            )
        }
    }
}
