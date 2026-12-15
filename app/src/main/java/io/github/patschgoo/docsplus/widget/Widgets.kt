package io.github.patschgoo.docsplus.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.patschgoo.docsplus.R
import io.github.patschgoo.docsplus.data.Doc
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.Settings
import io.github.patschgoo.docsplus.data.ThemeMode
import io.github.patschgoo.docsplus.image.Pipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/* ---------------- colours: Docs+ purple, following the app's light / dark / black setting ---------------- */

class Pal(
    val surface: ColorProvider, val primary: ColorProvider, val onPrimary: ColorProvider,
    val container: ColorProvider, val onContainer: ColorProvider, val text: ColorProvider, val muted: ColorProvider,
)

private data class Tone(val surface: Long, val primary: Long, val onPrimary: Long, val container: Long, val onContainer: Long, val text: Long, val muted: Long)

private val LIGHT = Tone(0xFFFEF7FF, 0xFF6750A4, 0xFFFFFFFF, 0xFFEADDFF, 0xFF21005D, 0xFF1D1B20, 0xFF615B6B)
private val DARK = Tone(0xFF25222B, 0xFFD0BCFF, 0xFF381E72, 0xFF4F378B, 0xFFEADDFF, 0xFFE6E0E9, 0xFFA9A2B3)
private val BLACK = Tone(0xFF000000, 0xFFD0BCFF, 0xFF381E72, 0xFF3B2A6B, 0xFFEADDFF, 0xFFE9E3EC, 0xFFA39CAD)

private fun fixed(t: Tone) = Pal(
    ColorProvider(Color(t.surface)), ColorProvider(Color(t.primary)), ColorProvider(Color(t.onPrimary)),
    ColorProvider(Color(t.container)), ColorProvider(Color(t.onContainer)), ColorProvider(Color(t.text)), ColorProvider(Color(t.muted)),
)

private fun dn(day: Long, night: Long) = androidx.glance.color.ColorProvider(day = Color(day), night = Color(night))

fun palette(): Pal = when (Settings.value.theme) {
    ThemeMode.LIGHT -> fixed(LIGHT)
    ThemeMode.DARK -> fixed(DARK)
    ThemeMode.BLACK -> fixed(BLACK)
    ThemeMode.SYSTEM -> Pal(
        dn(LIGHT.surface, DARK.surface), dn(LIGHT.primary, DARK.primary), dn(LIGHT.onPrimary, DARK.onPrimary),
        dn(LIGHT.container, DARK.container), dn(LIGHT.onContainer, DARK.onContainer), dn(LIGHT.text, DARK.text), dn(LIGHT.muted, DARK.muted),
    )
}

/* ---------------- size steps: each widget snaps to the layout made for its size ---------------- */

private val ONE = DpSize(48.dp, 48.dp)       // 1×1
private val TWO = DpSize(110.dp, 48.dp)      // 2×1
private val BAR = DpSize(220.dp, 48.dp)      // 3–4×1
private val SQUARE = DpSize(110.dp, 110.dp)  // 2×2
private val WIDE = DpSize(220.dp, 110.dp)    // 3–4×2

/* ---------------- data for the recent-scan widgets ---------------- */

class Item(val doc: Doc, val thumb: Bitmap?)

private fun recent(n: Int): List<Doc> =
    Repository.docs.value.filter { it.deletedAt == null && it.pages.isNotEmpty() }.sortedByDescending { it.modified }.take(n)

private fun thumb(doc: Doc): Bitmap? = runCatching {
    val f = Repository.processed(doc.id, doc.pages.first().id)
    if (!f.exists()) return null
    val b = Pipeline.decode(f, 400)
    val s = 180f / maxOf(b.width, b.height)
    if (s >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true).also { b.recycle() }
}.getOrNull()

private fun whenLabel(t: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = t }
    val today = now.get(Calendar.YEAR) == c.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)
    return if (today) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(t)) else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t))
}

private fun pages(n: Int) = if (n == 1) "1 page" else "$n pages"

/* ---------------- building blocks ---------------- */

private fun go(context: Context, s: Shortcut, docId: String? = null): Action = actionStartActivity(shortcutIntent(context, s, docId))

