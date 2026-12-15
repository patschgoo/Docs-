package io.github.patschgoo.docsplus.widget

import android.content.Context
import android.content.Intent
import io.github.patschgoo.docsplus.MainActivity

/** What a widget, app shortcut or Quick Settings tile asks the app to do. */
enum class Shortcut(val action: String) {
    SCAN("io.github.patschgoo.docsplus.SCAN"),
    TEXT("io.github.patschgoo.docsplus.TEXT"),
    IMPORT("io.github.patschgoo.docsplus.IMPORT"),
    LAST("io.github.patschgoo.docsplus.LAST"),
    OPEN_DOC("io.github.patschgoo.docsplus.OPEN_DOC"),
    SHARE_DOC("io.github.patschgoo.docsplus.SHARE_DOC"),
    COPY_TEXT("io.github.patschgoo.docsplus.COPY_TEXT");

    companion object {
        const val EXTRA_DOC = "doc"
        fun of(action: String?) = entries.firstOrNull { it.action == action }
    }
}

/** A request coming in from outside the app, handled once by the navigation. */
data class ShortcutRequest(val shortcut: Shortcut, val docId: String? = null, val at: Long = System.nanoTime())

fun shortcutIntent(context: Context, s: Shortcut, docId: String? = null): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(s.action)
        .apply { if (docId != null) putExtra(Shortcut.EXTRA_DOC, docId) }
        // Reuse the open app instead of stacking a second copy on top.
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
