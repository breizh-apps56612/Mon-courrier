package com.fsck.k9.ui.messagelist

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/**
 * Turns an office file (Word, Excel, PowerPoint, OpenDocument, CSV, RTF) into a page the reader shows, and into text the
 * AI reads: the same reading serves both. No Android code here, so it can be tested.
 */
internal object DocumentReader {
    private const val MAX_PART_BYTES = 12 * 1024 * 1024
    private const val MAX_PICTURE_BYTES = 3 * 1024 * 1024
    private const val MAX_PICTURES_BYTES = 12 * 1024 * 1024
    private const val MAX_ROWS = 2_000
    private const val MAX_COLUMNS = 60
    private const val MAX_PAGE = 6_000_000
    private const val MAX_REPEAT = 50

    private val words = setOf("docx", "docm", "dotx")
    private val sheets = setOf("xlsx", "xlsm")
    private val slides = setOf("pptx", "ppsx", "pptm")
    private val open = setOf("odt", "ods", "odp")

    /** The office files this can read, by extension. */
    val types = words + sheets + slides + open + setOf("csv", "tsv", "rtf")

    /** The file as the body of a web page, without any script or link. Throws when the file is damaged. */
    fun html(file: File, type: String): String = when (type) {
        "csv", "tsv" -> table(csv(FileText.decode(file.inputStream().use { limited(it, MAX_PART_BYTES) })))
        "rtf" -> rtf(String(file.inputStream().use { limited(it, MAX_PART_BYTES) }, Charsets.ISO_8859_1)).lines()
            .joinToString("") { "<p>${escape(it)}</p>" }
        else -> ZipFile(file).use { zip ->
            val parts = Parts(zip)
            when (type) {
                in words -> word(parts)
                in sheets -> excel(parts)
                in slides -> powerPoint(parts)
                else -> openDocument(parts)
            }
        }
    }

    private val cellEnd = Regex("</t[dh]>")
    private val lineEnd = Regex("</(p|h[1-6]|tr|li|table|section)>|<br>")
    private val tag = Regex("<[^>]*>")