@Composable
private fun Shell(pal: Pal, content: @Composable () -> Unit) {
    Box(GlanceModifier.fillMaxSize().background(pal.surface).cornerRadius(24.dp).padding(6.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Icon(res: Int, tint: ColorProvider, size: Int = 24) {
    Image(ImageProvider(res), contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = GlanceModifier.size(size.dp))
}

/** A rounded button filling its space: icon, optionally with a label beside or below it. */
@Composable
private fun Button(
    res: Int, label: String?, bg: ColorProvider, fg: ColorProvider, action: Action,
    modifier: GlanceModifier, below: Boolean = false,
) {
    Box(modifier.background(bg).cornerRadius(18.dp).clickable(action), contentAlignment = Alignment.Center) {
        if (label == null) Icon(res, fg)
        else if (below) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(res, fg, 22)
            Text(label, maxLines = 1, style = TextStyle(color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium))
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(res, fg)
            Spacer(GlanceModifier.width(8.dp))
            Text(label, maxLines = 1, style = TextStyle(color = fg, fontSize = 16.sp, fontWeight = FontWeight.Medium))
        }
    }
}

@Composable
private fun Thumb(item: Item, w: Int, h: Int, modifier: GlanceModifier = GlanceModifier) {
    val b = item.thumb
    Box(modifier.size(w.dp, h.dp).background(ColorProvider(Color.White)).cornerRadius(8.dp)) {
        if (b != null) Image(ImageProvider(b), contentDescription = item.doc.name, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxSize())
    }
}

@Composable
private fun Empty(context: Context, pal: Pal) {
    Button(R.drawable.ic_w_scan, "No scans yet", pal.container, pal.onContainer, go(context, Shortcut.SCAN), GlanceModifier.fillMaxSize())
}

/* ---------------- widget 1: Scan ---------------- */

class ScanWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(ONE, TWO, BAR))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val pal = palette()
        provideContent { Shell(pal) { ScanContent(context, pal) } }
    }
}

@Composable
private fun ScanContent(context: Context, pal: Pal) {
    val size = LocalSize.current
    when {
        size.width >= BAR.width -> Row(GlanceModifier.fillMaxSize()) {
            Button(R.drawable.ic_w_scan, "Scan", pal.primary, pal.onPrimary, go(context, Shortcut.SCAN), GlanceModifier.defaultWeight().fillMaxHeight(), below = true)
            Spacer(GlanceModifier.width(4.dp))
            Button(R.drawable.ic_w_text, "Text", pal.surface, pal.text, go(context, Shortcut.TEXT), GlanceModifier.defaultWeight().fillMaxHeight(), below = true)
            Spacer(GlanceModifier.width(4.dp))
            Button(R.drawable.ic_w_import, "Import", pal.surface, pal.text, go(context, Shortcut.IMPORT), GlanceModifier.defaultWeight().fillMaxHeight(), below = true)
            Spacer(GlanceModifier.width(4.dp))
            Button(R.drawable.ic_w_last, "Last scan", pal.surface, pal.text, go(context, Shortcut.LAST), GlanceModifier.defaultWeight().fillMaxHeight(), below = true)
        }
        size.width >= TWO.width -> Row(GlanceModifier.fillMaxSize()) {
            Button(R.drawable.ic_w_scan, "Scan", pal.primary, pal.onPrimary, go(context, Shortcut.SCAN), GlanceModifier.defaultWeight().fillMaxHeight())
            Spacer(GlanceModifier.width(6.dp))
            Button(R.drawable.ic_w_import, null, pal.container, pal.onContainer, go(context, Shortcut.IMPORT), GlanceModifier.width(52.dp).fillMaxHeight())
        }
        else -> Button(R.drawable.ic_w_scan, "Scan", pal.primary, pal.onPrimary, go(context, Shortcut.SCAN), GlanceModifier.fillMaxSize(), below = true)
    }
}

/* ---------------- widget 2: Scan to text ---------------- */

class TextWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(ONE, TWO))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val pal = palette()
        provideContent { Shell(pal) { TextContent(context, pal) } }
    }
}

@Composable
private fun TextContent(context: Context, pal: Pal) {
    if (LocalSize.current.width >= TWO.width) Row(GlanceModifier.fillMaxSize()) {
        Button(R.drawable.ic_w_scan, "Scan", pal.primary, pal.onPrimary, go(context, Shortcut.SCAN), GlanceModifier.defaultWeight().fillMaxHeight())
        Spacer(GlanceModifier.width(6.dp))
        Button(R.drawable.ic_w_text, null, pal.container, pal.onContainer, go(context, Shortcut.TEXT), GlanceModifier.width(52.dp).fillMaxHeight())
    } else {
        Button(R.drawable.ic_w_text, "To text", pal.container, pal.onContainer, go(context, Shortcut.TEXT), GlanceModifier.fillMaxSize(), below = true)
    }
}

