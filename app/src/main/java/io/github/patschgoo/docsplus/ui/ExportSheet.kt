package io.github.patschgoo.docsplus.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Message
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.patschgoo.docsplus.data.Doc
import io.github.patschgoo.docsplus.data.ExportFormat
import io.github.patschgoo.docsplus.data.Page
import io.github.patschgoo.docsplus.data.Settings
import io.github.patschgoo.docsplus.export.ExportOptions
import io.github.patschgoo.docsplus.export.Exporter
import io.github.patschgoo.docsplus.ocr.Ocr
import kotlinx.coroutines.launch
import java.io.File

/** One sheet: format, Word mode, options, then where it goes (round 2, item 7 A). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportSheet(doc: Doc, pages: List<Page>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Settings.state.collectAsStateWithLifecycle()
    var format by remember { mutableStateOf(settings.exportFormat) }
    var wordImages by remember { mutableStateOf(settings.wordAsImages) }
    var searchable by remember { mutableStateOf(settings.searchablePdf) }
    var quality by remember { mutableIntStateOf(90) }
    var more by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<List<File>>(emptyList()) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()
    fun opts(f: ExportFormat = format) = ExportOptions(f, pages, wordImages, searchable, quality)

    fun run(f: ExportFormat = format, block: suspend (List<File>) -> Unit) {
        if (working) return
        working = true
        scope.launch {
            try {
                val files = Exporter.export(ctx, doc, opts(f))
                if (files.isEmpty()) toast("Nothing to export") else block(files)
            } catch (e: Exception) {
                toast("Export failed: ${e.message}")
            } finally { working = false }
        }
    }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri: Uri? ->
        val f = pending.firstOrNull()
        if (uri != null && f != null) {
            ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            toast("Saved"); onDismiss()
        }
    }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val n = Exporter.saveToTree(ctx, uri, pending, format.mime)
            toast("Saved $n file${if (n == 1) "" else "s"}"); onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Export", style = MaterialTheme.typography.headlineSmall)
                    Text("${doc.name} · ${pagesLabel(pages.size)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                if (working) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            }
            FlowRow(Modifier.padding(20.dp, 12.dp, 20.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { f ->
                    FilterChip(format == f, { format = f; Settings.edit { it.copy(exportFormat = f) } }, { Text(f.label) },
                        leadingIcon = if (format == f) ({ Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }) else null)
                }
            }
            AnimatedVisibility(format == ExportFormat.WORD) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                    listOf("Editable text", "Page images").forEachIndexed { i, l ->
                        SegmentedButton(wordImages == (i == 1), { wordImages = i == 1; Settings.edit { it.copy(wordAsImages = i == 1) } },
                            SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clickable { more = !more }.padding(24.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("More options", Modifier.weight(1f))
                Text(
                    "${pagesLabel(pages.size)} · ${doc.layout.paper.label} · " + when { quality >= 90 -> "High"; quality >= 70 -> "Medium"; else -> "Small" },
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                )
                Icon(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
            AnimatedVisibility(more) {
                Column {
                    Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Quality", Modifier.width(70.dp))
                        listOf(60 to "Small", 75 to "Medium", 90 to "High").forEach { (q, l) -> FilterChip(quality == q, { quality = q }, { Text(l) }) }
                    }
                    if (format == ExportFormat.PDF) SwitchRow("Searchable PDF", "Adds the recognized text so you can search and copy", searchable) {
                        searchable = it; Settings.edit { s -> s.copy(searchablePdf = it) }
                    }
                }
            }
            // Where it goes.
            FlowRow(Modifier.fillMaxWidth().padding(12.dp, 8.dp), maxItemsInEachRow = 4) {
                Target(Icons.Outlined.Download, "Save to phone") {
                    run { files -> val n = Exporter.saveToDownloads(ctx, files, format.mime); toast("Saved $n to Downloads/Docs+"); onDismiss() }
                }
                Target(Icons.Outlined.Cloud, "Drive") {
                    run { files ->
                        val i = Exporter.shareIntent(ctx, files, format.mime, doc.name)
                        val inner = (i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))?.setPackage("com.google.android.apps.docs")
                        val target = if (inner != null && inner.resolveActivity(ctx.packageManager) != null) inner else i
                        ctx.startActivity(target)
                    }
                }
                Target(Icons.Outlined.Mail, "Email") { run { files -> ctx.startActivity(Exporter.shareIntent(ctx, files, format.mime, doc.name, email = true)) } }
                Target(Icons.AutoMirrored.Outlined.Message, "Messages") { run { files -> ctx.startActivity(Exporter.shareIntent(ctx, files, format.mime, doc.name)) } }
                Target(Icons.Outlined.Print, "Print") { run(ExportFormat.PDF) { files -> Exporter.print(ctx, files.first(), doc.name) } }
                Target(Icons.Outlined.ContentCopy, "Copy text") {
                    scope.launch {
                        working = true
                        val text = pages.map { Ocr.ensure(doc.id, it) }.mapNotNull { it.text }.joinToString("\n\n")
                        working = false
                        Exporter.copyText(ctx, text); toast("Text copied")
                    }
                }
                Target(Icons.Outlined.Share, "More apps") { run { files -> ctx.startActivity(Exporter.shareIntent(ctx, files, format.mime, doc.name)) } }
                Target(Icons.Outlined.Folder, "Choose folder") {
                    run { files ->
                        pending = files
                        if (files.size == 1) createDoc.launch(files.first().name) else pickTree.launch(null)
                    }
                }
            }
        }
    }
}

@Composable
private fun Target(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.width(88.dp).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(18.dp), modifier = Modifier.size(56.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
        }
        Text(label, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}
