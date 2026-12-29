package rhine.music.database.kotlin.audio

import kotlin.math.abs

/**
 * 均衡器频段类型（对齐上游 Flick DSP `EqBandType` / AutoEq ParametricEQ）。
 */
enum class DspBandType(val code: Int, val tag: String) {
    PEAKING(0, "PK"),
    LOW_SHELF(1, "LS"),
    HIGH_SHELF(2, "HS"),
    LOW_PASS(3, "LP"),
    HIGH_PASS(4, "HP"),
    BAND_PASS(5, "BP"),
    NOTCH(6, "NO"),
}

data class DspBandSpec(
    val hz: Float,
    val db: Float,
    val q: Float,
    val type: DspBandType = DspBandType.PEAKING,
)

enum class DspEqPreset(val id: String, val label: String, val gainsDb: IntArray) {
    OFF("off", "关闭", IntArray(10)),
    FLAT("flat", "平直", IntArray(10)),
    BASS("bass", "低音增强", intArrayOf(6, 5, 4, 2, 0, -1, -2, -2, -2, -2)),
    VOICE("voice", "人声", intArrayOf(-2, -2, -1, 1, 3, 4, 3, 1, -1, -2)),
    TREBLE("treble", "高音增强", intArrayOf(-2, -2, -2, -1, 0, 1, 3, 4, 5, 6)),
    GENTLE("gentle", "柔和", intArrayOf(-1, 0, 0, 1, 1, 1, 0, 1, 1, 1)),
    CUSTOM("custom", "自定义", IntArray(10)),
    ;

