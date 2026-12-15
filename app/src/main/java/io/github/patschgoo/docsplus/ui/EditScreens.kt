package io.github.patschgoo.docsplus.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.patschgoo.docsplus.data.Doc
import io.github.patschgoo.docsplus.data.Enhance
import io.github.patschgoo.docsplus.data.Page
import io.github.patschgoo.docsplus.data.PageLayout
import io.github.patschgoo.docsplus.data.PaperSize
import io.github.patschgoo.docsplus.data.Preset
import io.github.patschgoo.docsplus.data.Pt
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.export.Exporter
import io.github.patschgoo.docsplus.image.Detector
import io.github.patschgoo.docsplus.image.Layout
import io.github.patschgoo.docsplus.image.Pipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class Tool { NONE, ENHANCE, LAYOUT }
private enum class EnhanceTab(val label: String) { PRESETS("Presets"), FIX("Fix"), ADJUST("Adjust") }

/** Processes a page in the background and remembers which pages are busy. */
object Processing {
    val busy = mutableStateMapOf<String, Boolean>()
}

suspend fun reprocess(docId: String, pageId: String) {
    val p = Repository.doc(docId)?.pages?.firstOrNull { it.id == pageId } ?: return
    Processing.busy[pageId] = true
    try { Repository.process(docId, p) } finally { Processing.busy.remove(pageId) }
}

/** After scanning: shows the finished result first (round 1, item 4 C), with tools below. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(nav: NavHostController, docId: String, startPage: Int) {
    val docs by Repository.docs.collectAsStateWithLifecycle()
    // Leaving the review after deleting every page: don't keep an empty scan.
    DisposableEffect(docId) { onDispose { Repository.dropIfEmpty(docId) } }
    val doc = docs.firstOrNull { it.id == docId } ?: run { LaunchedEffect(Unit) { nav.popBackStack() }; return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(startPage.coerceIn(0, (doc.pages.size - 1).coerceAtLeast(0))) { doc.pages.size }
    var tool by remember { mutableStateOf(Tool.NONE) }
    var rename by remember { mutableStateOf(false) }
    val page = doc.pages.getOrNull(pager.currentPage)

    fun setEnhance(e: Enhance, all: Boolean = false) {
        val targets = if (all) doc.pages else listOfNotNull(page)
        targets.forEach { p -> Repository.updatePage(docId, p.id) { it.copy(enhance = e) } }
        AppScope.launch { targets.forEach { reprocess(docId, it.id) } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(doc.name, maxLines = 1, modifier = Modifier.clickable { rename = true }, fontSize = 19.sp) },
                navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton({
                        AppScope.launch { runCatching { Exporter.autoSave(ctx.applicationContext, doc) } }
                        nav.navigate(Routes.viewer(docId)) { popUpTo(Routes.MAIN) }
                    }) { Icon(Icons.Default.Check, "Save") }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                if (doc.pages.isEmpty()) EmptyState("No pages. Add one with the camera.")
                HorizontalPager(pager, Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp), pageSpacing = 12.dp) { i ->
                    val p = doc.pages[i]
                    Box(Modifier.fillMaxSize().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                        if (tool == Tool.LAYOUT) PaperPreview(doc, p, doc.layout) else PageImage(doc, p, Modifier.fillMaxSize())
                        if (Processing.busy[p.id] == true) LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth())
                    }
                }
                if (doc.pages.size > 1) Text(
                    "${pager.currentPage + 1} / ${doc.pages.size}", color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(CircleShape).background(Color(0xBF141620)).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Column(Modifier.padding(bottom = 16.dp)) {
                    when (tool) {
                        Tool.ENHANCE -> if (page != null) EnhancePanel(doc, page, onChange = { e, all -> setEnhance(e, all) })
                        Tool.LAYOUT -> LayoutPanel(doc.layout) { l -> Repository.update(docId) { it.copy(layout = l) } }
                        Tool.NONE -> Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
                            if (page != null) AssistChip({ nav.navigate(Routes.crop(docId, page.id)) }, { Text("Adjust corners") },
                                leadingIcon = { Icon(Icons.Outlined.Crop, null, Modifier.size(18.dp)) })
                        }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ToolButton(Icons.Outlined.RotateRight, "Rotate") {
                            page?.let { p ->
                                Repository.updatePage(docId, p.id) { it.copy(rotation = (it.rotation + 90) % 360) }
                                AppScope.launch { reprocess(docId, p.id) }
                            }
                        }
                        ToolButton(Icons.Outlined.Crop, "Crop") { page?.let { nav.navigate(Routes.crop(docId, it.id)) } }
                        ToolButton(Icons.Outlined.Tune, "Enhance", tool == Tool.ENHANCE) { tool = if (tool == Tool.ENHANCE) Tool.NONE else Tool.ENHANCE }
                        ToolButton(Icons.Outlined.Description, "Layout", tool == Tool.LAYOUT) { tool = if (tool == Tool.LAYOUT) Tool.NONE else Tool.LAYOUT }
                        ToolButton(Icons.Outlined.AddAPhoto, "Add page") { nav.navigate(Routes.camera(docId)) }
                        ToolButton(Icons.Outlined.ViewModule, "Pages") { nav.navigate(Routes.pages(docId)) }
                        ToolButton(Icons.Outlined.Delete, "Delete") { page?.let { Repository.deletePage(docId, it.id) } }
                    }
                }
            }
        }
    }
    if (rename) TextDialog("Rename", doc.name, "Rename", onDismiss = { rename = false }) { n -> Repository.update(docId) { it.copy(name = n) } }
}

@Composable
fun ToolButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    val c = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp).width(58.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = c)
        Text(label, fontSize = 12.sp, color = c, maxLines = 1)
    }
}

/** Tabs: Presets, Fix, Adjust (round 2, item 4 A). */
@Composable
private fun EnhancePanel(doc: Doc, page: Page, onChange: (Enhance, Boolean) -> Unit) {
    var tab by remember { mutableStateOf(EnhanceTab.PRESETS) }
    val e = page.enhance
    TabRow(tab.ordinal, Modifier.padding(horizontal = 16.dp)) {
        EnhanceTab.entries.forEach { t -> Tab(tab == t, { tab = t }, text = { Text(t.label) }) }
    }
    when (tab) {
        EnhanceTab.PRESETS -> {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Preset.entries.forEach { p ->
                    PresetThumb(doc, page, p, selected = e.preset == p) {
                        val off = p == Preset.ORIGINAL
                        onChange(e.copy(preset = p, magicClean = !off, removeShadows = !off), false)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                AssistChip({ onChange(e, true) }, { Text("Apply to all ${doc.pages.size} pages") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp)) })
            }
        }
        EnhanceTab.FIX -> Column(Modifier.padding(top = 4.dp)) {
            SwitchRow("Magic clean", "Whitens paper, sharpens text", e.magicClean) { onChange(e.copy(magicClean = it), false) }
            SwitchRow("Remove shadows", "Your hand and phone shadow", e.removeShadows) { onChange(e.copy(removeShadows = it), false) }
            SwitchRow("Smooth out wrinkles", "Flattens creases and curled pages", e.smoothWrinkles) { onChange(e.copy(smoothWrinkles = it), false) }
            SwitchRow("Remove fingers", "Erases fingertips at the edges", e.removeFingers) { onChange(e.copy(removeFingers = it), false) }
        }
        EnhanceTab.ADJUST -> Column(Modifier.padding(16.dp, 4.dp)) {
            AdjustSlider("Brightness", e.brightness, -50f..50f) { onChange(e.copy(brightness = it), false) }
            AdjustSlider("Contrast", e.contrast, -50f..50f) { onChange(e.copy(contrast = it), false) }
            AdjustSlider("Sharpness", e.sharpness, 0f..100f) { onChange(e.copy(sharpness = it), false) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ onChange(e.copy(brightness = 0, contrast = 0, sharpness = 0), false) }) { Text("Reset") }
            }
        }
    }
}

