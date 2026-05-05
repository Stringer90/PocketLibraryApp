package com.example.pocketlibrary.ui

import android.Manifest
import android.R
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.pocketlibrary.Services
import com.example.pocketlibrary.data.BookEntity
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import java.io.File
import androidx.core.net.toUri
import com.google.firebase.auth.FirebaseAuth


val themeIcons = Icons.Rounded

@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    isTablet: Boolean
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val repo = remember { Services.repository }
    val uiState = remember { Services.uiState }
    val vm = remember { LibraryViewModel(repo, uiState) }

    val gridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }

    val itemsForRestore by vm.items.collectAsState()
    var pendingRestore by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(Unit) {
        val lastQ = uiState.lastLibraryQuery.first()
        if (lastQ.isNotBlank()) vm.updateQuery(lastQ)
    }

    LaunchedEffect(Unit) {
        val index = uiState.libraryListIndex.first()
        val offset = uiState.libraryListOffset.first()
        pendingRestore = index to offset
    }

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (i, o) -> vm.persistScroll(i, o) }
    }

    LaunchedEffect(itemsForRestore?.size ?: 0, pendingRestore) {
        val target = pendingRestore ?: return@LaunchedEffect
        val items = itemsForRestore ?: return@LaunchedEffect
        if (items.isNotEmpty()) {
            val (i, o) = target
            val defaultPos =
                gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
            if (defaultPos) {
                snapshotFlow { gridState.layoutInfo.visibleItemsInfo.isNotEmpty() }
                    .filter { it }.first()
                val safeIndex = i.coerceIn(0, items.lastIndex)
                gridState.scrollToItem(safeIndex, o.coerceAtLeast(0))
            }
            pendingRestore = null
        }
    }

    LibraryContent(
        modifier = modifier,
        vm = vm,
        gridState = gridState,
        ctx = ctx,
        isTablet = isTablet
    )
}

