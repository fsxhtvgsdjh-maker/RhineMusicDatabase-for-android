package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.AnimationSpeed
import rhine.music.database.kotlin.protocol.BootAnimationStyle
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.protocol.ThemeMode

class SettingsDefaultsTest {

    @Test
    fun defaultsUseSensibleCrossPlatformValues() {
        val defaults = RhineAppSettings()
        assertEquals(ThemeMode.SYSTEM, defaults.themeMode)
        assertFalse(defaults.isDark)
        assertEquals(0, defaults.archiveMaskPercent)
        assertEquals(1.0f, defaults.animationSpeed, 0.0001f)
        assertEquals(0.5f, defaults.cdRotationSpeed, 0.0001f)
        assertEquals(100, defaults.cdBreathingAmplitudePercent)
        assertTrue(defaults.archiveTrackLoop)
        assertEquals(176, defaults.archiveTrackListHeightDp)
        assertFalse(defaults.autoCollectionOverview)
        // 用户锁定的默认项保持不变
        assertFalse(defaults.alternateSource)
        assertTrue(defaults.startupAnimation)
        assertEquals(BootAnimationStyle.FULL, defaults.bootAnimationStyle)
        assertTrue(defaults.autoRotate)
        assertEquals(CdDetailScope.EXTENDED, defaults.cdDetailScope)
        assertTrue(defaults.discRotation)
        assertTrue(defaults.lyricsTranslation)
        assertTrue(defaults.lyricsWordHighlight)
    }

    @Test
    fun restoredDefaultsPreservesVolumeAndAccountFields() {
        val custom = RhineAppSettings(
            volume = 0.42f,
            archiveMaskPercent = 70,
            themeMode = ThemeMode.DARK,
            animationSpeed = 3.25f,
            cdRotationSpeed = 2.0f,
            cdBreathingAmplitudePercent = 240,
            archiveTrackLoop = false,
            archiveTrackListHeightDp = 310,
            autoCollectionOverview = true,
            hiddenArchiveCollections = setOf("netease:pl:123"),
        )
        val restored = custom.restoredDefaults()
        assertEquals(0.42f, restored.volume, 0.0001f)
        assertEquals(0, restored.archiveMaskPercent)
        assertEquals(ThemeMode.SYSTEM, restored.themeMode)
        assertEquals(1.0f, restored.animationSpeed, 0.0001f)
        assertEquals(0.5f, restored.cdRotationSpeed, 0.0001f)
        assertEquals(100, restored.cdBreathingAmplitudePercent)
        assertTrue(restored.archiveTrackLoop)
        assertEquals(176, restored.archiveTrackListHeightDp)
        assertFalse(restored.autoCollectionOverview)
        assertEquals(setOf("netease:pl:123"), restored.hiddenArchiveCollections)
        assertTrue(restored.autoPerformanceTuned)
    }

    @Test
    fun archiveTrackListHeightClampsToScreenAndBounds() {
        assertEquals(88, RhineAppSettings.clampArchiveTrackListHeightDp(20f))
        assertEquals(176, RhineAppSettings.clampArchiveTrackListHeightDp(176f))
        assertEquals(460, RhineAppSettings.clampArchiveTrackListHeightDp(600f))
        assertEquals(260, RhineAppSettings.clampArchiveTrackListHeightDp(340f, maxAvailableDp = 260f))
        assertEquals(88, RhineAppSettings.clampArchiveTrackListHeightDp(200f, maxAvailableDp = 60f))
    }

    @Test
    fun cdBreathingAmplitudeHelpersClampAndFormat() {
        assertEquals(0, RhineAppSettings.normalizeCdBreathingAmplitudePercent(0))
        assertEquals(100, RhineAppSettings.normalizeCdBreathingAmplitudePercent(100))
        assertEquals(155, RhineAppSettings.normalizeCdBreathingAmplitudePercent(153))
        assertEquals(300, RhineAppSettings.normalizeCdBreathingAmplitudePercent(350))
        assertEquals("0% · 关闭", RhineAppSettings.formatCdBreathingAmplitudeLabel(0))
        assertEquals("100% · 默认", RhineAppSettings.formatCdBreathingAmplitudeLabel(100))
        assertEquals("200%", RhineAppSettings.formatCdBreathingAmplitudeLabel(200))
        assertEquals(150, RhineAppSettings.cdBreathingAmplitudeFromFraction(0.5f))
        assertEquals(0.5f, RhineAppSettings.cdBreathingAmplitudeToFraction(150), 0.0001f)
    }
}
