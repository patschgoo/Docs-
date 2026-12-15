package io.github.patschgoo.docsplus.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.patschgoo.docsplus.data.Doc
import io.github.patschgoo.docsplus.data.ExportFormat
import io.github.patschgoo.docsplus.data.Page
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.Settings
import io.github.patschgoo.docsplus.data.ViewerMode
import io.github.patschgoo.docsplus.export.ExportOptions
import io.github.patschgoo.docsplus.export.Exporter
import io.github.patschgoo.docsplus.ocr.Ocr
import kotlinx.coroutines.launch

/** Built-in reader: Scroll, Page by page or Reading mode from the view menu (round 2, item 9 A). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(nav: NavHostController, docId: String, startPage: Int) {
    val docs by Repository.docs.collectAsStateWithLifecycle()
    val doc = docs.firstOrNull { it.id == docId } ?: run { LaunchedEffect(Unit) { nav.popBackStack() }; return }
    val settings by Settings.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var viewMenu by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(startPage) }
    val mode = settings.viewerMode

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 19.sp) },
                navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    Box {
                        IconButton({ viewMenu = true }) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "View as") }
                        DropdownMenu(viewMenu, { viewMenu = false }) {
                            ViewerMode.entries.forEach { m ->
                                DropdownMenuItem(
                                    { Text(m.label) }, { Settings.edit { it.copy(viewerMode = m) }; viewMenu = false },
                                    leadingIcon = {
                                        Icon(when (m) { ViewerMode.SCROLL -> Icons.AutoMirrored.Outlined.ViewList; ViewerMode.PAGED -> Icons.Outlined.ViewCarousel; ViewerMode.READING -> Icons.AutoMirrored.Outlined.MenuBook }, null)
                                    },
                                    trailingIcon = { if (m == mode) Icon(Icons.Default.Check, null) }
                                )
                            }
                        }
                    }
                    Box {
                        IconButton({ more = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(more, { more = false }) {
                            DropdownMenuItem({ Text("Rename") }, { more = false; rename = true })
                            DropdownMenuItem({ Text("Add pages") }, { more = false; nav.navigate(Routes.camera(docId)) })
                            DropdownMenuItem({ Text("Move to bin") }, { more = false; Repository.moveToBin(listOf(docId)); nav.popBackStack() })
                        }
                    }
                }
            )
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            when (mode) {
                ViewerMode.SCROLL -> {
                    val list = rememberLazyListState(startPage.coerceAtLeast(0))
                    LaunchedEffect(list.firstVisibleItemIndex) { current = list.firstVisibleItemIndex }
                    LazyColumn(state = list, contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 110.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(doc.pages, key = { _, p -> p.id }) { _, p -> PageImage(doc, p, Modifier.fillMaxWidth().background(Color.White), maxSide = 2000) }
                    }
                }
                ViewerMode.PAGED -> {
                    val pager = rememberPagerState(startPage.coerceIn(0, (doc.pages.size - 1).coerceAtLeast(0))) { doc.pages.size }
                    LaunchedEffect(pager.currentPage) { current = pager.currentPage }
                    HorizontalPager(pager, Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 100.dp), pageSpacing = 16.dp) { i ->
                        ZoomBox { PageImage(doc, doc.pages[i], Modifier.fillMaxSize(), maxSide = 2400) }
                    }
                }
                ViewerMode.READING -> ReadingMode(doc)
            }
            if (mode != ViewerMode.READING && doc.pages.size > 1) Text(
                "${current + 1} / ${doc.pages.size}", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(CircleShape).background(Color(0xBF141620)).padding(horizontal = 10.dp, vertical = 4.dp)
            )
            // Floating toolbar.
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(32.dp), shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth()
            ) {
                Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ToolButton(Icons.Outlined.TextFields, "Text") { nav.navigate(Routes.text(docId, current)) }
                    ToolButton(Icons.Outlined.Edit, "Edit") { nav.navigate(Routes.review(docId, current)) }
                    ToolButton(Icons.Outlined.ViewModule, "Pages") { nav.navigate(Routes.pages(docId)) }
                    ToolButton(Icons.Outlined.Download, "Export") { export = true }
                    ToolButton(Icons.Outlined.Share, "Share") {
                        scope.launch {
                            val s = Settings.value
                            val files = Exporter.export(ctx, doc, ExportOptions(s.exportFormat, doc.pages, s.wordAsImages, s.searchablePdf))
                            if (files.isNotEmpty()) ctx.startActivity(Exporter.shareIntent(ctx, files, s.exportFormat.mime, doc.name))
                        }
                    }
                }
            }
        }
    }
    if (export) ExportSheet(doc, doc.pages, onDismiss = { export = false })
    if (rename) TextDialog("Rename", doc.name, "Rename", onDismiss = { rename = false }) { n -> Repository.update(docId) { it.copy(name = n) } }
}

/** Pinch to zoom, double tap to zoom in and out. */
@Composable
fun ZoomBox(content: @Composable () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val t = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f }) }
            .transformable(t, canPan = { scale > 1f })
            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun ReadingMode(doc: Doc) {
    var size by remember { mutableFloatStateOf(17f) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(doc.id) {
        if (doc.pages.any { it.text == null }) { loading = true; Ocr.ensureAll(doc.id); loading = false }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (loading) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text("  Reading text…", Modifier.weight(1f)) }
            IconButton({ size = (size - 2).coerceAtLeast(12f) }) { Icon(Icons.Outlined.TextDecrease, "Smaller text") }
            IconButton({ size = (size + 2).coerceAtMost(32f) }) { Icon(Icons.Outlined.TextIncrease, "Bigger text") }
        }
        SelectionContainer {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 120.dp)) {
                doc.pages.forEachIndexed { i, p ->
                    val paras = (p.text ?: "").split(Regex("\n\\s*\n")).map { it.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }
                    if (doc.pages.size > 1) Text("Page ${i + 1}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                    if (paras.isEmpty() && !loading) Text("No text found on this page.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    paras.forEach { Text(it, fontSize = size.sp, lineHeight = (size * 1.55f).sp, fontFamily = FontFamily.Serif, modifier = Modifier.padding(bottom = 12.dp)) }
                }
            }
        }
    }
}

