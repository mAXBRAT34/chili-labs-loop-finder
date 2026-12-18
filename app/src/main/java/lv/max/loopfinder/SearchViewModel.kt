package lv.max.loopfinder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class SearchState(
    val query: String = "", val items: List<GifItem> = emptyList(),
    val loading: Boolean = false, val loadingMore: Boolean = false,
    val searched: Boolean = false, val nextOffset: Int? = null,
    val error: String? = null, val pageError: String? = null
)

class SearchViewModel(private val repository: GifRepository) : ViewModel() {
    private val mutable = MutableStateFlow(SearchState())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var revision = 0
    private val liveSource = MutableStateFlow((repository as? ConfigurableRepository)?.key?.isNotEmpty() == true)
    val online = liveSource.asStateFlow()

    fun configureKey(key: String) {
        val repo = repository as? ConfigurableRepository ?: return
        repo.configure(key)
        liveSource.value = repo.key.isNotEmpty()
        begin(mutable.value.query, wait = false)
    }

    fun updateQuery(query: String) {
        if (query == mutable.value.query) return
        val bounded = query.take(50)
        if (bounded == mutable.value.query) return
        begin(bounded, wait = true)
    }

    fun retrySearch() = begin(mutable.value.query, wait = false)

    private fun begin(query: String, wait: Boolean) {
        val ticket = ++revision
        job?.cancel()
        val term = query.trim()
        mutable.value = SearchState(query = query, loading = term.isNotEmpty())
        if (term.isEmpty()) return
        job = viewModelScope.launch {
            if (wait) delay(400)
            try {
                val page = repository.search(term, 0)
                if (ticket == revision) mutable.value = mutable.value.copy(
                    items = page.items.distinctBy { it.id }, nextOffset = page.nextOffset,
                    loading = false, searched = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ticket == revision) mutable.value = mutable.value.copy(
                    loading = false, error = errorMessage(e), searched = true
                )
            }
        }
    }

    fun loadMore(retry: Boolean = false) {
        val snapshot = mutable.value
        val offset = snapshot.nextOffset ?: return
        if (snapshot.loading || snapshot.loadingMore || (!retry && snapshot.pageError != null)) return
        val ticket = revision
        mutable.value = snapshot.copy(loadingMore = true, pageError = null)
        job = viewModelScope.launch {
            try {
                val page = repository.search(snapshot.query.trim(), offset)
                if (ticket == revision) mutable.value = mutable.value.copy(
                    items = (snapshot.items + page.items).distinctBy { it.id },
                    nextOffset = page.nextOffset?.takeIf { it > offset }, loadingMore = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ticket == revision) mutable.value = mutable.value.copy(
                    loadingMore = false, pageError = errorMessage(e)
                )
            }
        }
    }

    private fun errorMessage(e: Exception): String = when {
        e is HttpException && e.code() in listOf(401, 403) -> "GIPHY rejected the API key. Check the project configuration."
        e is HttpException && e.code() == 429 -> "GIPHY rate limit reached. Wait a bit and try again."
        e is IOException -> "Could not connect. Check your internet connection and retry."
        else -> "GIFs could not be loaded. Please try again."
    }
}
