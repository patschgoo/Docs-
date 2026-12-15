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
import io.github.patschgoo.docsplus.update.AppUpdate
import org.opencv.android.OpenCVLoader

class DocsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OpenCVLoader.initLocal()
        Settings.init(this)
        Repository.init(this)
        AppUpdate.schedule(this, Settings.value.autoUpdate)
    }
}

class MainActivity : ComponentActivity() {
    /** A file another app asked us to open (PDF, image or Word). */
    val incoming = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            val s by Settings.state.collectAsStateWithLifecycle()
            DocsTheme(s.theme) {
                AppNav(this, incoming)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri != null) incoming.value = uri
    }
}
