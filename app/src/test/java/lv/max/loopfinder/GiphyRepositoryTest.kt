package lv.max.loopfinder

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class GiphyRepositoryTest {
    private val thumbnail = "https://media.example.test/a.gif?keep=1"
    private val original = "https://media.example.test/b.gif?keep=2"

    @Test fun preservesGifRenditionUrlsAndUsesServerPagination() = runTest {
        val api = object : GiphyService {
            override suspend fun search(key: String, term: String, offset: Int, limit: Int, rating: String): GifResponse {
                assertEquals("fake", key)
                assertEquals("space cat", term)
                assertEquals("g", rating)
                assertEquals(24, limit)
                return GifResponse(
                    listOf(GifDto("id", "Space cat", mapOf("fixed_width" to Rendition(thumbnail), "original" to Rendition(original)))),
                    Pagination(total_count = 100, count = 1, offset = offset)
                )
            }
        }
        val result = GiphyRepository(api, "fake").search("space cat", 24)
        assertEquals(25, result.nextOffset)
        assertEquals(thumbnail, result.items.single().preview)
        assertEquals(original, result.items.single().full)
    }

    @Test fun emptyResponseStopsPagination() = runTest {
        val api = object : GiphyService {
            override suspend fun search(key: String, term: String, offset: Int, limit: Int, rating: String) =
                GifResponse(emptyList(), Pagination(total_count = 100, count = 0, offset = offset))
        }
        val result = GiphyRepository(api, "fake").search("nothing", 24)
        assertTrue(result.items.isEmpty())
        assertNull(result.nextOffset)
    }
}
