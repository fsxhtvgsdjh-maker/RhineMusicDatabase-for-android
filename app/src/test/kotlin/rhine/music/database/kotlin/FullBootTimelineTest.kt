package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.AudioEngineMode
import rhine.music.database.kotlin.protocol.BootAnimationStyle
import rhine.music.database.kotlin.ui.FullBootTimeline
import java.io.File

class FullBootTimelineTest {

    private fun loadRealTimeline(): FullBootTimeline {
        val candidates = listOf(
            File("../output/android-resources/boot-tracks.json"),
            File("output/android-resources/boot-tracks.json"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("boot-tracks.json not found from cwd=${File(".").absolutePath}")
        return FullBootTimeline.fromJson(file.readText(Charsets.UTF_8))
    }

    @Test
    fun realBootTracksSpanAllFiveActsAndClampAtEnd() {
        val timeline = loadRealTimeline()
        assertEquals(21.92, FullBootTimeline.DURATION, 1e-6)
        assertEquals(21.16, FullBootTimeline.REVEAL_START, 1e-6)

        val actAccess = timeline.sample(2.5) // source time 7.5s, frame 187 >= 170
        assertEquals("access", actAccess.step)
        assertTrue(actAccess.accessOpacity > 0.0 && actAccess.access.isNotEmpty())

        val actLogo = timeline.sample(5.0) // source time 10.0s
        assertEquals("logo", actLogo.step)

        val actAuth = timeline.sample(8.0) // source time 13.0s
        assertEquals("auth", actAuth.step)

        val actScan = timeline.sample(16.0) // source time 21.0s
        assertEquals("scan", actScan.step)
        assertTrue(actScan.scanVisible)

        val actWelcome = timeline.sample(19.5) // source time 24.5s
        assertEquals("welcome", actWelcome.step)
        assertTrue(actWelcome.welcomeVisible)

        val end = timeline.sample(FullBootTimeline.DURATION + 2.0)
        assertEquals(FullBootTimeline.DURATION, end.elapsed, 1e-6)
    }

    @Test
    fun defaultsMatchUserRequirements() {
        assertEquals(BootAnimationStyle.FULL, BootAnimationStyle.fromId(null))
        assertEquals(BootAnimationStyle.SHORT, BootAnimationStyle.fromId("short"))
        assertEquals(AudioEngineMode.DEFAULT, AudioEngineMode.fromId(null))
        assertEquals(AudioEngineMode.RHINE_DSP, AudioEngineMode.fromId("rhine_dsp"))
    }
}
