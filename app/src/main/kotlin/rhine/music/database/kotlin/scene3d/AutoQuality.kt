package rhine.music.database.kotlin.scene3d

import rhine.music.database.kotlin.protocol.AaMode

/** 自动画质档位：画面设置中的渲染分辨率与抗锯齿组合。 */
data class AutoQualityPreset(
    val renderScalePercent: Int,
    val aaMode: AaMode,
    val aaScalePercent: Int = 100,
) {
    val label: String get() = "${renderScalePercent}% · ${aaMode.label}"
}

/**
 * 首次启动设备性能检测的档位决策（目标：稳定 60 FPS）。
 *
 * 运行时按候选档位从高到低、关闭垂直同步后实测未封顶帧率；
 * 选择第一档达到 [HEADROOM_FPS] 余量的画质（约 12% 余量，保证 60 帧不掉帧）。
 * 若测速结果全部落在显示刷新率上限附近（说明 eglSwapInterval(0) 仍被系统封顶，
 * 测不出真实余量），则退回按 GPU / 核心数 / 内存估算的 [heuristicPreset]。
 */
object AutoQuality {
    const val TARGET_FPS = 60.0

    /** 接受档位所需的未封顶实测帧率（约 12% 余量，对应帧时间 ≤ ~14.7ms）。 */
    const val HEADROOM_FPS = 68.0

    private const val CAPPED_MIN_FPS = 55.0
    private const val CAPPED_MAX_FPS = 63.5

    /** 候选档位：画质从高到低；全部保持动态分辨率开启（由调用方统一设置）。 */
    val presets: List<AutoQualityPreset> = listOf(
        AutoQualityPreset(100, AaMode.TAA),
        AutoQualityPreset(85, AaMode.TAA),
        AutoQualityPreset(100, AaMode.FXAA),
        AutoQualityPreset(85, AaMode.FXAA),
        AutoQualityPreset(75, AaMode.FXAA),
        AutoQualityPreset(75, AaMode.OFF),
        AutoQualityPreset(60, AaMode.OFF),
        AutoQualityPreset(50, AaMode.OFF),
    )

    fun choose(
        measurements: List<Pair<AutoQualityPreset, Double>>,
        rendererInfo: String,
        cpuCores: Int,
        ramMb: Int,
    ): AutoQualityPreset {
        // 1. 实测达到 60fps 余量的最高画质档。
        measurements.firstOrNull { it.second >= HEADROOM_FPS }?.let { return it.first }
        val measuredSomething = measurements.any { it.second > 0.5 }
        if (!measuredSomething) return heuristicPreset(rendererInfo, cpuCores, ramMb)
        val firstFps = measurements.first().second
        val maxFps = measurements.maxOf { it.second }
        val minFps = measurements.minOf { it.second }
        // 2. 最高档与最低档都停在 ~60 帧附近（差值极小）：说明关闭垂直同步仍被刷新率封顶，
        //    测不出真实余量，改用硬件档位估算。
        if (firstFps in CAPPED_MIN_FPS..CAPPED_MAX_FPS && maxFps - minFps <= 8.0) {
            return heuristicPreset(rendererInfo, cpuCores, ramMb)
        }
        // 3. 设备偏慢：取能达到目标帧率的最低成本档；都达不到则选最省档位。
        return measurements.firstOrNull { it.second >= TARGET_FPS }?.first ?: presets.last()
    }

    /** 无法直接测速（或测速被封顶）时的硬件兜底档位。 */
    fun heuristicPreset(rendererInfo: String, cpuCores: Int, ramMb: Int): AutoQualityPreset {
        val gpu = rendererInfo.lowercase()
        val highGpu = listOf(
            "adreno (tm) 7", "adreno (tm) 8", "adreno 7", "adreno 8",
            "mali-g7", "mali-g8", "immortalis", "xclipse",
        ).any { gpu.contains(it) }
        val lowGpu = listOf(
            "adreno (tm) 3", "adreno (tm) 4", "adreno (tm) 5", "adreno 3", "adreno 4", "adreno 5",
            "mali-4", "mali-t", "mali-400", "mali-450", "powervr sgx", "swiftshader", "llvmpipe",
        ).any { gpu.contains(it) }
        return when {
            lowGpu || cpuCores <= 4 || ramMb in 1..3000 -> AutoQualityPreset(60, AaMode.OFF)
            highGpu && cpuCores >= 8 && ramMb >= 6000 -> AutoQualityPreset(100, AaMode.TAA)
            cpuCores >= 8 && ramMb >= 8000 -> AutoQualityPreset(85, AaMode.TAA)
            else -> AutoQualityPreset(85, AaMode.FXAA)
        }
    }
}
