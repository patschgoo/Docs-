package io.github.patschgoo.docsplus.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.patschgoo.docsplus.data.Doc
import io.github.patschgoo.docsplus.data.LibraryView
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.Settings
import io.github.patschgoo.docsplus.update.AppUpdate

private enum class Filter(val label: String) { ALL("All"), FAV("Favourites"), WEEK("This week"), TEXT("With text") }
private enum class Sort(val label: String) { NEW("Newest first"), OLD("Oldest first"), NAME("Name") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(nav: NavHostController, folder: String? = null, bottomBar: (@Composable () -> Unit)? = null) {
    val all = Repository.docs.collectAsStateWithLifecycle().value.filter { it.pages.isNotEmpty() }
    val settings by Settings.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(Filter.ALL) }
    var sort by remember { mutableStateOf(Sort.NEW) }
    var viewMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var exportDoc by remember { mutableStateOf<Doc?>(null) }
    val snack = remember { SnackbarHostState() }

    // "Updated to X" note the first time the app opens after an update.
    LaunchedEffect(Unit) {
        val v = AppUpdate.currentVersion()
        if (settings.lastSeenVersion.isNotEmpty() && settings.lastSeenVersion != v) snack.showSnackbar("Docs+ updated to $v")
        if (settings.lastSeenVersion != v) Settings.edit { it.copy(lastSeenVersion = v) }
    }

    val weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
    val docs = all.asSequence()
        .filter { it.deletedAt == null }
        .filter { folder == null || it.folder == folder }
        .filter {
            when (filter) {
                Filter.ALL -> true
                Filter.FAV -> it.favorite
                Filter.WEEK -> it.created >= weekAgo
                Filter.TEXT -> it.allText.isNotBlank()
            }
        }
        .filter { query.isBlank() || it.name.contains(query, true) || it.allText.contains(query, true) }
        .let { s ->
            when (sort) {
                Sort.NEW -> s.sortedByDescending { it.modified }
                Sort.OLD -> s.sortedBy { it.modified }
                Sort.NAME -> s.sortedBy { it.name.lowercase() }
            }
        }.toList()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(folder ?: "Library") },
                navigationIcon = { if (folder != null) IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    Box {
                        IconButton({ viewMenu = true }) {
                            Icon(if (settings.libraryView == LibraryView.GRID) Icons.Outlined.GridView else Icons.AutoMirrored.Filled.ViewList, "View")
                        }
                        DropdownMenu(viewMenu, { viewMenu = false }) {
                            DropdownMenuItem(
                                { Text("Grid") }, { Settings.edit { it.copy(libraryView = LibraryView.GRID) }; viewMenu = false },
                                leadingIcon = { Icon(Icons.Outlined.GridView, null) },
                                trailingIcon = { if (settings.libraryView == LibraryView.GRID) Icon(Icons.Default.Check, null) })
                            DropdownMenuItem(
                                { Text("List") }, { Settings.edit { it.copy(libraryView = LibraryView.LIST) }; viewMenu = false },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ViewList, null) },
                                trailingIcon = { if (settings.libraryView == LibraryView.LIST) Icon(Icons.Default.Check, null) })
                        }
                    }
                    Box {
                        IconButton({ sortMenu = true }) { Icon(Icons.Outlined.Sort, "Sort") }
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            Sort.entries.forEach { s ->
                                DropdownMenuItem({ Text(s.label) }, { sort = s; sortMenu = false },
                                    trailingIcon = { if (sort == s) Icon(Icons.Default.Check, null) })
                            }
                        }
                    }
                }
            )
        },
        bottomBar = { bottomBar?.invoke() },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate(Routes.camera()) },
                icon = { Icon(Icons.Outlined.CameraAlt, null) }, text = { Text("Scan") }
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            SearchField(query) { query = it }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Filter.entries) { f ->
                    FilterChip(filter == f, { filter = f }, { Text(f.label) },
                        leadingIcon = if (filter == f) ({ Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }) else null)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (docs.isEmpty()) {
                EmptyState(if (all.none { it.deletedAt == null }) "No scans yet. Tap Scan to start." else "Nothing matches.")
            } else if (settings.libraryView == LibraryView.GRID) {
                LazyVerticalGrid(
                    GridCells.Adaptive(160.dp), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(docs, key = { it.id }) { d -> DocCard(d, nav, onExport = { exportDoc = d }) }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(docs, key = { it.id }) { d -> DocRow(d, nav, onExport = { exportDoc = d }) }
                }
            }
        }
    }
    exportDoc?.let { d -> ExportSheet(d, d.pages, onDismiss = { exportDoc = null }) }
}

