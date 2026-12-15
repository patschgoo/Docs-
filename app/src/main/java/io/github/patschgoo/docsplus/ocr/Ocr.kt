package io.github.patschgoo.docsplus.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.patschgoo.docsplus.data.Page
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.TextLine
import io.github.patschgoo.docsplus.image.Pipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** On-device text recognition with ML Kit (Latin script, works offline). */
object Ocr {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun recognize(bitmap: Bitmap): Pair<String, List<TextLine>> {
        val result = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val lines = mutableListOf<TextLine>()
        val sb = StringBuilder()
        for (block in result.textBlocks) {
            for (line in block.lines) {
                val b = line.boundingBox ?: continue
                lines += TextLine(line.text, b.left / w, b.top / h, b.right / w, b.bottom / h)
            }
            if (sb.isNotEmpty()) sb.append("\n\n")
            sb.append(block.lines.joinToString("\n") { it.text })
        }
        return sb.toString() to lines
    }

    /** Runs recognition for a page if it hasn't been done for its current image. */
    suspend fun ensure(docId: String, page: Page): Page = withContext(Dispatchers.Default) {
        if (page.text != null) return@withContext page
        val f = Repository.processed(docId, page.id)
        if (!f.exists()) return@withContext page
        val bmp = Pipeline.decode(f, 2400)
        val (text, lines) = runCatching { recognize(bmp) }.getOrElse { "" to emptyList() }
        bmp.recycle()
        Repository.updatePage(docId, page.id) { it.copy(text = text, lines = lines) }
        Repository.doc(docId)?.pages?.firstOrNull { it.id == page.id } ?: page
    }

    suspend fun ensureAll(docId: String) {
        Repository.doc(docId)?.pages?.forEach { ensure(docId, it) }
    }
}
