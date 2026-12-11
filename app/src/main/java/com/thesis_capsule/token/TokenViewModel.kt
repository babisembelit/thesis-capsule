package com.thesis_capsule.token

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thesis_capsule.ThesisCapsuleApp
import com.thesis_capsule.server.ServerException
import com.thesis_capsule.server.TokenNumbers
import com.thesis_capsule.server.TokenSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchState(
    val query: String = "",
    val results: List<TokenSummary> = emptyList(),
    val isLoading: Boolean = false,
    /** True once [results] answers the current [query]. */
    val isDone: Boolean = false,
    val error: String? = null,
)

data class TokenState(
    val token: TokenSummary,
    val numbers: TokenNumbers? = null,
    val error: String? = null,
)

class TokenViewModel(application: Application) : AndroidViewModel(application) {
    private val server = (application as ThesisCapsuleApp).server
    private var searchJob: Job? = null
    private var tokenJob: Job? = null

    private val _search = MutableStateFlow(SearchState())
    val search = _search.asStateFlow()

    private val _selected = MutableStateFlow<TokenState?>(null)
    val selected = _selected.asStateFlow()

    fun setQuery(query: String) {
        searchJob?.cancel()
        val text = query.trim()
        if (text.length < 2) {
            _search.value = SearchState(query)
            return
        }
        _search.update { it.copy(query = query, isLoading = true, isDone = false, error = null) }
        searchJob = viewModelScope.launch {
            delay(400) // Wait for a pause in typing, to save CoinGecko calls.
            try {
                val results = server.searchTokens(text)
                _search.update { it.copy(results = results, isLoading = false, isDone = true) }
            } catch (e: ServerException) {
                _search.update { it.copy(results = emptyList(), isLoading = false, error = e.message) }
            }
        }
    }

    fun select(token: TokenSummary) {
        tokenJob?.cancel()
        _selected.value = TokenState(token)
        tokenJob = viewModelScope.launch {
            _selected.value = try {
                TokenState(token, numbers = server.token(token.id))
            } catch (e: ServerException) {
                TokenState(token, error = e.message)
            }
        }
    }

    fun clearSelection() {
        tokenJob?.cancel()
        _selected.value = null
    }
}
