package io.github.patschgoo.docsplus.export

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Writes and reads simple Word (.docx) files without any library. */
object Docx {

    class Img(val jpeg: ByteArray, val widthPx: Int, val heightPx: Int)

    /** One exported page: an optional picture and its paragraphs. */
    class PageContent(val image: Img?, val paragraphs: List<String>)

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun write(out: File, title: String, pages: List<PageContent>) {
        val body = StringBuilder()
        val rels = StringBuilder()
        val media = mutableListOf<Pair<String, ByteArray>>()
        body.append("<w:p><w:pPr><w:pStyle w:val=\"Title\"/></w:pPr><w:r><w:t xml:space=\"preserve\">${esc(title)}</w:t></w:r></w:p>")
        pages.forEachIndexed { i, p ->
            if (i > 0) body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            p.image?.let { img ->
                val n = media.size + 1
                val rid = "rIdImg$n"
                media += "media/image$n.jpg" to img.jpeg
                rels.append("<Relationship Id=\"$rid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/image$n.jpg\"/>")
                val maxW = 5_943_600L // 6.5 inch
                val maxH = 8_229_600L // 9 inch
                var cx = maxW
                var cy = cx * img.heightPx / img.widthPx
                if (cy > maxH) { cy = maxH; cx = cy * img.widthPx / img.heightPx }
                body.append(
                    "<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">" +
                        "<wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:docPr id=\"$n\" name=\"Page $n\"/>" +
                        "<wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>" +
                        "<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
                        "<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:nvPicPr><pic:cNvPr id=\"$n\" name=\"image$n.jpg\"/><pic:cNvPicPr/></pic:nvPicPr>" +
                        "<pic:blipFill><a:blip r:embed=\"$rid\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
                        "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>" +
                        "</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"
                )
            }
            p.paragraphs.forEach { para ->
                body.append("<w:p>")
                para.split("\n").forEachIndexed { j, line ->
                    if (j > 0) body.append("<w:r><w:br/></w:r>")
                    body.append("<w:r><w:t xml:space=\"preserve\">${esc(line)}</w:t></w:r>")
                }
                body.append("</w:p>")
            }
        }

        val document = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
            "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\">" +
            "<w:body>$body<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>"

        val styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
            "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\"/><w:sz w:val=\"22\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr><w:spacing w:after=\"160\" w:line=\"264\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/><w:basedOn w:val=\"Normal\"/><w:rPr><w:b/><w:sz w:val=\"36\"/></w:rPr></w:style>" +
            "</w:styles>"

        val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
            "</Types>"
        val rootRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
            "</Relationships>"
        val docRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rIdStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>" +
            rels + "</Relationships>"

        ZipOutputStream(out.outputStream().buffered()).use { z ->
            fun put(name: String, data: ByteArray) { z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() }
            put("[Content_Types].xml", contentTypes.toByteArray())
            put("_rels/.rels", rootRels.toByteArray())
            put("word/document.xml", document.toByteArray())
            put("word/styles.xml", styles.toByteArray())
            put("word/_rels/document.xml.rels", docRels.toByteArray())
            media.forEach { (n, b) -> put("word/$n", b) }
        }
    }

    // ---------------- reading ----------------

    data class Run(val text: String, val bold: Boolean, val italic: Boolean)
    sealed interface Block
    data class Para(val runs: List<Run>, val heading: Int, val bullet: Boolean) : Block
    data class Table(val rows: List<List<String>>) : Block
    object Picture : Block

    /** Reads paragraphs, headings and tables from a .docx file. Layout details are dropped. */
    fun read(input: InputStream): List<Block> {
        var xml: ByteArray? = null
        ZipInputStream(input.buffered()).use { z ->
            var e = z.nextEntry
            while (e != null) {
                if (e.name == "word/document.xml") { xml = z.readBytes(); break }
                e = z.nextEntry
            }
        }
        val data = xml ?: return emptyList()
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(data.inputStream(), "UTF-8")

        val blocks = mutableListOf<Block>()
        var runs = mutableListOf<Run>()
        var heading = 0
        var bullet = false
        var bold = false
        var italic = false
        var inText = false
        var tableDepth = 0
        var rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        var cell = StringBuilder()
        var paraHasPicture = false

        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "w:p" -> { runs = mutableListOf(); heading = 0; bullet = false; paraHasPicture = false }
                    "w:pStyle" -> {
                        val v = p.getAttributeValue(null, "w:val") ?: ""
                        heading = when {
                            v.equals("Title", true) -> 1
                            v.startsWith("Heading", true) -> v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 3) ?: 1
                            v.startsWith("berschrift", true) || v.startsWith("Überschrift", true) -> v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 3) ?: 1
                            else -> heading
                        }
                        if (v.contains("List", true)) bullet = true
                    }
                    "w:numPr" -> bullet = true
                    "w:r" -> { bold = false; italic = false }
                    "w:b" -> bold = p.getAttributeValue(null, "w:val")?.let { it != "0" && it != "false" } ?: true
                    "w:i" -> italic = p.getAttributeValue(null, "w:val")?.let { it != "0" && it != "false" } ?: true
                    "w:t" -> inText = true
                    "w:tab" -> if (tableDepth > 0) cell.append(' ') else runs += Run("\t", bold, italic)
                    "w:br", "w:cr" -> if (tableDepth > 0) cell.append('\n') else runs += Run("\n", bold, italic)
                    "w:drawing", "w:pict" -> paraHasPicture = true
                    "w:tbl" -> { tableDepth++; if (tableDepth == 1) rows = mutableListOf() }
                    "w:tr" -> if (tableDepth == 1) row = mutableListOf()
                    "w:tc" -> if (tableDepth == 1) cell = StringBuilder()
                }
                XmlPullParser.TEXT -> if (inText) {
                    if (tableDepth > 0) cell.append(p.text) else runs += Run(p.text, bold, italic)
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "w:t" -> inText = false
                    "w:p" -> if (tableDepth > 0) {
                        if (cell.isNotEmpty() && !cell.endsWith("\n")) cell.append('\n')
                    } else {
                        if (paraHasPicture) blocks += Picture
                        if (runs.isNotEmpty() || !paraHasPicture) blocks += Para(runs, heading, bullet)
                    }
                    "w:tc" -> if (tableDepth == 1) row += cell.toString().trimEnd()
                    "w:tr" -> if (tableDepth == 1) rows += row
                    "w:tbl" -> { if (tableDepth == 1) blocks += Table(rows); tableDepth-- }
                }
            }
        }
        // Collapse runs of empty paragraphs.
        return blocks.filterIndexed { i, b ->
            !(b is Para && b.runs.all { it.text.isBlank() } && i > 0 && blocks[i - 1].let { it is Para && it.runs.all { r -> r.text.isBlank() } })
        }
    }

    fun plainText(blocks: List<Block>): String = blocks.joinToString("\n") { b ->
        when (b) {
            is Para -> b.runs.joinToString("") { it.text }
            is Table -> b.rows.joinToString("\n") { it.joinToString("\t") }
            Picture -> ""
        }
    }
}
