package rhine.music.database.kotlin.data

import android.content.Context
import android.content.SharedPreferences
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.AudioOutputPolicy
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.protocol.MotionMode
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.NeteaseAccount
import rhine.music.database.kotlin.protocol.SinglePlayMode
import rhine.music.database.kotlin.protocol.SoundQuality
import rhine.music.database.kotlin.protocol.ThemeMode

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
    val singlePlayMode: SinglePlayMode = SinglePlayMode.REPLACE,
    val detailAutoplay: Boolean = false,
    val keepListOnSwitch: Boolean = false,
    val showLikedTab: Boolean = true,
    val lane2Mode: ArchiveLane2Mode = ArchiveLane2Mode.DAILY,
    val lane3Mode: ArchiveLane3Mode = ArchiveLane3Mode.RADAR,
    val showAlbumsTab: Boolean = true,
    val showSearchTab: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val isDark: Boolean = true,
    val archiveMaskPercent: Int = 50,
    val startupAnimation: Boolean = false,
    val vsyncEnabled: Boolean = true,
    val renderScalePercent: Int = 85,
    val aaMode: AaMode = AaMode.OFF,
    val aaScalePercent: Int = 125,
    val cdDetailScope: CdDetailScope = CdDetailScope.EXTENDED,
    val motionMode: MotionMode = MotionMode.FULL,
    val discRotation: Boolean = true,
    val showPerformanceHud: Boolean = false,
    val checkUpdateOnStartup: Boolean = true,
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

    fun restoredDefaults(): RhineAppSettings = RhineAppSettings(
        platform = platform,
        neteaseCookie = neteaseCookie,
        neteaseAccount = neteaseAccount,
        qqCookie = qqCookie,
        kugouCookie = kugouCookie,
        bodianCookie = bodianCookie,
        checkUpdateOnStartup = checkUpdateOnStartup,
    )
}

/**
 * SharedPreferences 多平台配置与会话持久化：
 * 按平台隔离各音乐源凭据，并完整保留「02-11」全部终端/音频/播放/资料库/渲染配置。
 */
class RhineSettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("rhine_kotlin_settings", Context.MODE_PRIVATE)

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
            neteaseCookie = prefs.getString(KEY_COOKIE, "").orEmpty(),
            neteaseAccount = account,
            qqCookie = prefs.getString(KEY_QQ_COOKIE, "").orEmpty(),
            kugouCookie = prefs.getString(KEY_KUGOU_COOKIE, "").orEmpty(),
            bodianCookie = prefs.getString(KEY_BODIAN_COOKIE, "").orEmpty(),
            soundQuality = SoundQuality.fromLevel(prefs.getString(KEY_QUALITY, SoundQuality.LOSSLESS.apiLevel)),
            audioOutputPolicy = AudioOutputPolicy.fromId(prefs.getString(KEY_AUDIO_OUTPUT, AudioOutputPolicy.SYSTEM.id)),
            alternateSource = prefs.getBoolean(KEY_ALTERNATE_SOURCE, false),
            singlePlayMode = SinglePlayMode.fromId(prefs.getString(KEY_SINGLE_PLAY_MODE, SinglePlayMode.REPLACE.id)),
            detailAutoplay = prefs.getBoolean(KEY_DETAIL_AUTOPLAY, false),
            keepListOnSwitch = prefs.getBoolean(KEY_KEEP_LIST_ON_SWITCH, false),
            showLikedTab = prefs.getBoolean(KEY_SHOW_LIKED, true),
            lane2Mode = ArchiveLane2Mode.fromId(prefs.getString(KEY_LANE2, ArchiveLane2Mode.DAILY.id)),
            lane3Mode = ArchiveLane3Mode.fromId(prefs.getString(KEY_LANE3, ArchiveLane3Mode.RADAR.id)),
            showAlbumsTab = prefs.getBoolean(KEY_SHOW_ALBUMS, true),
            showSearchTab = prefs.getBoolean(KEY_SHOW_SEARCH, true),
            themeMode = themeMode,
            isDark = legacyDark,
            archiveMaskPercent = prefs.getInt(KEY_ARCHIVE_MASK, 50).coerceIn(0, 100),
            startupAnimation = prefs.getBoolean(KEY_STARTUP_ANIMATION, false),
            vsyncEnabled = prefs.getBoolean(KEY_VSYNC, true),
            renderScalePercent = prefs.getInt(KEY_RENDER_SCALE, 85).coerceIn(50, 100),
            aaMode = AaMode.fromId(prefs.getString(KEY_AA_MODE, AaMode.OFF.id)),
            aaScalePercent = prefs.getInt(KEY_AA_SCALE, 125).coerceIn(100, 200),
            cdDetailScope = CdDetailScope.fromId(prefs.getString(KEY_CD_DETAIL_SCOPE, CdDetailScope.EXTENDED.id)),
            motionMode = MotionMode.fromId(prefs.getString(KEY_MOTION_MODE, MotionMode.FULL.id)),
            discRotation = prefs.getBoolean(KEY_DISC_ROTATION, true),
            showPerformanceHud = prefs.getBoolean(KEY_PERFORMANCE_HUD, false),
            checkUpdateOnStartup = prefs.getBoolean(KEY_CHECK_UPDATE, true),
        )
    }

    fun save(settings: RhineAppSettings) {
        prefs.edit()
            .putString(KEY_PLATFORM, settings.platform.id)
            .putString(KEY_COOKIE, settings.neteaseCookie)
            .putLong(KEY_UID, settings.neteaseAccount?.uid ?: 0L)
            .putString(KEY_NICKNAME, settings.neteaseAccount?.nickname.orEmpty())
            .putString(KEY_AVATAR, settings.neteaseAccount?.avatarUrl.orEmpty())
            .putString(KEY_QQ_COOKIE, settings.qqCookie)
            .putString(KEY_KUGOU_COOKIE, settings.kugouCookie)
            .putString(KEY_BODIAN_COOKIE, settings.bodianCookie)
            .putString(KEY_QUALITY, settings.soundQuality.apiLevel)
            .putString(KEY_AUDIO_OUTPUT, settings.audioOutputPolicy.id)
            .putBoolean(KEY_ALTERNATE_SOURCE, settings.alternateSource)
            .putString(KEY_SINGLE_PLAY_MODE, settings.singlePlayMode.id)
            .putBoolean(KEY_DETAIL_AUTOPLAY, settings.detailAutoplay)
            .putBoolean(KEY_KEEP_LIST_ON_SWITCH, settings.keepListOnSwitch)
            .putBoolean(KEY_SHOW_LIKED, settings.showLikedTab)
            .putString(KEY_LANE2, settings.lane2Mode.id)
            .putString(KEY_LANE3, settings.lane3Mode.id)
            .putBoolean(KEY_SHOW_ALBUMS, settings.showAlbumsTab)
            .putBoolean(KEY_SHOW_SEARCH, settings.showSearchTab)
            .putString(KEY_THEME_MODE, settings.themeMode.id)
            .putBoolean(KEY_DARK, settings.isDark)
            .putInt(KEY_ARCHIVE_MASK, settings.archiveMaskPercent)
            .putBoolean(KEY_STARTUP_ANIMATION, settings.startupAnimation)
            .putBoolean(KEY_VSYNC, settings.vsyncEnabled)
            .putInt(KEY_RENDER_SCALE, settings.renderScalePercent)
            .putString(KEY_AA_MODE, settings.aaMode.id)
            .putInt(KEY_AA_SCALE, settings.aaScalePercent)
            .putString(KEY_CD_DETAIL_SCOPE, settings.cdDetailScope.id)
            .putString(KEY_MOTION_MODE, settings.motionMode.id)
            .putBoolean(KEY_DISC_ROTATION, settings.discRotation)
            .putBoolean(KEY_PERFORMANCE_HUD, settings.showPerformanceHud)
            .putBoolean(KEY_CHECK_UPDATE, settings.checkUpdateOnStartup)
            .apply()
    }

    private companion object {
        const val KEY_PLATFORM = "platform"
        const val KEY_COOKIE = "netease_cookie"
        const val KEY_UID = "netease_uid"
        const val KEY_NICKNAME = "netease_nickname"
        const val KEY_AVATAR = "netease_avatar"
        const val KEY_QQ_COOKIE = "qq_cookie"
        const val KEY_KUGOU_COOKIE = "kugou_cookie"
        const val KEY_BODIAN_COOKIE = "bodian_cookie"
        const val KEY_QUALITY = "sound_quality"
        const val KEY_AUDIO_OUTPUT = "audio_output_policy"
        const val KEY_ALTERNATE_SOURCE = "alternate_source"
        const val KEY_SINGLE_PLAY_MODE = "single_play_mode"
        const val KEY_DETAIL_AUTOPLAY = "detail_autoplay"
        const val KEY_KEEP_LIST_ON_SWITCH = "keep_list_on_switch"
        const val KEY_SHOW_LIKED = "archive_show_liked"
        const val KEY_LANE2 = "archive_lane2"
        const val KEY_LANE3 = "archive_lane3"
        const val KEY_SHOW_ALBUMS = "archive_show_albums"
        const val KEY_SHOW_SEARCH = "archive_show_search"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DARK = "theme_dark"
        const val KEY_ARCHIVE_MASK = "archive_mask_percent"
        const val KEY_STARTUP_ANIMATION = "startup_animation"
        const val KEY_VSYNC = "vsync_enabled"
        const val KEY_RENDER_SCALE = "render_scale_percent"
        const val KEY_AA_MODE = "aa_mode"
        const val KEY_AA_SCALE = "aa_scale_percent"
        const val KEY_CD_DETAIL_SCOPE = "cd_detail_scope"
        const val KEY_MOTION_MODE = "motion_mode"
        const val KEY_DISC_ROTATION = "disc_rotation"
        const val KEY_PERFORMANCE_HUD = "performance_hud"
        const val KEY_CHECK_UPDATE = "check_update_on_startup"
    }
}
