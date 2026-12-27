package com.rcj811.ktv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.repository.SearchRepository
import com.example.domain.repository.SuggestionKeywordRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchState(
    val searched: String = "",
    val songs: List<Song> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val failed: Boolean = false
)

@HiltViewModel
class KtvViewModel @Inject constructor(
    val engine: KtvEngine,
    val remote: RemoteServer,
    private val searchRepository: SearchRepository,
    suggestionRepository: SuggestionKeywordRepository
) : ViewModel() {

    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    private val _kind = MutableStateFlow(SearchKind.KTV)
    val kind: StateFlow<SearchKind> = _kind.asStateFlow()

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private var searchJob: Job? = null

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val suggestions: StateFlow<List<String>> = _text
        .debounce(200)
        .flatMapLatest { value ->
            if (value.isBlank() || value == _search.value.searched) {
                flowOf(emptyList())
            } else {
                suggestionRepository.getSuggestionKeywords(value)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun type(value: String) {
        _text.value = value
    }

    fun choose(kind: SearchKind) {
        _kind.value = kind
        if (_search.value.searched.isNotBlank()) submit(_search.value.searched)
    }

    fun submit(value: String = _text.value) {
        val query = value.trim()
        if (query.isEmpty()) return
        _text.value = query
        searchJob?.cancel()
        _search.value = SearchState(searched = query, loading = true)
        searchJob = viewModelScope.launch {
            val result = searchRepository.search(_kind.value.query(query))
            _search.value = SearchState(
                searched = query,
                songs = result.getOrNull()?.songs().orEmpty().distinctBy { it.id },
                hasMore = result.isSuccess && searchRepository.canLoadMoreSearchResults(),
                failed = result.isFailure
            )
        }
    }

    fun loadMore() {
        val state = _search.value
        if (state.loading || state.loadingMore || !state.hasMore) return
        _search.value = state.copy(loadingMore = true)
        searchJob = viewModelScope.launch {
            val more = searchRepository.loadMoreSearchResults()
            _search.value = state.copy(
                songs = (state.songs + more.getOrNull()?.songs().orEmpty()).distinctBy { it.id },
                hasMore = more.isSuccess && searchRepository.canLoadMoreSearchResults()
            )
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _text.value = ""
        _search.value = SearchState()
    }
}