    /** The same file as text: one line for each paragraph, one for each row of a table. */
    fun text(file: File, type: String): String {
        val page = html(file, type).replace(Regex("<img[^>]*>"), "")
        val cells = Regex("<td[^>]*>(.*?)</td>", RegexOption.DOT_MATCHES_ALL).replace(page) { lineEnd.replace(it.value, " ") }
        return unescape(tag.replace(lineEnd.replace(cellEnd.replace(cells, " ; "), "\n"), ""))
            .lines().map { it.trim().trim(';').trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }

    // ---------------------------------------------------------------- Le fichier zip et son XML

    private class Parts(private val zip: ZipFile) {
        private var pictures = 0

        fun has(name: String) = zip.getEntry(name) != null

        fun names() = zip.entries().asSequence().map { it.name }.toList()

        fun bytes(name: String, max: Int): ByteArray? = zip.getEntry(name)?.let { entry -> zip.getInputStream(entry).use { limited(it, max) } }

        fun xml(name: String): Element? {
            val text = String(bytes(name, MAX_PART_BYTES) ?: return null, Charsets.UTF_8).removePrefix("\uFEFF")
            // Un fichier de bureautique n'en a jamais ; un fichier piégé s'en sert pour saturer la mémoire.
            require("<!DOCTYPE" !in text.take(DOCTYPE_ZONE)) { "document refusé" }
            val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            return builder.parse(InputSource(StringReader(text))).documentElement
        }

        /** The files a part speaks of, by their number: pictures, slides, sheets. */
        fun links(name: String): Map<String, String> {
            val folder = name.substringBeforeLast('/', "")
            val root = xml("$folder/_rels/${name.substringAfterLast('/')}.rels".removePrefix("/")) ?: return emptyMap()
            return root.all("Relationship").filter { it.getAttribute("TargetMode") != "External" }
                .associate { it.getAttribute("Id") to resolve(folder, it.getAttribute("Target")) }
        }

        fun picture(name: String?): String {
            val type = when (name?.substringAfterLast('.')?.lowercase()) {
                "png" -> "png"
                "jpg", "jpeg" -> "jpeg"
                "gif" -> "gif"
                "webp" -> "webp"
                else -> return ""
            }
            val bytes = bytes(name, MAX_PICTURE_BYTES)?.takeIf { it.size < MAX_PICTURE_BYTES } ?: return ""
            pictures += bytes.size
            return if (pictures > MAX_PICTURES_BYTES) "" else "<img src=\"data:image/$type;base64,${base64(bytes)}\">"
        }
    }

    private const val DOCTYPE_ZONE = 2_000

    private fun resolve(folder: String, target: String): String {
        if (target.startsWith("/")) return target.drop(1)
        val path = folder.split('/').filter { it.isNotEmpty() }.toMutableList()
        target.split('/').forEach { if (it == "..") path.removeLastOrNull() else if (it != ".") path += it }
        return path.joinToString("/")
    }

    private fun Node.children(): List<Element> {
        val list = mutableListOf<Element>()
        var child = firstChild
        while (child != null) {
            if (child is Element) list += child
            child = child.nextSibling
        }
        return list
    }

    private fun Element.child(name: String) = children().firstOrNull { it.nodeName == name }

    private fun Element.all(name: String): List<Element> = getElementsByTagName(name).let { found -> List(found.length) { found.item(it) as Element } }

    // ---------------------------------------------------------------- Word

    private fun word(parts: Parts): String {
        val name = "word/document.xml"
        val body = parts.xml(name)?.child("w:body") ?: error("document vide")
        val links = parts.links(name)
        return buildString {
            around(parts, "header", this)
            body.children().forEach { wordBlock(it, parts, links, this) }
            around(parts, "foot", this)
        }
    }

    /** The headers, then the footers and the notes: often where a letter gives its sender and its references. */
    private fun around(parts: Parts, kind: String, out: StringBuilder) {
        parts.names().filter { Regex("word/$kind\\w*\\.xml").matches(it) }.sorted().forEach { name ->
            val links = parts.links(name)
            val text = buildString {
                parts.xml(name)?.children().orEmpty().flatMap { if (it.nodeName == "w:footnote") it.children() else listOf(it) }
                    .forEach { wordBlock(it, parts, links, this) }
            }
            // L'en-tête de la première page et celui des suivantes disent souvent la même chose.
            if (tag.replace(text, "").isNotBlank() && text !in out) out.append(text)
        }
    }

    private fun wordBlock(block: Element, parts: Parts, links: Map<String, String>, out: StringBuilder) {
        if (out.length > MAX_PAGE) return
        when (block.nodeName) {
            "w:p" -> out.append(wordParagraph(block, parts, links))
            "w:sdt" -> block.child("w:sdtContent")?.children()?.forEach { wordBlock(it, parts, links, out) }
            "w:tbl" -> {
                out.append("<table>")
                block.children().filter { it.nodeName == "w:tr" }.forEach { row ->
                    out.append("<tr>")
                    row.children().filter { it.nodeName == "w:tc" }.forEach { cell ->
                        val span = cell.child("w:tcPr")?.child("w:gridSpan")?.getAttribute("w:val")?.toIntOrNull()
                        out.append(if (span == null) "<td>" else "<td colspan=\"$span\">")
                        cell.children().forEach { wordBlock(it, parts, links, out) }
                        out.append("</td>")
                    }
                    out.append("</tr>")
                }
                out.append("</table>")
            }
        }
    }

    private val headingStyle = Regex("^(?:heading|titre|title)\\s*(\\d?)", RegexOption.IGNORE_CASE)

    private fun wordParagraph(paragraph: Element, parts: Parts, links: Map<String, String>): String {
        val style = paragraph.child("w:pPr")
        val level = headingStyle.find(style?.child("w:pStyle")?.getAttribute("w:val").orEmpty())?.let { (it.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 4) }
        val side = when (style?.child("w:jc")?.getAttribute("w:val")) {
            "center" -> " class=\"c\""
            "right", "end" -> " class=\"r\""
            else -> ""
        }
        val inside = StringBuilder(if (style?.child("w:numPr") != null) "• " else "")
        wordRuns(paragraph, parts, links, inside)
        val name = if (level == null) "p" else "h$level"
        return "<$name$side>$inside</$name>"
    }

    private fun wordRuns(from: Element, parts: Parts, links: Map<String, String>, out: StringBuilder) {
        from.children().forEach { child ->
            when (child.nodeName) {
                "w:r" -> out.append(wordRun(child, parts, links))
                "w:hyperlink", "w:ins", "w:smartTag", "w:sdt", "w:sdtContent", "w:fldSimple" -> wordRuns(child, parts, links, out)
            }
        }
    }

    private fun wordRun(run: Element, parts: Parts, links: Map<String, String>): String {
        val style = run.child("w:rPr")
        fun has(name: String) = style?.child(name)?.let { it.getAttribute("w:val") !in setOf("0", "false", "none") } == true
        val inside = buildString {
            run.children().forEach { piece ->
                when (piece.nodeName) {
                    "w:t" -> append(escape(piece.textContent))
                    "w:tab" -> append("&emsp;")
                    "w:br", "w:cr" -> append("<br>")
                    "w:drawing", "w:pict", "mc:AlternateContent" -> {
                        val picture = piece.all("a:blip").firstOrNull()?.getAttribute("r:embed")
                        if (picture.isNullOrEmpty()) {
                            // Une zone de texte dessinée : son texte compte aussi.
                            piece.all("w:txbxContent").firstOrNull()?.all("w:t")?.forEach { append(escape(it.textContent)).append(' ') }
                        } else {
                            append(parts.picture(links[picture]))
                        }
                    }
                }
            }
        }
        if (inside.isEmpty()) return ""
        return listOf("b" to has("w:b"), "i" to has("w:i"), "u" to has("w:u")).filter { it.second }.fold(inside) { text, (name, _) -> "<$name>$text</$name>" }
    }

    // ---------------------------------------------------------------- Excel

    private fun excel(parts: Parts): String {
        val shared = parts.xml("xl/sharedStrings.xml")?.children().orEmpty().map { item ->
            // Le texte phonétique (rPh) des fichiers japonais n'est pas affiché dans la cellule.
            item.children().filter { it.nodeName == "t" || it.nodeName == "r" }.joinToString("") { part ->
                if (part.nodeName == "t") part.textContent else part.child("t")?.textContent.orEmpty()
            }
        }
        val styles = parts.xml("xl/styles.xml")
        val written = styles?.all("numFmt").orEmpty().associate { it.getAttribute("numFmtId") to it.getAttribute("formatCode") }
        val formats = styles?.child("cellXfs")?.children().orEmpty().map { format ->
            val id = format.getAttribute("numFmtId")
            CellFormat.of(id.toIntOrNull() ?: 0, written[id].orEmpty())
        }
        val book = parts.xml("xl/workbook.xml") ?: error("classeur vide")
        val links = parts.links("xl/workbook.xml")
        val is1904 = book.child("workbookPr")?.getAttribute("date1904") in setOf("1", "true")
        val listed = book.child("sheets")?.children().orEmpty().filter { it.getAttribute("state").isEmpty() || it.getAttribute("state") == "visible" }
        return buildString {
            listed.forEach { sheet ->
                val rows = parts.xml(links[sheet.getAttribute("r:id")] ?: return@forEach)?.child("sheetData")?.children().orEmpty()
                if (rows.isEmpty() || length > MAX_PAGE) return@forEach
                if (listed.size > 1) append("<h2>${escape(sheet.getAttribute("name"))}</h2>")
                append(table(rows.take(MAX_ROWS).map { row -> cellsOf(row, shared, formats, is1904) }, cut = rows.size > MAX_ROWS))
            }
        }
    }

    private enum class CellFormat {
        PLAIN, DATE, TIME, DATE_TIME, PERCENT, EURO;

        companion object {
            private val quoted = Regex("\"[^\"]*\"|\\[[^\\]]*]|\\\\.")

            fun of(id: Int, code: String): CellFormat {
                val plain = quoted.replace(code, "").lowercase()
                val hasDay = 'd' in plain || 'y' in plain || 'j' in plain || 'a' in plain && 'm' in plain
                val hasHour = 'h' in plain
                return when {
                    id in 14..17 -> DATE
                    id in 18..21 || id in 45..47 -> TIME
                    id == 22 || (hasDay && hasHour) -> DATE_TIME
                    hasDay -> DATE
                    hasHour -> TIME
                    id == 9 || id == 10 || '%' in plain -> PERCENT
                    '€' in code -> EURO
                    else -> PLAIN
                }
            }
        }
    }

    private fun cellsOf(row: Element, shared: List<String>, formats: List<CellFormat>, is1904: Boolean): List<String> {
        val cells = mutableListOf<String>()
        row.children().filter { it.nodeName == "c" }.forEach { cell ->
            val at = column(cell.getAttribute("r")) ?: cells.size
            if (at >= MAX_COLUMNS) return@forEach
            while (cells.size < at) cells += ""
            val value = cell.child("v")?.textContent.orEmpty()
            val text = when (cell.getAttribute("t")) {
                "s" -> shared.getOrNull(value.toIntOrNull() ?: -1).orEmpty()
                "inlineStr" -> cell.child("is")?.all("t").orEmpty().joinToString("") { it.textContent }
                "str", "e" -> value
                "b" -> if (value == "1") "VRAI" else "FAUX"
                else -> number(value, formats.getOrNull(cell.getAttribute("s").toIntOrNull() ?: 0) ?: CellFormat.PLAIN, is1904)
            }
            if (at < cells.size) cells[at] = text else cells += text
        }
        return cells
    }

    /** « C12 » is the third column, number 2. */
    private fun column(reference: String): Int? = reference.takeWhile { it in 'A'..'Z' }.ifEmpty { null }
        ?.fold(0) { sum, letter -> sum * 26 + (letter - 'A' + 1) }?.minus(1)

    private fun number(value: String, format: CellFormat, is1904: Boolean): String {
        val exact = value.toBigDecimalOrNull() ?: return value
        fun written(number: BigDecimal, digits: Int) = number.setScale(digits, RoundingMode.HALF_UP).toPlainString().replace('.', ',')
        return when (format) {
            CellFormat.PLAIN -> exact.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().let { if (it.scale() == 1) it.setScale(2) else it }
                .toPlainString().replace('.', ',')
            CellFormat.EURO -> "${written(exact, 2)} €"
            CellFormat.PERCENT -> "${exact.multiply(BigDecimal(100)).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')} %"
            else -> moment(exact.toDouble(), format, is1904)
        }
    }

    private fun moment(serial: Double, format: CellFormat, is1904: Boolean): String {
        val days = Math.floor(serial).toInt()
        val minutes = Math.round((serial - days) * 24 * 60).toInt()
        val at = GregorianCalendar(if (is1904) 1904 else 1899, if (is1904) Calendar.JANUARY else Calendar.DECEMBER, if (is1904) 1 else 30)
        at.add(Calendar.DAY_OF_MONTH, days)
        at.add(Calendar.MINUTE, minutes)
        val day = String.format(Locale.ROOT, "%02d/%02d/%d", at.get(Calendar.DAY_OF_MONTH), at.get(Calendar.MONTH) + 1, at.get(Calendar.YEAR))
        val hour = String.format(Locale.ROOT, "%02d:%02d", at.get(Calendar.HOUR_OF_DAY), at.get(Calendar.MINUTE))
        return when (format) {
            CellFormat.TIME -> hour
            CellFormat.DATE_TIME -> "$day $hour"
            else -> day
        }
    }

    // ---------------------------------------------------------------- PowerPoint

    private fun powerPoint(parts: Parts): String {
        val links = parts.links("ppt/presentation.xml")
        val order = parts.xml("ppt/presentation.xml")?.child("p:sldIdLst")?.children().orEmpty().mapNotNull { links[it.getAttribute("r:id")] }
        return buildString {
            order.forEachIndexed { index, name ->
                val slide = parts.xml(name) ?: return@forEachIndexed
                val pictures = parts.links(name)
                append("<section><p class=\"n\">${index + 1}</p>")
                slideShapes(slide, parts, pictures, this)
                append("</section>")
            }
        }
    }

    private fun slideShapes(from: Element, parts: Parts, links: Map<String, String>, out: StringBuilder) {
        from.children().forEach { shape ->
            when (shape.nodeName) {
                "p:sp" -> {
                    val isTitle = shape.all("p:ph").any { it.getAttribute("type").endsWith("itle") }
                    shape.child("p:txBody")?.children().orEmpty().filter { it.nodeName == "a:p" }.forEach { paragraph ->
                        val text = drawnText(paragraph)
                        if (text.isNotBlank()) out.append(if (isTitle) "<h2>$text</h2>" else "<p>$text</p>")
                    }
                }
                "p:pic" -> out.append(parts.picture(links[shape.all("a:blip").firstOrNull()?.getAttribute("r:embed").orEmpty()]))
                "p:graphicFrame" -> shape.all("a:tbl").forEach { found ->
                    out.append(
                        "<table>" + found.children().filter { it.nodeName == "a:tr" }.joinToString("") { row ->
                            "<tr>" + row.children().filter { it.nodeName == "a:tc" }.joinToString("") { cell ->
                                "<td>${cell.all("a:p").joinToString("<br>") { drawnText(it) }}</td>"
                            } + "</tr>"
                        } + "</table>",
                    )
                }
                else -> slideShapes(shape, parts, links, out)
            }
        }
    }

    private fun drawnText(paragraph: Element) = paragraph.children().joinToString("") { piece ->
        when (piece.nodeName) {
            "a:r", "a:fld" -> escape(piece.child("a:t")?.textContent.orEmpty())
            "a:br" -> "<br>"
            else -> ""
        }
    }

    // ---------------------------------------------------------------- OpenDocument (LibreOffice)

    private fun openDocument(parts: Parts): String {
        val body = parts.xml("content.xml")?.child("office:body") ?: error("document vide")
        return buildString { body.children().forEach { openBlock(it, parts, this) } }
    }

    private fun openBlock(block: Element, parts: Parts, out: StringBuilder) {
        if (out.length > MAX_PAGE) return
        when (block.nodeName) {
            "text:h" -> (block.getAttribute("text:outline-level").toIntOrNull() ?: 1).coerceIn(1, 4).let { out.append("<h$it>${openText(block, parts)}</h$it>") }
            "text:p" -> out.append("<p>${openText(block, parts)}</p>")
            "text:list-item" -> {
                out.append("<div class=\"l\">")
                block.children().forEach { openBlock(it, parts, out) }
                out.append("</div>")
            }
            "table:table" -> {
                val name = block.getAttribute("table:name")
                if (block.parentNode.nodeName == "office:spreadsheet") out.append("<h2>${escape(name)}</h2>")
                out.append(table(openRows(block, parts), isHtml = true))
            }
            "draw:page" -> {
                out.append("<section>")
                block.children().filter { it.nodeName != "presentation:notes" }.forEach { openBlock(it, parts, out) }
                out.append("</section>")
            }
            "draw:image" -> out.append(parts.picture(block.getAttribute("xlink:href")))
            "office:annotation", "text:tracked-changes", "text:sequence-decls", "office:forms" -> Unit
            else -> block.children().forEach { openBlock(it, parts, out) }
        }
    }

    private fun openRows(table: Element, parts: Parts): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        fun read(from: Element) {
            from.children().forEach { row ->
                if (row.nodeName in setOf("table:table-rows", "table:table-header-rows", "table:table-row-group")) read(row)
                if (row.nodeName != "table:table-row" || rows.size >= MAX_ROWS) return@forEach
                val cells = mutableListOf<String>()
                row.children().filter { it.nodeName == "table:table-cell" || it.nodeName == "table:covered-table-cell" }.forEach { cell ->
                    val text = buildString { cell.children().forEach { openBlock(it, parts, this) } }
                    val times = (cell.getAttribute("table:number-columns-repeated").toIntOrNull() ?: 1).coerceAtMost(MAX_COLUMNS - cells.size)
                    repeat(times) { cells += text }
                }
                while (cells.isNotEmpty() && cells.last().isEmpty()) cells.removeAt(cells.lastIndex)
                val times = row.getAttribute("table:number-rows-repeated").toIntOrNull() ?: 1
                repeat(if (cells.isEmpty()) 1 else times.coerceAtMost(MAX_REPEAT)) { rows += cells }
            }
        }
        read(table)
        while (rows.isNotEmpty() && rows.last().isEmpty()) rows.removeAt(rows.lastIndex)
        return rows
    }

