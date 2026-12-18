package lv.max.loopfinder

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val calls = mutableListOf<Pair<String, Int>>()
    private var response: suspend (String, Int) -> GifPage = { term, _ -> GifPage(listOf(gif(term)), null) }
    private lateinit var model: SearchViewModel
    private fun gif(id: String) = GifItem(id, id, "https://example.test/a.gif", "https://example.test/b.gif")

    @Before fun init() {
        Dispatchers.setMain(dispatcher)
        model = SearchViewModel(object : GifRepository {
            override suspend fun search(term: String, offset: Int): GifPage {
                calls += term to offset
                return response(term, offset)
            }
        })
    }

    @After fun reset() { Dispatchers.resetMain() }

    @Test fun debounceOnlySearchesAfterTypingPauses() = runTest(dispatcher) {
        model.updateQuery("c")
        advanceTimeBy(300)
        model.updateQuery(" ca ")
        advanceTimeBy(399)
        runCurrent()
        assertTrue(calls.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("ca" to 0), calls)
        assertEquals("ca", model.state.value.items.single().id)
    }

    @Test fun newQueryCancelsAnInFlightSearchAndClearingResetsState() = runTest(dispatcher) {
        response = { term, _ -> delay(if (term == "old") 3000 else 20); GifPage(listOf(gif(term)), null) }
        model.updateQuery("old")
        advanceTimeBy(401)
        model.updateQuery("new")
        advanceUntilIdle()
        assertEquals(listOf("old" to 0, "new" to 0), calls)
        assertEquals("new", model.state.value.items.single().id)
        model.updateQuery(" ")
        assertTrue(model.state.value.items.isEmpty())
        assertFalse(model.state.value.loading)
    }

    @Test fun paginationDeduplicatesAndStopsAtEnd() = runTest(dispatcher) {
        response = { _, offset ->
            if (offset == 0) GifPage(listOf(gif("a")), 24) else GifPage(listOf(gif("a"), gif("b")), null)
        }
        model.updateQuery("cats")
        advanceUntilIdle()
        model.loadMore()
        model.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), model.state.value.items.map { it.id })
        assertNull(model.state.value.nextOffset)
        assertEquals(listOf("cats" to 0, "cats" to 24), calls)
    }

    @Test fun pageFailureKeepsResultsAndWaitsForExplicitRetry() = runTest(dispatcher) {
        var fail = true
        response = { _, offset ->
            if (offset == 0) GifPage(listOf(gif("a")), 24)
            else if (fail) throw IOException() else GifPage(listOf(gif("b")), null)
        }
        model.updateQuery("cats")
        advanceUntilIdle()
        model.loadMore()
        advanceUntilIdle()
        assertNotNull(model.state.value.pageError)
        assertEquals(listOf("a"), model.state.value.items.map { it.id })
        model.loadMore()
        advanceUntilIdle()
        assertEquals(2, calls.size)
        fail = false
        model.loadMore(retry = true)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), model.state.value.items.map { it.id })
        assertNull(model.state.value.pageError)
    }

    @Test fun firstPageErrorCanBeRetried() = runTest(dispatcher) {
        response = { _, _ -> throw IOException() }
        model.updateQuery("cats")
        advanceUntilIdle()
        assertNotNull(model.state.value.error)
        response = { _, _ -> GifPage(emptyList(), null) }
        model.retrySearch()
        advanceUntilIdle()
        assertNull(model.state.value.error)
        assertTrue(model.state.value.searched)
    }
}
