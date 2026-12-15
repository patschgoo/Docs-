package io.github.patschgoo.docsplus

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.Settings
import io.github.patschgoo.docsplus.ui.AppNav
import io.github.patschgoo.docsplus.ui.theme.DocsTheme
import io.github.patschgoo.docsplus.ui.AppScope
import io.github.patschgoo.docsplus.update.AppUpdate
import io.github.patschgoo.docsplus.widget.Shortcut
import io.github.patschgoo.docsplus.widget.ShortcutRequest
import io.github.patschgoo.docsplus.widget.Widgets
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.opencv.android.OpenCVLoader

@OptIn(FlowPreview::class)
class DocsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OpenCVLoader.initLocal()
        Settings.init(this)
        Repository.init(this)
        AppUpdate.schedule(this, Settings.value.autoUpdate)
        // Keep home screen widgets in step with the scans and the theme.
        val app = this
        AppScope.launch {
            Repository.docs.map { list -> list.filter { it.deletedAt == null }.sortedByDescending { it.modified }.take(4).map { it.id to it.modified } }
                .distinctUntilChanged().drop(1).debounce(1500).collect { Widgets.refresh(app, all = false) }
        }
        AppScope.launch {
            Settings.state.map { it.theme }.distinctUntilChanged().drop(1).collect { Widgets.refresh(app, all = true) }
        }
    }
}

class MainActivity : ComponentActivity() {
    /** A file another app asked us to open (PDF, image or Word). */
    val incoming = mutableStateOf<Uri?>(null)

    /** A widget, app shortcut or Quick Settings tile asked for something. */
    val shortcut = mutableStateOf<ShortcutRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            val s by Settings.state.collectAsStateWithLifecycle()
            DocsTheme(s.theme) {
                AppNav(this, incoming, shortcut)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        Shortcut.of(intent?.action)?.let { s ->
            shortcut.value = ShortcutRequest(s, intent?.getStringExtra(Shortcut.EXTRA_DOC))
            return
        }
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri != null) incoming.value = uri
    }
}
