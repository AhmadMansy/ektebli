package com.sanabelapps.ektebli

import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A note as a Word or PDF file. */
object Export {
    private fun rtl(s: String) = s.firstOrNull { it.isLetter() }.let { it != null && it in '\u0590'..'\u08ff' }
    private fun xml(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            c < ' ' && c != '\t' || c == '\uFFFE' || c == '\uFFFF' -> {}
            else -> append(c)
        }
    }

    fun docx(title: String, text: String, to: OutputStream) = ZipOutputStream(to).use { z ->
        fun put(name: String, s: String) { z.putNextEntry(ZipEntry(name)); z.write(("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" + s).toByteArray()); z.closeEntry() }
        put("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
        put("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
        fun p(s: String, head: Boolean): String {
            val r = rtl(s)
            val size = if (head) 36 else 26
            return "<w:p><w:pPr>${if (r) "<w:bidi/>" else ""}<w:spacing w:after=\"160\" w:line=\"320\" w:lineRule=\"auto\"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii=\"Arial\" w:hAnsi=\"Arial\" w:cs=\"Arial\"/>" +
                "${if (head) "<w:b/><w:bCs/>" else ""}<w:sz w:val=\"$size\"/><w:szCs w:val=\"$size\"/>${if (r) "<w:rtl/>" else ""}</w:rPr><w:t xml:space=\"preserve\">${xml(s)}</w:t></w:r></w:p>"
        }
        val body = (if (title.isBlank()) "" else p(title, true)) + text.lines().joinToString("") { p(it, false) }
        put("word/document.xml", """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>""")
    }

    /** A4, in points. */
    fun pdf(title: String, text: String, to: OutputStream) {
        val (w, h, m) = Triple(595, 842, 56)
        val doc = PdfDocument()
        var number = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun turn() { page?.let(doc::finishPage); page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, ++number).create()); y = m.toFloat() }
        turn()
        fun p(s: String, paint: TextPaint, after: Float) {
            if (s.isBlank()) { y += after; return }
            val l = StaticLayout.Builder.obtain(s, 0, s.length, paint, w - 2 * m).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR).setLineSpacing(0f, 1.35f).build()
            var from = 0
            while (from < l.lineCount) {
                val room = h - m - y
                var to = from
                while (to < l.lineCount && l.getLineBottom(to) - l.getLineTop(from) <= room) to++
                if (to == from) { if (y > m) { turn(); continue } else to++ }
                val c = page!!.canvas
                c.save()
                c.translate(m.toFloat(), y)
                c.clipRect(0, 0, w - 2 * m, l.getLineBottom(to - 1) - l.getLineTop(from))
                c.translate(0f, -l.getLineTop(from).toFloat())
                l.draw(c)
                c.restore()
                y += l.getLineBottom(to - 1) - l.getLineTop(from)
                from = to
                if (from < l.lineCount) turn()
            }
            y += after
        }
        val ink = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = 13f; color = 0xFF111111.toInt() }
        if (title.isNotBlank()) p(title, TextPaint(ink).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD }, 12f)
        for (line in text.lines()) p(line, ink, 8f)
        page?.let(doc::finishPage)
        to.use(doc::writeTo)
        doc.close()
    }

    fun write(format: String, title: String, text: String, file: File) = when (format) {
        "docx" -> docx(title, text, file.outputStream())
        "pdf" -> pdf(title, text, file.outputStream())
        else -> file.writeText(if (title.isBlank()) text else "$title\n\n$text")
    }
}
