package com.example.pocketlibrary.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketlibrary.data.BookEntity
import com.example.pocketlibrary.data.Repository
import com.example.pocketlibrary.data.UiStateStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repo: Repository,
    private val uiState: UiStateStore
) : ViewModel() {

    var query by mutableStateOf("")
        private set

    private val queryFlow = MutableStateFlow("")

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<BookEntity>?> =
        queryFlow
            .flatMapLatest { q -> repo.favorites(q.ifBlank { null }) }
            .stateIn(viewModelScope, SharingStarted.Companion.WhileSubscribed(5_000), null)

    fun updateQuery(q: String) {
        query = q
        queryFlow.value = q
        viewModelScope.launch {
            try { uiState.setLastLibraryQuery(q) } catch (_: Exception) { }
        }
    }

    fun saveManual(title: String, author: String, year: Int?) {
        val now = System.currentTimeMillis()
        val id = "manual_${title.trim().lowercase()}_${author.trim().lowercase()}_${year ?: 0}"
        val entity = BookEntity(
            id = id,
            title = title.trim(),
            author = author.trim(),
            year = year,
            coverId = null,
            coverUrl = null,
            localPhotoPath = null,
            createdAt = now,
            updatedAt = now,
            pendingSync = true
        )
        viewModelScope.launch {
            try {
                repo.saveFavorite(entity)
                repo.syncNow()
            } catch (_: Exception) { }
        }
    }

    fun update(book: BookEntity) {
        viewModelScope.launch {
            try {
                repo.saveFavorite(book)
            } catch (_: Exception) { }
        }
    }

    fun deleteById(id: String) {
        viewModelScope.launch {
            try {
                repo.deleteFavoriteById(id)
            } catch (_: Exception) { }
        }
    }

    fun sync() {
        viewModelScope.launch {
            try {
                repo.syncNow()
            } catch (_: Exception) { }
        }
    }

    fun persistScroll(index: Int, offset: Int) {
        viewModelScope.launch {
            try {
                uiState.setLibraryListPosition(index, offset)
            } catch (_: Exception) { }
        }
    }
}