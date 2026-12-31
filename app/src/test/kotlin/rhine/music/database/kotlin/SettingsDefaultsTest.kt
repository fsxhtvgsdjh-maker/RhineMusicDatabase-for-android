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
        assertTrue(defaults.archiveTrackLoop)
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
            archiveTrackLoop = false,
            autoCollectionOverview = true,
            hiddenArchiveCollections = setOf("netease:pl:123"),
        )
        val restored = custom.restoredDefaults()
        assertEquals(0.42f, restored.volume, 0.0001f)
        assertEquals(0, restored.archiveMaskPercent)
        assertEquals(ThemeMode.SYSTEM, restored.themeMode)
        assertEquals(1.0f, restored.animationSpeed, 0.0001f)
        assertEquals(0.5f, restored.cdRotationSpeed, 0.0001f)
        assertTrue(restored.archiveTrackLoop)
        assertFalse(restored.autoCollectionOverview)
        assertEquals(setOf("netease:pl:123"), restored.hiddenArchiveCollections)
        assertTrue(restored.autoPerformanceTuned)
    }
}
