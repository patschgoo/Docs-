package io.github.patschgoo.docsplus.ui

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.patschgoo.docsplus.MainActivity
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.widget.ShortcutRequest

enum class Tab(val label: String) { LIBRARY("Library"), FOLDERS("Folders"), BIN("Bin"), SETTINGS("Settings") }

object Routes {
    const val MAIN = "main"
    fun camera(docId: String? = null, start: String? = null) =
        "camera" + listOfNotNull(docId?.let { "doc=$it" }, start?.let { "start=$it" }).joinToString("&").let { if (it.isEmpty()) "" else "?$it" }
    fun review(docId: String, page: Int = 0) = "review/$docId?page=$page"
    fun crop(docId: String, pageId: String) = "crop/$docId/$pageId"
    fun pages(docId: String) = "pages/$docId"
    fun viewer(docId: String, page: Int = 0) = "viewer/$docId?page=$page"
    fun text(docId: String, page: Int = 0) = "text/$docId?page=$page"
    fun folder(name: String) = "folder/${Uri.encode(name)}"
    const val OPEN = "open"
    const val HELP = "help"
}

@Composable
fun AppNav(activity: MainActivity, incoming: MutableState<Uri?>, shortcut: MutableState<ShortcutRequest?>) {
    val nav = rememberNavController()
    val uri by incoming
    LaunchedEffect(uri) { if (uri != null) nav.navigate(Routes.OPEN) { launchSingleTop = true } }
    val req by shortcut
    LaunchedEffect(req) {
        val r = req ?: return@LaunchedEffect
        shortcut.value = null
        handleShortcut(activity, nav, r)
    }

    NavHost(nav, startDestination = Routes.MAIN) {
        composable(Routes.MAIN) { MainTabs(nav) }
        composable(
            "camera?doc={doc}&start={start}",
            arguments = listOf(
                navArgument("doc") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("start") { type = NavType.StringType; nullable = true; defaultValue = null },
            )
        ) { CameraScreen(nav, it.arguments?.getString("doc"), it.arguments?.getString("start")) }
        composable(
            "review/{doc}?page={page}",
            arguments = listOf(navArgument("page") { type = NavType.IntType; defaultValue = 0 })
        ) { ReviewScreen(nav, it.arguments!!.getString("doc")!!, it.arguments!!.getInt("page")) }
        composable("crop/{doc}/{page}") { CropScreen(nav, it.arguments!!.getString("doc")!!, it.arguments!!.getString("page")!!) }
        composable("pages/{doc}") { PagesScreen(nav, it.arguments!!.getString("doc")!!) }
        composable(
            "viewer/{doc}?page={page}",
            arguments = listOf(navArgument("page") { type = NavType.IntType; defaultValue = 0 })
        ) { ViewerScreen(nav, it.arguments!!.getString("doc")!!, it.arguments!!.getInt("page")) }
        composable(
            "text/{doc}?page={page}",
            arguments = listOf(navArgument("page") { type = NavType.IntType; defaultValue = 0 })
        ) { TextScreen(nav, it.arguments!!.getString("doc")!!, it.arguments!!.getInt("page")) }
        composable("folder/{name}") { LibraryScreen(nav, folder = Uri.decode(it.arguments!!.getString("name")!!)) }
        composable(Routes.HELP) { HelpScreen(nav) }
        composable(Routes.OPEN) {
            val u = uri
            if (u != null) OpenScreen(nav, u) { incoming.value = null }
        }
    }
}

@Composable
fun MainTabs(nav: NavHostController) {
    var tab by rememberSaveable { mutableStateOf(Tab.LIBRARY) }
    val docs by Repository.docs.collectAsStateWithLifecycle()
    val binCount = docs.count { it.deletedAt != null && it.pages.isNotEmpty() }
    val bar: @Composable () -> Unit = {
        NavigationBar {
            Tab.entries.forEach { t ->
                NavigationBarItem(
                    selected = tab == t,
                    onClick = { tab = t },
                    label = { Text(t.label) },
                    icon = {
                        val ic = when (t) {
                            Tab.LIBRARY -> Icons.Outlined.Description
                            Tab.FOLDERS -> Icons.Outlined.Folder
                            Tab.BIN -> Icons.Outlined.Delete
                            Tab.SETTINGS -> Icons.Outlined.Settings
                        }
                        if (t == Tab.BIN && binCount > 0) BadgedBox(badge = { Badge { Text("$binCount") } }) { Icon(ic, null) }
                        else Icon(ic, null)
                    }
                )
            }
        }
    }
    when (tab) {
        Tab.LIBRARY -> LibraryScreen(nav, bottomBar = bar)
        Tab.FOLDERS -> FoldersScreen(nav, bottomBar = bar)
        Tab.BIN -> BinScreen(bottomBar = bar)
        Tab.SETTINGS -> SettingsScreen(nav, bottomBar = bar)
    }
}