@Composable
private fun AdjustSlider(label: String, value: Int, range: ClosedFloatingPointRange<Float>, onDone: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(if (range.start < 0 && v > 0) "+${v.roundToInt()}" else "${v.roundToInt()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // Only re-render when the finger lifts: processing a full page takes a moment.
    Slider(v, { v = it }, valueRange = range, onValueChangeFinished = { onDone(v.roundToInt()) })
}

@Composable
private fun PresetThumb(doc: Doc, page: Page, preset: Preset, selected: Boolean, onClick: () -> Unit) {
    var bmp by remember(page.id, page.corners, page.rotation, preset) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(page.id, page.corners, page.rotation, preset) {
        bmp = withContext(Dispatchers.Default) {
            val off = preset == Preset.ORIGINAL
            runCatching {
                Pipeline.render(Repository.original(doc.id, page.id), page.copy(enhance = Enhance(preset = preset, magicClean = !off, removeShadows = !off)), 360)
            }.getOrNull()
        }
    }
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(56.dp, 76.dp).clip(RoundedCornerShape(6.dp))
                .border(BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(6.dp))
                .background(Color.White)
        ) { bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) } }
        Text(preset.label, fontSize = 12.sp, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
    }
}

/** Fit to scan, A4, Letter, Custom… (round 2, item 5 A). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayoutPanel(l: PageLayout, onChange: (PageLayout) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        PaperSize.entries.forEach { p ->
            FilterChip(l.paper == p && !l.custom, { onChange(l.copy(paper = p, custom = false)) }, { Text(p.label) },
                leadingIcon = if (l.paper == p && !l.custom) ({ Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }) else null)
        }
        FilterChip(l.custom, { custom = true }, { Text("Custom…") }, leadingIcon = { Icon(Icons.Outlined.Tune, null, Modifier.size(18.dp)) })
    }
    if (custom) ModalBottomSheet(onDismissRequest = { custom = false }) {
        var paper by remember { mutableStateOf(if (l.paper == PaperSize.FIT) PaperSize.A4 else l.paper) }
        var pos by remember { mutableIntStateOf(l.position) }
        var margin by remember { mutableFloatStateOf(l.marginMm.toFloat()) }
        Column(Modifier.padding(24.dp, 0.dp, 24.dp, 32.dp)) {
            Text("Custom layout", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Text("Paper", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(PaperSize.A4, PaperSize.LETTER).forEach { p -> FilterChip(paper == p, { paper = p }, { Text(p.label) }) }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Position", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (r in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (c in 0..2) {
                            val i = r * 3 + c
                            Box(
                                Modifier.size(28.dp).clip(RoundedCornerShape(7.dp))
                                    .background(if (pos == i) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .border(1.5.dp, if (pos == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(7.dp))
                                    .clickable { pos = i }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row { Text("Margin", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge); Text("${margin.roundToInt()} mm") }
            Slider(margin, { margin = it }, valueRange = 0f..40f)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ custom = false }) { Text("Cancel") }
                TextButton({ onChange(PageLayout(paper, true, pos, margin.roundToInt())); custom = false }) { Text("Apply") }
            }
        }
    }
}

/** The page on its paper, as it will be exported. */
@Composable
fun PaperPreview(doc: Doc, page: Page, l: PageLayout) {
    val f = Repository.processed(doc.id, page.id)
    var size by remember(page.id, page.version) { mutableStateOf<IntSize?>(null) }
    LaunchedEffect(page.id, page.version) {
        size = withContext(Dispatchers.IO) {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(f.path, o)
            if (o.outWidth > 0) IntSize(o.outWidth, o.outHeight) else null
        }
    }
    val s = size ?: return
    val pl = Layout.place(s.width, s.height, l)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val ratio = pl.pageW / pl.pageH
        val w = if (maxWidth / maxHeight > ratio) maxHeight * ratio else maxWidth
        val h = w / ratio
        Box(Modifier.size(w, h).background(Color.White)) {
            val k = w / pl.pageW
            Box(Modifier.offset(k * pl.dest.left, k * pl.dest.top).size(k * pl.dest.width(), k * pl.dest.height())) {
                PageImage(doc, page, Modifier.fillMaxSize())
            }
        }
    }
}

