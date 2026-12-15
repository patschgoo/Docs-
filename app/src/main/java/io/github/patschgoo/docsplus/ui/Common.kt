package io.github.patschgoo.docsplus.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.patschgoo.docsplus.data.Doc
import io.github.patschgoo.docsplus.data.Page
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.image.Pipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Work that must finish even when the screen that started it closes (processing, auto-save). */
object AppScope : kotlinx.coroutines.CoroutineScope {
    override val coroutineContext = kotlinx.coroutines.SupervisorJob() + Dispatchers.Default
}

object BitmapCache {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    suspend fun load(file: File, maxSide: Int, key: String): Bitmap? {
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            if (!file.exists()) return@withContext null
            runCatching { Pipeline.decode(file, maxSide) }.getOrNull()?.also { cache.put(key, it) }
        }
    }
}

/** Shows the finished image of a page, loading it in the background. */
@Composable
fun PageImage(doc: Doc, page: Page, modifier: Modifier = Modifier, maxSide: Int = 1600, contentScale: ContentScale = ContentScale.Fit) {
    val key = "${doc.id}/${page.id}/${page.version}/$maxSide"
    var bmp by remember(key) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(key) { bmp = BitmapCache.load(Repository.processed(doc.id, page.id), maxSide, key) }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        Box(modifier.aspectRatio(0.707f).background(Color.White), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.padding(16.dp))
        }
    }
}

@Composable
fun DocThumb(doc: Doc, modifier: Modifier = Modifier) {
    val p = doc.pages.firstOrNull()
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (p != null) PageImage(doc, p, Modifier.padding(6.dp), maxSide = 500)
        else Text("Empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FormatBadge(label: String, modifier: Modifier = Modifier) {
    val c = when (label) {
        "PDF" -> Color(0xFFD93025); "JPG" -> Color(0xFFE8A000); "PNG" -> Color(0xFF1E8E3E)
        "DOCX", "Word" -> Color(0xFF1A63D6); else -> Color(0xFF6B7280)
    }
    Text(
        label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).background(c).padding(horizontal = 5.dp, vertical = 1.dp)
    )
}

fun shortDate(t: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t))

fun pagesLabel(n: Int) = if (n == 1) "1 page" else "$n pages"