@Composable
fun SearchField(q: String, onChange: (String) -> Unit) {
    TextField(
        q, onChange, singleLine = true,
        placeholder = { Text("Search scans and text") },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = { if (q.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Default.Close, "Clear") } },
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

@Composable
fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DocCard(d: Doc, nav: NavHostController, onExport: () -> Unit) {
    Card(
        onClick = { nav.navigate(Routes.viewer(d.id)) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = CardDefaults.outlinedCardBorder(),
    ) {
        Box {
            DocThumb(d, Modifier.fillMaxWidth().height(150.dp))
            FormatBadge("PDF", Modifier.align(Alignment.BottomStart).padding(8.dp))
            if (d.favorite) Icon(Icons.Default.Star, null, Modifier.align(Alignment.TopEnd).padding(6.dp), tint = Color(0xFFF2A93B))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 10.dp)) {
                Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text("${pagesLabel(d.pages.size)} · ${shortDate(d.modified)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DocMenu(d, nav, onExport)
        }
    }
}

@Composable
private fun DocRow(d: Doc, nav: NavHostController, onExport: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { nav.navigate(Routes.viewer(d.id)) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DocThumb(d, Modifier.size(52.dp, 70.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FormatBadge("PDF")
                Text("${pagesLabel(d.pages.size)} · ${shortDate(d.modified)}${d.folder?.let { " · $it" } ?: ""}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DocMenu(d, nav, onExport)
    }
}

@Composable
fun DocMenu(d: Doc, nav: NavHostController, onExport: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Default.MoreVert, "More") }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Edit pages") }, { open = false; nav.navigate(Routes.pages(d.id)) })
            DropdownMenuItem({ Text("Recognized text") }, { open = false; nav.navigate(Routes.text(d.id)) })
            DropdownMenuItem({ Text("Export or share") }, { open = false; onExport() })
            DropdownMenuItem({ Text("Rename") }, { open = false; rename = true })
            DropdownMenuItem({ Text("Move to folder") }, { open = false; move = true })
            DropdownMenuItem({ Text(if (d.favorite) "Remove from favourites" else "Add to favourites") },
                { open = false; Repository.update(d.id) { it.copy(favorite = !it.favorite) } })
            DropdownMenuItem({ Text("Move to bin") }, { open = false; Repository.moveToBin(listOf(d.id)) })
        }
    }
    if (rename) TextDialog("Rename", d.name, "Rename", onDismiss = { rename = false }) { n -> Repository.update(d.id) { it.copy(name = n) } }
    if (move) FolderPicker(current = d.folder, onDismiss = { move = false }) { f -> Repository.update(d.id) { it.copy(folder = f) } }
}

@Composable
fun TextDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(t, { t = it }, singleLine = true) },
        confirmButton = { TextButton({ if (t.isNotBlank()) { onOk(t.trim()); onDismiss() } }) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun FolderPicker(current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val folders by Repository.folders.collectAsStateWithLifecycle()
    var newFolder by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to folder") },
        text = {
            Column {
                (listOf<String?>(null) + folders).forEach { f ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(f); onDismiss() }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Folder, null)
                        Text(f ?: "No folder", Modifier.weight(1f).padding(start = 12.dp))
                        if (f == current) Icon(Icons.Default.Check, null)
                    }
                }
                TextButton({ newFolder = true }) { Icon(Icons.Outlined.CreateNewFolder, null); Spacer(Modifier.width(8.dp)); Text("New folder") }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
    )
    if (newFolder) TextDialog("New folder", "", "Create", onDismiss = { newFolder = false }) { n ->
        Repository.addFolder(n); onPick(n); onDismiss()
    }
}

