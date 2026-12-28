package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.LocalMediaScanner
import java.io.File

class LocalAudioImportTest {
    @Test
    fun sanitizeKeepsLeafNameAndLowercasesExtension() {
        assertEquals("song.mp3", LocalMediaScanner.sanitizeAudioFileName("content/音乐/song.MP3", "audio/mpeg"))
        assertEquals("a_b.flac", LocalMediaScanner.sanitizeAudioFileName("a:b.flac"))
        assertEquals("d", LocalMediaScanner.sanitizeAudioFileName("a/b\\c\\d"))
        assertEquals("a_b_c.flac", LocalMediaScanner.sanitizeAudioFileName("a:b|c.flac"))
    }

    @Test
    fun sanitizeStripsTraversalAndAddsExtensionFromMime() {
        val name = LocalMediaScanner.sanitizeAudioFileName("../../track", "audio/flac")
        assertEquals("track.flac", name)
        assertFalse(name.contains(".."))
        assertFalse(name.contains("/"))
        assertEquals("audio", LocalMediaScanner.sanitizeAudioFileName("..", null))
        assertEquals("track.m4a", LocalMediaScanner.sanitizeAudioFileName("track", "audio/mp4"))
    }

    @Test
    fun sanitizeCapsLongNamesAndKeepsExtension() {
        val name = LocalMediaScanner.sanitizeAudioFileName("x".repeat(300) + ".mp3")
        assertTrue(name.length <= 100)
        assertTrue(name.endsWith(".mp3"))
    }

    @Test
    fun uniqueImportFileAddsCounterBeforeExtension() {
        val dir = File(System.getProperty("java.io.tmpdir"), "rmd-import-test-" + System.nanoTime())
        assertTrue(dir.mkdirs())
        try {
            val first = LocalMediaScanner.uniqueImportFile(dir, "song.mp3")
            first.writeText("a")
            val second = LocalMediaScanner.uniqueImportFile(dir, "song.mp3")
            assertEquals("song (1).mp3", second.name)
            second.writeText("b")
            val third = LocalMediaScanner.uniqueImportFile(dir, "song.mp3")
            assertEquals("song (2).mp3", third.name)
            val noExt = LocalMediaScanner.uniqueImportFile(dir, "song")
            assertEquals("song", noExt.name)
            noExt.writeText("c")
            assertEquals("song (1)", LocalMediaScanner.uniqueImportFile(dir, "song").name)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun importIdIsStableDistinctAndPrefixed() {
        val a = LocalMediaScanner.importIdFor("a.mp3")
        val b = LocalMediaScanner.importIdFor("b.mp3")
        assertTrue(a.startsWith(LocalMediaScanner.IMPORT_ID_PREFIX))
        assertEquals(a, LocalMediaScanner.importIdFor("a.mp3"))
        assertNotEquals(a, b)
        assertEquals(IMPORTED_ID_LENGTH, a.length)
    }

    private companion object {
        // "imp-" 前缀 + SHA-1 前 8 字节的 16 位十六进制
        const val IMPORTED_ID_LENGTH = 4 + 16
    }
}
