package io.github.patschgoo.docsplus.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.patschgoo.docsplus.data.Doc
import io.github.patschgoo.docsplus.data.PagesView
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.Settings
import kotlinx.coroutines.launch

/** Page editor with Grid / Strip / List buttons (round 2, item 6 B). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PagesScreen(nav: NavHostController, docId: String) {
    val docs by Repository.docs.collectAsStateWithLifecycle()
    val doc = docs.firstOrNull { it.id == docId } ?: run { LaunchedEffect(Unit) { nav.popBackStack() }; return }
    val settings by Settings.state.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf(0) }
    var export by remember { mutableStateOf(false) }
    val sel = selected.coerceIn(0, (doc.pages.size - 1).coerceAtLeast(0))
    val page = doc.pages.getOrNull(sel)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 19.sp) },
                navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { IconButton({ nav.navigate(Routes.camera(docId)) }) { Icon(Icons.Default.Add, "Add page") } }
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(8.dp, 8.dp, 8.dp, 24.dp), horizontalArrangement = Arrangement.SpaceAround) {
                    ToolButton(Icons.Outlined.RotateRight, "Rotate") {
                        page?.let { p ->
                            Repository.updatePage(docId, p.id) { it.copy(rotation = (it.rotation + 90) % 360) }
                            AppScope.launch { reprocess(docId, p.id) }
                        }
                    }
                    ToolButton(Icons.Outlined.Crop, "Edit") { page?.let { nav.navigate(Routes.review(docId, sel)) } }
                    ToolButton(Icons.Outlined.Delete, "Delete") { page?.let { Repository.deletePage(docId, it.id) } }
                    ToolButton(Icons.Outlined.Share, "Export") { export = true }
                }
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                PagesView.entries.forEachIndexed { i, v ->
                    SegmentedButton(
                        selected = settings.pagesView == v,
                        onClick = { Settings.edit { it.copy(pagesView = v) } },
                        shape = SegmentedButtonDefaults.itemShape(i, PagesView.entries.size),
                    ) { Text(v.label) }
                }
            }
            Text(
                "${pagesLabel(doc.pages.size)} · " + if (settings.pagesView == PagesView.STRIP) "Use the arrows to move a page" else "Hold and drag to reorder",
                Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            when (settings.pagesView) {
                PagesView.GRID -> PagesGrid(doc, sel) { selected = it }
                PagesView.STRIP -> PagesStrip(doc, sel) { selected = it }
                PagesView.LIST -> PagesList(doc, sel) { selected = it }
            }
        }
    }
    if (export) ExportSheet(doc, doc.pages, onDismiss = { export = false })
}

@Composable
private fun PagesGrid(doc: Doc, sel: Int, onSelect: (Int) -> Unit) {
    val state = rememberLazyGridState()
    var dragIndex by remember { mutableStateOf<Int?>(null) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    LazyVerticalGrid(
        GridCells.Adaptive(100.dp), state = state, contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.pointerInput(doc.pages.size) {
            detectDragGesturesAfterLongPress(
                onDragStart = { o ->
                    dragIndex = state.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                        o.x >= item.offset.x && o.x <= item.offset.x + item.size.width && o.y >= item.offset.y && o.y <= item.offset.y + item.size.height
                    }?.index
                    dragDelta = Offset.Zero
                    dragIndex?.let(onSelect)
                },
                onDrag = { change, amount ->
                    change.consume()
                    dragDelta += amount
                    val from = dragIndex ?: return@detectDragGesturesAfterLongPress
                    val cur = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == from } ?: return@detectDragGesturesAfterLongPress
                    val p = Offset(cur.offset.x + cur.size.width / 2f, cur.offset.y + cur.size.height / 2f) + dragDelta
                    val target = state.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                        p.x >= item.offset.x && p.x <= item.offset.x + item.size.width && p.y >= item.offset.y && p.y <= item.offset.y + item.size.height
                    }
                    if (target != null && target.index != from && target.index < doc.pages.size) {
                        Repository.movePage(doc.id, from, target.index)
                        dragDelta += Offset((cur.offset.x - target.offset.x).toFloat(), (cur.offset.y - target.offset.y).toFloat())
                        dragIndex = target.index
                        onSelect(target.index)
                    }
                },
                onDragEnd = { dragIndex = null; dragDelta = Offset.Zero },
                onDragCancel = { dragIndex = null; dragDelta = Offset.Zero },
            )
        }
    ) {
        itemsIndexed(doc.pages, key = { _, p -> p.id }) { i, p ->
            val dragging = dragIndex == i
            Column(
                Modifier.graphicsLayer {
                    if (dragging) { translationX = dragDelta.x; translationY = dragDelta.y; scaleX = 1.06f; scaleY = 1.06f; rotationZ = -3f }
                }.clickable { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(0.707f).then(if (dragging) Modifier.shadow(10.dp) else Modifier)
                        .border(BorderStroke(if (i == sel) 3.dp else 1.dp, if (i == sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                        .background(Color.White)
                ) { PageImage(doc, p, Modifier.fillMaxSize(), maxSide = 500) }
                Text("${i + 1}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PagesStrip(doc: Doc, sel: Int, onSelect: (Int) -> Unit) {
    val pager = rememberPagerState(sel) { doc.pages.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) { onSelect(pager.currentPage) }
    Column(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh), contentPadding = PaddingValues(24.dp), pageSpacing = 12.dp) { i ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { PageImage(doc, doc.pages[i], Modifier.fillMaxSize()) }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (sel > 0) { Repository.movePage(doc.id, sel, sel - 1); scope.launch { pager.scrollToPage(sel - 1) } } }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Move page earlier")
            }
            LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(doc.pages, key = { _, p -> p.id }) { i, p ->
                    Box(
                        Modifier.size(44.dp, 62.dp).clip(RoundedCornerShape(4.dp))
                            .border(2.dp, if (i == sel) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(4.dp))
                            .background(Color.White).clickable { scope.launch { pager.animateScrollToPage(i) } }
                    ) { PageImage(doc, p, Modifier.fillMaxSize(), maxSide = 300) }
                }
            }
            IconButton({ if (sel < doc.pages.size - 1) { Repository.movePage(doc.id, sel, sel + 1); scope.launch { pager.scrollToPage(sel + 1) } } }) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Move page later")
            }
        }
    }
}

@Composable
private fun PagesList(doc: Doc, sel: Int, onSelect: (Int) -> Unit) {
    val state = rememberLazyListState()
    var dragIndex by remember { mutableStateOf<Int?>(null) }
    var dragY by remember { mutableStateOf(0f) }
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
        itemsIndexed(doc.pages, key = { _, p -> p.id }) { i, p ->
            val dragging = dragIndex == i
            Row(
                Modifier.fillMaxWidth()
                    .graphicsLayer { if (dragging) translationY = dragY }
                    .background(if (i == sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable { onSelect(i) }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.DragIndicator, "Drag to reorder", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp).pointerInput(doc.pages.size, i) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { dragIndex = i; dragY = 0f; onSelect(i) },
                            onDrag = { change, amount ->
                                change.consume()
                                dragY += amount.y
                                val from = dragIndex ?: return@detectDragGesturesAfterLongPress
                                val info = state.layoutInfo.visibleItemsInfo
                                val cur = info.firstOrNull { it.index == from } ?: return@detectDragGesturesAfterLongPress
                                val mid = cur.offset + cur.size / 2 + dragY
                                val target = info.firstOrNull { mid >= it.offset && mid <= it.offset + it.size }
                                if (target != null && target.index != from) {
                                    Repository.movePage(doc.id, from, target.index)
                                    dragY += (cur.offset - target.offset)
                                    dragIndex = target.index
                                    onSelect(target.index)
                                }
                            },
                            onDragEnd = { dragIndex = null; dragY = 0f },
                            onDragCancel = { dragIndex = null; dragY = 0f },
                        )
                    }
                )
                Box(Modifier.size(52.dp, 72.dp).clip(RoundedCornerShape(4.dp)).background(Color.White)) { PageImage(doc, p, Modifier.fillMaxSize(), maxSide = 300) }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text("Page ${i + 1}", style = MaterialTheme.typography.titleMedium)
                    val first = p.text?.lineSequence()?.firstOrNull { it.isNotBlank() }
                    Text(first ?: p.enhance.preset.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (i == sel) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        item { Box(Modifier.height(8.dp)) }
    }
}
