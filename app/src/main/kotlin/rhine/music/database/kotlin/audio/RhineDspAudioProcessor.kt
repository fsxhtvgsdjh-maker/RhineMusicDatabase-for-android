package rhine.music.database.kotlin.audio

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 上游 `v2.3.25` Rhine DSP / Flick DSP（MIT License, Copyright (c) 2026 Flick Player Contributors）
 * 的纯 Kotlin Media3 [BaseAudioProcessor] 移植。
 *
 * 完整信号链顺序（与 `Qt/audio-dsp/lib.rs` 逐级一致）：
 *   1. RBJ 二阶参数/图形均衡器（含前置增益，至多 31 段，含极点稳定性校验）
 *   2. BS2B 耳机串馈（Off / Default / Crossfeed / CrossfeedEasy）
 *   3. 立体声空间效果（延迟/阻尼/低通滤波/反馈混响 + Mid/Side 宽度 + 左右平衡）
 *   4. 音量增强（100%..200%）
 *   5. 立体声联动动态压缩器 + 即时起控峰值限幅器
 *
 * 未启用引擎、旁路、或没有任何有效效果时直接整块零拷贝透传（无额外 CPU 开销）。
 */
@UnstableApi
class RhineDspAudioProcessor : BaseAudioProcessor() {

    private class PreparedState(
        val config: DspConfig,
        val sampleRate: Int,
        val channels: Int,
        val activeBands: Int,
        val coeffs: Array<FloatArray>, // [band][b0, b1, b2, a1, a2]
        val preampLinear: Float,
        val crossfeedLevel: DspCrossfeedMode,
        val cfA0Lo: Float,
        val cfB1Lo: Float,
        val cfA0Hi: Float,
        val cfA1Hi: Float,
        val cfB1Hi: Float,
        val useRoomFx: Boolean,
        val widthOnly: Boolean,
        val width: Float,
        val balanceLeft: Float,
        val balanceRight: Float,
        val delayFrames: Int,
        val shorterDelayFrames: Int,
        val fxFilterAlpha: Float,
        val fxCrossfeed: Float,
        val fxFeedback: Float,
        val fxDamp: Float,
        val fxMix: Float,
        val boost: Float,
        val compressorEnabled: Boolean,
        val compThresholdDb: Float,
        val compRatio: Float,
        val compMakeupDb: Float,
        val compAttackCoeff: Float,
        val compReleaseCoeff: Float,
        val limiterEnabled: Boolean,
        val limInputLin: Float,
        val limCeilingLin: Float,
        val limReleaseCoeff: Float,
    )

    @Volatile
    private var engineEnabled: Boolean = false

    @Volatile
    private var currentConfig: DspConfig = DspConfig()

    @Volatile
    private var prepared: PreparedState? = null

    /** 最近一次 onConfigure 收到的音频格式（BaseAudioProcessor.inputAudioFormat 要到 flush 后才更新）。 */
    @Volatile
    private var configuredFormat: AudioFormat = AudioFormat.NOT_SET

    @Volatile
    private var formatUnsupported: Boolean = false

    @Volatile
    private var lastFormatSummary: String = ""

    private val _stats = MutableStateFlow(DspStatsSnapshot())
    val stats: StateFlow<DspStatsSnapshot> = _stats

    private val stateLock = Any()

    // 音频线程独占滤波/延迟/动态历史状态（通过 stateLock 保护配置切换与跳转复位）。
    private val eqState = Array(2) { Array(DspConfig.MAX_BANDS) { FloatArray(4) } }
    private var cfLoL = 0f
    private var cfLoR = 0f
    private var cfHiL = 0f
    private var cfHiR = 0f
    private var delayL = FloatArray(0)
    private var delayR = FloatArray(0)
    private var writeFrame = 0
    private var fxFilterL = 0f
    private var fxFilterR = 0f
    private var compGainDb = 0f
    private var limGain = 1f

    private var scratchSamples = FloatArray(0)
    private var framesProcessed = 0L
    private var peakAmplitude = 0f
    private var clippingCount = 0L
    private var lastTimeUs = 0.0
    private var maxTimeUs = 0.0
    private var lastStatsPublishNs = 0L

