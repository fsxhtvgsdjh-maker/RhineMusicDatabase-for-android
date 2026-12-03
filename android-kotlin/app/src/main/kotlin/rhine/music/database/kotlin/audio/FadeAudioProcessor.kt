package rhine.music.database.kotlin.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 基于 Media3 BaseAudioProcessor 的纯 Kotlin PCM 淡入淡出与实时响度采集器。
 * 替代原 QtMultimedia 软件音量定时轮询（m_fadeTimer），直接对 16-bit PCM 样本施加平滑余弦包络。
 */
@UnstableApi
class FadeAudioProcessor : BaseAudioProcessor() {
    @Volatile
    var currentRms: Float = 0f
        private set

    private var gain = 1.0f
    private var startGain = 1.0f
    private var targetGain = 1.0f
    private var rampSamplesTotal = 0L
    private var rampSamplesDone = 0L
    private val lock = Any()

    fun triggerFadeIn(durationMs: Long = 260L) {
        synchronized(lock) {
            val sr = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 48000
            startGain = 0f
            gain = 0f
            targetGain = 1f
            rampSamplesTotal = maxOf(1L, sr * durationMs / 1000L)
            rampSamplesDone = 0L
        }
    }

    fun triggerFadeOut(durationMs: Long = 160L) {
        synchronized(lock) {
            val sr = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 48000
            startGain = gain
            targetGain = 0f
            rampSamplesTotal = maxOf(1L, sr * durationMs / 1000L)
            rampSamplesDone = 0L
        }
    }

    override fun onConfigure(inputFormat: AudioFormat): AudioFormat {
        return if (inputFormat.encoding == C.ENCODING_PCM_16BIT) {
            inputFormat
        } else {
            AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outBuffer = replaceOutputBuffer(remaining)
        val channels = maxOf(1, inputAudioFormat.channelCount)
        val frameBytes = channels * 2
        val frameCount = remaining / frameBytes

        var energySum = 0.0
        var sampleCounter = 0

        synchronized(lock) {
            for (f in 0 until frameCount) {
                val frameGain = if (rampSamplesDone < rampSamplesTotal) {
                    val t = min(1.0, (++rampSamplesDone).toDouble() / rampSamplesTotal.toDouble())
                    // 半余弦平滑曲线避免瞬态爆音
                    val eased = (0.5 - 0.5 * cos(PI * t)).toFloat()
                    gain = startGain + (targetGain - startGain) * eased
                    gain
                } else {
                    gain = targetGain
                    gain
                }
                for (ch in 0 until channels) {
                    val raw = inputBuffer.short
                    val scaled = (raw * frameGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    outBuffer.putShort(scaled)
                    val norm = scaled / 32768.0
                    energySum += norm * norm
                    sampleCounter++
                }
            }
            while (inputBuffer.hasRemaining()) {
                outBuffer.put(inputBuffer.get())
            }
        }
        outBuffer.flip()
        if (sampleCounter > 0) {
            currentRms = sqrt(energySum / sampleCounter).toFloat()
        }
    }
}
