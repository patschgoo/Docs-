package io.github.patschgoo.docsplus.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import io.github.patschgoo.docsplus.data.Doc
import io.github.patschgoo.docsplus.data.ExportFormat
import io.github.patschgoo.docsplus.data.Page
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.Settings
import io.github.patschgoo.docsplus.image.Layout
import io.github.patschgoo.docsplus.image.Pipeline
import io.github.patschgoo.docsplus.ocr.Ocr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

data class ExportOptions(
    val format: ExportFormat,
    val pages: List<Page>,
    val wordAsImages: Boolean = false,
    val searchablePdf: Boolean = true,
    val quality: Int = 90,
)

/** Builds export files (PDF, JPG, PNG, Word, text) and hands them to other apps. */
object Exporter {

    fun safeName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "Scan" }.take(80)

    private fun outDir(context: Context) = File(context.cacheDir, "exports").apply { mkdirs() }

    private fun pageBitmap(doc: Doc, page: Page, longSide: Int): Bitmap? {
        val f = Repository.processed(doc.id, page.id)
        if (!f.exists()) return null
        return Pipeline.decode(f, longSide)
    }

    suspend fun export(context: Context, doc: Doc, o: ExportOptions): List<File> = withContext(Dispatchers.IO) {
        outDir(context).listFiles()?.forEach { it.delete() }
        val base = safeName(doc.name)
        val needText = o.format == ExportFormat.TEXT || (o.format == ExportFormat.WORD) || (o.format == ExportFormat.PDF && o.searchablePdf)
        val pages = if (needText) o.pages.map { Ocr.ensure(doc.id, it) } else o.pages
        val longSide = when { o.quality >= 90 -> 2400; o.quality >= 70 -> 1800; else -> 1200 }
        when (o.format) {
            ExportFormat.PDF -> listOf(File(outDir(context), "$base.pdf").also { writePdf(doc, pages, it, o, longSide) })
            ExportFormat.JPG, ExportFormat.PNG -> pages.mapIndexedNotNull { i, p ->
                val b = pageBitmap(doc, p, longSide) ?: return@mapIndexedNotNull null
                val c = Layout.compose(b, doc.layout, longSide)
                val ext = o.format.ext
                val f = File(outDir(context), if (pages.size == 1) "$base.$ext" else "$base ${i + 1}.$ext")
                FileOutputStream(f).use {
                    c.compress(if (o.format == ExportFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, o.quality, it)
                }
                if (c !== b) c.recycle()
                b.recycle()
                f
            }
            ExportFormat.WORD -> {
                val content = pages.map { p ->
                    val img = if (o.wordAsImages) pageBitmap(doc, p, 1600)?.let { b ->
                        val bos = ByteArrayOutputStream()
                        b.compress(Bitmap.CompressFormat.JPEG, 85, bos)
                        Docx.Img(bos.toByteArray(), b.width, b.height).also { b.recycle() }
                    } else null
                    val paras = (p.text ?: "").split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
                    Docx.PageContent(img, paras)
                }
                listOf(File(outDir(context), "$base.docx").also { Docx.write(it, doc.name, content) })
            }
            ExportFormat.TEXT -> listOf(File(outDir(context), "$base.txt").also { f ->
                f.writeText(pages.mapNotNull { it.text?.takeIf { t -> t.isNotBlank() } }.joinToString("\n\n"))
            })
        }
    }

    private fun writePdf(doc: Doc, pages: List<Page>, out: File, o: ExportOptions, longSide: Int) {
        val pdf = PdfDocument()
        val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        // Nearly invisible text on top of the picture makes the PDF searchable and copyable.
        val textPaint = Paint().apply { color = Color.argb(1, 0, 0, 0); isAntiAlias = false }
        pages.forEachIndexed { i, p ->
            val b = pageBitmap(doc, p, longSide) ?: return@forEachIndexed
            val pl = Layout.place(b.width, b.height, doc.layout)
            val info = PdfDocument.PageInfo.Builder(pl.pageW.toInt(), pl.pageH.toInt(), i + 1).create()
            val page = pdf.startPage(info)
            val c = page.canvas
            c.drawColor(Color.WHITE)
            c.drawBitmap(b, null, pl.dest, bmpPaint)
            if (o.searchablePdf) {
                for (l in p.lines) {
                    val left = pl.dest.left + l.l * pl.dest.width()
                    val top = pl.dest.top + l.t * pl.dest.height()
                    val w = (l.r - l.l) * pl.dest.width()
                    val h = (l.b - l.t) * pl.dest.height()
                    if (w <= 1 || h <= 1) continue
                    textPaint.textSize = h * 0.85f
                    textPaint.textScaleX = 1f
                    val tw = textPaint.measureText(l.text)
                    if (tw > 0) textPaint.textScaleX = w / tw
                    c.drawText(l.text, left, top + h * 0.8f, textPaint)
                }
            }
            pdf.finishPage(page)
            b.recycle()
        }
        FileOutputStream(out).use { pdf.writeTo(it) }
        pdf.close()
    }

    fun uri(context: Context, f: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)

    /** Saves to Downloads/Docs+. Returns how many files were saved. */
    fun saveToDownloads(context: Context, files: List<File>, mime: String): Int {
        var n = 0
        for (f in files) {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, f.name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Docs+")
                }
                val u = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: continue
                context.contentResolver.openOutputStream(u)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Docs+").apply { mkdirs() }
                f.copyTo(File(dir, f.name), overwrite = true)
            }
            n++
        }
        return n
    }

    /** Saves into a folder the person picked with Android's folder picker. */
    fun saveToTree(context: Context, tree: Uri, files: List<File>, mime: String): Int {
        val dir = DocumentFile.fromTreeUri(context, tree) ?: return 0
        var n = 0
        for (f in files) {
            dir.findFile(f.name)?.delete()
            val d = dir.createFile(mime, f.name) ?: continue
            context.contentResolver.openOutputStream(d.uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            n++
        }
        return n
    }

    fun shareIntent(context: Context, files: List<File>, mime: String, subject: String, email: Boolean = false): Intent {
        val uris = ArrayList(files.map { uri(context, it) })
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        i.type = if (email) "message/rfc822" else mime
        i.putExtra(Intent.EXTRA_SUBJECT, subject)
        i.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(i, if (email) "Send by email" else "Share")
    }

    fun copyText(context: Context, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("Recognized text", text))
    }

    fun print(context: Context, pdf: File, name: String) {
        val pm = context.getSystemService(PrintManager::class.java)
        pm.print(name, object : PrintDocumentAdapter() {
            override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?, cb: LayoutResultCallback, extras: Bundle?) {
                if (cancel?.isCanceled == true) { cb.onLayoutCancelled(); return }
                cb.onLayoutFinished(PrintDocumentInfo.Builder(pdf.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
            }

            override fun onWrite(pages: Array<out PageRange>?, dest: ParcelFileDescriptor, cancel: CancellationSignal?, cb: WriteResultCallback) {
                FileOutputStream(dest.fileDescriptor).use { out -> pdf.inputStream().use { it.copyTo(out) } }
                cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            }
        }, null)
    }

    /** "Auto-save copies to a folder": called whenever a scan is finished. */
    suspend fun autoSave(context: Context, doc: Doc) {
        val s = Settings.value
        val tree = s.autoSaveTree ?: return
        if (!s.autoSave) return
        val files = export(context, doc, ExportOptions(s.autoSaveFormat, doc.pages, s.wordAsImages, s.searchablePdf))
        withContext(Dispatchers.IO) { runCatching { saveToTree(context, Uri.parse(tree), files, s.autoSaveFormat.mime) } }
    }
}
