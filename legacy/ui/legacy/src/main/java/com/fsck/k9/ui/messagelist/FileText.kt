package com.fsck.k9.ui.messagelist

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.text.Normalizer
import java.util.zip.ZipInputStream

/** Reads the text written in office files, text files and archives. PDF files are read by [AttachmentFiles]. */
internal object FileText {
    const val MAX_CHARS = 400_000
    private const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_ENTRIES = 2_000

    private val office = setOf("docx", "docm", "dotx", "xlsx", "xlsm", "pptx", "ppsx", "odt", "ods", "odp")
    private val plain = setOf(
        "txt", "csv", "tsv", "log", "md", "ics", "vcf", "xml", "json", "html", "htm", "eml", "yml", "yaml", "ini",
    )
    private val officeEntry = Regex(
        "word/(document|header\\d*|footer\\d*|footnotes)\\.xml|xl/sharedStrings\\.xml|xl/worksheets/[^/]+\\.xml|" +
            "ppt/slides/slide\\d+\\.xml|content\\.xml",
    )

    fun extension(name: String, mime: String): String {
        val fromName = name.substringAfterLast('.', "").lowercase()
        return when {
            fromName == "pdf" || mime.contains("pdf", ignoreCase = true) -> "pdf"
            fromName in office || fromName in plain || fromName == "zip" -> fromName
            mime.startsWith("text/", ignoreCase = true) -> if (mime.contains("html", ignoreCase = true)) "html" else "txt"
            else -> fromName
        }
    }

    /** The app knows how to read what is written in this kind of file. */
    fun isReadable(name: String, mime: String): Boolean {
        val type = extension(name, mime)
        return type == "pdf" || type == "zip" || type in office || type in plain
    }

    fun read(file: File, name: String, mime: String): String {
        val type = extension(name, mime)
        return clean(
            when (type) {
                in office -> file.inputStream().use(::officeText)
                "zip" -> file.inputStream().use(::zipNames)
                "html", "htm", "xml" -> stripTags(decode(file.inputStream().use { limited(it) }), tagIsSpace = true)
                else -> decode(file.inputStream().use { limited(it) })
            },
        )
    }

    /** One line, one kind of space, no ligatures (« ﬁ »), and never longer than [MAX_CHARS]. */
    fun clean(text: String): String = Normalizer.normalize(text.take(MAX_CHARS), Normalizer.Form.NFKC)
        .replace(Regex("[\\s\\p{Z}\\p{Cntrl}]+"), " ")
        .trim()

    private fun officeText(input: InputStream): String {
        val out = StringBuilder()
        ZipInputStream(input).use { zip ->
            var count = 0
            while (out.length < MAX_CHARS && count++ < MAX_ENTRIES) {
                val entry = zip.nextEntry ?: break
                if (!officeEntry.matches(entry.name)) continue
                var xml = String(limited(zip), Charsets.UTF_8)
                if (entry.name.startsWith("xl/worksheets/")) {
                    // Les textes des cellules sont dans sharedStrings ; ici, seulement ceux écrits dans la feuille.
                    xml = Regex("<is>.*?</is>", RegexOption.DOT_MATCHES_ALL).findAll(xml).joinToString(" ") { it.value }
                }
                out.append(stripTags(xml, tagIsSpace = false)).append(' ')
            }
        }
        return out.toString()
    }

    private fun zipNames(input: InputStream): String {
        val names = mutableListOf<String>()
        ZipInputStream(input).use { zip ->
            while (names.size < MAX_ENTRIES) names += zip.nextEntry?.name ?: break
        }
        return names.joinToString(" ")
    }

    private val blockEnd = Regex("</(w:p|a:p|text:p|text:h|si|is|w:tc|table:table-cell)>|<(w:tab|w:br|w:cr|a:br|text:tab|text:line-break|text:s)\\b[^>]*>")
    private val hidden = Regex("<(script|style)\\b.*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val tag = Regex("<[^>]*>")
    private val entity = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
    private val entities = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "eacute" to "é",
        "egrave" to "è", "ecirc" to "ê", "agrave" to "à", "acirc" to "â", "ccedil" to "ç", "ocirc" to "ô",
        "icirc" to "î", "ucirc" to "û", "ugrave" to "ù", "euro" to "€", "rsquo" to "’", "laquo" to "«", "raquo" to "»",
    )

    /** In office files a word can be cut by tags, so only the ends of paragraphs and cells become spaces. */
    private fun stripTags(xml: String, tagIsSpace: Boolean): String {
        val text = if (tagIsSpace) {
            hidden.replace(xml, " ").replace(tag, " ")
        } else {
            blockEnd.replace(xml, " ").replace(tag, "")
        }
        return entity.replace(text) { m ->
            val code = m.groupValues[1]
            val number = when {
                code.startsWith("#x") -> code.drop(2).toIntOrNull(16)
                code.startsWith("#") -> code.drop(1).toIntOrNull()
                else -> null
            }
            when {
                number != null && Character.isValidCodePoint(number) -> String(Character.toChars(number))
                else -> entities[code] ?: " "
            }
        }
    }

    private fun limited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < MAX_ENTRY_BYTES) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** UTF-8 when it is valid, otherwise the old Windows encoding, frequent in French files. */
    private fun decode(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    } catch (e: CharacterCodingException) {
        String(bytes, Charset.forName("windows-1252"))
    }
}
