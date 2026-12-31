package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.audio.AutoEqParser
import rhine.music.database.kotlin.audio.DspBandType
import rhine.music.database.kotlin.audio.DspConfig
import rhine.music.database.kotlin.audio.DspCrossfeedMode
import rhine.music.database.kotlin.audio.DspEqPreset
import rhine.music.database.kotlin.audio.DspSpaceMode
import rhine.music.database.kotlin.audio.FadeAudioProcessor
import rhine.music.database.kotlin.audio.RhineDspAudioProcessor
import rhine.music.database.kotlin.audio.UiSoundFeedback
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class RhineDspTest {

    private fun sineStereo(freqHz: Double, amp: Float, frames: Int, sampleRate: Int = 48000): FloatArray {
        val out = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * freqHz * i / sampleRate) * amp).toFloat()
            out[i * 2] = s
            out[i * 2 + 1] = s
        }
        return out
    }

    private fun rms(samples: FloatArray, startFrame: Int = 0): Double {
        var sum = 0.0
        val start = startFrame * 2
        val count = samples.size - start
        if (count <= 0) return 0.0
        for (i in start until samples.size) {
            val v = samples[i].toDouble()
            sum += v * v
        }
        return sqrt(sum / count)
    }

    private fun maxAbs(samples: FloatArray): Float {
        var peak = 0f
        for (v in samples) peak = max(peak, abs(v))
        return peak
    }

    @Test
    fun bypassLeavesSamplesUntouched() {
        val proc = RhineDspAudioProcessor()
        val input = sineStereo(440.0, 0.5f, 1024)
        val working = input.copyOf()
        proc.processFloatForTest(
            working,
            frames = 1024,
            sampleRate = 48000,
            channels = 2,
            config = DspConfig(bypass = true, eqPreset = DspEqPreset.BASS, boostPercent = 180),
        )
        for (i in working.indices) {
            assertEquals(input[i], working[i], 0f)
        }
    }

    @Test
    fun bassPresetBoostsLowFrequencyEnergyAndStaysFinite() {
        val proc = RhineDspAudioProcessor()
        val frames = 4096
        val dry = sineStereo(64.0, 0.25f, frames)
        val wet = dry.copyOf()
        proc.processFloatForTest(
            wet,
            frames = frames,
            sampleRate = 48000,
            channels = 2,
            config = DspConfig(eqPreset = DspEqPreset.BASS),
        )
        assertTrue(wet.all { it.isFinite() })
        val dryRms = rms(dry, startFrame = 1024)
        val wetRms = rms(wet, startFrame = 1024)
        assertTrue("Expected bass boost: wet=$wetRms dry=$dryRms", wetRms > dryRms * 1.4)
    }

    @Test
    fun crossfeedTransfersLeftChannelToRightAndKeepsDcUnity() {
        val proc = RhineDspAudioProcessor()
        val frames = 4096
        val buf = FloatArray(frames * 2)
        for (i in 0 until frames) {
            buf[i * 2] = 0.5f
            buf[i * 2 + 1] = 0f
        }
        proc.processFloatForTest(
            buf,
            frames = frames,
            sampleRate = 48000,
            channels = 2,
            config = DspConfig(crossfeed = DspCrossfeedMode.DEFAULT),
        )
        val tailL = buf[(frames - 1) * 2]
        val tailR = buf[(frames - 1) * 2 + 1]
        assertTrue("Right channel should receive crossfed energy: R=$tailR", tailR > 0.05f)
        assertEquals("DC sum should stay close to unity", 0.5f, tailL + tailR, 0.06f)
    }

    @Test
    fun stereoWidthExpandsSideComponent() {
        val proc = RhineDspAudioProcessor()
        val frames = 1024
        val buf = FloatArray(frames * 2)
        for (i in 0 until frames) {
            buf[i * 2] = 0.4f
            buf[i * 2 + 1] = -0.2f
        }
        proc.processFloatForTest(
            buf,
            frames = frames,
            sampleRate = 48000,
            channels = 2,
            config = DspConfig(spaceMode = DspSpaceMode.WIDE),
        )
        val mid = 0.5f * (buf[0] + buf[1])
        val side = 0.5f * (buf[0] - buf[1])
        assertEquals("Mid must stay unchanged", 0.1f, mid, 1e-4f)
        assertEquals("Side must scale by 1.25x", 0.3f * 1.25f, side, 1e-4f)
    }

    @Test
    fun roomFxGeneratesDelayedTailAfterImpulse() {
        val proc = RhineDspAudioProcessor()
        val frames = 4096
        val buf = FloatArray(frames * 2)
        buf[0] = 0.8f
        buf[1] = 0.8f
        proc.processFloatForTest(
            buf,
            frames = frames,
            sampleRate = 48000,
            channels = 2,
            config = DspConfig(spaceMode = DspSpaceMode.ROOM),
        )
        // ROOM delay = 38 ms → ~1824 frames @ 48 kHz
        val tailPeak = maxAbs(buf.copyOfRange(1600 * 2, 2400 * 2))
        assertTrue("Room FX should produce delayed reflections, peak=$tailPeak", tailPeak > 0.01f)
    }

    @Test
    fun limiterClampsHotSignalBelowCeiling() {
        val proc = RhineDspAudioProcessor()
        val ceilingDb = -1.5f
        val ceilingLin = 10.0.pow(ceilingDb / 20.0).toFloat()
        val buf = sineStereo(1000.0, 0.9f, 2048)
        proc.processFloatForTest(
            buf,
            frames = 2048,
            sampleRate = 48000,
            channels = 2,
            config = DspConfig(limiter = true, boostPercent = 200, ceilingDb = ceilingDb),
        )
        val peak = maxAbs(buf)
        assertTrue("Peak $peak must not exceed ceiling $ceilingLin", peak <= ceilingLin + 1e-4f)
    }

    @Test
    fun compressorReducesDynamicPeak() {
        val proc = RhineDspAudioProcessor()
        val dry = sineStereo(440.0, 0.8f, 4096)
        val wet = dry.copyOf()
        proc.processFloatForTest(
            wet,
            frames = 4096,
            sampleRate = 48000,
            channels = 2,
            config = DspConfig(compressor = true, thresholdDb = -20f, ratio = 4f, attackMs = 5f, releaseMs = 100f),
        )
        val dryRms = rms(dry, startFrame = 2048)
        val wetRms = rms(wet, startFrame = 2048)
        assertTrue("Compressor should attenuate hot signal: wet=$wetRms dry=$dryRms", wetRms < dryRms * 0.75)
    }

    @Test
    fun autoEqParserParsesAndRoundTripsBands() {
        val text = """
            Preamp: -4.2 dB
            Filter 1: ON LSC Fc 105 Hz Gain 3.5 dB Q 0.70
            Filter 2: ON PK Fc 1200 Hz Gain -2.0 dB Q 1.40
            Filter 3: OFF PK Fc 3000 Hz Gain 5.0 dB Q 2.00
            Filter 4: ON HSC Fc 9500 Hz Gain 1.5 dB Q 0.71
        """.trimIndent()
        val parsed = AutoEqParser.parse(text)
        assertNotNull(parsed)
        assertEquals(-4.2f, parsed!!.preampDb, 1e-4f)
        assertEquals(3, parsed.bands.size)
        assertEquals(DspBandType.LOW_SHELF, parsed.bands[0].type)
        assertEquals(DspBandType.PEAKING, parsed.bands[1].type)
        assertEquals(DspBandType.HIGH_SHELF, parsed.bands[2].type)

        val encoded = AutoEqParser.encodeBands(parsed.bands)
        val decoded = AutoEqParser.decodeBands(encoded)
        assertEquals(parsed.bands.size, decoded.size)
        assertEquals(parsed.bands[1].hz, decoded[1].hz, 1e-3f)
        assertEquals(parsed.bands[1].db, decoded[1].db, 1e-3f)

        assertNull(AutoEqParser.parse("invalid garbage"))
        assertFalse(DspConfig(eqPreset = DspEqPreset.CUSTOM, autoEqBands = parsed.bands).buildBands().isEmpty())
    }

    @Test
    fun updateAfterConfigureBeforeFlushAndSameConfigAfterResetBothActivateDsp() {
        val proc = RhineDspAudioProcessor()
        val cfg = DspConfig(
            eqPreset = DspEqPreset.VOICE,
            crossfeed = DspCrossfeedMode.DEFAULT,
            spaceMode = DspSpaceMode.WIDE,
            limiter = true,
            tuning432 = true,
        )
        val fmt = androidx.media3.common.audio.AudioProcessor.AudioFormat(
            44100,
            2,
            androidx.media3.common.C.ENCODING_PCM_16BIT,
        )
        // configure 之后、flush 之前就调用 update，仍应基于 configuredFormat 立即激活。
        proc.configure(fmt)
        proc.update(true, cfg)
        assertTrue("configure 后应立即激活 DSP", proc.stats.value.active)
        assertFalse(proc.stats.value.formatUnsupported)

        // flush 正常保持激活。
        proc.flush()
        assertTrue("flush 后应保持激活", proc.stats.value.active)

        // reset 后以相同配置再次 update 不应被 !changed 吞掉。
        proc.reset()
        assertFalse(proc.stats.value.active)
        proc.configure(fmt)
        proc.flush()
        proc.update(true, cfg)
        assertTrue("reset 后重配并调用相同配置 update 必须重新激活 DSP", proc.stats.value.active)
    }

    @Test
    fun startupVoiceProbabilityMatchesUpstream35And35AndFiveEach() {
        val counts = IntArray(9)
        for (bucket in 0 until 100) {
            val idx = UiSoundFeedback.pickStartupVoiceIndex(bucket)
            assertTrue("Voice index out of range: $idx", idx in 1..8)
            counts[idx]++
        }
        assertEquals(35, counts[1])
        assertEquals(35, counts[2])
        for (v in 3..8) {
            assertEquals("Voice $v should have 5% weight", 5, counts[v])
        }
    }

    @Test
    fun dspEffectivePreampCombinesAutoEqAndUserPreampConsistently() {
        val autoEqBands = listOf(
            rhine.music.database.kotlin.audio.DspBandSpec(
                type = DspBandType.PEAKING,
                hz = 1000f,
                db = 2f,
                q = 1f,
            ),
        )
        val off = DspConfig(eqPreset = DspEqPreset.OFF, preampDb = -3)
        assertEquals(-3f, off.effectivePreampDb, 1e-4f)

        val custom = DspConfig(
            eqPreset = DspEqPreset.CUSTOM,
            autoEqBands = autoEqBands,
            autoEqPreampDb = -4.5f,
            preampDb = 2,
        )
        assertEquals(-2.5f, custom.effectivePreampDb, 1e-4f)
    }

    @Test
    fun fadeAudioProcessorFlushRestoresFadeOutOnlyAndPreservesFadeIn() {
        val fade = FadeAudioProcessor()
        val fmt = androidx.media3.common.audio.AudioProcessor.AudioFormat(
            48000,
            2,
            androidx.media3.common.C.ENCODING_PCM_16BIT,
        )
        fade.configure(fmt)
        // Fade-out drives targetGain < 1 -> flush must reset back to unity so fadeDurationMs=0 cannot stay muted.
        fade.triggerFadeOut(100L)
        fade.flush()
        assertEquals(1.0f, fade.currentGainForTest(), 1e-4f)

        // Fade-in starts at gain=0 targeting 1.0 -> flush during prepare() must preserve the ramp start.
        fade.triggerFadeIn(200L)
        fade.flush()
        assertEquals(0.0f, fade.currentGainForTest(), 1e-4f)

        // Explicit resetGain restores unity immediately.
        fade.resetGain()
        assertEquals(1.0f, fade.currentGainForTest(), 1e-4f)
    }
}
