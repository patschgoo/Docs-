package io.github.patschgoo.docsplus.data

import android.content.Context
import android.graphics.Bitmap
import io.github.patschgoo.docsplus.image.Pipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Stores scans as folders of JPEG files plus one meta.json per document. */
object Repository {
    const val BIN_DAYS = 30

    private lateinit var root: File
    private lateinit var appContext: Context
    private val _docs = MutableStateFlow<List<Doc>>(emptyList())
    val docs: StateFlow<List<Doc>> = _docs.asStateFlow()

    private val _folders = MutableStateFlow<List<String>>(emptyList())
    val folders: StateFlow<List<String>> = _folders.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
        root = File(context.filesDir, "docs").apply { mkdirs() }
        val list = root.listFiles()?.mapNotNull { dir ->
            runCatching { Doc.fromJson(JSONObject(File(dir, "meta.json").readText())) }.getOrNull()
        } ?: emptyList()
        // Scans left without pages (closed camera, failed capture, last page deleted) are not kept.
        list.filter { it.pages.isEmpty() }.forEach { File(root, it.id).deleteRecursively() }
        _docs.value = list.filter { it.pages.isNotEmpty() }.sortedByDescending { it.modified }
        val prefs = context.getSharedPreferences("folders", Context.MODE_PRIVATE)
        val stored = prefs.getStringSet("names", emptySet()) ?: emptySet()
        _folders.value = (stored + list.mapNotNull { it.folder }).toSortedSet(String.CASE_INSENSITIVE_ORDER).toList()
        purgeBin()
    }

    fun dir(docId: String) = File(root, docId).apply { mkdirs() }
    fun original(docId: String, pageId: String) = File(dir(docId), "${pageId}_orig.jpg")
    fun processed(docId: String, pageId: String) = File(dir(docId), "$pageId.jpg")

    fun doc(id: String): Doc? = _docs.value.firstOrNull { it.id == id }

    private fun write(doc: Doc) {
        File(dir(doc.id), "meta.json").writeText(doc.toJson().toString())
    }

    fun save(doc: Doc, touch: Boolean = true) {
        val d = if (touch) doc.copy(modified = System.currentTimeMillis()) else doc
        write(d)
        _docs.update { list -> (list.filter { it.id != d.id } + d).sortedByDescending { it.modified } }
    }

    fun update(docId: String, f: (Doc) -> Doc) {
        doc(docId)?.let { save(f(it)) }
    }

    fun updatePage(docId: String, pageId: String, f: (Page) -> Page) = update(docId) { d ->
        d.copy(pages = d.pages.map { if (it.id == pageId) f(it) else it })
    }

    fun defaultName(): String = "Scan " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.getDefault()).format(Date())

    /** Creates a document from photos already written as original files. */
    fun newDoc(name: String = defaultName(), layout: PageLayout = PageLayout()): Doc {
        val d = Doc(id = UUID.randomUUID().toString(), name = name, created = System.currentTimeMillis(), layout = layout)
        save(d)
        return d
    }

    fun newPageId(): String = UUID.randomUUID().toString().take(12)

    /** Writes a photo as a new page, detects its corners and processes it. */
    suspend fun addPage(docId: String, photo: Bitmap, corners: List<Pt>?, enhance: Enhance, index: Int? = null): Page = withContext(Dispatchers.IO) {
        synchronized(pending) { pending[docId] = (pending[docId] ?: 0) + 1 }
        try { addPageNow(docId, photo, corners, enhance, index) }
        finally { synchronized(pending) { pending[docId] = (pending[docId] ?: 1) - 1 } }
    }

    /** Photos still being written, per document: such a document is not empty yet. */
    private val pending = HashMap<String, Int>()

    /** Deletes a document that ended up with no pages, unless a page is still on its way. */
    fun dropIfEmpty(docId: String?) {
        val d = doc(docId ?: return) ?: return
        val busy = synchronized(pending) { (pending[d.id] ?: 0) > 0 }
        if (d.pages.isEmpty() && !busy) deleteForever(listOf(d.id))
    }

    private suspend fun addPageNow(docId: String, photo: Bitmap, corners: List<Pt>?, enhance: Enhance, index: Int?): Page {
        val id = newPageId()
        original(docId, id).outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        val page = Page(id = id, corners = corners, enhance = enhance)
        update(docId) { d ->
            val ps = d.pages.toMutableList()
            if (index != null && index in 0..ps.size) ps.add(index, page) else ps.add(page)
            d.copy(pages = ps)
        }
        process(docId, page)
        return page
    }

    /** Renders the processed page image from the original photo and the page settings. */
    suspend fun process(docId: String, page: Page) = withContext(Dispatchers.Default) {
        val src = original(docId, page.id)
        if (!src.exists()) return@withContext
        val out = Pipeline.render(src, page)
        processed(docId, page.id).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        out.recycle()
        // The image changed, so earlier recognized text may no longer match it.
        updatePage(docId, page.id) { it.copy(version = it.version + 1, text = null, lines = emptyList()) }
    }

    fun deletePage(docId: String, pageId: String) {
        update(docId) { d -> d.copy(pages = d.pages.filter { it.id != pageId }) }
        original(docId, pageId).delete(); processed(docId, pageId).delete()
    }

    fun movePage(docId: String, from: Int, to: Int) = update(docId) { d ->
        val ps = d.pages.toMutableList()
        if (from !in ps.indices || to !in ps.indices) return@update d
        ps.add(to, ps.removeAt(from))
        d.copy(pages = ps)
    }

    fun moveToBin(ids: Collection<String>) = ids.forEach { id -> update(id) { it.copy(deletedAt = System.currentTimeMillis()) } }
    fun restore(ids: Collection<String>) = ids.forEach { id -> update(id) { it.copy(deletedAt = null) } }

    fun deleteForever(ids: Collection<String>) {
        ids.forEach { File(root, it).deleteRecursively() }
        _docs.update { list -> list.filter { it.id !in ids } }
    }

    fun daysLeft(doc: Doc): Int {
        val del = doc.deletedAt ?: return BIN_DAYS
        val gone = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - del).toInt()
        return (BIN_DAYS - gone).coerceAtLeast(0)
    }

    fun purgeBin() = deleteForever(_docs.value.filter { it.deletedAt != null && daysLeft(it) <= 0 }.map { it.id })

    fun addFolder(name: String) {
        val n = name.trim().ifEmpty { return }
        val prefs = appContext.getSharedPreferences("folders", Context.MODE_PRIVATE)
        val set = (prefs.getStringSet("names", emptySet()) ?: emptySet()) + n
        prefs.edit().putStringSet("names", set).apply()
        _folders.value = (_folders.value + n).distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    fun removeFolder(name: String) {
        val prefs = appContext.getSharedPreferences("folders", Context.MODE_PRIVATE)
        prefs.edit().putStringSet("names", (prefs.getStringSet("names", emptySet()) ?: emptySet()) - name).apply()
        _docs.value.filter { it.folder == name }.forEach { d -> save(d.copy(folder = null), touch = false) }
        _folders.value = _folders.value - name
    }
}