/** Corners, edge handles, magnifier and Snap (round 2, item 3 A). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropScreen(nav: NavHostController, docId: String, pageId: String) {
    val doc = Repository.doc(docId)
    val page = doc?.pages?.firstOrNull { it.id == pageId }
    if (doc == null || page == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return }
    val scope = rememberCoroutineScope()
    var img by remember { mutableStateOf<ImageBitmap?>(null) }
    var src by remember { mutableStateOf<Bitmap?>(null) }
    var corners by remember { mutableStateOf(page.corners ?: full) }
    var drag by remember { mutableStateOf<Int?>(null) } // 0..3 corner, 4..7 edge
    var touch by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(pageId) {
        val b = withContext(Dispatchers.IO) { Pipeline.decode(Repository.original(docId, pageId), 2000) }
        src = b; img = b.asImageBitmap()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Adjust edges") },
                navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    TextButton({ corners = page.corners ?: full }) { Text("Reset") }
                    IconButton({
                        Repository.updatePage(docId, pageId) { it.copy(corners = corners) }
                        AppScope.launch { reprocess(docId, pageId) }
                        nav.popBackStack()
                    }) { Icon(Icons.Default.Check, "Done") }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF1D1E22))) {
                val image = img
                val density = LocalDensity.current
                if (image != null) {
                    val cw = with(density) { maxWidth.toPx() } - with(density) { 48.dp.toPx() }
                    val ch = with(density) { maxHeight.toPx() } - with(density) { 48.dp.toPx() }
                    val sc = minOf(cw / image.width, ch / image.height)
                    val dw = image.width * sc; val dh = image.height * sc
                    val ox = (cw - dw) / 2 + with(density) { 24.dp.toPx() }
                    val oy = (ch - dh) / 2 + with(density) { 24.dp.toPx() }
                    fun toScreen(p: Pt) = Offset(ox + p.x * dw, oy + p.y * dh)
                    fun toImg(o: Offset) = Pt(((o.x - ox) / dw).coerceIn(0f, 1f), ((o.y - oy) / dh).coerceIn(0f, 1f))
                    val handleR = with(density) { 26.dp.toPx() }
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(ox, oy, dw, dh) {
                          detectDragGestures(
                            onDragStart = { o ->
                                val pts = corners.map { toScreen(it) }
                                val mids = (0..3).map { i -> (pts[i] + pts[(i + 1) % 4]) / 2f }
                                val all = pts + mids
                                val best = all.indices.minByOrNull { (all[it] - o).getDistance() }
                                drag = best?.takeIf { (all[it] - o).getDistance() < handleR * 1.6f }
                                touch = o
                            },
                            onDragEnd = { drag = null; touch = null },
                            onDragCancel = { drag = null; touch = null },
                            onDrag = { change, d ->
                                change.consume()
                                val o = change.position
                                touch = o
                                val k = drag ?: return@detectDragGestures
                                corners = if (k < 4) corners.mapIndexed { i, p -> if (i == k) toImg(toScreen(p) + d) else p }
                                else {
                                    val a = k - 4; val b = (a + 1) % 4
                                    corners.mapIndexed { i, p -> if (i == a || i == b) toImg(toScreen(p) + d) else p }
                                }
                            }
                          )
                        }
                    ) {
                        drawImage(image, dstOffset = IntOffset(ox.toInt(), oy.toInt()), dstSize = IntSize(dw.toInt(), dh.toInt()))
                        val pts = corners.map { toScreen(it) }
                        val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                        drawPath(path, ScanPurple.copy(alpha = .15f))
                        drawPath(path, ScanPurple, style = Stroke(2.dp.toPx()))
                        pts.forEachIndexed { i, p ->
                            drawCircle(if (drag == i) ScanPurple else Color.White, 12.dp.toPx(), p)
                            drawCircle(ScanPurple, 12.dp.toPx(), p, style = Stroke(3.dp.toPx()))
                        }
                        // Edge handles: drag a whole side for curved or bent pages.
                        for (i in 0..3) {
                            val a = pts[i]; val b = pts[(i + 1) % 4]
                            val m = (a + b) / 2f
                            drawCircle(if (drag == 4 + i) ScanPurple else Color.White, 8.dp.toPx(), m)
                            drawCircle(ScanPurple, 8.dp.toPx(), m, style = Stroke(2.5.dp.toPx()))
                        }
                        // Magnifier: shows the photo under the finger, enlarged.
                        val t = touch
                        if (t != null && drag != null) {
                            val r = 60.dp.toPx()
                            val onLeft = t.x > size.width / 2 || t.y > r * 3
                            val c = Offset(if (onLeft) r + 16.dp.toPx() else size.width - r - 16.dp.toPx(), r + 16.dp.toPx())
                            val zoom = 2.5f
                            val focus = if (drag!! < 4) pts[drag!!] else (pts[drag!! - 4] + pts[(drag!! - 3) % 4]) / 2f
                            val srcHalf = r / zoom / sc
                            val ix = ((focus.x - ox) / sc - srcHalf).toInt()
                            val iy = ((focus.y - oy) / sc - srcHalf).toInt()
                            val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
                            clipPath(circle) {
                                drawRect(Color(0xFF333333), topLeft = c - Offset(r, r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2))
                                val sx = ix.coerceIn(0, image.width - 1); val sy = iy.coerceIn(0, image.height - 1)
                                val sw = (srcHalf * 2).toInt().coerceAtMost(image.width - sx).coerceAtLeast(1)
                                val sh = (srcHalf * 2).toInt().coerceAtMost(image.height - sy).coerceAtLeast(1)
                                val k = (r * 2) / (srcHalf * 2)
                                drawImage(
                                    image, srcOffset = IntOffset(sx, sy), srcSize = IntSize(sw, sh),
                                    dstOffset = IntOffset((c.x - r + (sx - ix) * k).toInt(), (c.y - r + (sy - iy) * k).toInt()),
                                    dstSize = IntSize((sw * k).toInt(), (sh * k).toInt())
                                )
                                drawLine(ScanPurple, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.5.dp.toPx())
                                drawLine(ScanPurple, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.5.dp.toPx())
                            }
                            drawCircle(Color.White, r, c, style = Stroke(3.dp.toPx()))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp, 12.dp, 12.dp, 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                AssistChip({ src?.let { b -> scope.launch { corners = withContext(Dispatchers.Default) { Detector.snap(b, corners) } } } },
                    { Text("Snap to edges") }, leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(18.dp)) })
                AssistChip({ src?.let { b -> scope.launch { corners = withContext(Dispatchers.Default) { Detector.detect(b) } ?: corners } } },
                    { Text("Detect again") }, leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp)) })
                AssistChip({ corners = full }, { Text("Whole photo") }, leadingIcon = { Icon(Icons.Outlined.CropFree, null, Modifier.size(18.dp)) })
            }
        }
    }
}

private val full = listOf(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0f, 1f))
