package io.github.patschgoo.docsplus.data

import org.json.JSONArray
import org.json.JSONObject

/** A corner point in the original photo, as a fraction of its width and height (0..1). */
data class Pt(val x: Float, val y: Float)

enum class Preset(val label: String) { ORIGINAL("Original"), AUTO("Auto"), GRAY("Grayscale"), BW("B&W"), COLOR("Color boost") }

enum class PaperSize(val label: String, val widthMm: Float, val heightMm: Float) {
    FIT("Fit to scan", 0f, 0f), A4("A4", 210f, 297f), LETTER("Letter", 215.9f, 279.4f)
}

/** How a page is cleaned up. */
data class Enhance(
    val preset: Preset = Preset.ORIGINAL,
    val magicClean: Boolean = false,
    val removeShadows: Boolean = false,
    val smoothWrinkles: Boolean = false,
    val removeFingers: Boolean = false,
    val brightness: Int = 0,   // -50..50
    val contrast: Int = 0,     // -50..50
    val sharpness: Int = 0,    // 0..100
) {
    fun toJson() = JSONObject()
        .put("preset", preset.name).put("magic", magicClean).put("shadows", removeShadows)
        .put("wrinkles", smoothWrinkles).put("fingers", removeFingers)
        .put("b", brightness).put("c", contrast).put("s", sharpness)

    companion object {
        fun fromJson(o: JSONObject?) = if (o == null) Enhance() else Enhance(
            preset = runCatching { Preset.valueOf(o.optString("preset")) }.getOrDefault(Preset.ORIGINAL),
            magicClean = o.optBoolean("magic", false),
            removeShadows = o.optBoolean("shadows", false),
            smoothWrinkles = o.optBoolean("wrinkles", false),
            removeFingers = o.optBoolean("fingers", false),
            brightness = o.optInt("b"), contrast = o.optInt("c"), sharpness = o.optInt("s"),
        )
    }
}

/** Where the scan sits on the exported page. */
data class PageLayout(
    val paper: PaperSize = PaperSize.FIT,
    val custom: Boolean = false,
    val position: Int = 4,      // 0..8, row-major 3x3 grid, 4 = centered
    val marginMm: Int = 15,
) {
    fun toJson() = JSONObject().put("paper", paper.name).put("custom", custom).put("pos", position).put("margin", marginMm)

    companion object {
        fun fromJson(o: JSONObject?) = if (o == null) PageLayout() else PageLayout(
            paper = runCatching { PaperSize.valueOf(o.optString("paper")) }.getOrDefault(PaperSize.FIT),
            custom = o.optBoolean("custom"), position = o.optInt("pos", 4), marginMm = o.optInt("margin", 15),
        )
    }
}

/** One recognized line of text, box as fractions of the processed page. */
data class TextLine(val text: String, val l: Float, val t: Float, val r: Float, val b: Float)

data class Page(
    val id: String,
    val corners: List<Pt>? = null,   // null = whole photo
    val rotation: Int = 0,           // 0, 90, 180, 270 applied after the crop
    val enhance: Enhance = Enhance(),
    val text: String? = null,        // recognized text, null = not run yet
    val lines: List<TextLine> = emptyList(),
    val version: Int = 0,            // bumps when the processed image changes
) {
    fun toJson(): JSONObject {
        val o = JSONObject().put("id", id).put("rot", rotation).put("enh", enhance.toJson()).put("v", version)
        corners?.let { c -> o.put("corners", JSONArray().apply { c.forEach { put(JSONArray().put(it.x.toDouble()).put(it.y.toDouble())) } }) }
        text?.let { o.put("text", it) }
        o.put("lines", JSONArray().apply {
            lines.forEach { put(JSONObject().put("s", it.text).put("l", it.l.toDouble()).put("t", it.t.toDouble()).put("r", it.r.toDouble()).put("b", it.b.toDouble())) }
        })
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Page {
            val c = o.optJSONArray("corners")?.let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { Pt(it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) } } }
            val ls = o.optJSONArray("lines")?.let { a ->
                (0 until a.length()).map { i -> a.getJSONObject(i).let { TextLine(it.getString("s"), it.getDouble("l").toFloat(), it.getDouble("t").toFloat(), it.getDouble("r").toFloat(), it.getDouble("b").toFloat()) } }
            } ?: emptyList()
            return Page(
                id = o.getString("id"), corners = c, rotation = o.optInt("rot"),
                enhance = Enhance.fromJson(o.optJSONObject("enh")),
                text = if (o.has("text")) o.getString("text") else null, lines = ls, version = o.optInt("v"),
            )
        }
    }
}

data class Doc(
    val id: String,
    val name: String,
    val created: Long,
    val modified: Long = created,
    val pages: List<Page> = emptyList(),
    val folder: String? = null,
    val favorite: Boolean = false,
    val deletedAt: Long? = null,
    val layout: PageLayout = PageLayout(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("created", created).put("modified", modified)
        .put("pages", JSONArray().apply { pages.forEach { put(it.toJson()) } })
        .put("folder", folder ?: JSONObject.NULL).put("fav", favorite)
        .put("deleted", deletedAt ?: JSONObject.NULL).put("layout", layout.toJson())

    val allText: String get() = pages.mapNotNull { it.text }.joinToString("\n\n")

    companion object {
        fun fromJson(o: JSONObject): Doc {
            val ps = o.getJSONArray("pages").let { a -> (0 until a.length()).map { Page.fromJson(a.getJSONObject(it)) } }
            return Doc(
                id = o.getString("id"), name = o.getString("name"), created = o.getLong("created"),
                modified = o.optLong("modified", o.getLong("created")), pages = ps,
                folder = if (o.isNull("folder")) null else o.optString("folder"),
                favorite = o.optBoolean("fav"),
                deletedAt = if (o.isNull("deleted")) null else o.optLong("deleted"),
                layout = PageLayout.fromJson(o.optJSONObject("layout")),
            )
        }
    }
}
