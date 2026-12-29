package rhine.music.database.kotlin.data

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import rhine.music.database.kotlin.audio.PlaybackFailurePolicy
import rhine.music.database.kotlin.audio.SongCacheEngine
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.protocol.AnimationSpeed
import rhine.music.database.kotlin.protocol.ArchiveTheme
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.ArchiveSearchSlotMode
import rhine.music.database.kotlin.protocol.AudioOutputPolicy
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.protocol.MotionMode
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.NeteaseAccount
import rhine.music.database.kotlin.protocol.PlaylistTrackOrder
import rhine.music.database.kotlin.protocol.SinglePlayMode
import rhine.music.database.kotlin.protocol.SoundQuality
import rhine.music.database.kotlin.protocol.ThemeMode
import rhine.music.database.kotlin.ui.PlaybackMode

data class RhineAppSettings(
    val platform: MusicPlatform = MusicPlatform.NETEASE,
    val neteaseCookie: String = "",
    val neteaseAccount: NeteaseAccount? = null,
    val qqCookie: String = "",
    val kugouCookie: String = "",
    val bodianCookie: String = "",
    val soundQuality: SoundQuality = SoundQuality.LOSSLESS,
    val audioOutputPolicy: AudioOutputPolicy = AudioOutputPolicy.SYSTEM,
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
    /** 进入歌单/专辑目录时自动打开「选择专辑」俯瞰（关闭则停留在目录列表）。 */
    val autoCollectionOverview: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** 归档 3D 场景主题（莱茵 / 透明）；与 themeMode 相互独立。 */
    val archiveTheme: ArchiveTheme = ArchiveTheme.RHINE,
    /** 透明主题 CD 盒透明度（百分比）：数值越高盒体越通透，60 为默认观感。 */
    val glassBoxTransparencyPercent: Int = 60,
    val isDark: Boolean = true,
    val archiveMaskPercent: Int = 50,
    val startupAnimation: Boolean = true,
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
    val animationSpeed: AnimationSpeed = AnimationSpeed.FASTEST,
    val cdRotationSpeed: AnimationSpeed = AnimationSpeed.HALF,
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

    fun load(): RhineAppSettings {
        val uid = prefs.getLong(KEY_UID, 0L)
        val nick = prefs.getString(KEY_NICKNAME, "").orEmpty()
        val avatar = prefs.getString(KEY_AVATAR, "").orEmpty()
        val account = if (uid > 0L) NeteaseAccount(uid, nick, avatar) else null
        val legacyDark = prefs.getBoolean(KEY_DARK, true)
        val storedThemeMode = prefs.getString(KEY_THEME_MODE, null)
        val themeMode = if (storedThemeMode != null) {
            ThemeMode.fromId(storedThemeMode)
        } else {
            if (legacyDark) ThemeMode.DARK else ThemeMode.LIGHT
        }

        return RhineAppSettings(
            platform = MusicPlatform.fromId(prefs.getString(KEY_PLATFORM, MusicPlatform.NETEASE.id)),
            neteaseCookie = vault.decrypt(prefs.getString(KEY_COOKIE, "").orEmpty()),
            neteaseAccount = account,
            qqCookie = vault.decrypt(prefs.getString(KEY_QQ_COOKIE, "").orEmpty()),
            kugouCookie = vault.decrypt(prefs.getString(KEY_KUGOU_COOKIE, "").orEmpty()),
            bodianCookie = vault.decrypt(prefs.getString(KEY_BODIAN_COOKIE, "").orEmpty()),
            soundQuality = SoundQuality.fromLevel(prefs.getString(KEY_QUALITY, SoundQuality.LOSSLESS.apiLevel)),
            audioOutputPolicy = AudioOutputPolicy.fromId(prefs.getString(KEY_AUDIO_OUTPUT, AudioOutputPolicy.SYSTEM.id)),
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
            autoCollectionOverview = prefs.getBoolean(KEY_AUTO_COLLECTION_OVERVIEW, true),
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
            archiveMaskPercent = prefs.getInt(KEY_ARCHIVE_MASK, 50).coerceIn(0, 100),
            startupAnimation = prefs.getBoolean(KEY_STARTUP_ANIMATION, true),
            vsyncEnabled = prefs.getBoolean(KEY_VSYNC, true),
            renderScalePercent = prefs.getInt(KEY_RENDER_SCALE, 85).coerceIn(50, 100),
            dynamicResolution = prefs.getBoolean(KEY_DYNAMIC_RESOLUTION, true),
            dynamicResolutionPercent = prefs.getInt(KEY_DYNAMIC_RESOLUTION_PERCENT, 60).coerceIn(40, 90),
            aaMode = AaMode.fromId(prefs.getString(KEY_AA_MODE, AaMode.OFF.id)),
            aaScalePercent = prefs.getInt(KEY_AA_SCALE, 125).coerceIn(100, 200),
            fsrSharpnessPercent = prefs.getInt(KEY_FSR_SHARPNESS, 50).coerceIn(0, 100),
            cdDetailScope = CdDetailScope.fromId(prefs.getString(KEY_CD_DETAIL_SCOPE, CdDetailScope.EXTENDED.id)),
            motionMode = MotionMode.fromId(prefs.getString(KEY_MOTION_MODE, MotionMode.FULL.id)),
            animationSpeed = AnimationSpeed.fromId(prefs.getString(KEY_ANIMATION_SPEED, AnimationSpeed.FASTEST.id)),
            cdRotationSpeed = AnimationSpeed.fromId(prefs.getString(KEY_CD_ROTATION_SPEED, AnimationSpeed.HALF.id)),
            discRotation = prefs.getBoolean(KEY_DISC_ROTATION, true),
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
        )
    }

    fun save(settings: RhineAppSettings) {
        prefs.edit()
            .putString(KEY_PLATFORM, settings.platform.id)
            .putString(KEY_COOKIE, vault.encrypt(settings.neteaseCookie))
            .putLong(KEY_UID, settings.neteaseAccount?.uid ?: 0L)
            .putString(KEY_NICKNAME, settings.neteaseAccount?.nickname.orEmpty())
            .putString(KEY_AVATAR, settings.neteaseAccount?.avatarUrl.orEmpty())
            .putString(KEY_QQ_COOKIE, vault.encrypt(settings.qqCookie))
            .putString(KEY_KUGOU_COOKIE, vault.encrypt(settings.kugouCookie))
            .putString(KEY_BODIAN_COOKIE, vault.encrypt(settings.bodianCookie))
            .putString(KEY_QUALITY, settings.soundQuality.apiLevel)
            .putString(KEY_AUDIO_OUTPUT, settings.audioOutputPolicy.id)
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
            .putString(KEY_SEARCH_SLOT_MODE, settings.searchSlotMode.id)
            .putString(KEY_THEME_MODE, settings.themeMode.id)
            .putString(KEY_ARCHIVE_THEME, settings.archiveTheme.id)
            .putInt(KEY_GLASS_BOX_TRANSPARENCY, settings.glassBoxTransparencyPercent)
            .putBoolean(KEY_DARK, settings.isDark)
            .putInt(KEY_ARCHIVE_MASK, settings.archiveMaskPercent)
            .putBoolean(KEY_STARTUP_ANIMATION, settings.startupAnimation)
            .putBoolean(KEY_VSYNC, settings.vsyncEnabled)
            .putInt(KEY_RENDER_SCALE, settings.renderScalePercent)
            .putBoolean(KEY_DYNAMIC_RESOLUTION, settings.dynamicResolution)
            .putInt(KEY_DYNAMIC_RESOLUTION_PERCENT, settings.dynamicResolutionPercent)
            .putString(KEY_AA_MODE, settings.aaMode.id)
            .putInt(KEY_AA_SCALE, settings.aaScalePercent)
            .putInt(KEY_FSR_SHARPNESS, settings.fsrSharpnessPercent)
            .putString(KEY_CD_DETAIL_SCOPE, settings.cdDetailScope.id)
            .putString(KEY_MOTION_MODE, settings.motionMode.id)
            .putString(KEY_ANIMATION_SPEED, settings.animationSpeed.id)
            .putString(KEY_CD_ROTATION_SPEED, settings.cdRotationSpeed.id)
            .putBoolean(KEY_DISC_ROTATION, settings.discRotation)
            .putBoolean(KEY_PERFORMANCE_HUD, settings.showPerformanceHud)
            .putBoolean(KEY_RENDER_PROFILING, settings.renderProfiling)
            .putBoolean(KEY_CHECK_UPDATE, settings.checkUpdateOnStartup)
            .putBoolean(KEY_UI_SOUNDS, settings.uiSounds)
            .putInt(KEY_AUDIO_CACHE_LIMIT, settings.audioCacheLimitMb)
            .putInt(KEY_SONG_CACHE_LIMIT, settings.songCacheLimitMb)
            .putFloat(KEY_VOLUME, settings.volume)
            .putBoolean(KEY_LYRICS_TRANSLATION, settings.lyricsTranslation)
            .putBoolean(KEY_LYRICS_WORD_HIGHLIGHT, settings.lyricsWordHighlight)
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
        private const val KEY_VSYNC = "vsync_enabled"
        private const val KEY_RENDER_SCALE = "render_scale_percent"
        private const val KEY_DYNAMIC_RESOLUTION = "dynamic_resolution"
        private const val KEY_DYNAMIC_RESOLUTION_PERCENT = "dynamic_resolution_percent"
        private const val KEY_AUTO_COLLECTION_OVERVIEW = "auto_collection_overview"
        private const val KEY_AA_MODE = "aa_mode"
        private const val KEY_AA_SCALE = "aa_scale_percent"
        private const val KEY_FSR_SHARPNESS = "fsr_sharpness_percent"
        private const val KEY_CD_DETAIL_SCOPE = "cd_detail_scope"
        private const val KEY_MOTION_MODE = "motion_mode"
        private const val KEY_ANIMATION_SPEED = "animation_speed"
        private const val KEY_CD_ROTATION_SPEED = "cd_rotation_speed"
        private const val KEY_DISC_ROTATION = "disc_rotation"
        private const val KEY_PERFORMANCE_HUD = "performance_hud"
        private const val KEY_RENDER_PROFILING = "render_profiling"
        private const val KEY_CHECK_UPDATE = "check_update_on_startup"
        private const val KEY_UI_SOUNDS = "ui_sounds"
        private const val KEY_AUDIO_CACHE_LIMIT = "audio_cache_limit_mb"
        private const val KEY_SONG_CACHE_LIMIT = "song_cache_limit_mb"
        private const val KEY_VOLUME = "volume"
        private const val KEY_LYRICS_TRANSLATION = "lyrics_translation"
        private const val KEY_LYRICS_WORD_HIGHLIGHT = "lyrics_word_highlight"

        fun loadAutoRotate(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_ROTATE, true)

        fun loadArchiveAtlasHighRes(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ARCHIVE_ATLAS_HI, false)
    }
}
