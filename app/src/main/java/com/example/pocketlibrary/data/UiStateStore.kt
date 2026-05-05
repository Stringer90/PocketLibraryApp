package com.example.pocketlibrary.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Keys for persisted state
private object Keys {
    val LAST_SEARCH_QUERY = stringPreferencesKey("last_search_query")

    val SEARCH_INDEX = intPreferencesKey("search_list_index")
    val SEARCH_OFFSET = intPreferencesKey("search_list_offset")

    val LIB_QUERY = stringPreferencesKey("lib_list_query")
    val LIB_INDEX = intPreferencesKey("lib_list_index")
    val LIB_OFFSET = intPreferencesKey("lib_list_offset")
}

class UiStateStore(private val store: DataStore<Preferences>) {

    val lastSearchQuery: Flow<String> =
        store.data.map { it[Keys.LAST_SEARCH_QUERY] ?: "" }

    suspend fun setLastSearchQuery(q: String) {
        store.edit { it[Keys.LAST_SEARCH_QUERY] = q }
    }

    val searchListIndex: Flow<Int> = store.data.map { it[Keys.SEARCH_INDEX] ?: 0 }
    val searchListOffset: Flow<Int> = store.data.map { it[Keys.SEARCH_OFFSET] ?: 0 }

    suspend fun setSearchListPosition(index: Int, offset: Int) {
        store.edit {
            it[Keys.SEARCH_INDEX] = index
            it[Keys.SEARCH_OFFSET] = offset
        }
    }

    val lastLibraryQuery: Flow<String> = store.data.map { it[Keys.LIB_QUERY] ?: "" }

    suspend fun setLastLibraryQuery(value: String) {
        store.edit { it[Keys.LIB_QUERY] = value }
    }

    val libraryListIndex: Flow<Int> = store.data.map { it[Keys.LIB_INDEX] ?: 0 }
    val libraryListOffset: Flow<Int> = store.data.map { it[Keys.LIB_OFFSET] ?: 0 }

    suspend fun setLibraryListPosition(index: Int, offset: Int) {
        store.edit {
            it[Keys.LIB_INDEX] = index
            it[Keys.LIB_OFFSET] = offset
        }
    }
}