    companion object {
        fun fromId(id: String?): DspEqPreset = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class DspCrossfeedMode(val level: Int, val id: String, val label: String) {
    OFF(0, "off", "关闭"),
    DEFAULT(1, "default", "标准（BS2B）"),
    STRONG(2, "strong", "增强"),
    EASY(3, "easy", "柔和"),
    ;

    companion object {
        fun fromId(id: String?): DspCrossfeedMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class DspSpaceMode(val id: String, val label: String) {
    OFF("off", "关闭"),
    WIDE("wide", "声场加宽"),
    ROOM("room", "房间混响"),
    CUSTOM("fx", "自定义效果"),
    ;

    companion object {
        fun fromId(id: String?): DspSpaceMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class DspTuningMode(val id: String, val label: String) {
    BASIC("basic", "基础模式"),
    ADVANCED("advanced", "高级模式"),
    ;

    companion object {
        fun fromId(id: String?): DspTuningMode = entries.firstOrNull { it.id == id } ?: BASIC
    }
}

/**
 * 上游 `DspSettings.h` + `RhineDsp.h` 的完整 Kotlin 配置对象（所有参数均有安全默认值）。
 */
data class DspConfig(
    val tuningMode: DspTuningMode = DspTuningMode.BASIC,
    val bypass: Boolean = false,
    val eqPreset: DspEqPreset = DspEqPreset.OFF,
    /** 10 段图形 EQ 增益（32..16000 Hz，整数 dB，范围 -20..20）。 */
    val bandGainsDb: List<Int> = List(10) { 0 },
    val preampDb: Int = 0,
    val lowDb: Int = 0,
    val midDb: Int = 0,
    val highDb: Int = 0,
    val crossfeed: DspCrossfeedMode = DspCrossfeedMode.OFF,
    val spaceMode: DspSpaceMode = DspSpaceMode.OFF,
    val balance: Float = 0f,
    val width: Float = 1f,
    val roomMix: Float = 0.25f,
    val delayMs: Float = 240f,
    val damp: Float = 0.35f,
    val filterHz: Float = 6800f,
    val roomSize: Float = 0.55f,
    val feedback: Float = 0.35f,
    val tempo: Float = 1f,
    val compressor: Boolean = false,
    val thresholdDb: Float = -18f,
    val ratio: Float = 3f,
    val attackMs: Float = 12f,
    val releaseMs: Float = 140f,
    val makeupDb: Float = 0f,
    val limiter: Boolean = false,
    val antiClipping: Boolean = false,
    val inputDb: Float = 0f,
    val ceilingDb: Float = -0.8f,
    val recoveryMs: Float = 80f,
    val boostPercent: Int = 100,
    val tuning432: Boolean = false,
    /** 手动暂停/恢复与起播淡入淡出时长（0..1000 ms，对齐上游默认 240 ms）。 */
    val fadeDurationMs: Int = 240,
    /** 可选 AutoEq ParametricEQ 配置；非空且 eqPreset == CUSTOM 时优先生效。 */
    val autoEqBands: List<DspBandSpec> = emptyList(),
    val autoEqPreampDb: Float = 0f,
    val autoEqName: String = "",
) {
    val effectivePreampDb: Float
        get() {
            val base = if (eqPreset == DspEqPreset.CUSTOM && autoEqBands.isNotEmpty()) autoEqPreampDb else 0f
            val gain = if (eqPreset == DspEqPreset.OFF && autoEqBands.isEmpty()) preampDb else preampDb
            return (base + gain).coerceIn(-24f, 24f)
        }

    val effectiveLimiter: Boolean
        get() = limiter || antiClipping || effectivePreampDb > 0f

    val effectiveWidth: Float
        get() = when (spaceMode) {
            DspSpaceMode.WIDE -> 1.25f
            DspSpaceMode.CUSTOM -> width.coerceIn(0f, 2f)
            else -> 1f
        }

    val effectiveRoomMix: Float
        get() = when (spaceMode) {
            DspSpaceMode.ROOM -> 0.18f
            DspSpaceMode.CUSTOM -> roomMix.coerceIn(0f, 1f)
            else -> 0f
        }

    val effectiveBalance: Float
        get() = if (spaceMode == DspSpaceMode.CUSTOM) balance.coerceIn(-1f, 1f) else 0f

    val effectiveDelayMs: Float
        get() = if (spaceMode == DspSpaceMode.ROOM) 38f else delayMs.coerceIn(10f, 1600f)

    val effectiveFilterHz: Float
        get() = if (spaceMode == DspSpaceMode.ROOM) 6500f else filterHz.coerceIn(200f, 18000f)

    val effectiveFeedback: Float
        get() = if (spaceMode == DspSpaceMode.ROOM) 0.25f else feedback.coerceIn(0f, 0.95f)

    val effectiveBoost: Float
        get() = (boostPercent.coerceIn(100, 200)) / 100f

    val isAutoEqActive: Boolean
        get() = eqPreset == DspEqPreset.CUSTOM && autoEqBands.isNotEmpty()

    /** 构建供 Biquad 均衡器使用的最终滤波器列表（上限 31 段）。 */
    fun buildBands(): List<DspBandSpec> {
        if (bypass) return emptyList()
        if (isAutoEqActive) return autoEqBands.take(MAX_BANDS)
        val out = ArrayList<DspBandSpec>(16)
        if (eqPreset != DspEqPreset.OFF) {
            if (lowDb != 0) out += DspBandSpec(80f, lowDb.coerceIn(-20, 20).toFloat(), 0.7f, DspBandType.LOW_SHELF)
            for (i in FREQUENCIES.indices) {
                val db = if (eqPreset == DspEqPreset.CUSTOM) {
                    bandGainsDb.getOrElse(i) { 0 }.coerceIn(-20, 20)
                } else {
                    eqPreset.gainsDb[i]
                }
                if (db != 0) out += DspBandSpec(FREQUENCIES[i].toFloat(), db.toFloat(), 1f, DspBandType.PEAKING)
            }
            if (midDb != 0) out += DspBandSpec(1000f, midDb.coerceIn(-20, 20).toFloat(), 0.8f, DspBandType.PEAKING)
            if (highDb != 0) out += DspBandSpec(12000f, highDb.coerceIn(-20, 20).toFloat(), 0.7f, DspBandType.HIGH_SHELF)
        } else {
            // 与上游 DspSettings.h 一致：未选择预设时仍允许独立使用低/中/高架式滤波。
            if (lowDb != 0) out += DspBandSpec(80f, lowDb.coerceIn(-20, 20).toFloat(), 0.7f, DspBandType.LOW_SHELF)
            if (midDb != 0) out += DspBandSpec(1000f, midDb.coerceIn(-20, 20).toFloat(), 0.8f, DspBandType.PEAKING)
            if (highDb != 0) out += DspBandSpec(12000f, highDb.coerceIn(-20, 20).toFloat(), 0.7f, DspBandType.HIGH_SHELF)
        }
        return out.take(MAX_BANDS)
    }

    fun hasEffects(): Boolean {
        if (bypass) return false
        return buildBands().isNotEmpty() ||
            effectivePreampDb != 0f ||
            crossfeed != DspCrossfeedMode.OFF ||
            effectiveWidth != 1f ||
            effectiveRoomMix > 0f ||
            effectiveBalance != 0f ||
            effectiveBoost != 1f ||
            compressor ||
            effectiveLimiter
    }

    /** 便于调试与序列化保存的一行简短摘要。 */
    fun summary(): String {
        if (bypass) return "已旁路"
        val parts = mutableListOf<String>()
        if (isAutoEqActive) parts += "AutoEq" else if (eqPreset != DspEqPreset.OFF) parts += eqPreset.label
        if (crossfeed != DspCrossfeedMode.OFF) parts += "串馈"
        if (spaceMode != DspSpaceMode.OFF) parts += spaceMode.label
        if (compressor) parts += "压缩"
        if (effectiveLimiter) parts += "限幅"
        if (tuning432) parts += "432Hz"
        if (boostPercent > 100) parts += "${boostPercent}%"
        return if (parts.isEmpty()) "待机（无启用的效果）" else parts.joinToString(" · ")
    }

    companion object {
        const val MAX_BANDS = 31
        val FREQUENCIES = intArrayOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val BAND_DESCRIPTIONS = arrayOf(
            "调整超低音的下潜感",
            "调整底鼓和贝斯的力度",
            "调整低音的饱满度",
            "调整人声和乐器的厚度",
            "调整中低频的温暖感",
            "调整人声的突出程度",
            "调整人声咬字的清晰度",
            "调整吉他拨弦的锐利感",
            "调整齿音和镲片的亮度",
            "调整高频的空气感",
        )
    }
}

/**
 * 实时 DSP 诊断快照（对齐上游 `DspStats.h` / `DspDetails.h`）。
 */
data class DspStatsSnapshot(
    val enabled: Boolean = false,
    val active: Boolean = false,
    val bypass: Boolean = true,
    val sampleRateHz: Int = 0,
    val channels: Int = 0,
    val activeBands: Int = 0,
    val preampDb: Float = 0f,
    val peakAmplitude: Float = 0f,
    val clippingCount: Long = 0L,
    val framesProcessed: Long = 0L,
    val lastTimeUs: Double = 0.0,
    val maxTimeUs: Double = 0.0,
    val tuning432: Boolean = false,
    val formatUnsupported: Boolean = false,
    val formatSummary: String = "",
) {
    val peakDbfsLabel: String
        get() = if (!active || peakAmplitude <= 0f) {
            "—"
        } else {
            val db = 20.0 * kotlin.math.log10(peakAmplitude.toDouble())
            String.format("%.1f dBFS", db)
        }
}

/**
 * 上游 `AutoEq.cpp` 的 ParametricEQ 文本解析器。
 * 支持粘贴标准 AutoEq `ParametricEQ.txt`（Preamp + Filter N: ON PK/LS/LSC/HS/HSC Fc ... Gain ... Q ...）。
 */
object AutoEqParser {
    private const val MAX_BYTES = 65536
    private val HEAD_REGEX = Regex("""^Preamp:\s*([+-]?\d+(?:\.\d+)?)\s*dB$""")
    private val FILTER_REGEX = Regex(
        """^Filter\s+\d+:\s*(ON|OFF)\s+([A-Z]+)\s+Fc\s+([+-]?\d+(?:\.\d+)?)\s*Hz\s+Gain\s+([+-]?\d+(?:\.\d+)?)\s*dB\s+Q\s+([+-]?\d+(?:\.\d+)?)$""",
    )

    data class ParsedProfile(
        val preampDb: Float,
        val bands: List<DspBandSpec>,
    )

    fun parse(text: String): ParsedProfile? {
        if (text.length > MAX_BYTES) return null
        val lines = text.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val headMatch = HEAD_REGEX.matchEntire(lines.first()) ?: return null
        val preamp = headMatch.groupValues[1].toFloatOrNull() ?: return null
        if (preamp !in -24f..24f) return null
        val bands = ArrayList<DspBandSpec>()
        for (i in 1 until lines.size) {
            val m = FILTER_REGEX.matchEntire(lines[i]) ?: return null
            if (m.groupValues[1] != "ON") continue
            val type = when (m.groupValues[2].uppercase()) {
                "PK" -> DspBandType.PEAKING
                "LS", "LSC" -> DspBandType.LOW_SHELF
                "HS", "HSC" -> DspBandType.HIGH_SHELF
                else -> return null
            }
            val hz = m.groupValues[3].toFloatOrNull() ?: return null
            val db = m.groupValues[4].toFloatOrNull() ?: return null
            val q = m.groupValues[5].toFloatOrNull() ?: return null
            if (hz !in 10f..24000f || db !in -24f..24f || q !in 0.1f..20f) return null
            if (!hz.isFinite() || !db.isFinite() || !q.isFinite()) return null
            bands += DspBandSpec(hz = hz, db = db, q = q, type = type)
        }
        if (bands.isEmpty() || bands.size > DspConfig.MAX_BANDS) return null
        // 丢弃极接近零的空段前保证至少 1 段有效，避免解析无效配置。
        if (bands.none { abs(it.db) > 0f } && abs(preamp) <= 0f) return null
        return ParsedProfile(preamp, bands)
    }

    /** 将滤波器列表序列化为紧凑字符串用于 SharedPreferences 持久化。 */
    fun encodeBands(bands: List<DspBandSpec>): String =
        bands.joinToString(";") { "${it.type.tag},${it.hz},${it.db},${it.q}" }

    fun decodeBands(raw: String): List<DspBandSpec> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<DspBandSpec>()
        for (item in raw.split(';')) {
            val parts = item.split(',')
            if (parts.size != 4) continue
            val type = when (parts[0]) {
                "PK" -> DspBandType.PEAKING
                "LS" -> DspBandType.LOW_SHELF
                "HS" -> DspBandType.HIGH_SHELF
                else -> continue
            }
            val hz = parts[1].toFloatOrNull() ?: continue
            val db = parts[2].toFloatOrNull() ?: continue
            val q = parts[3].toFloatOrNull() ?: continue
            if (hz in 10f..24000f && db in -24f..24f && q in 0.1f..20f) {
                out += DspBandSpec(hz, db, q, type)
            }
        }
        return out.take(DspConfig.MAX_BANDS)
    }
}