private val folderColors = listOf(Color(0xFFF2A93B), Color(0xFF7C5CFF), Color(0xFF2DB37A), Color(0xFFD0508F), Color(0xFF3B8EEA), Color(0xFFE5674A))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FoldersScreen(nav: NavHostController, bottomBar: @Composable () -> Unit) {
    val folders by Repository.folders.collectAsStateWithLifecycle()
    val all = Repository.docs.collectAsStateWithLifecycle().value.filter { it.pages.isNotEmpty() }
    val docs = all.filter { it.deletedAt == null }
    var create by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<String?>(null) }
    var exportDoc by remember { mutableStateOf<Doc?>(null) }
    var query by remember { mutableStateOf("") }
    Scaffold(
        topBar = { TopAppBar(title = { Text("Folders") }, actions = { IconButton({ create = true }) { Icon(Icons.Outlined.CreateNewFolder, "New folder") } }) },
        bottomBar = bottomBar,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.camera()) }, icon = { Icon(Icons.Outlined.CameraAlt, null) }, text = { Text("Scan") })
        }
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 96.dp)) {
            item { SearchField(query) { query = it } }
            val shown = folders.filter { query.isBlank() || it.contains(query, true) }
            if (folders.isEmpty()) item {
                Text("No folders yet. Tap the folder button at the top to make one.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp, 8.dp))
            }
            items(shown.chunked(2)) { pair ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { f ->
                        val n = docs.count { it.folder == f }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).combinedClickable(onClick = { nav.navigate(Routes.folder(f)) }, onLongClick = { remove = f })
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Folder, null, tint = folderColors[Math.floorMod(f.hashCode(), folderColors.size)], modifier = Modifier.size(28.dp))
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(f, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                    Text(if (n == 1) "1 scan" else "$n scans", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item {
                Text("Recent", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp))
            }
            items(docs.sortedByDescending { it.modified }.take(8), key = { it.id }) { d -> DocRow(d, nav, onExport = { exportDoc = d }) }
        }
    }
    if (create) TextDialog("New folder", "", "Create", onDismiss = { create = false }) { Repository.addFolder(it) }
    remove?.let { f ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("Remove folder “$f”?") },
            text = { Text("Scans in it stay in your Library.") },
            confirmButton = { TextButton({ Repository.removeFolder(f); remove = null }) { Text("Remove") } },
            dismissButton = { TextButton({ remove = null }) { Text("Cancel") } },
        )
    }
    exportDoc?.let { d -> ExportSheet(d, d.pages, onDismiss = { exportDoc = null }) }
}

/** Recycle bin: days left per item, hold an item to select several (round 2, item 10 A). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BinScreen(bottomBar: @Composable () -> Unit) {
    val all = Repository.docs.collectAsStateWithLifecycle().value.filter { it.pages.isNotEmpty() }
    val binned = all.filter { it.deletedAt != null }.sortedBy { Repository.daysLeft(it) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val selecting = selected.isNotEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selecting) "${selected.size} selected" else "Recycle bin") },
                navigationIcon = { if (selecting) IconButton({ selected = emptySet() }) { Icon(Icons.Default.Close, "Cancel") } },
                actions = {
                    if (selecting) TextButton({ selected = binned.map { it.id }.toSet() }) { Text("Select all") }
                    else if (binned.isNotEmpty()) TextButton({ confirmEmpty = true }) { Text("Empty bin") }
                }
            )
        },
        bottomBar = {
            if (selecting) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(16.dp).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ Repository.restore(selected); selected = emptySet() }, Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Restore, null); Spacer(Modifier.width(8.dp)); Text("Restore (${selected.size})")
                    }
                    androidx.compose.material3.Button(
                        { confirmDelete = true }, Modifier.weight(1f),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                    ) { Icon(Icons.Outlined.DeleteForever, null); Spacer(Modifier.width(8.dp)); Text("Delete forever") }
                }
            } else bottomBar()
        }
    ) { pad ->
        Column(Modifier.padding(pad)) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.padding(16.dp, 6.dp).fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Items here are deleted forever after ${Repository.BIN_DAYS} days. Hold an item to select several.",
                        Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (binned.isEmpty()) EmptyState("The bin is empty.")
            LazyColumn {
                items(binned, key = { it.id }) { d ->
                    val sel = d.id in selected
                    val left = Repository.daysLeft(d)
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .combinedClickable(
                                onClick = { if (selecting) selected = if (sel) selected - d.id else selected + d.id },
                                onLongClick = { selected = selected + d.id })
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selecting) Icon(if (sel) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null,
                            tint = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 10.dp))
                        DocThumb(d, Modifier.size(52.dp, 70.dp).clip(RoundedCornerShape(6.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Deleted ${shortDate(d.deletedAt!!)} · ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(if (left == 1) "1 day left" else "$left days left", style = MaterialTheme.typography.bodySmall,
                                    color = if (left < 7) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (left < 7) FontWeight.Medium else FontWeight.Normal)
                            }
                        }
                        if (!selecting) IconButton({ Repository.restore(listOf(d.id)) }) { Icon(Icons.Outlined.Restore, "Restore", tint = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
        }
    }
    if (confirmEmpty) AlertDialog(
        onDismissRequest = { confirmEmpty = false },
        title = { Text("Empty the bin?") },
        text = { Text("${binned.size} scans will be deleted forever.") },
        confirmButton = { TextButton({ Repository.deleteForever(binned.map { it.id }); confirmEmpty = false }) { Text("Delete forever") } },
        dismissButton = { TextButton({ confirmEmpty = false }) { Text("Cancel") } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${selected.size} forever?") },
        text = { Text("This can't be undone.") },
        confirmButton = { TextButton({ Repository.deleteForever(selected); selected = emptySet(); confirmDelete = false }) { Text("Delete forever") } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
    )
}
