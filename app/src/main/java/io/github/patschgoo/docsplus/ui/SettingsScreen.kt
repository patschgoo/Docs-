package io.github.patschgoo.docsplus.ui

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.Icon
import io.github.patschgoo.docsplus.data.ExportFormat
import io.github.patschgoo.docsplus.data.PaperSize
import io.github.patschgoo.docsplus.data.Preset
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.Settings
import io.github.patschgoo.docsplus.data.ThemeMode
import io.github.patschgoo.docsplus.ui.theme.BlackColors
import io.github.patschgoo.docsplus.ui.theme.DarkColors
import io.github.patschgoo.docsplus.ui.theme.LightColors
import io.github.patschgoo.docsplus.update.AppUpdate
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(nav: NavHostController, bottomBar: @Composable () -> Unit) {
    val s by Settings.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var choose by remember { mutableStateOf<Pair<String, List<Pair<String, () -> Unit>>>?>(null) }

    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            Settings.edit { it.copy(autoSaveTree = uri.toString(), autoSave = true) }
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }, bottomBar = bottomBar) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Group("Appearance")
            // Theme preview cards (round 1, item 12 C).
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m ->
                    Column(Modifier.weight(1f).clickable { Settings.edit { it.copy(theme = m) } }, horizontalAlignment = Alignment.CenterHorizontally) {
                        ThemeCard(m, selected = s.theme == m)
                        Spacer(Modifier.height(6.dp))
                        Text(if (m == ThemeMode.BLACK) "Total black" else m.label, style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (s.theme == m) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            Text("Total black uses pure black, which saves battery on OLED screens.", Modifier.padding(16.dp, 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Group("Scanning")
            SwitchRow("Auto-capture", "Takes the photo when the page is steady", s.autoCapture) { v -> Settings.edit { it.copy(autoCapture = v) } }
            ClickRow("Default clean-up", s.defaultPreset.label) {
                choose = "Default clean-up" to Preset.entries.map { p -> p.label to { Settings.edit { it.copy(defaultPreset = p) } } }
            }
            ClickRow("Default page size", s.defaultPaper.label) {
                choose = "Default page size" to PaperSize.entries.map { p -> p.label to { Settings.edit { it.copy(defaultPaper = p) } } }
            }

            Group("Export")
            ClickRow("Default format", s.exportFormat.label) {
                choose = "Default format" to ExportFormat.entries.map { f -> f.label to { Settings.edit { it.copy(exportFormat = f) } } }
            }
            SwitchRow("Searchable PDF", "Adds the recognized text so you can search and copy", s.searchablePdf) { v -> Settings.edit { it.copy(searchablePdf = v) } }
            ClickRow("Word export", if (s.wordAsImages) "Page images with text" else "Editable text") {
                choose = "Word export" to listOf(
                    "Editable text" to { Settings.edit { it.copy(wordAsImages = false) } },
                    "Page images with text" to { Settings.edit { it.copy(wordAsImages = true) } },
                )
            }
            ClickRow("Text recognition", "On this phone, Latin script (English, German, French, Spanish…)") {}

            Group("Storage")
            SwitchRow("Auto-save copies to a folder", "Every finished scan is also saved there", s.autoSave) { v ->
                if (v && s.autoSaveTree == null) pickTree.launch(null) else Settings.edit { it.copy(autoSave = v) }
            }
            if (s.autoSave) {
                ClickRow("Folder", s.autoSaveTree?.let { folderName(it) } ?: "Choose a folder") { pickTree.launch(s.autoSaveTree?.let { Uri.parse(it) }) }
                ClickRow("Save as", s.autoSaveFormat.label) {
                    choose = "Save copies as" to ExportFormat.entries.map { f -> f.label to { Settings.edit { it.copy(autoSaveFormat = f) } } }
                }
            }
            ClickRow("Recycle bin", "Deletes items after ${Repository.BIN_DAYS} days") {}

            Group("About & updates")
            // Help lives here (help mockup item 1 A).
            Row(Modifier.fillMaxWidth().clickable { nav.navigate(Routes.HELP) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Help & tips", style = MaterialTheme.typography.bodyLarge)
                    Text("Scanning, widgets, shortcuts and the Quick Settings tile", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SwitchRow("Install updates automatically", "Checks twice a day on Wi-Fi and installs quietly", s.autoUpdate) { v ->
                Settings.edit { it.copy(autoUpdate = v) }
                AppUpdate.schedule(ctx, v)
            }
            ClickRow("Check for updates now", updateStatus ?: "Docs+ ${AppUpdate.currentVersion()}") {
                updateStatus = "Checking…"
                scope.launch { updateStatus = runCatching { AppUpdate.checkAndInstall(ctx) }.getOrElse { "Update failed: ${it.message}" } }
            }
        }
    }

    choose?.let { (title, opts) ->
        AlertDialog(
            onDismissRequest = { choose = null },
            title = { Text(title) },
            text = {
                Column {
                    opts.forEach { (label, act) ->
                        Row(Modifier.fillMaxWidth().clickable { act(); choose = null }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(false, { act(); choose = null })
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ choose = null }) { Text("Close") } },
        )
    }
}

private fun folderName(tree: String): String = runCatching {
    DocumentsContract.getTreeDocumentId(Uri.parse(tree)).substringAfter(':').ifEmpty { "Internal storage" }.replace("/", " › ")
}.getOrDefault("Chosen folder")

@Composable
private fun Group(title: String) {
    Text(title, Modifier.padding(20.dp, 20.dp, 20.dp, 8.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
}

@Composable
fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}

@Composable
private fun ClickRow(title: String, sub: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A small picture of the app in that theme. */
@Composable
private fun ThemeCard(mode: ThemeMode, selected: Boolean) {
    val shape = RoundedCornerShape(10.dp)
    val border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant)
    val base = Modifier.fillMaxWidth().aspectRatio(0.6f).clip(shape).border(border, shape)
    if (mode == ThemeMode.SYSTEM) {
        Box(base.background(Brush.linearGradient(0.5f to LightColors.background, 0.5f to Color.Black)))
        return
    }
    val c = when (mode) { ThemeMode.LIGHT -> LightColors; ThemeMode.DARK -> DarkColors; else -> BlackColors }
    Column(base.background(c.background).padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth(0.6f).height(7.dp).clip(RoundedCornerShape(3.dp)).background(c.primary))
        repeat(2) { Box(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(5.dp)).background(c.surfaceContainerHighest)) }
        Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(3.dp)).background(c.surfaceContainerHighest))
        Spacer(Modifier.weight(1f))
        Box(Modifier.width(24.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).background(c.primaryContainer).align(Alignment.End))
    }
}
