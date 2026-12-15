package io.github.patschgoo.docsplus.ui

import android.widget.Toast
import androidx.navigation.NavHostController
import io.github.patschgoo.docsplus.MainActivity
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.ExportFormat
import io.github.patschgoo.docsplus.export.ExportOptions
import io.github.patschgoo.docsplus.export.Exporter
import io.github.patschgoo.docsplus.ocr.Ocr
import io.github.patschgoo.docsplus.widget.Shortcut
import io.github.patschgoo.docsplus.widget.ShortcutRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Starts what a widget, app shortcut or Quick Settings tile asked for. */
fun handleShortcut(activity: MainActivity, nav: NavHostController, r: ShortcutRequest) {
    fun open(route: String) = nav.navigate(route) { popUpTo(Routes.MAIN); launchSingleTop = true }
    val newest = Repository.docs.value.filter { it.deletedAt == null && it.pages.isNotEmpty() }.maxByOrNull { it.modified }
    val doc = r.docId?.let { Repository.doc(it) }?.takeIf { it.deletedAt == null && it.pages.isNotEmpty() }
    when (r.shortcut) {
        Shortcut.SCAN -> open(Routes.camera())
        Shortcut.TEXT -> open(Routes.camera(start = "text"))
        Shortcut.IMPORT -> open(Routes.camera(start = "import"))
        Shortcut.LAST -> if (newest != null) open(Routes.viewer(newest.id)) else nav.popBackStack(Routes.MAIN, false)
        Shortcut.OPEN_DOC -> if (doc != null) open(Routes.viewer(doc.id))
        Shortcut.SHARE_DOC -> if (doc != null) {
            open(Routes.viewer(doc.id))
            AppScope.launch {
                val files = runCatching { Exporter.export(activity, doc, ExportOptions(ExportFormat.PDF, doc.pages)) }.getOrDefault(emptyList())
                withContext(Dispatchers.Main) {
                    if (files.isNotEmpty()) activity.startActivity(Exporter.shareIntent(activity, files, "application/pdf", doc.name))
                }
            }
        }
        Shortcut.COPY_TEXT -> if (doc != null) {
            open(Routes.text(doc.id))
            AppScope.launch {
                Ocr.ensureAll(doc.id)
                val text = Repository.doc(doc.id)?.pages?.mapNotNull { it.text?.takeIf { t -> t.isNotBlank() } }?.joinToString("\n\n").orEmpty()
                withContext(Dispatchers.Main) {
                    if (text.isNotEmpty()) Exporter.copyText(activity, text)
                    Toast.makeText(activity, if (text.isNotEmpty()) "Text copied" else "No text found", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