@Composable
private fun LibraryContent(
    modifier: Modifier,
    vm: LibraryViewModel,
    gridState: LazyGridState,
    ctx: Context,
    isTablet: Boolean
) {
    val items by vm.items.collectAsState()
    val error by vm.error.collectAsState()
    val isLoading = (items == null)
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = remember(items, selectedId) { items?.firstOrNull { it.id == selectedId } }

    var showEdit by remember { mutableStateOf(false) }
    var showManual by remember { mutableStateOf(false) }
    var manualTitle by remember { mutableStateOf("") }
    var manualAuthor by remember { mutableStateOf("") }
    var manualYear by remember { mutableStateOf("") }
    var editTitle by remember { mutableStateOf("") }
    var editAuthor by remember { mutableStateOf("") }
    var editYear by remember { mutableStateOf("") }

    var bookToEdit by remember { mutableStateOf<BookEntity?>(null) }
    var cameraTarget by remember { mutableStateOf<BookEntity?>(null) }
    var contactTarget by remember { mutableStateOf<BookEntity?>(null) }
    var photoTargetFile by remember { mutableStateOf<File?>(null) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val requestCameraPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingAction?.invoke()
        } else {
            Toast.makeText(ctx, "Camera permission is required to add a photo.", Toast.LENGTH_LONG).show()
        }
        pendingAction = null
    }

    val requestContactsPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingAction?.invoke()
        } else {
            Toast.makeText(ctx, "Contacts permission is required to share.", Toast.LENGTH_LONG).show()
        }
        pendingAction = null
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val book = cameraTarget ?: return@rememberLauncherForActivityResult
        val file = photoTargetFile
        if (success && file != null) vm.update(book.copy(localPhotoPath = file.absolutePath))
        photoTargetFile = null
    }

    val contactLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri: Uri? ->
        val book = contactTarget ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            val phone = firstPhoneNumber(ctx.contentResolver, uri)
            if (phone != null) {
                shareSms(ctx, phone, shareText(book))
            } else {
                shareTextGeneric(ctx, shareText(book))
            }
        } else {
            // back button pressed, don't launch other share activity
        }
        contactTarget = null
    }

    val attachPhoto: (BookEntity) -> Unit = { book ->
        cameraTarget = book
        pendingAction = {
            val (file, uri) = createCoverFileAndUri(ctx, book.id)
            photoTargetFile = file
            takePictureLauncher.launch(uri)
        }
        requestCameraPerm.launch(Manifest.permission.CAMERA)
    }
    val shareToContact: (BookEntity) -> Unit = { book ->
        contactTarget = book
        pendingAction = { contactLauncher.launch(null) }
        requestContactsPerm.launch(Manifest.permission.READ_CONTACTS)
    }
    val editBook: (BookEntity) -> Unit = {book ->
        bookToEdit = book
        showEdit = true
        editTitle = bookToEdit!!.title
        editAuthor = bookToEdit!!.author
        editYear = bookToEdit!!.year.toString()
    }

    val deleteBook: (BookEntity) -> Unit = { book ->
        vm.deleteById(book.id)
        if (selectedId == book.id) selectedId = null
    }

    if (isTablet) {
        // two-pane on tablets
        Row(modifier = modifier) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(12.dp)
            ) {
                LibraryToolbar(
                    query = vm.query,
                    onQueryChange = vm::updateQuery,
                    onAdd = { showManual = true },
                    onSync = { vm.sync() }
                )
                Spacer(Modifier.height(8.dp))

                Box(Modifier.fillMaxSize()) {
                    when {
                        isLoading -> {
                            CircularProgressIndicator(Modifier.align(Alignment.Center))
                        }
                        error != null -> {
                            Text(
                                text = error ?: "Error",
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        items!!.isEmpty() && vm.query.isNotBlank() -> {
                            Text("No results", modifier = Modifier.align(Alignment.Center))
                        }
                        items!!.isEmpty() -> {
                            Text("Your library is empty", modifier = Modifier.align(Alignment.Center))
                        }
                        else -> {
                            LibraryGrid(
                                items = items!!,
                                gridState = gridState,
                                onItemClick = { selectedId = it.id },
                                onAttachPhoto = attachPhoto,
                                onShareToContact = shareToContact,
                                onEdit = editBook,
                                onDelete = deleteBook
                            )
                        }
                    }
                }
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
                    LibraryDetails(
                        book = selected,
                        onAttachPhoto = { attachPhoto(selected) },
                        onShareToContact = { shareToContact(selected) },
                        onEdit = { editBook(selected)},
                        onDelete = { deleteBook(selected) }
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            LibraryToolbar(
                query = vm.query,
                onQueryChange = vm::updateQuery,
                onAdd = { showManual = true },
                onSync = { vm.sync() }
            )
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxSize()) {
                when {
                    isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    error != null -> Text(
                        text = error ?: "Error",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    items!!.isEmpty() && vm.query.isNotBlank() ->
                        Text("No results", modifier = Modifier.align(Alignment.Center))
                    items!!.isEmpty() ->
                        Text("Your library is empty", modifier = Modifier.align(Alignment.Center))
                    else ->
                        LibraryGrid(
                            items = items!!,
                            gridState = gridState,
                            onItemClick = { /* no details pane on phone */ },
                            onAttachPhoto = attachPhoto,
                            onShareToContact = shareToContact,
                            onEdit = editBook,
                            onDelete = deleteBook
                        )
                }
            }
        }
    }

    // edit book
    ManualAddDialog(
        visible = showEdit,
        dialogTitle = "Edit book",
        title = editTitle,
        onTitle = { editTitle = it },
        author = editAuthor,
        onAuthor = { editAuthor = it },
        year = editYear,
        onYear = { editYear = it.filter { ch -> ch.isDigit() }.take(4) },
        onDismiss = { showEdit = false },
        onConfirm = {
            val title = editTitle.trim()
            val author = editAuthor.trim()
            val year = editYear.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
            if (title.isNotEmpty() && author.isNotEmpty()) {
                val edited = bookToEdit!!.copy(title = title, author = author, year = year, pendingSync = true)
                vm.update(edited)
                editTitle = ""
                editAuthor = ""
                editYear = ""
                showEdit = false
                bookToEdit = null
            }
        }
    )

    // manually add book
    ManualAddDialog(
        visible = showManual,
        dialogTitle = "Add book (manual)",
        title = manualTitle,
        onTitle = { manualTitle = it },
        author = manualAuthor,
        onAuthor = { manualAuthor = it },
        year = manualYear,
        onYear = { manualYear = it.filter { ch -> ch.isDigit() }.take(4) },
        onDismiss = { showManual = false },
        onConfirm = {
            val title = manualTitle.trim()
            val author = manualAuthor.trim()
            val year = manualYear.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
            if (title.isNotEmpty() && author.isNotEmpty()) {
                vm.saveManual(title, author, year)
                manualTitle = ""
                manualAuthor = ""
                manualYear = ""
                showManual = false
            }
        }
    )
}

@Composable
private fun LibraryGrid(
    items: List<BookEntity>,
    gridState: LazyGridState,
    onItemClick: (BookEntity) -> Unit,
    onAttachPhoto: (BookEntity) -> Unit,
    onShareToContact: (BookEntity) -> Unit,
    onEdit: (BookEntity) -> Unit,
    onDelete: (BookEntity) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 300.dp),
        state = gridState,
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(items, key = { it.id }) { book ->
            Box(Modifier.clickable { onItemClick(book) }) {
                LibraryCard(
                    book = book,
                    onAttachPhoto = { onAttachPhoto(book) },
                    onShareToContact = { onShareToContact(book) },
                    onEdit = { onEdit(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }
    }
}

@Composable
private fun LibraryCard(
    book: BookEntity,
    onAttachPhoto: () -> Unit,
    onShareToContact: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val imageModel: Any? = book.localPhotoPath
                    ?.takeIf { it.isNotBlank() && File(it).exists() }
                    ?.let { File(it) }
                    ?: book.coverUrl

                AsyncImage(
                    model = imageModel,
                    contentDescription = "${book.title} cover",
                    modifier = Modifier.height(120.dp).aspectRatio(2f / 3f),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = book.author.ifBlank { "Unknown author" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = book.year?.toString() ?: "Year n/a",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                    //.clip(shape = RoundedCornerShape(20.dp))
                    //.background(MaterialTheme.colorScheme.secondary),
                horizontalArrangement = Arrangement.SpaceEvenly // or .End or .Start if you prefer
            ) {
                IconButton(onClick = onAttachPhoto) {
                    Icon(
                        imageVector = themeIcons.AddAPhoto,
                        contentDescription = "Camera",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                VerticalDivider(color = MaterialTheme.colorScheme.tertiary)

                IconButton(onClick = onShareToContact) {
                    Icon(
                        imageVector = themeIcons.Send,
                        contentDescription = "share",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                VerticalDivider(color = MaterialTheme.colorScheme.tertiary)

                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = themeIcons.Edit,
                        contentDescription = "Edit",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                VerticalDivider(color = MaterialTheme.colorScheme.tertiary)

                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = themeIcons.Delete,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryToolbar(
    query: String,
    onQueryChange: (String) -> Unit,
    onAdd: () -> Unit,
    onSync: () -> Unit
) {
    Row(modifier = Modifier
        .height(IntrinsicSize.Min),
        //.clip(shape = RoundedCornerShape(20.dp))
        //.background(MaterialTheme.colorScheme.secondary),
        verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            label = { Text("Search my library") },
            singleLine = true
        )
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = onAdd,
            modifier = Modifier.padding(top=8.dp),
            ) {
            Icon(
                imageVector = themeIcons.Add,
                contentDescription = "Add" ,
                tint = MaterialTheme.colorScheme.primary
            )
        }
        //Spacer(Modifier.width(8.dp))
        VerticalDivider(modifier = Modifier
            .height(1.dp)
            .width(8.dp),
            thickness = 1.dp, color = MaterialTheme.colorScheme.tertiary)

        val signedIn = FirebaseAuth.getInstance().currentUser != null
        IconButton(onClick = onSync,
            modifier = Modifier.padding(top=8.dp),
            enabled = signedIn,
        ) {
            Icon(
                contentDescription = "Sync",
                tint = MaterialTheme.colorScheme.primary,
                imageVector = if (signedIn) themeIcons.Refresh else themeIcons.Login)
        }
    }
}

@Composable
private fun LibraryDetails(
    book: BookEntity,
    onAttachPhoto: () -> Unit,
    onShareToContact: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val imageModel: Any? = book.localPhotoPath
            ?.takeIf { it.isNotBlank() && File(it).exists() }
            ?.let { File(it) }
            ?: book.coverUrl
        AsyncImage(
            model = imageModel,
            contentDescription = "${book.title} cover large",
            modifier = Modifier.height(240.dp).aspectRatio(2f / 3f),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.height(12.dp))
        Text(book.title, style = MaterialTheme.typography.titleLarge)
        Text(book.author.ifBlank { "Unknown author" }, style = MaterialTheme.typography.bodyMedium)
        Text(book.year?.toString() ?: "Year n/a", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAttachPhoto) { Text("Camera") }
            Button(onClick = onShareToContact) { Text("Share") }
            Button(onClick = onEdit) { Text("Edit") }
            Button(onClick = onDelete) { Text("Delete") }
        }
    }
}

@Composable
private fun ManualAddDialog(
    visible: Boolean,
    dialogTitle: String,
    title: String,
    onTitle: (String) -> Unit,
    author: String,
    onAuthor: (String) -> Unit,
    year: String,
    onYear: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column {
                OutlinedTextField(
                    value = title, onValueChange = onTitle,
                    label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = author, onValueChange = onAuthor,
                    label = { Text("Author") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = year, onValueChange = onYear,
                    label = { Text("Year (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Save") } },
        dismissButton  = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun firstPhoneNumber(resolver: ContentResolver, contactUri: Uri): String? {
    val idCursor = resolver.query(contactUri, arrayOf(ContactsContract.Contacts._ID), null, null, null)
    val contactId = idCursor?.use { if (it.moveToFirst()) it.getString(0) else null } ?: return null
    val phones = resolver.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID}=?",
        arrayOf(contactId),
        null
    )
    return phones?.use { if (it.moveToFirst()) it.getString(0) else null }
}

private fun shareText(book: BookEntity): String =
    buildString {
        append("Book recommendation:\n")
        append("${book.title} by ${book.author}")
        if (book.year != null) append(" (${book.year})")
        append("\n")
        if (!book.coverUrl.isNullOrBlank()) append("Cover: ${book.coverUrl}")
    }

private fun shareSms(context: Context, phoneNumber: String, body: String) {
    val sms = Intent(Intent.ACTION_SENDTO).apply {
        data = "smsto:${Uri.encode(phoneNumber)}".toUri()
        putExtra("sms_body", body)
    }

    val pm = context.packageManager
    val hasSmsHandler = sms.resolveActivity(pm) != null
    if (!hasSmsHandler) {
        shareTextGeneric(context, body)
        return
    }
    safeStartActivity(context, sms)
}

private fun shareTextGeneric(context: Context, text: String) {
    val share = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    safeStartActivity(context, share, chooserTitle = null)
}

private fun safeStartActivity(context: Context, intent: Intent, chooserTitle: String? = null) {
    val pm: PackageManager = context.packageManager
    val hasHandler = intent.resolveActivity(pm) != null
    if (!hasHandler) {
        Toast.makeText(context, "No app available to handle this action.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        if (chooserTitle != null) {
            context.startActivity(Intent.createChooser(intent, chooserTitle))
        } else {
            context.startActivity(intent)
        }
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Unable to open app for this action.", Toast.LENGTH_SHORT).show()
    }
}

private fun createCoverFileAndUri(context: Context, bookId: String): Pair<File, Uri> {
    val dir = File(context.filesDir, "covers").apply { mkdirs() }
    val safeId = bookId.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val file = File(dir, "cover_${safeId}_${System.currentTimeMillis()}.jpg")
    val authority = "${context.packageName}.fileprovider"
    val uri = FileProvider.getUriForFile(context, authority, file)
    return file to uri
}