private enum class TextTab(val label: String) { SCAN("Scan"), TEXT("Text") }

/** Recognized text: Scan and Text tabs with action chips on both (round 2, item 8 A). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextScreen(nav: NavHostController, docId: String, startPage: Int) {
    val docs by Repository.docs.collectAsStateWithLifecycle()
    val doc = docs.firstOrNull { it.id == docId } ?: run { LaunchedEffect(Unit) { nav.popBackStack() }; return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var tab by remember { mutableStateOf(TextTab.SCAN) }
    var loading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var editing by remember { mutableStateOf<Page?>(null) }
    val pager = rememberPagerState(startPage.coerceIn(0, (doc.pages.size - 1).coerceAtLeast(0))) { doc.pages.size }
    LaunchedEffect(docId) { if (doc.pages.any { it.text == null }) { loading = true; Ocr.ensureAll(docId); loading = false } }
    LaunchedEffect(pager.currentPage) { selected = emptySet() }

    fun shareText(t: String) = ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share text"))
    fun exportAs(f: ExportFormat) = scope.launch {
        val files = Exporter.export(ctx, doc, ExportOptions(f, doc.pages, Settings.value.wordAsImages))
        if (files.isNotEmpty()) ctx.startActivity(Exporter.shareIntent(ctx, files, f.mime, doc.name))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 19.sp) },
                navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { AssistChip({}, { Text("Latin") }, leadingIcon = { Icon(Icons.Outlined.Translate, null, Modifier.size(18.dp)) }, modifier = Modifier.padding(end = 8.dp)) }
            )
        },
        snackbarHost = { SnackbarHost(snack) }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            TabRow(tab.ordinal, Modifier.padding(horizontal = 12.dp)) { TextTab.entries.forEach { t -> Tab(tab == t, { tab = t }, text = { Text(t.label) }) } }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(true, { Exporter.copyText(ctx, doc.allText); scope.launch { snack.showSnackbar("Copied all text") } }, { Text("Copy all") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp)) })
                AssistChip({ shareText(doc.allText) }, { Text("Share") }, leadingIcon = { Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)) })
                AssistChip({ exportAs(ExportFormat.TEXT) }, { Text(".txt") }, leadingIcon = { Icon(Icons.Outlined.TextFields, null, Modifier.size(18.dp)) })
                AssistChip({ exportAs(ExportFormat.WORD) }, { Text("Word") }, leadingIcon = { Icon(Icons.Outlined.Description, null, Modifier.size(18.dp)) })
            }
            if (loading) Row(Modifier.padding(16.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp)); Text("Reading text…")
            }
            when (tab) {
                TextTab.SCAN -> Box(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    HorizontalPager(pager, Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) { i ->
                        val p = doc.pages[i]
                        ScanWithLines(doc, p, if (i == pager.currentPage) selected else emptySet()) { idx ->
                            selected = if (idx in selected) selected - idx else selected + idx
                        }
                    }
                    val p = doc.pages.getOrNull(pager.currentPage)
                    if (selected.isNotEmpty() && p != null) {
                        val text = selected.sorted().mapNotNull { p.lines.getOrNull(it)?.text }.joinToString("\n")
                        Surface(color = Color(0xFF2F3036), shape = RoundedCornerShape(8.dp), shadowElevation = 6.dp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)) {
                            Row {
                                TextButton({ Exporter.copyText(ctx, text); selected = emptySet(); scope.launch { snack.showSnackbar("Copied") } }) { Text("Copy", color = Color.White) }
                                TextButton({ shareText(text) }) { Text("Share", color = Color.White) }
                                TextButton({ selected = p.lines.indices.toSet() }) { Text("Select all", color = Color.White) }
                            }
                        }
                    }
                    if (doc.pages.size > 1) Text(
                        "${pager.currentPage + 1} / ${doc.pages.size}", color = Color.White, fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(CircleShape).background(Color(0xBF141620)).padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                TextTab.TEXT -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp, 4.dp, 20.dp, 40.dp)) {
                    Text("Tap a line on the Scan tab to copy just that line.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    doc.pages.forEachIndexed { i, p ->
                        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Page ${i + 1}", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                            TextButton({ editing = p }) { Text("Fix mistakes") }
                        }
                        SelectionContainer { Text(p.text?.ifBlank { "No text found on this page." } ?: "…", style = MaterialTheme.typography.bodyLarge) }
                    }
                }
            }
        }
    }
    editing?.let { p ->
        var t by remember(p.id) { mutableStateOf(p.text ?: "") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Fix mistakes") },
            text = { OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth().heightIn(min = 200.dp)) },
            confirmButton = { TextButton({ Repository.updatePage(docId, p.id) { it.copy(text = t) }; editing = null }) { Text("Save") } },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } },
        )
    }
}

/** The page image with a box over every recognized line; tap a line to select it. */
@Composable
private fun ScanWithLines(doc: Doc, p: Page, selected: Set<Int>, onTap: (Int) -> Unit) {
    val size = remember(p.id, p.version) {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(Repository.processed(doc.id, p.id).path, o)
        (o.outWidth.coerceAtLeast(1)) to (o.outHeight.coerceAtLeast(1))
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val ratio = size.first.toFloat() / size.second
        val w = if (maxWidth / maxHeight > ratio) maxHeight * ratio else maxWidth
        val h = w / ratio
        Box(Modifier.size(w, h).background(Color.White)) {
            PageImage(doc, p, Modifier.fillMaxSize())
            p.lines.forEachIndexed { i, l ->
                val on = i in selected
                Box(
                    Modifier.offset(w * l.l, h * l.t).size(w * (l.r - l.l), h * (l.b - l.t))
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (on) Color(0x66A98BFF) else Color(0x1A6750A4))
                        .then(if (on) Modifier.border(1.dp, Color(0xFF6750A4), RoundedCornerShape(2.dp)) else Modifier)
                        .clickable { onTap(i) }
                )
            }
        }
    }
}

