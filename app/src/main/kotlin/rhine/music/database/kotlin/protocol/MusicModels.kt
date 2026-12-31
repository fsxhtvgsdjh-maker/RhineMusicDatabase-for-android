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

    /** 是否支持账号「收藏专辑」（对齐 Rhine-Plugin-Market 各插件 manifest capabilities.likedAlbums）。 */
    val supportsCollectedAlbums: Boolean
        get() = this == NETEASE || this == QQ || this == BODIAN

    /** 每日推荐栏在各平台下的标准名称。 */
    val dailyLabel: String
        get() = if (this == QQ) "每日 30 首" else "每日推荐"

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

enum class ArchiveSearchSlotMode(val id: String, val label: String, val tabTitle: String) {
    SEARCH("search", "显示 · 搜索结果", "搜索结果"),
    CURRENT_PLAYLIST("current_playlist", "替换为 · 当前歌单", "当前歌单"),
    OFF("off", "隐藏此栏", ""),
    ;

    companion object {
        fun fromId(id: String?): ArchiveSearchSlotMode = entries.firstOrNull { it.id == id } ?: SEARCH
    }
}

enum class AudioOutputPolicy(val id: String, val label: String) {
    SYSTEM("system", "跟随系统（推荐）"),
    SOURCE("source", "保留源格式"),
    USB_DAC("usb_dac", "USB DAC 直通"),
    ;