/* ---------------- widget 3: Recent scans ---------------- */

class RecentWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(TWO, BAR, SQUARE, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val pal = palette()
        val items = withContext(Dispatchers.IO) { recent(4).map { Item(it, thumb(it)) } }
        provideContent { Shell(pal) { if (items.isEmpty()) Empty(context, pal) else RecentContent(context, pal, items) } }
    }
}

@Composable
private fun RecentContent(context: Context, pal: Pal, items: List<Item>) {
    val size = LocalSize.current
    val tall = size.height >= SQUARE.height
    val wide = size.width >= BAR.width
    when {
        tall -> Column(GlanceModifier.fillMaxSize().padding(4.dp)) {
            Row(GlanceModifier.fillMaxWidth().clickable(go(context, Shortcut.LAST)), verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.ic_w_last, pal.primary, 16)
                Spacer(GlanceModifier.width(6.dp))
                Text("Recent", style = TextStyle(color = pal.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
            }
            Spacer(GlanceModifier.height(6.dp))
            val perRow = if (wide) 4 else 2
            items.take(4).chunked(perRow).forEach { rowItems ->
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    rowItems.forEachIndexed { i, it ->
                        if (i > 0) Spacer(GlanceModifier.width(6.dp))
                        Box(
                            GlanceModifier.defaultWeight().fillMaxHeight().background(ColorProvider(Color.White)).cornerRadius(8.dp)
                                .clickable(go(context, Shortcut.OPEN_DOC, it.doc.id))
                        ) {
                            it.thumb?.let { b -> Image(ImageProvider(b), it.doc.name, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxSize()) }
                        }
                    }
                    repeat(perRow - rowItems.size) { Spacer(GlanceModifier.width(6.dp)); Spacer(GlanceModifier.defaultWeight()) }
                }
                Spacer(GlanceModifier.height(6.dp))
            }
        }
        wide -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            items.take(3).forEachIndexed { i, it ->
                if (i > 0) Spacer(GlanceModifier.width(6.dp))
                Row(GlanceModifier.defaultWeight().clickable(go(context, Shortcut.OPEN_DOC, it.doc.id)), verticalAlignment = Alignment.CenterVertically) {
                    Thumb(it, 30, 40)
                    Spacer(GlanceModifier.width(6.dp))
                    Column {
                        Text(it.doc.name, maxLines = 1, style = TextStyle(color = pal.text, fontSize = 11.sp, fontWeight = FontWeight.Medium))
                        Text(whenLabel(it.doc.modified), maxLines = 1, style = TextStyle(color = pal.muted, fontSize = 10.sp))
                    }
                }
            }
        }
        else -> {
            val it = items.first()
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Thumb(it, 34, 44, GlanceModifier.clickable(go(context, Shortcut.OPEN_DOC, it.doc.id)))
                Spacer(GlanceModifier.width(8.dp))
                Column(GlanceModifier.defaultWeight().clickable(go(context, Shortcut.OPEN_DOC, it.doc.id))) {
                    Text(it.doc.name, maxLines = 1, style = TextStyle(color = pal.text, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                    Text("${pages(it.doc.pages.size)} · ${whenLabel(it.doc.modified)}", maxLines = 1, style = TextStyle(color = pal.muted, fontSize = 10.sp))
                }
                Button(R.drawable.ic_w_share, null, pal.container, pal.onContainer, go(context, Shortcut.SHARE_DOC, it.doc.id), GlanceModifier.size(34.dp))
                Spacer(GlanceModifier.width(4.dp))
                Button(R.drawable.ic_w_copy, null, pal.container, pal.onContainer, go(context, Shortcut.COPY_TEXT, it.doc.id), GlanceModifier.size(34.dp))
            }
        }
    }
}

/* ---------------- receivers and refresh ---------------- */

class ScanWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = ScanWidget() }
class TextWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TextWidget() }
class RecentWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = RecentWidget() }

object Widgets {
    /** Redraws every placed widget: after the theme changes, or when scans change (recent widget). */
    suspend fun refresh(context: Context, all: Boolean) {
        runCatching { RecentWidget().updateAll(context) }
        if (all) {
            runCatching { ScanWidget().updateAll(context) }
            runCatching { TextWidget().updateAll(context) }
        }
    }
}
