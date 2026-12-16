package io.github.patschgoo.docsplus.ui

import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import io.github.patschgoo.docsplus.R
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.widget.RecentWidgetReceiver
import io.github.patschgoo.docsplus.widget.ScanTileService
import io.github.patschgoo.docsplus.widget.ScanWidgetReceiver
import io.github.patschgoo.docsplus.widget.TextWidgetReceiver

/** One fold-open topic of the Help screen (mockup item 2 A). */
private class Topic(val emoji: String, val title: String, val intro: String, val points: List<String>)

private val TOPICS = listOf(
    Topic("📷", "Scanning", "Point the camera at a page. Docs+ outlines it live and takes the photo by itself once the page has been steady for about a second.", listOf(
        "Switch between Auto and Manual with the pill at the top of the camera",
        "Batch: keep shooting, every page lands in the strip at the bottom",
        "Modes for Document, Book, ID card and Whiteboard",
        "Import photos from the gallery instead of the camera",
        "Drag the corners and edges by hand; a magnifier shows what is under your finger",
        "Rotate, add more pages later, and reorder them in Grid, Strip or List view",
        "Leave the camera without a picture and nothing is saved",
    )),
    Topic("✨", "Clean-up and page size", "Every page is cut out and flattened. New scans start as the original photo; a preset is only used when you pick one.", listOf(
        "Presets: Original, Auto, Grayscale, B&W and Color boost",
        "Fix: Magic clean, Remove shadows, Smooth out wrinkles, Remove fingers",
        "Adjust: brightness, contrast and sharpness",
        "Apply the same look to every page at once",
        "Page size: real size, A4, Letter, or a custom position and margin",
        "Set the default clean-up and page size in Settings",
    )),
    Topic("🔤", "Text recognition", "The words on every page are read on your phone. Nothing is uploaded.", listOf(
        "Open the Text tab on any page",
        "Tap a line on the scan to copy just that line, or Copy all",
        "Fix mistakes by hand",
        "Export the text as .txt or Word",
        "Latin script: English, German, French, Spanish and more",
    )),
    Topic("📤", "Export and share", "One sheet for everything that leaves the app: pick a format, then where it goes.", listOf(
        "PDF (searchable if you want), JPG, PNG, Word and plain text",
        "Word as editable text, or as page images with the text",
        "Quality: Small, Medium or High",
        "Auto-save: turn it on in Settings and every finished scan is also saved to a folder you choose",
        "Share photos and PDFs from other apps into Docs+",
    )),
    Topic("📖", "Viewer", "Read your scans like paper, and open documents other apps send you.", listOf(
        "Scroll, Page by page, or Reading mode",
        "Opens PDF, image and Word files from other apps, read-only",
        "Word files are reflowed so they read well on a phone",
    )),
    Topic("🗂️", "Library, folders and bin", "All your scans in one place, and nothing gone for good by accident.", listOf(
        "Grid or list, sorted by newest, oldest or name",
        "Folders and favourites",
        "Search finds names and the words inside every page",
        "Deleted scans wait ${Repository.BIN_DAYS} days in the bin, with the days left on each",
        "Hold a scan in the bin to select several, then restore or delete them",
    )),
    Topic("🏠", "Widgets and shortcuts", "Start a scan without opening the app first.", emptyList()),
    Topic("🎨", "Look and updates", "Light, dark or pure black, and new versions that install themselves.", listOf(
        "Light, Dark, Total black (saves battery on OLED screens) or System",
        "Docs+ checks for a new version twice a day on Wi-Fi and installs it quietly on Android 12 and newer",
        "Check for updates now, any time, at the bottom of Settings",
    )),
    Topic("🔒", "Privacy", "Your scans stay yours.", listOf(
        "Scans are stored only on this phone. No account, no server",
        "Text recognition runs on the phone",
        "The app only goes online to check GitHub for a new version",
        "Files leave the app only when you export, share or auto-save them",
    )),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(nav: NavHostController) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Help & tips") },
            navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(TOPICS, key = { it.title }) { t ->
                val expanded = open == t.title
                Column(
                    Modifier.fillMaxWidth().animateContentSize()
                        .background(if (expanded) MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent)
                ) {
                    Row(
                        Modifier.fillMaxWidth().clickable { open = if (expanded) null else t.title }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(t.emoji, Modifier.width(28.dp), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(12.dp))
                        Text(t.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "Close" else "Open")
                    }
                    if (expanded) {
                        Column(Modifier.padding(start = 60.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(t.intro, style = MaterialTheme.typography.bodyMedium)
                            t.points.forEach { p ->
                                Row {
                                    Text("•", Modifier.width(14.dp), color = MaterialTheme.colorScheme.primary)
                                    Text(p, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (t.points.isEmpty()) WidgetsHelp()
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
                }
            }
        }
    }
}

/** Widgets topic: drawings of each widget plus Add buttons (mockup item 3 C). */
@Composable
private fun WidgetsHelp() {
    val ctx = LocalContext.current
    val canPin = remember(ctx) { runCatching { AppWidgetManager.getInstance(ctx).isRequestPinAppWidgetSupported }.getOrDefault(false) }
    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
        if (!canPin) Steps()
        WidgetRow("Scan", "1×1 Scan · 2×1 adds Import · 3 to 4×1 adds Text and Last scan", canPin, { pin(ctx, ScanWidgetReceiver::class.java) }) {
            Tile(56) { W(Icons.Outlined.DocumentScanner) }
            Tile(116) { W(Icons.Outlined.DocumentScanner); W(Icons.Outlined.Image) }
        }
        WidgetRow("Scan to text", "1×1 To text · 2×1 and wider Scan and Text", canPin, { pin(ctx, TextWidgetReceiver::class.java) }) {
            Tile(56) { W(Icons.Outlined.TextFields) }
            Tile(116) { W(Icons.Outlined.DocumentScanner); W(Icons.Outlined.TextFields) }
        }
        WidgetRow("Recent scans", "2×1 last scan with Share and Copy · 4×1 last three · 2×2 last four", canPin, { pin(ctx, RecentWidgetReceiver::class.java) }) {
            Tile(150, light = true) {
                MiniPage()
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.Share, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (canPin) Text("Android asks once to confirm. You can also hold an empty spot on your home screen, tap Widgets and find Docs+. Drag a widget's edges and it shows more.",
            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text("Shortcuts and Quick Settings", Modifier.padding(top = 18.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Hold the Docs+ icon for Scan, Scan to text and Last scan. Add the Scan tile to Quick Settings to scan from anywhere." +
                    if (Build.VERSION.SDK_INT < 33) " Swipe down twice, tap the pencil and drag Scan in." else "",
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            )
            if (Build.VERSION.SDK_INT >= 33) {
                Spacer(Modifier.width(10.dp))
                AddButton("Tile") { addTile(ctx) }
            }
        }
    }
}

@Composable
private fun Steps() {
    Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "Hold an empty spot on your home screen and tap Widgets.",
            "Find Docs+ and drag a widget onto the screen.",
            "Drag its edges: a bigger widget shows more buttons.",
        ).forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Text(s, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun WidgetRow(title: String, sizes: String, canPin: Boolean, onAdd: () -> Unit, tiles: @Composable () -> Unit) {
    Text(title, Modifier.padding(top = 12.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles()
        Spacer(Modifier.weight(1f))
        if (canPin) AddButton("Add", onAdd)
    }
    Text(sizes, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Tile(width: Int, light: Boolean = false, content: @Composable () -> Unit) {
    val bg = if (light) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.primary
    Row(
        Modifier.width(width.dp).height(56.dp).clip(RoundedCornerShape(18.dp)).background(bg).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (light) Arrangement.Start else Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) { content() }
}

@Composable
private fun W(icon: ImageVector) = Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimary)

@Composable
private fun MiniPage() {
    Column(
        Modifier.width(28.dp).height(36.dp).clip(RoundedCornerShape(4.dp)).background(Color.White).padding(horizontal = 5.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.fillMaxWidth(0.6f).height(3.dp).background(Color(0xFF444444)))
        repeat(3) { Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0xFFCFC8D8))) }
    }
}

@Composable
private fun AddButton(label: String, onClick: () -> Unit) {
    Button(onClick, contentPadding = PaddingValues(start = 10.dp, end = 14.dp), modifier = Modifier.height(36.dp),
        colors = ButtonDefaults.buttonColors()) {
        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontWeight = FontWeight.Medium)
    }
}

private fun pin(ctx: Context, receiver: Class<*>) {
    val ok = runCatching { AppWidgetManager.getInstance(ctx).requestPinAppWidget(ComponentName(ctx, receiver), null, null) }.getOrDefault(false)
    if (!ok) Toast.makeText(ctx, "Your home screen can't add widgets from apps. Add it from the widget list instead.", Toast.LENGTH_LONG).show()
}

private fun addTile(ctx: Context) {
    if (Build.VERSION.SDK_INT < 33) return
    val sbm = ctx.getSystemService(StatusBarManager::class.java) ?: return
    sbm.requestAddTileService(
        ComponentName(ctx, ScanTileService::class.java),
        ctx.getString(R.string.tile_scan),
        AndroidIcon.createWithResource(ctx, R.drawable.ic_w_scan),
        ctx.mainExecutor,
    ) { result ->
        if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
            Toast.makeText(ctx, "The Scan tile is already in Quick Settings", Toast.LENGTH_SHORT).show()
    }
}