    companion object {
        fun fromId(id: String?): AudioOutputPolicy = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/** 音频处理引擎（对齐上游 v2.3.25 Flick DSP / Rhine DSP 声学调音引擎）。 */
enum class AudioEngineMode(val id: String, val label: String) {
    DEFAULT("default", "默认链路（Media3）"),
    RHINE_DSP("rhine_dsp", "自研声学引擎（Rhine DSP）"),
    ;

    companion object {
        fun fromId(id: String?): AudioEngineMode = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** 开屏动画版本：默认完整版（约 22 秒，对齐上游 v2.3.25），可选简短版（约 3 秒圆圈扫描）。 */
enum class BootAnimationStyle(val id: String, val label: String) {
    FULL("full", "完整开屏动画（约 22 秒）"),
    SHORT("short", "简短开屏动画（约 3 秒）"),
    ;

    companion object {
        fun fromId(id: String?): BootAnimationStyle = entries.firstOrNull { it.id == id } ?: FULL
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

/** 打开歌单时曲目的排列方向：接口原序 / 倒序。 */
enum class PlaylistTrackOrder(val id: String, val label: String) {
    ASC("asc", "正序（接口原序）"),
    DESC("desc", "倒序"),
    ;

    companion object {
        fun fromId(id: String?): PlaylistTrackOrder = entries.firstOrNull { it.id == id } ?: ASC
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

/**
 * 归档 3D 场景主题：独立于「界面配色」，只切换 CD 架的模型与着色，不改动任何既有设置项。
 */
enum class ArchiveTheme(val id: String, val label: String) {
    RHINE("rhine", "莱茵"),
    GLASS("glass", "透明"),
    ;

    companion object {
        fun fromId(id: String?): ArchiveTheme = entries.firstOrNull { it.id == id } ?: RHINE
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

/**
 * 动画播放速度。
 * 原先的 2×（scale = 1.0f）现重定义为新的默认基准 1.0×，支持 0.25× ~ 4.0× 无级调节。
 * 保留旧版枚举项仅用于迁移既有 SharedPreferences 字符串配置。
 */
enum class AnimationSpeed(val id: String, val label: String, val scale: Float) {
    HALF("0.5x", "0.5×", 0.25f),
    NORMAL("1x", "1×", 0.5f),
    FAST("1.5x", "1.5×", 0.75f),
    FASTEST("2x", "2×", 1f),
    ;

    companion object {
        const val MIN_SCALE: Float = 0.25f
        const val MAX_SCALE: Float = 4.0f
        const val STEP: Float = 0.05f
        const val DEFAULT_ANIMATION_SPEED: Float = 1.0f
        const val DEFAULT_CD_ROTATION_SPEED: Float = 0.5f

        fun fromId(id: String?): AnimationSpeed = entries.firstOrNull { it.id == id } ?: NORMAL

        fun normalize(scale: Float): Float {
            if (!scale.isFinite()) return DEFAULT_ANIMATION_SPEED
            val clamped = scale.coerceIn(MIN_SCALE, MAX_SCALE)
            return (Math.round(clamped / STEP) * STEP).coerceIn(MIN_SCALE, MAX_SCALE)
        }

        fun fromFraction(fraction: Float): Float =
            normalize(MIN_SCALE + fraction.coerceIn(0f, 1f) * (MAX_SCALE - MIN_SCALE))

        fun toFraction(scale: Float): Float =
            ((scale.coerceIn(MIN_SCALE, MAX_SCALE) - MIN_SCALE) / (MAX_SCALE - MIN_SCALE)).coerceIn(0f, 1f)

        fun formatLabel(scale: Float): String {
            val v = normalize(scale)
            val hundredths = Math.round(v * 100f)
            return if (hundredths % 10 == 0) "%.1f×".format(v) else "%.2f×".format(v)
        }

        fun parseLegacyOrFloat(raw: String?, fallback: Float): Float {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return normalize(fallback)
            entries.firstOrNull { it.id == trimmed }?.let { return normalize(it.scale) }
            val numeric = trimmed.replace("×", "").replace("x", "", ignoreCase = true).toFloatOrNull()
            return if (numeric != null) normalize(numeric) else normalize(fallback)
        }
    }
}

enum class AaMode(val id: String, val label: String) {
    OFF("off", "关闭"),
    FXAA("fxaa", "FXAA"),
    SSAA("ssaa", "SSAA"),
    /** 时间性抗锯齿：亚像素抖动 + 历史累积 + 邻域夹紧。 */
    TAA("taa", "TAA"),
    /** FSR1：EASU 边缘自适应放大 + RCAS 对比度自适应锐化。 */
    FSR("fsr", "FSR"),
    ;

    companion object {
        fun fromId(id: String?): AaMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class CdDetailScope(val id: String, val label: String) {
    EXTENDED("extended", "左 4 右 10（全视野）"),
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
    /** 歌手 id（平台原生；平台没有歌手接口时为空，详情页据此决定是否给出「歌手作品」）。 */
    val artistId: String = "",
    /** 平台的数字歌曲 id（QQ 音乐的写操作接口要求 songId；其他平台留空）。 */
    val platformSongId: String = "",
    /** 酷狗云歌单里的文件 id（`/v4/delete_songs` 按它删曲目；其他平台留空）。 */
    val fileId: String = "",
) {
    val cacheKey: String get() = "${platform.id}:$id"
}

data class ResolvedPlaybackSource(
    val streamUrl: String,
    val coverUrl: String = "",
    val albumName: String = "",
    val lrcText: String = "",
    val qualityTag: String = "STEREO",
    /** 结构化歌词（含翻译 / 逐字时间轴）；lrcText 保留原始 LRC 文本以兼容旧逻辑。 */
    val lyrics: LyricDocument? = null,
)

data class MusicPlaylistSummary(
    val id: String,
    val title: String,
    val creator: String,
    val coverUrl: String,
    val trackCount: Int,
    val platform: MusicPlatform,
    /** 网易云：true 表示这是收藏的歌单（不是自己建的），管理动作应走取消收藏。 */
    val subscribed: Boolean = false,
    /** 网易云：系统歌单（我喜欢的音乐等），服务端不允许重命名 / 删除。 */
    val special: Boolean = false,
    /** true = 榜单条目：QQ / 酷狗 / 波点的榜单与用户歌单是两套接口，取轨时必须分开。 */
    val isChart: Boolean = false,
    /** true = 账号歌单（酷狗云歌单用 listid，公开歌单用 specialid）。 */
    val accountPlaylist: Boolean = false,
    /** 酷狗公开歌单取轨用的 specialid（id 存的是收藏用的 global_collection_id）。 */
    val specialId: String = "",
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

/** 账号密码 / 短信验证码登录结果：成功时 [credential] 是可直接落库的凭据串。 */
data class PlatformLoginResult(
    val ok: Boolean,
    val message: String,
    val credential: String = "",
)

/**
 * 搜索类型：单曲 / 专辑 / 歌单 / 歌手。
 */
enum class SearchType(val id: String, val label: String) {
    SONG("song", "单曲"), ALBUM("album", "专辑"), PLAYLIST("playlist", "歌单"), ARTIST("artist", "歌手"),
}

/**
 * 专辑摘要模型（跨平台统一）。
 */
data class MusicAlbum(
    val id: String, val title: String, val artist: String, val coverUrl: String = "",
    val platform: MusicPlatform, val trackCount: Int = 0, val publishTimeMs: Long = 0L,
)

/**
 * 歌手摘要模型（跨平台统一）。
 */
data class MusicArtist(
    val id: String, val name: String, val coverUrl: String = "", val platform: MusicPlatform,
    val songCount: Int = 0, val albumCount: Int = 0,
)

/**
 * 歌曲评论模型（跨平台统一）。
 */
data class MusicComment(
    val id: String, val userName: String, val avatarUrl: String = "", val content: String,
    val likeCount: Int = 0, val timeMs: Long = 0L, val hot: Boolean = false, val replyCount: Int = 0,
)

/**
 * 搜索结果：按类型承载对应列表，并记录分页信息。
 */
data class SearchResult(
    val type: SearchType,
    val tracks: List<MusicTrack> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val artists: List<MusicArtist> = emptyList(),
    val playlists: List<MusicPlaylistSummary> = emptyList(),
    val page: Int = 1,
    val pageSize: Int = 30,
    val total: Int = 0,
) {
    val itemCount: Int get() = tracks.size + albums.size + artists.size + playlists.size
    val hasMore: Boolean get() = if (total > 0) page * pageSize < total else itemCount >= pageSize
}

/**
 * 逐字时间轴片段（毫秒）。
 */
data class WordSpan(val startMs: Long, val endMs: Long, val text: String)

/**
 * 单行歌词：时间戳 + 文本，可携带翻译与逐字时间轴。
 */
data class LyricLine(
    val timeMs: Long, val text: String, val endMs: Long = 0L,
    val translation: String = "", val words: List<WordSpan> = emptyList(),
)

/**
 * 歌词文档：主时间轴 + 翻译 + 逐字歌词原文。
 */
data class LyricDocument(
    val lines: List<LyricLine>,
    val raw: String = "",             // 主 LRC 原文（按服务端返回保留）
    val translationRaw: String = "",  // 翻译 LRC 原文（可能为空）
    val karaokeRaw: String = "",      // 逐字歌词原文（YRC / KRC / QRC，可能为空）
) {
    val hasTranslation: Boolean get() = lines.any { it.translation.isNotBlank() }
    val hasWordTiming: Boolean get() = lines.any { it.words.isNotEmpty() }

    /**
     * 整体平移歌词时间轴（毫秒），平移后时间不小于 0；offsetMs 为 0 时返回自身。
     */
    fun withOffset(offsetMs: Long): LyricDocument {
        if (offsetMs == 0L) return this
        val shifted = lines.map { line ->
            line.copy(
                timeMs = (line.timeMs + offsetMs).coerceAtLeast(0L),
                endMs = (line.endMs + offsetMs).coerceAtLeast(0L),
                words = line.words.map { word ->
                    word.copy(
                        startMs = (word.startMs + offsetMs).coerceAtLeast(0L),
                        endMs = (word.endMs + offsetMs).coerceAtLeast(0L),
                    )
                },
            )
        }
        return copy(lines = shifted)
    }

    companion object {
        val EMPTY = LyricDocument(emptyList())
    }
}
