package com.example.pocketlibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.pocketlibrary.Services
import com.example.pocketlibrary.data.RemoteBook
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filter
import androidx.compose.runtime.saveable.rememberSaveable

private val SEARCH_CARD_HEIGHT = 190.dp
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    isTablet: Boolean,
) {
    val repo = remember { Services.repository }
    val uiState = remember { Services.uiState }
    val vm = remember { SearchViewModel(repo, uiState) }

    val gridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }
    var pendingRestore by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val results by vm.results.collectAsState()

    LaunchedEffect(Unit) {
        val lastQ = uiState.lastSearchQuery.first()
        if (lastQ.isNotBlank()) vm.updateQuery(lastQ)

        val index = uiState.searchListIndex.first()
        val offset = uiState.searchListOffset.first()
        pendingRestore = index to offset
    }

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (i, o) -> vm.persistScroll(i, o) }
    }

    LaunchedEffect(results.size, pendingRestore) {
        val target = pendingRestore ?: return@LaunchedEffect
        if (results.isNotEmpty()) {
            val (i, o) = target
            val defaultPos =
                gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
            if (defaultPos) {
                snapshotFlow { gridState.layoutInfo.visibleItemsInfo.isNotEmpty() }
                    .filter { it }.first()
                val safeIndex = i.coerceIn(0, results.lastIndex)
                gridState.scrollToItem(safeIndex, o.coerceAtLeast(0))
            }
            pendingRestore = null
        }
    }

    SearchContent(
        modifier = modifier,
        vm = vm,
        gridState = gridState,
        isTablet = isTablet
    )
}

@Composable
private fun SearchContent(
    modifier: Modifier,
    vm: SearchViewModel,
    gridState: LazyGridState,
    isTablet: Boolean
) {
    val savedKeySet by vm.savedKeys.collectAsState()
    val results by vm.results.collectAsState()
    val isLoading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    var selected by remember { mutableStateOf<RemoteBook?>(null) }

    if (isTablet) {
        Row(modifier = modifier) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(12.dp)
            ) {
                SearchBar(
                    value = vm.query,
                    onValueChange = { vm.updateQuery(it) }
                )
                Spacer(Modifier.height(8.dp))
                SearchGrid(
                    items = results,
                    isLoading = isLoading,
                    error = error,
                    query = vm.query,
                    savedKeys = savedKeySet,
                    gridState = gridState,
                    keyOf = { vm.canonicalKeyOf(it) },
                    onItemClick = { selected = it },
                    onSave = { vm.save(it) },
                    onRemove = {vm.delete(it)}
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (selected == null) {
                    Text("Select a book to preview", style = MaterialTheme.typography.bodyMedium)
                } else {
                    BookPreview(book = selected!!, onSave = { vm.save(selected!!) })
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            SearchBar(
                value = vm.query,
                onValueChange = { vm.updateQuery(it) }
            )
            Spacer(Modifier.height(8.dp))
            SearchGrid(
                items = results,
                isLoading = isLoading,
                error = error,
                query = vm.query,
                savedKeys = savedKeySet,
                gridState = gridState,
                keyOf = { vm.canonicalKeyOf(it) },
                onItemClick = { /* no details pane on phone */ },
                onSave = { vm.save(it) },
                onRemove = { vm.delete(it) }
            )
        }
    }
}


@Composable
private fun SearchBar(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("Search title/author") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SearchGrid(
    items: List<RemoteBook>,
    isLoading: Boolean,
    error: String?,
    query: String,
    savedKeys: Set<String>,
    gridState: LazyGridState,
    keyOf: (RemoteBook) -> String,
    onItemClick: (RemoteBook) -> Unit,
    onSave: (RemoteBook) -> Unit,
    onRemove: (RemoteBook) -> Unit

) {
    Box(Modifier.fillMaxSize()) {
        when {
            isLoading -> {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            error != null -> {
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            items.isEmpty() && query.isNotBlank() -> {
                Text("No results", modifier = Modifier.align(Alignment.Center))
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 300.dp),
                    state = gridState,
                    contentPadding = PaddingValues(0.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items, key = { it.id }) { book ->
                        SearchResultCard(
                            book = book,
                            isSaved = savedKeys.contains(keyOf(book)),
                            onClick = { onItemClick(book) },
                            onSave = { onSave(book) },
                            onRemove = {onRemove(book)}
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    book: RemoteBook,
    isSaved: Boolean,
    onClick: () -> Unit,
    onSave: () -> Unit,
    onRemove: () -> Unit

) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(SEARCH_CARD_HEIGHT)
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = book.coverUrl,
                contentDescription = "${book.title} cover",
                modifier = Modifier.height(120.dp).aspectRatio(2f / 3f),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis // show "..." if > 2 lines
                )
                Text(
                    book.author.ifBlank { "Unknown author" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    book.year?.toString() ?: "Year n/a",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(
                    //  modifier = Modifier.height(60.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Spacer(modifier = Modifier
                        .width(30.dp)
                        .weight(3.0f))
                    IconButton(
                        onClick = if (isSaved) onRemove else onSave,
                        modifier = Modifier
                            .weight(1f)
                            .size(48.dp)
                        ) {
                        Icon(
                            modifier = Modifier.fillMaxSize(),
                            contentDescription = "Save",
                            tint = MaterialTheme.colorScheme.primary,
                            imageVector = if (isSaved) themeIcons.Favorite else themeIcons.FavoriteBorder)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
        }
    }
}


@Composable
private fun BookPreview(book: RemoteBook, onSave: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            model = book.coverUrl,
            contentDescription = "${book.title} cover large",
            modifier = Modifier.height(240.dp).aspectRatio(2f / 3f),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.height(12.dp))
        Text(book.title, style = MaterialTheme.typography.titleLarge)
        Text(book.author.ifBlank { "Unknown author" }, style = MaterialTheme.typography.bodyMedium)
        Text(book.year?.toString() ?: "No associated year", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onSave) { Text("Save to My Library") }
    }
}


