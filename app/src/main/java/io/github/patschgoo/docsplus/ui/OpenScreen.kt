package io.github.patschgoo.docsplus.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.text.Layout as TextLayout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import io.github.patschgoo.docsplus.data.Enhance
import io.github.patschgoo.docsplus.data.Preset
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.export.Docx
import io.github.patschgoo.docsplus.export.Exporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private sealed interface Opened {
    data class Pdf(val file: File, val pages: Int) : Opened
    data class Picture(val bitmap: Bitmap) : Opened
    data class Word(val blocks: List<Docx.Block>) : Opened
    data class Failed(val why: String) : Opened
}

/** Viewer for PDF, image and Word files opened from other apps ("Open with Docs+"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenScreen(nav: NavHostController, uri: Uri, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var opened by remember(uri) { mutableStateOf<Opened?>(null) }
    var busy by remember { mutableStateOf(false) }
    val name = remember(uri) { displayName(ctx, uri) }
    LaunchedEffect(uri) { opened = withContext(Dispatchers.IO) { open(ctx, uri, name) } }

    fun close() { onClose(); nav.popBackStack() }

    /** Turns the file into a Docs+ scan so it can be cleaned up, read, converted and exported. */
    fun import() {
        val o = opened ?: return
        busy = true
        AppScope.launch {
            val doc = Repository.newDoc(name.substringBeforeLast('.'))
            val plain = Enhance(preset = Preset.ORIGINAL, magicClean = false, removeShadows = false)
            when (o) {
                is Opened.Pdf -> renderPdf(o.file).forEach { b -> Repository.addPage(doc.id, b, null, plain); b.recycle() }
                is Opened.Picture -> Repository.addPage(doc.id, o.bitmap, null, plain)
                is Opened.Word -> {
                    val pdf = File(ctx.cacheDir, "word.pdf")
                    wordToPdf(o.blocks, pdf)
                    renderPdf(pdf).forEach { b -> Repository.addPage(doc.id, b, null, plain); b.recycle() }
                }
                is Opened.Failed -> Unit
            }
            withContext(Dispatchers.Main) {
                busy = false
                onClose()
                nav.navigate(Routes.viewer(doc.id)) { popUpTo(Routes.MAIN) }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 19.sp) },
                navigationIcon = { IconButton({ close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            when (val o = opened) {
                null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is Opened.Failed -> EmptyState(o.why)
                is Opened.Picture -> ZoomBox { Image(o.bitmap.asImageBitmap(), null, Modifier.fillMaxSize().padding(16.dp), contentScale = ContentScale.Fit) }
                is Opened.Pdf -> PdfPages(o)
                is Opened.Word -> WordView(o.blocks)
            }
            if (busy) CircularProgressIndicator(Modifier.align(Alignment.Center))
            val o = opened
            if (o != null && o !is Opened.Failed) Surface(
                color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(32.dp), shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth()
            ) {
                Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ToolButton(Icons.Outlined.PostAdd, "Add to library") { import() }
                    if (o is Opened.Word) {
                        ToolButton(Icons.Outlined.PictureAsPdf, "As PDF") {
                            scope.launch {
                                val pdf = File(File(ctx.cacheDir, "exports").apply { mkdirs() }, Exporter.safeName(name.substringBeforeLast('.')) + ".pdf")
                                withContext(Dispatchers.IO) { wordToPdf(o.blocks, pdf) }
                                val n = Exporter.saveToDownloads(ctx, listOf(pdf), "application/pdf")
                                Toast.makeText(ctx, if (n > 0) "Saved to Downloads/Docs+" else "Couldn't save", Toast.LENGTH_SHORT).show()
                            }
                        }
                        ToolButton(Icons.Outlined.ContentCopy, "Copy text") {
                            Exporter.copyText(ctx, Docx.plainText(o.blocks))
                            Toast.makeText(ctx, "Text copied", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        ToolButton(Icons.Outlined.Download, "Save copy") {
                            scope.launch {
                                val f = File(File(ctx.cacheDir, "exports").apply { mkdirs() }, Exporter.safeName(name))
                                withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } } }
                                Exporter.saveToDownloads(ctx, listOf(f), ctx.contentResolver.getType(uri) ?: "application/octet-stream")
                                Toast.makeText(ctx, "Saved to Downloads/Docs+", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    ToolButton(Icons.Outlined.OpenInNew, "Open in…") {
                        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, ctx.contentResolver.getType(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { ctx.startActivity(Intent.createChooser(i, "Open with")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPages(o: Opened.Pdf) {
    LazyColumn(contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 110.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items((0 until o.pages).toList()) { i ->
            var bmp by remember(i) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(i) { bmp = withContext(Dispatchers.IO) { renderPdfPage(o.file, i, 1400) } }
            val b = bmp
            if (b != null) Image(b.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxWidth().background(Color.White), contentScale = ContentScale.FillWidth)
            else Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}

/** Word files are shown reflowed, like reading mode (round 2, item 13 B). */
@Composable
private fun WordView(blocks: List<Docx.Block>) {
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 120.dp)) {
            item {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        FormatBadge("DOCX"); Text("  Read-only", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(blocks) { b ->
                when (b) {
                    is Docx.Para -> {
                        val text = buildAnnotatedString {
                            if (b.bullet) append("•  ")
                            b.runs.forEach { r ->
                                withStyle(SpanStyle(fontWeight = if (r.bold) FontWeight.Bold else null, fontStyle = if (r.italic) FontStyle.Italic else null)) { append(r.text) }
                            }
                        }
                        val size = when (b.heading) { 1 -> 22.sp; 2 -> 19.sp; 3 -> 17.sp; else -> 16.sp }
                        Text(text, fontSize = size, lineHeight = size * 1.45f, fontWeight = if (b.heading > 0) FontWeight.SemiBold else null,
                            modifier = Modifier.padding(top = if (b.heading > 0) 10.dp else 0.dp, bottom = 8.dp, start = if (b.bullet) 8.dp else 0.dp))
                    }
                    is Docx.Table -> Column(Modifier.padding(vertical = 6.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        b.rows.forEach { row ->
                            Row(Modifier.fillMaxWidth()) {
                                row.forEach { cell ->
                                    Text(cell, Modifier.weight(1f).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant).padding(8.dp), fontSize = 14.sp)
                                }
                            }
                        }
                    }
                    Docx.Picture -> Text("[Picture]", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
        }
    }
}

private fun displayName(ctx: Context, uri: Uri): String = runCatching {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment ?: "Document"

private fun open(ctx: Context, uri: Uri, name: String): Opened = runCatching {
    val type = ctx.contentResolver.getType(uri) ?: ""
    val lower = name.lowercase()
    when {
        type == "application/pdf" || lower.endsWith(".pdf") -> {
            val f = File(ctx.cacheDir, "opened.pdf")
            ctx.contentResolver.openInputStream(uri)!!.use { i -> FileOutputStream(f).use { i.copyTo(it) } }
            val n = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> r.pageCount } }
            Opened.Pdf(f, n)
        }
        type.contains("wordprocessingml") || lower.endsWith(".docx") ->
            Opened.Word(ctx.contentResolver.openInputStream(uri)!!.use { Docx.read(it) })
        type.startsWith("image/") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ->
            loadBitmap(ctx, uri)?.let { Opened.Picture(it) } ?: Opened.Failed("Couldn't read this picture.")
        else -> Opened.Failed("Docs+ can open PDF, JPG, PNG and Word (.docx) files.")
    }
}.getOrElse { Opened.Failed("Couldn't open this file: ${it.message}") }

fun renderPdfPage(f: File, index: Int, width: Int): Bitmap? = runCatching {
    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { r ->
            r.openPage(index).use { p ->
                val h = (width.toFloat() * p.height / p.width).toInt()
                val b = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
                b.eraseColor(AColor.WHITE)
                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                b
            }
        }
    }
}.getOrNull()

private fun renderPdf(f: File): List<Bitmap> {
    val n = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> r.pageCount } }
    return (0 until n).mapNotNull { renderPdfPage(f, it, 1800) }
}

/** Lays out a Word file's text on A4 pages. */
fun wordToPdf(blocks: List<Docx.Block>, out: File) {
    val pageW = 595; val pageH = 842; val margin = 56
    val width = pageW - 2 * margin
    val pdf = PdfDocument()
    var pageNo = 0
    var page: PdfDocument.Page? = null
    var y = 0f
    fun newPage() {
        page?.let { pdf.finishPage(it) }
        pageNo++
        page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
        y = margin.toFloat()
    }
    newPage()
    for (b in blocks) {
        val (text, size, bold) = when (b) {
            is Docx.Para -> Triple((if (b.bullet) "•  " else "") + b.runs.joinToString("") { it.text }, when (b.heading) { 1 -> 18f; 2 -> 15f; 3 -> 13f; else -> 11f }, b.heading > 0)
            is Docx.Table -> Triple(b.rows.joinToString("\n") { it.joinToString("   |   ") }, 10f, false)
            Docx.Picture -> Triple("[Picture]", 10f, false)
        }
        val paint = TextPaint().apply { isAntiAlias = true; textSize = size; color = AColor.BLACK; isFakeBoldText = bold }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setAlignment(TextLayout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.2f).build()
        var line = 0
        while (line < layout.lineCount) {
            if (y + (layout.getLineBottom(line) - layout.getLineTop(line)) > pageH - margin) newPage()
            val c = page!!.canvas
            val top = layout.getLineTop(line)
            c.save()
            c.translate(margin.toFloat(), y - top)
            c.clipRect(0, top, width, layout.getLineBottom(line))
            layout.draw(c)
            c.restore()
            y += layout.getLineBottom(line) - top
            line++
        }
        y += size * 0.7f
    }
    page?.let { pdf.finishPage(it) }
    FileOutputStream(out).use { pdf.writeTo(it) }
    pdf.close()
}
