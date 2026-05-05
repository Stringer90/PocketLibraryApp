package com.example.pocketlibrary.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketlibrary.data.RemoteBook
import com.example.pocketlibrary.data.Repository
import com.example.pocketlibrary.data.UiStateStore
import com.example.pocketlibrary.data.toEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SearchViewModel(
    private val repo: Repository,
    private val uiState: UiStateStore
) : ViewModel() {
    var query by mutableStateOf("")
        private set

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val queryFlow = MutableStateFlow("")

    private fun normalize(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
    private fun canonicalKey(title: String, author: String, year: Int?) =
        "${normalize(title)}|${normalize(author)}|${year ?: 0}"

    val savedKeys = repo.favorites(null)
        .map { list -> list.map { canonicalKey(it.title, it.author, it.year) }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Companion.WhileSubscribed(5_000), emptySet())

    fun canonicalKeyOf(b: RemoteBook) = canonicalKey(b.title, b.author, b.year)


    fun updateQuery(newValue: String) {
        query = newValue
        queryFlow.value = newValue
        viewModelScope.launch { uiState.setLastSearchQuery(newValue) }
    }
    private fun sanitizeQuery(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed
            .replace(Regex("[^\\p{L}\\p{Nd}\\s'-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
    val results =
        queryFlow
            .debounce(300)
            .mapLatest { q ->
                val clean = sanitizeQuery(q)
                if (clean.isBlank()) {
                    _loading.value = false
                    _error.value = null
                    emptyList()
                } else {
                    _loading.value = true
                    _error.value = null
                    try {
                        repo.searchRemote(clean)
                    } finally {
                        _loading.value = false
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.Companion.WhileSubscribed(5_000), emptyList())

    fun save(remoteBook: RemoteBook) {
        viewModelScope.launch {
            try {
                repo.saveFavorite(remoteBook.toEntity())
                repo.syncNow() // auto-sync
            } catch (_: Exception) { }
        }
    }

    fun delete(remoteBook: RemoteBook) {
        viewModelScope.launch {
            try {
                repo.deleteFavoriteById(remoteBook.id)
            } catch (_: Exception) { }
        }
    }

    fun persistScroll(index: Int, offset: Int) {
        viewModelScope.launch {
            try {
                uiState.setSearchListPosition(index, offset)
            } catch (_: Exception) { }
        }
    }
}