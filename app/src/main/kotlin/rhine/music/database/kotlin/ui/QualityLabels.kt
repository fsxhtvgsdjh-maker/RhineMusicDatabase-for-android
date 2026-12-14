package rhine.music.database.kotlin.ui

/**
 * 音质标签归一：解析层给出的原始标签 → Qt 的音质键 → Qt 的两套显示文案。
 *
 * Qt 安卓端有两处显示，规则不同：
 * - 详情页槽位（ResponsiveHudPages.cpp:248-260）：优先用来源的音质描述标题，
 *   网易云那套是「极高 / 无损 / 标准 …」（参考图 qt_01.png 显示「极高」）；
 *   描述缺失时回落到来源的音质标签。
 * - 歌词页徽标（ResponsiveLyrics.cpp:11-46 的 qualityLabel()）：无损 / Hi-Res / 高品质 / 母带 / 标准 …
 *   （参考图 qt_04.png 显示「高品质」）。
 *
 * 解析层给出的不是 Qt 的音质键，而是「类型 · 码率」这类原始标签（如 "FLAC · 320kbps"、
 * "MP3 · 320kbps"、"OUTER MP3"），所以先归一成键再映射；认不出来的（其它平台带前缀的标签、
 * 试听、会话恢复等）原样返回——与 Qt 找不到描述时回落成 id 本身一致。
 */

/** Qt 的音质键全集（ResponsiveLyrics.cpp 的 qualityLabel + ProviderRegistry 的描述表）。 */
private val RHINE_QUALITY_KEYS = setOf(
    "standard", "higher", "exhigh", "hq", "lossless", "flac", "hires",
    "master", "jymaster", "jyeffect", "sky", "auto", "best", "original", "sq", "320k", "128k",
)

/** 带平台前缀的原始标签：不是网易云就不猜，原样透传。 */
private val RHINE_QUALITY_FOREIGN_HEADS = setOf("qq", "kugou", "bodian", "msr", "local", "alt")

private val RHINE_QUALITY_KBPS = Regex("(\\d+)\\s*k(?:bps)?")

/** 把原始标签归一成 Qt 的音质键；认不出来返回空串。 */
internal fun rhineQualityKey(raw: String): String {
    val value = raw.trim().lowercase()
    if (value.isEmpty()) return ""
    if (value in RHINE_QUALITY_KEYS) return value
    when (value) {
        // 解析不到直链时 NeteaseApiClient 会保留 SoundQuality 的 label。
        "标准音质" -> return "standard"
        "极高音质" -> return "exhigh"
        "无损 sq" -> return "lossless"
        "hi-res" -> return "hires"
    }
    if (value.substringBefore('·').trim() in RHINE_QUALITY_FOREIGN_HEADS) return ""
    if (value.contains("flac") || value.contains("lossless") || value.contains("无损")) return "flac"
    if (value.contains("hires") || value.contains("hi-res")) return "hires"
    if (value.contains("master") || value.contains("母带")) return "master"
    val kbps = RHINE_QUALITY_KBPS.find(value)?.groupValues?.get(1)?.toIntOrNull()
    if (kbps != null) {
        // 网易云档位：128k=standard、192k=higher、320k=exhigh。
        return when {
            kbps >= 320 -> "exhigh"
            kbps >= 192 -> "higher"
            else -> "standard"
        }
    }
    if (value.contains("mp3") || value.contains("aac") || value.contains("m4a")) return "standard"
    return ""
}

/** 歌词页徽标：Qt ResponsiveLyrics.cpp 的 qualityLabel()。 */
internal fun rhineQualityBadge(raw: String): String {
    val key = rhineQualityKey(raw)
    if (key.isEmpty()) return raw
    return when (key) {
        "lossless", "flac" -> "无损"
        "hires" -> "Hi-Res"
        "exhigh", "higher", "hq" -> "高品质"
        "master", "jymaster" -> "母带"
        "jyeffect" -> "高品质"
        "sky" -> "Hi-Res"
        "auto", "best" -> "自动"
        "original" -> "原始"
        "sq" -> "SQ 无损"
        "standard" -> "标准"
        else -> key
    }
}

/** 详情页槽位：来源的音质描述标题（网易云「极高」那套），缺失时回落到徽标文案。 */
internal fun rhineQualityTitle(raw: String): String {
    val key = rhineQualityKey(raw)
    if (key.isEmpty()) return raw
    return when (key) {
        "exhigh" -> "极高"
        "higher" -> "较高"
        "standard" -> "标准"
        "lossless", "flac" -> "无损"
        "hires" -> "Hi-Res"
        "master", "jymaster" -> "母带"
        "hq", "jyeffect" -> "高品质"
        "sky" -> "Hi-Res"
        "auto", "best" -> "自动"
        "original" -> "原始文件"
        "sq" -> "SQ 无损"
        else -> rhineQualityBadge(raw)
    }
}