    /** 更新引擎启用状态与参数配置；可在任意线程调用，立即对后续 PCM 块生效。 */
    fun update(enabled: Boolean, config: DspConfig) {
        synchronized(stateLock) {
            val fmt = effectiveFormatLocked()
            val changed = enabled != engineEnabled || config != currentConfig
            val needRebuild = changed || (
                enabled && !config.bypass && config.hasEffects() &&
                    prepared == null && fmt.sampleRate > 0 && fmt.channelCount > 0 && !formatUnsupported
                )
            engineEnabled = enabled
            currentConfig = config
            if (!needRebuild) return
            val sr = fmt.sampleRate
            val ch = fmt.channelCount
            if (sr > 0 && ch > 0 && !formatUnsupported) {
                prepared = buildPreparedState(enabled, config, sr, ch)
                ensureDelayBuffers(prepared)
                if (prepared == null) resetHistoryLocked()
                resetStatsLocked(enabled, config, prepared)
                runCatching {
                    Log.i(
                        "RhineDsp",
                        "update enabled=$enabled active=${prepared != null} fmt=${sr}Hz/${ch}ch bands=${prepared?.activeBands ?: 0} summary=${config.summary()}",
                    )
                }
            } else {
                prepared = null
                _stats.value = DspStatsSnapshot(
                    enabled = enabled,
                    active = false,
                    bypass = !enabled || config.bypass,
                    sampleRateHz = sr.coerceAtLeast(0),
                    channels = ch.coerceAtLeast(0),
                    preampDb = config.effectivePreampDb,
                    tuning432 = enabled && !config.bypass && config.tuning432,
                    formatUnsupported = formatUnsupported,
                    formatSummary = lastFormatSummary,
                )
            }
        }
    }

    private fun effectiveFormatLocked(): AudioFormat =
        if (inputAudioFormat.sampleRate > 0 && inputAudioFormat.channelCount > 0) {
            inputAudioFormat
        } else {
            configuredFormat
        }

    private fun describeFormat(format: AudioFormat): String {
        val enc = when (format.encoding) {
            C.ENCODING_PCM_16BIT -> "PCM16"
            C.ENCODING_PCM_24BIT -> "PCM24"
            C.ENCODING_PCM_32BIT -> "PCM32"
            C.ENCODING_PCM_FLOAT -> "FLOAT"
            else -> "enc=${format.encoding}"
        }
        return "${format.sampleRate}Hz/${format.channelCount}ch/$enc"
    }

    /** 跳转时仅清滤波历史，不重建配置（对齐上游 `rhine_dsp_reset`）。 */
    fun resetHistory() {
        synchronized(stateLock) {
            resetHistoryLocked()
        }
    }

    override fun onConfigure(inputFormat: AudioFormat): AudioFormat {
        val summary = describeFormat(inputFormat)
        val supported = inputFormat.encoding in SUPPORTED_ENCODINGS &&
            inputFormat.channelCount in 1..2 &&
            inputFormat.sampleRate in 8000..384000
        synchronized(stateLock) {
            configuredFormat = inputFormat
            lastFormatSummary = summary
            formatUnsupported = !supported
            if (!supported) {
                prepared = null
                resetStatsLocked(engineEnabled, currentConfig, null)
                runCatching { Log.w("RhineDsp", "unsupported format bypassed: $summary") }
                return AudioFormat.NOT_SET
            }
            prepared = buildPreparedState(engineEnabled, currentConfig, inputFormat.sampleRate, inputFormat.channelCount)
            ensureDelayBuffers(prepared)
            resetHistoryLocked()
            resetStatsLocked(engineEnabled, currentConfig, prepared)
            runCatching {
                Log.i(
                    "RhineDsp",
                    "configured $summary enabled=$engineEnabled active=${prepared != null} bands=${prepared?.activeBands ?: 0}",
                )
            }
        }
        return inputFormat
    }

