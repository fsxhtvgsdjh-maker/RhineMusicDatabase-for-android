package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Test
import rhine.music.database.kotlin.ui.SearchBrowseCategory
import rhine.music.database.kotlin.ui.deduplicateCategoryCovers

class SearchBrowseCategoriesTest {

    @Test
    fun deduplicateCategoryCoversClearsOnlyDuplicateUrls() {
        val raw = listOf(
            SearchBrowseCategory("1", "流行", "POP", 0xFFD48B2FL, "https://example.com/a.jpg"),
            SearchBrowseCategory("2", "摇滚", "ROCK", 0xFFB85A43L, "https://example.com/a.jpg"),
            SearchBrowseCategory("3", "电子", "EDM", 0xFF3E9E89L, "https://example.com/b.jpg"),
            SearchBrowseCategory("4", "古典", "CLS", 0xFF7B6BA8L, ""),
        )
        val result = deduplicateCategoryCovers(raw)
        assertEquals("https://example.com/a.jpg", result[0].coverUrl)
        assertEquals("", result[1].coverUrl)
        assertEquals("https://example.com/b.jpg", result[2].coverUrl)
        assertEquals("", result[3].coverUrl)
    }
}
