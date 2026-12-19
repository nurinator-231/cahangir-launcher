package com.cahangir.launcher.core.model

/**
 * New files made from the desktop menu (New › Text document / Word document): their names and first bytes.
 * Pure, unit-tested; the Android side ([com.cahangir.launcher.data.apps.DesktopFiles]) writes them.
 */
object NewFiles {
    const val TXT = "txt"
    const val DOCX = "docx"
    const val TXT_MIME = "text/plain"
    const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val MAX_NAME = 80

    fun mime(kind: String) = if (kind == DOCX) DOCX_MIME else TXT_MIME

    /** "[base].[ext]", or "[base] (2).[ext]", (3)… when the name is taken (compared without case, as file systems do). */
    fun uniqueName(base: String, ext: String, taken: Collection<String>): String {
        val lower = taken.mapTo(HashSet()) { it.lowercase() }
        val clean = cleanBase(base).ifEmpty { "New" }
        var n = 1
        while (true) {
            val name = if (n == 1) "$clean.$ext" else "$clean ($n).$ext"
            if (name.lowercase() !in lower) return name
            n++
        }
    }

    /** A name the user typed, made safe for a file: no path separators or control characters, the extension kept. */
    fun renamed(typed: String, ext: String): String? {
        val base = cleanBase(typed.removeSuffix(".$ext").removeSuffix(".${ext.uppercase()}"))
        return if (base.isEmpty()) null else "$base.$ext"
    }

    private fun cleanBase(s: String) = s.filterNot { it == '/' || it == '\\' || it == ':' || it.isISOControl() }
        .trim().trim('.').take(MAX_NAME - 6)

    /** The smallest valid Word document (one empty paragraph): Word, Google Docs and WPS open it. */
    fun docxEntries(): List<Pair<String, String>> = listOf(
        "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""" +
            """</Types>""",
        "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
            """</Relationships>""",
        "word/document.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p/></w:body></w:document>""",
    )

    fun docxBytes(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zip ->
            docxEntries().forEach { (name, text) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
