package rhine.music.database.kotlin.protocol

/**
 * 音乐源平台枚举：完整对齐 Rhine-Plugin-Market 全 6 个官方及内置音源平台。
 */
enum class MusicPlatform(val id: String, val displayName: String, val supportsLogin: Boolean) {
    NETEASE("netease", "网易云音乐", true),
    QQ("qq", "QQ 音乐", true),
    KUGOU("kugou", "酷狗音乐", true),
    BODIAN("bodian", "波点音乐", true),
    SIREN("siren", "塞壬唱片 MSR", false),
    LOCAL("local", "本地音乐", false),
    ;

    companion object {
        fun fromId(id: String?): MusicPlatform = entries.firstOrNull { it.id == id } ?: NETEASE
    }
}

/**
 * 在线音源统一音质档位（自动映射各平台参数）。
 */
enum class SoundQuality(val apiLevel: String, val label: String) {
    STANDARD("standard", "标准音质"),
    EXHIGH("exhigh", "极高音质"),
    LOSSLESS("lossless", "无损 SQ"),
    HIRES("hires", "Hi-Res"),
    ;

    companion object {
        fun fromLevel(level: String?): SoundQuality = entries.firstOrNull { it.apiLevel == level } ?: LOSSLESS
    }
}

enum class ArchiveLane2Mode(val id: String, val label: String, val tabTitle: String) {
    DAILY("daily", "显示 · 每日推荐", "每日推荐"),
    PLAYLISTS("playlists", "显示 · 我的歌单", "我的歌单"),
    OFF("off", "隐藏此栏", ""),
    ;

    companion object {
        fun fromId(id: String?): ArchiveLane2Mode = entries.firstOrNull { it.id == id } ?: DAILY
    }
}

enum class ArchiveLane3Mode(val id: String, val label: String, val tabTitle: String) {
    RADAR("radar", "显示 · 雷达歌单", "雷达歌单"),
    PLAYLISTS("playlists", "显示 · 收藏歌单", "收藏歌单"),
    OFF("off", "隐藏此栏", ""),
    ;

    companion object {
        fun fromId(id: String?): ArchiveLane3Mode = entries.firstOrNull { it.id == id } ?: RADAR
    }
}

enum class AudioOutputPolicy(val id: String, val label: String) {
    SYSTEM("system", "跟随系统（推荐）"),
    SOURCE("source", "保留源格式"),
    ;

    companion object {
        fun fromId(id: String?): AudioOutputPolicy = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class SinglePlayMode(val id: String, val label: String) {
    REPLACE("replace", "替换为所在列表"),
    APPEND("append", "仅添加当前单曲"),
    ;

    companion object {
        fun fromId(id: String?): SinglePlayMode = entries.firstOrNull { it.id == id } ?: REPLACE
    }
}

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    DARK("dark", "暗色 / DARK"),
    LIGHT("light", "亮色 / LIGHT"),
    ;

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class MotionMode(val id: String, val label: String) {
    FULL("full", "完整动效"),
    REDUCED("reduced", "减少动效"),
    ;

    companion object {
        fun fromId(id: String?): MotionMode = entries.firstOrNull { it.id == id } ?: FULL
    }
}

enum class AaMode(val id: String, val label: String) {
    OFF("off", "关闭"),
    FXAA("fxaa", "FXAA"),
    SSAA("ssaa", "SSAA"),
    ;

    companion object {
        fun fromId(id: String?): AaMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class CdDetailScope(val id: String, val label: String) {
    EXTENDED("extended", "左 4 右 8（全视野）"),
    SELECTED_ONLY("selected_only", "仅显示选中 CD"),
    ;

    companion object {
        fun fromId(id: String?): CdDetailScope = entries.firstOrNull { it.id == id } ?: EXTENDED
    }
}

/**
 * 统一跨平台音轨模型（网易云 / QQ / 酷狗 / 波点 / 塞壬 / 本地 共用）。
 */
data class MusicTrack(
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

data class ResolvedPlaybackSource(
    val streamUrl: String,
    val coverUrl: String = "",
    val albumName: String = "",
    val lrcText: String = "",
    val qualityTag: String = "STEREO",
)

data class MusicPlaylistSummary(
    val id: String,
    val title: String,
    val creator: String,
    val coverUrl: String,
    val trackCount: Int,
    val platform: MusicPlatform,
)

data class NeteaseAccount(
    val uid: Long = 0L,
    val nickname: String = "",
    val avatarUrl: String = "",
)

data class NeteaseQrSession(
    val unikey: String,
    val qrUrl: String,
)

data class NeteaseQrCheckResult(
    val code: Int,
    val message: String,
    val cookie: String = "",
)

data class PlatformAuthSession(
    val cookieOrToken: String = "",
    val accountLabel: String = "",
)
