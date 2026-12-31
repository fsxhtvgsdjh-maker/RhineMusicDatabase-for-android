package rhine.music.database.kotlin.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min

/**
 * 基于 Media3 BaseAudioProcessor 的纯 Kotlin PCM 淡入淡出。
 * 替代原 QtMultimedia 软件音量定时轮询（m_fadeTimer），对 PCM 样本施加平滑余弦包络。
 *
 * 支持 16-bit / 24-bit / 32-bit 整数 PCM 与 32-bit float PCM（均为小端），
 * 其余编码一律返回 [AudioFormat.NOT_SET] 以关闭该处理器。
 */
@UnstableApi
class FadeAudioProcessor : BaseAudioProcessor() {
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

    fun resetGain() {
        synchronized(lock) {
            gain = 1.0f
            startGain = 1.0f
            targetGain = 1.0f
            rampSamplesTotal = 0L
            rampSamplesDone = 0L
        }
    }

    internal fun currentGainForTest(): Float = synchronized(lock) { gain }

    override fun onFlush() {
        synchronized(lock) {
            // 仅清理残留的淡出静音态，避免破坏 dispatchPlay 在 prepare 前刚触发的淡入包络。
            if (targetGain < 1.0f) {
                gain = 1.0f
                startGain = 1.0f
                targetGain = 1.0f
                rampSamplesTotal = 0L
                rampSamplesDone = 0L
            }
        }
    }

    override fun onReset() {
        resetGain()
    }

    override fun onConfigure(inputFormat: AudioFormat): AudioFormat {
        return if (inputFormat.encoding in SUPPORTED_ENCODINGS) {
            inputFormat
        } else {
            AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outBuffer = replaceOutputBuffer(remaining)
        synchronized(lock) {
            // 稳态（没有淡变在跑、目标增益 1.0）时逐样本乘 1 是恒等运算，
            // 整块拷贝即可，省掉实时音频线程上的无用乘取钳。
            if (rampSamplesDone >= rampSamplesTotal && targetGain == 1.0f) {
                gain = 1.0f
                outBuffer.put(inputBuffer)
            } else {
                applyGain(inputBuffer, outBuffer, remaining)
            }
        }
        outBuffer.flip()
    }

    private fun applyGain(inputBuffer: ByteBuffer, outBuffer: ByteBuffer, remaining: Int) {
        val encoding = inputAudioFormat.encoding
        val channels = maxOf(1, inputAudioFormat.channelCount)
        val frameBytes = channels * bytesPerSample(encoding)
        val frameCount = remaining / frameBytes
        for (f in 0 until frameCount) {
            val frameGain = nextFrameGain()
            for (ch in 0 until channels) {
                when (encoding) {
                    C.ENCODING_PCM_16BIT -> {
                        val raw = readShortLe(inputBuffer)
                        val scaled = (raw * frameGain).toInt().coerceIn(SHORT_MIN, SHORT_MAX)
                        writeShortLe(outBuffer, scaled)
                    }

                    C.ENCODING_PCM_24BIT -> {
                        val raw = readInt24Le(inputBuffer)
                        val scaled = (raw.toDouble() * frameGain).toInt().coerceIn(INT24_MIN, INT24_MAX)
                        writeInt24Le(outBuffer, scaled)
                    }

                    C.ENCODING_PCM_32BIT -> {
                        val raw = readIntLe(inputBuffer)
                        val scaled = (raw.toDouble() * frameGain).toInt()
                        writeIntLe(outBuffer, scaled)
                    }

                    C.ENCODING_PCM_FLOAT -> {
                        val raw = Float.fromBits(readIntLe(inputBuffer))
                        writeIntLe(outBuffer, (raw * frameGain).toRawBits())
                    }

                    else -> outBuffer.put(inputBuffer.get())
                }
            }
        }
        while (inputBuffer.hasRemaining()) {
            outBuffer.put(inputBuffer.get())
        }
    }

    /** 半余弦平滑曲线避免瞬态爆音。 */
    private fun nextFrameGain(): Float {
        return if (rampSamplesDone < rampSamplesTotal) {
            val t = min(1.0, (++rampSamplesDone).toDouble() / rampSamplesTotal.toDouble())
            val eased = (0.5 - 0.5 * cos(PI * t)).toFloat()
            gain = startGain + (targetGain - startGain) * eased
            gain
        } else {
            gain = targetGain
            gain
        }
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT -> 4
        C.ENCODING_PCM_FLOAT -> 4
        else -> 1
    }

    private fun readShortLe(buffer: ByteBuffer): Int {
        val b0 = buffer.get().toInt() and 0xFF
        val b1 = buffer.get().toInt() and 0xFF
        val value = (b1 shl 8) or b0
        return if (value and 0x8000 != 0) value - 0x10000 else value
    }

    private fun writeShortLe(buffer: ByteBuffer, value: Int) {
        buffer.put((value and 0xFF).toByte())
        buffer.put(((value shr 8) and 0xFF).toByte())
    }

    private fun readInt24Le(buffer: ByteBuffer): Int {
        val b0 = buffer.get().toInt() and 0xFF
        val b1 = buffer.get().toInt() and 0xFF
        val b2 = buffer.get().toInt() and 0xFF
        val value = (b2 shl 16) or (b1 shl 8) or b0
        return if (value and 0x800000 != 0) value - 0x1000000 else value
    }

    private fun writeInt24Le(buffer: ByteBuffer, value: Int) {
        buffer.put((value and 0xFF).toByte())
        buffer.put(((value shr 8) and 0xFF).toByte())
        buffer.put(((value shr 16) and 0xFF).toByte())
    }

    private fun readIntLe(buffer: ByteBuffer): Int {
        val b0 = buffer.get().toInt() and 0xFF
        val b1 = buffer.get().toInt() and 0xFF
        val b2 = buffer.get().toInt() and 0xFF
        val b3 = buffer.get().toInt() and 0xFF
        return (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
    }

    private fun writeIntLe(buffer: ByteBuffer, value: Int) {
        buffer.put((value and 0xFF).toByte())
        buffer.put(((value shr 8) and 0xFF).toByte())
        buffer.put(((value shr 16) and 0xFF).toByte())
        buffer.put(((value shr 24) and 0xFF).toByte())
    }

    private companion object {
        val SUPPORTED_ENCODINGS = intArrayOf(
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT,
        )
        const val SHORT_MIN = -32768
        const val SHORT_MAX = 32767
        const val INT24_MIN = -8388608
        const val INT24_MAX = 8388607
    }
}
