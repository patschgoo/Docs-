package io.github.patschgoo.docsplus.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) { LIGHT("Light"), DARK("Dark"), BLACK("Black"), SYSTEM("System") }
enum class LibraryView { GRID, LIST }
enum class PagesView(val label: String) { GRID("Grid"), STRIP("Strip"), LIST("List") }
enum class ViewerMode(val label: String) { SCROLL("Scroll"), PAGED("Page by page"), READING("Reading mode") }
enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    PDF("PDF", "pdf", "application/pdf"),
    JPG("JPG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png"),
    WORD("Word", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    TEXT("Text", "txt", "text/plain"),
}

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val autoCapture: Boolean = true,
    val defaultPreset: Preset = Preset.ORIGINAL,
    val defaultPaper: PaperSize = PaperSize.FIT,
    val libraryView: LibraryView = LibraryView.GRID,
    val pagesView: PagesView = PagesView.GRID,
    val viewerMode: ViewerMode = ViewerMode.SCROLL,
    val exportFormat: ExportFormat = ExportFormat.PDF,
    val wordAsImages: Boolean = false,
    val searchablePdf: Boolean = true,
    val autoSave: Boolean = false,
    val autoSaveTree: String? = null,
    val autoSaveFormat: ExportFormat = ExportFormat.PDF,
    val autoUpdate: Boolean = true,
    val lastSeenVersion: String = "",
)

object Settings {
    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(AppSettings())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    val value: AppSettings get() = _state.value

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        _state.value = read()
    }

    private inline fun <reified E : Enum<E>> enumOf(key: String, def: E): E =
        runCatching { enumValueOf<E>(prefs.getString(key, def.name)!!) }.getOrDefault(def)

    private fun read() = AppSettings(
        theme = enumOf("theme", ThemeMode.SYSTEM),
        autoCapture = prefs.getBoolean("autoCapture", true),
        defaultPreset = enumOf("defaultPreset", Preset.ORIGINAL),
        defaultPaper = enumOf("paper", PaperSize.FIT),
        libraryView = enumOf("libView", LibraryView.GRID),
        pagesView = enumOf("pagesView", PagesView.GRID),
        viewerMode = enumOf("viewerMode", ViewerMode.SCROLL),
        exportFormat = enumOf("exportFormat", ExportFormat.PDF),
        wordAsImages = prefs.getBoolean("wordAsImages", false),
        searchablePdf = prefs.getBoolean("searchablePdf", true),
        autoSave = prefs.getBoolean("autoSave", false),
        autoSaveTree = prefs.getString("autoSaveTree", null),
        autoSaveFormat = enumOf("autoSaveFormat", ExportFormat.PDF),
        autoUpdate = prefs.getBoolean("autoUpdate", true),
        lastSeenVersion = prefs.getString("lastSeenVersion", "") ?: "",
    )

    fun edit(f: (AppSettings) -> AppSettings) {
        val s = f(_state.value)
        prefs.edit()
            .putString("theme", s.theme.name)
            .putBoolean("autoCapture", s.autoCapture)
            .putString("defaultPreset", s.defaultPreset.name)
            .putString("paper", s.defaultPaper.name)
            .putString("libView", s.libraryView.name)
            .putString("pagesView", s.pagesView.name)
            .putString("viewerMode", s.viewerMode.name)
            .putString("exportFormat", s.exportFormat.name)
            .putBoolean("wordAsImages", s.wordAsImages)
            .putBoolean("searchablePdf", s.searchablePdf)
            .putBoolean("autoSave", s.autoSave)
            .putString("autoSaveTree", s.autoSaveTree)
            .putString("autoSaveFormat", s.autoSaveFormat.name)
            .putBoolean("autoUpdate", s.autoUpdate)
            .putString("lastSeenVersion", s.lastSeenVersion)
            .apply()
        _state.value = s
    }
}