    private fun openText(from: Node, parts: Parts): String = buildString {
        var child = from.firstChild
        while (child != null) {
            when {
                child.nodeType == Node.TEXT_NODE -> append(escape(child.nodeValue))
                child.nodeName == "text:tab" -> append("&emsp;")
                child.nodeName == "text:s" -> append(' ')
                child.nodeName == "text:line-break" -> append("<br>")
                child.nodeName == "draw:frame" -> child.children().forEach { openBlock(it, parts, this) }
                child.nodeName == "office:annotation" || child.nodeName == "text:note" -> Unit
                else -> append(openText(child, parts))
            }
            child = child.nextSibling
        }
    }

    // ---------------------------------------------------------------- CSV et RTF

    /** The rows of a CSV file. The separator is the one that cuts the first lines the most. */
    fun csv(text: String): List<List<String>> {
        val head = text.lineSequence().take(5).joinToString("\n")
        val separator = listOf(';', ',', '\t', '|').maxBy { mark -> head.count { it == mark } }
        val rows = mutableListOf<List<String>>()
        var cells = mutableListOf<String>()
        val cell = StringBuilder()
        var isQuoted = false
        var i = 0
        fun endCell() {
            if (cells.size < MAX_COLUMNS) cells += cell.toString().trim()
            cell.clear()
        }
        while (i < text.length && rows.size < MAX_ROWS) {
            val c = text[i]
            when {
                isQuoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' && (isQuoted || cell.isBlank()) -> isQuoted = !isQuoted
                isQuoted -> cell.append(c)
                c == separator -> endCell()
                c == '\n' -> { endCell(); rows += cells; cells = mutableListOf() }
                c != '\r' -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || cells.isNotEmpty()) { endCell(); rows += cells }
        return rows.filter { row -> row.any { it.isNotEmpty() } }
    }

    private val rtfHidden = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "header", "footer", "generator", "themedata", "listtable", "listoverridetable", "rsidtbl", "latentstyles", "datastore", "object")