    override fun onFlush() {
        synchronized(stateLock) {
            resetHistoryLocked()
            if (prepared == null && engineEnabled && !currentConfig.bypass && !formatUnsupported) {
                val fmt = effectiveFormatLocked()
                if (fmt.sampleRate > 0 && fmt.channelCount > 0) {
                    prepared = buildPreparedState(engineEnabled, currentConfig, fmt.sampleRate, fmt.channelCount)
                    ensureDelayBuffers(prepared)
                    resetStatsLocked(engineEnabled, currentConfig, prepared)
                }
            }
        }
    }

    override fun onReset() {
        synchronized(stateLock) {
            resetHistoryLocked()
            delayL = FloatArray(0)
            delayR = FloatArray(0)
            scratchSamples = FloatArray(0)
            configuredFormat = AudioFormat.NOT_SET
            formatUnsupported = false
            lastFormatSummary = ""
            prepared = null
            resetStatsLocked(engineEnabled, currentConfig, null)
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val outBuffer = replaceOutputBuffer(remaining)

        val activeState: PreparedState?
        synchronized(stateLock) {
            activeState = prepared
            if (activeState == null) {
                outBuffer.put(inputBuffer)
                outBuffer.flip()
                return
            }
            val startNs = System.nanoTime()
            val encoding = inputAudioFormat.encoding
            val channels = activeState.channels
            val bytesPerSample = bytesPerSample(encoding)
            val totalSamples = remaining / bytesPerSample
            val frames = totalSamples / channels
            if (frames <= 0) {
                outBuffer.put(inputBuffer)
                outBuffer.flip()
                return
            }
            if (scratchSamples.size < frames * channels) {
                scratchSamples = FloatArray(max(frames * channels, scratchSamples.size * 2))
            }
            decodeToFloat(inputBuffer, scratchSamples, frames * channels, encoding)
            processInterleaved(activeState, scratchSamples, frames)

            var blockPeak = 0f
            var blockClip = 0L
            val count = frames * channels
            for (i in 0 until count) {
                val lv = abs(scratchSamples[i])
                if (lv > blockPeak) blockPeak = lv
                if (lv >= 1.0f) blockClip++
            }
            encodeFromFloat(scratchSamples, outBuffer, count, encoding)
            while (inputBuffer.hasRemaining()) outBuffer.put(inputBuffer.get())

            val elapsedUs = (System.nanoTime() - startNs) / 1000.0
            framesProcessed += frames
            if (blockPeak > peakAmplitude) peakAmplitude = blockPeak
            clippingCount += blockClip
            lastTimeUs = elapsedUs
            if (elapsedUs > maxTimeUs) maxTimeUs = elapsedUs
            val nowNs = System.nanoTime()
            if (nowNs - lastStatsPublishNs >= STATS_PUBLISH_INTERVAL_NS) {
                lastStatsPublishNs = nowNs
                _stats.value = DspStatsSnapshot(
                    enabled = true,
                    active = true,
                    bypass = false,
                    sampleRateHz = activeState.sampleRate,
                    channels = activeState.channels,
                    activeBands = activeState.activeBands,
                    preampDb = activeState.config.effectivePreampDb,
                    peakAmplitude = peakAmplitude,
                    clippingCount = clippingCount,
                    framesProcessed = framesProcessed,
                    lastTimeUs = lastTimeUs,
                    maxTimeUs = maxTimeUs,
                    tuning432 = activeState.config.tuning432,
                    formatUnsupported = false,
                    formatSummary = lastFormatSummary,
                )
            }
        }
        outBuffer.flip()
    }

    /** 离线单测入口：直接就地处理交错 Float32 PCM。 */
    internal fun processFloatForTest(samples: FloatArray, frames: Int, sampleRate: Int, channels: Int, config: DspConfig) {
        synchronized(stateLock) {
            val state = buildPreparedState(true, config, sampleRate, channels) ?: return
            if (prepared?.sampleRate != sampleRate || prepared?.channels != channels || prepared?.config != config) {
                prepared = state
                ensureDelayBuffers(state)
                resetHistoryLocked()
            }
            processInterleaved(state, samples, frames)
        }
    }

    private fun processInterleaved(s: PreparedState, pcm: FloatArray, frames: Int) {
        val channels = s.channels
        val count = frames * channels

        // 1. RBJ 二阶参数/图形均衡器 + 前置增益
        if (s.activeBands > 0 || abs(s.preampLinear - 1f) > 1e-6f) {
            val gain = s.preampLinear
            val active = s.activeBands
            val coeffs = s.coeffs
            for (f in 0 until frames) {
                val base = f * channels
                for (ch in 0 until channels) {
                    var x = pcm[base + ch] * gain
                    val chState = eqState[ch]
                    for (b in 0 until active) {
                        val c = coeffs[b]
                        val st = chState[b]
                        val y = c[0] * x + c[1] * st[0] + c[2] * st[1] - c[3] * st[2] - c[4] * st[3]
                        st[1] = st[0]
                        st[0] = x
                        st[3] = st[2]
                        st[2] = y
                        x = y
                    }
                    pcm[base + ch] = x
                }
            }
        }

        // 2. BS2B 耳机串馈
        if (channels == 2 && s.crossfeedLevel != DspCrossfeedMode.OFF) {
            val a0Lo = s.cfA0Lo
            val b1Lo = s.cfB1Lo
            val a0Hi = s.cfA0Hi
            val a1Hi = s.cfA1Hi
            val b1Hi = s.cfB1Hi
            var loL = cfLoL
            var loR = cfLoR
            var hiL = cfHiL
            var hiR = cfHiR
            for (f in 0 until frames) {
                val i = f * 2
                val l = pcm[i]
                val r = pcm[i + 1]
                val lLo = a0Lo * l + loL
                loL = b1Lo * lLo
                val lHi = a0Hi * l + hiL
                hiL = a1Hi * l + b1Hi * lHi
                val rLo = a0Lo * r + loR
                loR = b1Lo * rLo
                val rHi = a0Hi * r + hiR
                hiR = a1Hi * r + b1Hi * rHi
                pcm[i] = lHi + rLo
                pcm[i + 1] = rHi + lLo
            }
            cfLoL = loL
            cfLoR = loR
            cfHiL = hiL
            cfHiR = hiR
        }

        // 3. 立体声空间效果 / 仅宽度调整
        if (channels == 2 && s.useRoomFx && delayL.size >= 2) {
            val delayLen = delayL.size
            val dFrames = s.delayFrames.coerceIn(1, delayLen - 1)
            val sFrames = s.shorterDelayFrames.coerceIn(1, delayLen - 1)
            val alpha = s.fxFilterAlpha
            val cf = s.fxCrossfeed
            val fb = s.fxFeedback
            val damp = s.fxDamp
            val mix = s.fxMix
            val width = s.width
            val balL = s.balanceLeft
            val balR = s.balanceRight
            for (f in 0 until frames) {
                val i = f * 2
                val dryL = pcm[i]
                val dryR = pcm[i + 1]
                var readP = writeFrame - dFrames
                if (readP < 0) readP += delayLen
                var readS = writeFrame - sFrames
                if (readS < 0) readS += delayLen
                val rawWetL = delayL[readP] + delayR[readS] * cf
                val rawWetR = delayR[readP] + delayL[readS] * cf
                fxFilterL += alpha * (rawWetL - fxFilterL)
                fxFilterR += alpha * (rawWetR - fxFilterR)
                val wetL = rawWetL * (1f - damp) + fxFilterL * damp
                val wetR = rawWetR * (1f - damp) + fxFilterR * damp
                delayL[writeFrame] = (dryL + (wetL + wetR * cf) * fb).coerceIn(-1.5f, 1.5f)
                delayR[writeFrame] = (dryR + (wetR + wetL * cf) * fb).coerceIn(-1.5f, 1.5f)
                writeFrame++
                if (writeFrame == delayLen) writeFrame = 0

                var outL = dryL * (1f - mix) + wetL * mix
                var outR = dryR * (1f - mix) + wetR * mix
                val mid = 0.5f * (outL + outR)
                val side = 0.5f * (outL - outR) * width
                outL = (mid + side) * balL
                outR = (mid - side) * balR
                pcm[i] = outL
                pcm[i + 1] = outR
            }
        } else if (channels == 2 && s.widthOnly) {
            val width = s.width
            for (f in 0 until frames) {
                val i = f * 2
                val mid = 0.5f * (pcm[i] + pcm[i + 1])
                val side = 0.5f * (pcm[i] - pcm[i + 1]) * width
                pcm[i] = mid + side
                pcm[i + 1] = mid - side
            }
        }

        // 4. 音量增强（100%..200%）
        if (s.boost != 1f) {
            val boost = s.boost
            for (i in 0 until count) {
                pcm[i] *= boost
            }
        }

        // 5. 立体声联动动态压缩 + 即时起控峰值限幅器
        if (s.compressorEnabled || s.limiterEnabled) {
            for (f in 0 until frames) {
                val base = f * channels
                if (s.compressorEnabled) {
                    var peak = 0f
                    for (ch in 0 until channels) {
                        val lv = abs(pcm[base + ch])
                        if (lv > peak) peak = lv
                    }
                    val desiredDb = if (peak <= DYNAMICS_EPS) {
                        s.compMakeupDb
                    } else {
                        val inputDb = 20f * log10(peak.coerceAtLeast(DYNAMICS_EPS))
                        if (inputDb <= s.compThresholdDb) {
                            s.compMakeupDb
                        } else {
                            val compressedDb = s.compThresholdDb + (inputDb - s.compThresholdDb) / s.compRatio
                            s.compMakeupDb + (compressedDb - inputDb)
                        }
                    }
                    val coeff = if (desiredDb < compGainDb) s.compAttackCoeff else s.compReleaseCoeff
                    compGainDb = coeff * compGainDb + (1f - coeff) * desiredDb
                    val g = dbToLinear(compGainDb)
                    for (ch in 0 until channels) pcm[base + ch] *= g
                }
                if (s.limiterEnabled) {
                    var peak = 0f
                    for (ch in 0 until channels) {
                        val lv = abs(pcm[base + ch] * s.limInputLin)
                        if (lv > peak) peak = lv
                    }
                    val desired = if (peak > s.limCeilingLin && peak > DYNAMICS_EPS) {
                        s.limCeilingLin / peak
                    } else {
                        1f
                    }
                    // 即时衰减，防止首帧越过上限。
                    limGain = if (desired < limGain) desired else s.limReleaseCoeff * limGain + (1f - s.limReleaseCoeff) * desired
                    val g = s.limInputLin * limGain
                    for (ch in 0 until channels) {
                        pcm[base + ch] = (pcm[base + ch] * g).coerceIn(-1f, 1f)
                    }
                }
            }
        }
    }

    private fun buildPreparedState(enabled: Boolean, config: DspConfig, sampleRate: Int, channels: Int): PreparedState? {
        if (!enabled || config.bypass || channels !in 1..2 || sampleRate !in 8000..384000) return null
        val nyquist = sampleRate * 0.5f
        val validBands = config.buildBands().filter { it.hz < nyquist && it.db != 0f }
        val preampDb = config.effectivePreampDb
        val boost = config.effectiveBoost
        val width = config.effectiveWidth
        val roomMix = config.effectiveRoomMix
        val balance = config.effectiveBalance
        val stereoActive = channels == 2 && (balance != 0f || width != 1f || roomMix > 0f || config.crossfeed != DspCrossfeedMode.OFF)
        if (validBands.isEmpty() && preampDb == 0f && boost == 1f && !stereoActive && !config.compressor && !config.effectiveLimiter) {
            return null
        }
        val stableCoeffs = ArrayList<FloatArray>(validBands.size)
        for (band in validBands) {
            val c = computeBiquadCoeffs(band, sampleRate.toFloat())
            val a1 = c[3].toDouble()
            val a2 = c[4].toDouble()
            // 按最终 Float32 系数校验二阶滤波器极点，单段不稳定时仅跳过该段，避免整条 DSP 链路失效。
            if (abs(a2) < 1.0 && abs(a1) < 1.0 + a2) {
                stableCoeffs += c
            }
        }
        val coeffs = stableCoeffs.toTypedArray()

        val (fcLo, fcHi, gLo, gHi) = crossfeedPreset(config.crossfeed)
        val cfG = 1f / (1f - gHi + gLo)
        val cfB1Lo = exp((-2.0 * PI * fcLo / sampleRate).toFloat())
        val cfA0Lo = gLo * (1f - cfB1Lo) * cfG
        val cfB1Hi = exp((-2.0 * PI * fcHi / sampleRate).toFloat())
        val cfA0Hi = (1f - gHi * (1f - cfB1Hi)) * cfG
        val cfA1Hi = -cfB1Hi * cfG

        val useRoomFx = channels == 2 && (roomMix > 0f || balance != 0f)
        val widthOnly = channels == 2 && !useRoomFx && width != 1f
        val tempo = config.tempo.coerceIn(0.5f, 2f)
        val delayMs = config.effectiveDelayMs
        val size = config.roomSize.coerceIn(0f, 1f)
        val delayFrames = ((delayMs / tempo / 1000f) * sampleRate).roundToInt().coerceAtLeast(1)
        val spreadFrames = (delayFrames * (0.1f + size * 0.35f)).roundToInt().coerceIn(1, delayFrames)
        val shorterDelay = (delayFrames - spreadFrames).coerceAtLeast(1)
        val fxCrossfeed = 0.12f + size * 0.58f
        val fxBound = 0.95f / ((1f + fxCrossfeed) * (1f + fxCrossfeed))
        val fxDamp = config.damp.coerceIn(0f, 1f)
        val fxFeedback = min(config.effectiveFeedback * (1f - fxDamp * 0.25f), fxBound)
        val fxFilterAlpha = (1.0 - exp(-2.0 * PI * config.effectiveFilterHz / sampleRate)).toFloat().coerceIn(0f, 1f)
        val (balL, balR) = balanceGains(balance)

        return PreparedState(
            config = config,
            sampleRate = sampleRate,
            channels = channels,
            activeBands = coeffs.size,
            coeffs = coeffs,
            preampLinear = dbToLinear(preampDb),
            crossfeedLevel = config.crossfeed,
            cfA0Lo = cfA0Lo,
            cfB1Lo = cfB1Lo,
            cfA0Hi = cfA0Hi,
            cfA1Hi = cfA1Hi,
            cfB1Hi = cfB1Hi,
            useRoomFx = useRoomFx,
            widthOnly = widthOnly,
            width = width,
            balanceLeft = balL,
            balanceRight = balR,
            delayFrames = delayFrames,
            shorterDelayFrames = shorterDelay,
            fxFilterAlpha = fxFilterAlpha,
            fxCrossfeed = fxCrossfeed,
            fxFeedback = fxFeedback,
            fxDamp = fxDamp,
            fxMix = roomMix,
            boost = boost,
            compressorEnabled = config.compressor,
            compThresholdDb = config.thresholdDb.coerceIn(-36f, 0f),
            compRatio = config.ratio.coerceIn(1f, 12f),
            compMakeupDb = config.makeupDb.coerceIn(-20f, 20f),
            compAttackCoeff = timeToCoeff(config.attackMs.coerceIn(1f, 100f), sampleRate),
            compReleaseCoeff = timeToCoeff(config.releaseMs.coerceIn(20f, 500f), sampleRate),
            limiterEnabled = config.effectiveLimiter,
            limInputLin = dbToLinear(config.inputDb.coerceIn(0f, 12f)),
            limCeilingLin = dbToLinear(config.ceilingDb.coerceIn(-12f, -0.1f)),
            limReleaseCoeff = timeToCoeff(config.recoveryMs.coerceIn(20f, 300f), sampleRate),
        )
    }

    private fun ensureDelayBuffers(state: PreparedState?) {
        if (state == null || !state.useRoomFx) return
        val cap = max(1, ceil(1.6 * state.sampleRate).toInt()) + 2
        if (delayL.size != cap) {
            delayL = FloatArray(cap)
            delayR = FloatArray(cap)
            writeFrame = 0
        }
    }

    private fun resetHistoryLocked() {
        for (ch in 0 until 2) {
            for (b in 0 until DspConfig.MAX_BANDS) {
                eqState[ch][b].fill(0f)
            }
        }
        cfLoL = 0f
        cfLoR = 0f
        cfHiL = 0f
        cfHiR = 0f
        delayL.fill(0f)
        delayR.fill(0f)
        writeFrame = 0
        fxFilterL = 0f
        fxFilterR = 0f
        compGainDb = 0f
        limGain = 1f
    }

    private fun resetStatsLocked(enabled: Boolean, config: DspConfig, state: PreparedState?) {
        framesProcessed = 0L
        peakAmplitude = 0f
        clippingCount = 0L
        lastTimeUs = 0.0
        maxTimeUs = 0.0
        lastStatsPublishNs = 0L
        val fmt = effectiveFormatLocked()
        _stats.value = DspStatsSnapshot(
            enabled = enabled,
            active = state != null,
            bypass = !enabled || config.bypass,
            sampleRateHz = state?.sampleRate ?: fmt.sampleRate.coerceAtLeast(0),
            channels = state?.channels ?: fmt.channelCount.coerceAtLeast(0),
            activeBands = state?.activeBands ?: 0,
            preampDb = config.effectivePreampDb,
            tuning432 = enabled && !config.bypass && config.tuning432,
            formatUnsupported = formatUnsupported,
            formatSummary = lastFormatSummary,
        )
    }

    private fun decodeToFloat(input: ByteBuffer, dst: FloatArray, count: Int, encoding: Int) {
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                for (i in 0 until count) {
                    val b0 = input.get().toInt() and 0xFF
                    val b1 = input.get().toInt() and 0xFF
                    var v = (b1 shl 8) or b0
                    if (v and 0x8000 != 0) v -= 0x10000
                    dst[i] = v / 32768f
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until count) {
                    val b0 = input.get().toInt() and 0xFF
                    val b1 = input.get().toInt() and 0xFF
                    val b2 = input.get().toInt() and 0xFF
                    var v = (b2 shl 16) or (b1 shl 8) or b0
                    if (v and 0x800000 != 0) v -= 0x1000000
                    dst[i] = v / 8388608f
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (i in 0 until count) {
                    val b0 = input.get().toInt() and 0xFF
                    val b1 = input.get().toInt() and 0xFF
                    val b2 = input.get().toInt() and 0xFF
                    val b3 = input.get().toInt() and 0xFF
                    val v = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                    dst[i] = (v.toDouble() / 2147483648.0).toFloat()
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (i in 0 until count) {
                    val b0 = input.get().toInt() and 0xFF
                    val b1 = input.get().toInt() and 0xFF
                    val b2 = input.get().toInt() and 0xFF
                    val b3 = input.get().toInt() and 0xFF
                    val bits = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                    dst[i] = Float.fromBits(bits)
                }
            }
        }
    }

    private fun encodeFromFloat(src: FloatArray, output: ByteBuffer, count: Int, encoding: Int) {
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                for (i in 0 until count) {
                    val v = (src[i].coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767)
                    output.put((v and 0xFF).toByte())
                    output.put(((v shr 8) and 0xFF).toByte())
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until count) {
                    val v = (src[i].coerceIn(-1f, 1f) * 8388607f).roundToInt().coerceIn(-8388608, 8388607)
                    output.put((v and 0xFF).toByte())
                    output.put(((v shr 8) and 0xFF).toByte())
                    output.put(((v shr 16) and 0xFF).toByte())
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (i in 0 until count) {
                    val v = (src[i].coerceIn(-1f, 1f).toDouble() * 2147483647.0).toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                    output.put((v and 0xFF).toByte())
                    output.put(((v shr 8) and 0xFF).toByte())
                    output.put(((v shr 16) and 0xFF).toByte())
                    output.put(((v shr 24) and 0xFF).toByte())
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (i in 0 until count) {
                    val bits = src[i].toRawBits()
                    output.put((bits and 0xFF).toByte())
                    output.put(((bits shr 8) and 0xFF).toByte())
                    output.put(((bits shr 16) and 0xFF).toByte())
                    output.put(((bits shr 24) and 0xFF).toByte())
                }
            }
        }
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 1
    }

    companion object {
        private const val DYNAMICS_EPS = 1.0e-6f
        private const val STATS_PUBLISH_INTERVAL_NS = 250_000_000L
        private val SUPPORTED_ENCODINGS = intArrayOf(
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT,
        )

        private fun dbToLinear(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

        private fun timeToCoeff(milliseconds: Float, sampleRate: Int): Float {
            val seconds = milliseconds.coerceAtLeast(0.1f) / 1000f
            return exp((-1.0 / (seconds * sampleRate.toDouble())).toFloat())
        }

        private fun balanceGains(balance: Float): Pair<Float, Float> {
            val b = balance.coerceIn(-1f, 1f)
            return if (b <= 0f) 1f to (1f + b) else (1f - b) to 1f
        }

        private data class CrossfeedPreset(val fcLo: Float, val fcHi: Float, val gLo: Float, val gHi: Float)

        private fun crossfeedPreset(level: DspCrossfeedMode): CrossfeedPreset = when (level) {
            DspCrossfeedMode.STRONG -> CrossfeedPreset(700f, 1021f, 0.53088444f, 0.2501058f)
            DspCrossfeedMode.EASY -> CrossfeedPreset(500f, 689f, 0.3548134f, 0.18716948f)
            else -> CrossfeedPreset(500f, 711f, 0.459727f, 0.22820848f)
        }

        /** RBJ Audio Cookbook normalized biquad coefficients [b0, b1, b2, a1, a2] (a0 = 1). */
        internal fun computeBiquadCoeffs(spec: DspBandSpec, sampleRate: Float): FloatArray {
            val nyq = sampleRate * 0.5f
            val f0 = spec.hz.coerceIn(1f, nyq * 0.99f).toDouble()
            val q = spec.q.coerceIn(0.1f, 20f).toDouble()
            val w0 = 2.0 * PI * f0 / sampleRate.toDouble()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)

            val b0: Double
            val b1: Double
            val b2: Double
            val a0: Double
            val a1: Double
            val a2: Double
            when (spec.type) {
                DspBandType.PEAKING -> {
                    val a = 10.0.pow(spec.db / 40.0)
                    b0 = 1.0 + alpha * a
                    b1 = -2.0 * cosW0
                    b2 = 1.0 - alpha * a
                    a0 = 1.0 + alpha / a
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha / a
                }
                DspBandType.LOW_SHELF -> {
                    val a = 10.0.pow(spec.db / 40.0)
                    val sq = sqrt(a)
                    b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + 2.0 * sq * alpha)
                    b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - 2.0 * sq * alpha)
                    a0 = (a + 1.0) + (a - 1.0) * cosW0 + 2.0 * sq * alpha
                    a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                    a2 = (a + 1.0) + (a - 1.0) * cosW0 - 2.0 * sq * alpha
                }
                DspBandType.HIGH_SHELF -> {
                    val a = 10.0.pow(spec.db / 40.0)
                    val sq = sqrt(a)
                    b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + 2.0 * sq * alpha)
                    b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - 2.0 * sq * alpha)
                    a0 = (a + 1.0) - (a - 1.0) * cosW0 + 2.0 * sq * alpha
                    a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                    a2 = (a + 1.0) - (a - 1.0) * cosW0 - 2.0 * sq * alpha
                }
                DspBandType.LOW_PASS -> {
                    b0 = (1.0 - cosW0) / 2.0
                    b1 = 1.0 - cosW0
                    b2 = (1.0 - cosW0) / 2.0
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha
                }
                DspBandType.HIGH_PASS -> {
                    b0 = (1.0 + cosW0) / 2.0
                    b1 = -(1.0 + cosW0)
                    b2 = (1.0 + cosW0) / 2.0
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha
                }
                DspBandType.BAND_PASS -> {
                    b0 = alpha
                    b1 = 0.0
                    b2 = -alpha
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha
                }
                DspBandType.NOTCH -> {
                    b0 = 1.0
                    b1 = -2.0 * cosW0
                    b2 = 1.0
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha
                }
            }
            return floatArrayOf(
                (b0 / a0).toFloat(),
                (b1 / a0).toFloat(),
                (b2 / a0).toFloat(),
                (a1 / a0).toFloat(),
                (a2 / a0).toFloat(),
            )
        }
    }
}