    /** The text of an RTF file, in lines. */
    fun rtf(source: String): String {
        val out = StringBuilder()
        val windows = charset("windows-1252")
        val hidden = ArrayDeque<Boolean>()
        var isHidden = false
        var skip = 0
        var i = 0
        while (i < source.length && out.length < FileText.MAX_CHARS) {
            val c = source[i]
            when (c) {
                '{' -> { hidden.addLast(isHidden); i++ }
                '}' -> { isHidden = hidden.removeLastOrNull() ?: false; i++ }
                '\\' -> {
                    val next = source.getOrNull(i + 1) ?: break
                    when {
                        next == '\'' -> {
                            val code = source.substring(i + 2, (i + 4).coerceAtMost(source.length)).toIntOrNull(16)
                            if (skip > 0) skip-- else if (!isHidden && code != null) out.append(String(byteArrayOf(code.toByte()), windows))
                            i += 4
                        }
                        next == '*' -> { isHidden = true; i += 2 }
                        !next.isLetter() -> { if (!isHidden) out.append(if (next == '~') ' ' else if (next in "\\{}") next else ""); i += 2 }
                        else -> {
                            val end = (i + 1 until source.length).firstOrNull { !source[it].isLetter() } ?: source.length
                            val name = source.substring(i + 1, end)
                            val numberEnd = (end until source.length).firstOrNull { !(source[it].isDigit() || (it == end && source[it] == '-')) } ?: source.length
                            val number = source.substring(end, numberEnd).toIntOrNull()
                            i = if (source.getOrNull(numberEnd) == ' ') numberEnd + 1 else numberEnd
                            when {
                                name in rtfHidden -> isHidden = true
                                isHidden -> Unit
                                name == "par" || name == "line" || name == "row" -> out.append('\n')
                                name == "tab" || name == "cell" -> out.append("   ")
                                name == "u" && number != null -> {
                                    out.append((if (number < 0) number + 65_536 else number).toChar())
                                    skip = 1
                                }
                            }
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (skip > 0) skip-- else if (!isHidden) out.append(c)
                    i++
                }
            }
        }
        return out.toString().trim()
    }

    // ---------------------------------------------------------------- Écriture de la page

    private fun table(rows: List<List<String>>, isHtml: Boolean = false, cut: Boolean = false): String = buildString {
        append("<table>")
        rows.forEach { row ->
            if (length > MAX_PAGE) return@forEach
            append("<tr>")
            row.forEach { append("<td>").append(if (isHtml) it else escape(it)).append("</td>") }
            append("</tr>")
        }
        append("</table>")
        if (cut) append("<p>Tableau très long : seules les $MAX_ROWS premières lignes sont affichées.</p>")
    }

    fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun unescape(text: String) =
        text.replace("&emsp;", " ").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    // java.util.Base64 n'existe qu'à partir d'Android 8, et android.util.Base64 pas dans les tests.
    private fun base64(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 4 / 3 + 4)
        for (i in bytes.indices step 3) {
            val left = bytes.size - i
            val three = (bytes[i].toInt() and 0xFF shl 16) or (if (left > 1) bytes[i + 1].toInt() and 0xFF shl 8 else 0) or
                (if (left > 2) bytes[i + 2].toInt() and 0xFF else 0)
            out.append(LETTERS[three shr 18 and 63]).append(LETTERS[three shr 12 and 63])
                .append(if (left > 1) LETTERS[three shr 6 and 63] else '=').append(if (left > 2) LETTERS[three and 63] else '=')
        }
        return out.toString()
    }

    private fun limited(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < max) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
