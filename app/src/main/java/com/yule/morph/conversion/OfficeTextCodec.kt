package com.yule.morph.conversion

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

object OfficeTextCodec {
    private const val NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val NS_REL_DOC = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val NS_W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    fun toUtf8CsvBytes(csvText: String): ByteArray = UTF8_BOM + csvText.toByteArray(Charsets.UTF_8)

    // ---------------------------------------------------------------------
    // CSV
    // ---------------------------------------------------------------------

    fun detectDelimiter(text: String): Char {
        val candidates = charArrayOf(',', '\t', ';')
        val firstRecord = firstLogicalRecord(text)
        var best = ','
        var bestCount = 0
        for (c in candidates) {
            val count = countOutsideQuotes(firstRecord, c)
            if (count > bestCount) {
                bestCount = count
                best = c
            }
        }
        return best
    }

    fun parseCsv(text: String, delimiter: Char? = null): List<List<String>> {
        val delim = delimiter ?: detectDelimiter(text)
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        var lastWasDelimiterOrNewline = true

        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            cell.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        cell.append(c)
                    }
                }
                c == '"' -> {
                    inQuotes = true
                    lastWasDelimiterOrNewline = false
                }
                c == delim -> {
                    row.add(cell.toString())
                    cell.setLength(0)
                    lastWasDelimiterOrNewline = true
                }
                c == '\n' || c == '\r' -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString())
                    cell.setLength(0)
                    rows.add(row)
                    row = mutableListOf()
                    lastWasDelimiterOrNewline = true
                }
                else -> {
                    cell.append(c)
                    lastWasDelimiterOrNewline = false
                }
            }
            i++
        }
        if (cell.isNotEmpty() || !lastWasDelimiterOrNewline) {
            row.add(cell.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotEmpty() } }
    }

    private fun firstLogicalRecord(text: String): String {
        val sb = StringBuilder()
        var inQuotes = false
        for (c in text) {
            if (c == '"') inQuotes = !inQuotes
            if ((c == '\n' || c == '\r') && !inQuotes) break
            sb.append(c)
        }
        return sb.toString()
    }

    private fun countOutsideQuotes(line: String, delimiter: Char): Int {
        var inQuotes = false
        var count = 0
        for (c in line) {
            if (c == '"') inQuotes = !inQuotes
            else if (c == delimiter && !inQuotes) count++
        }
        return count
    }

    fun escapeCsvCell(value: String): String {
        return if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }

    // ---------------------------------------------------------------------
    // XLSX read/write (pure zip + XML, no Apache POI)
    // ---------------------------------------------------------------------

    fun csvToXlsx(csvText: String, sheetName: String = "Sheet1"): ByteArray {
        val rows = parseCsv(csvText)
        val safeSheetName = sanitizeSheetName(sheetName)
        val maxCol = rows.maxOfOrNull { r -> r.size }?.coerceIn(1, 16384) ?: 1

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="$NS_REL_DOC/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val workbook = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="$NS_MAIN" xmlns:r="$NS_REL_DOC">
  <sheets>
    <sheet name="${escapeXml(safeSheetName)}" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

        val workbookRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="$NS_REL_DOC/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="$NS_REL_DOC/styles" Target="styles.xml"/>
</Relationships>"""

        val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="$NS_MAIN">
  <fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>
  <fills count="1"><fill><patternFill patternType="none"/></fill></fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs>
</styleSheet>"""

        val sheetSb = StringBuilder()
        sheetSb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            .append("<worksheet xmlns=\"$NS_MAIN\"><sheetData>\n")
        rows.forEachIndexed { rIndex, r ->
            val rowNum = rIndex + 1
            sheetSb.append("<row r=\"").append(rowNum).append("\">")
            for (cIndex in 0 until maxCol) {
                val value = r.getOrElse(cIndex) { "" }
                if (value.isEmpty()) continue
                val ref = "${columnLetters(cIndex)}$rowNum"
                sheetSb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                    .append(escapeXml(value)).append("</t></is></c>")
            }
            sheetSb.append("</row>\n")
        }
        sheetSb.append("</sheetData></worksheet>")

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            putZipEntry(zip, "[Content_Types].xml", contentTypes.toByteArray(Charsets.UTF_8))
            putZipEntry(zip, "_rels/.rels", rootRels.toByteArray(Charsets.UTF_8))
            putZipEntry(zip, "xl/workbook.xml", workbook.toByteArray(Charsets.UTF_8))
            putZipEntry(zip, "xl/_rels/workbook.xml.rels", workbookRels.toByteArray(Charsets.UTF_8))
            putZipEntry(zip, "xl/styles.xml", styles.toByteArray(Charsets.UTF_8))
            putZipEntry(zip, "xl/worksheets/sheet1.xml", sheetSb.toString().toByteArray(Charsets.UTF_8))
        }
        return out.toByteArray()
    }

    /** Returns list of (sheetName, CSV text without BOM). */
    fun xlsxToCsvSheets(xlsxBytes: ByteArray): List<Pair<String, String>> {
        val entries = readZipEntries(xlsxBytes, maxEntryBytes = 32 * 1024 * 1024)
        val workbookXml = entries["xl/workbook.xml"]
            ?: throw IllegalArgumentException("不是有效的 XLSX 文件（缺少 xl/workbook.xml）")
        val relsXml = entries["xl/_rels/workbook.xml.rels"]

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val relTargets = if (relsXml != null) parseRelationships(relsXml) else emptyMap()

        val workbookDoc = newDocumentBuilder().parse(ByteArrayInputStream(workbookXml))
        val sheetNodes = workbookDoc.getElementsByTagNameNS(NS_MAIN, "sheet")
        val result = mutableListOf<Pair<String, String>>()
        for (i in 0 until sheetNodes.length) {
            val sheetEl = sheetNodes.item(i) as? Element ?: continue
            val sheetName = sheetEl.getAttribute("name").ifBlank { "Sheet${i + 1}" }
            val relId = sheetEl.getAttributeNS(NS_REL_DOC, "id").ifBlank { sheetEl.getAttribute("r:id") }
            val target = relTargets[relId]
                ?: "worksheets/sheet${i + 1}.xml"
            val normalized = normalizeZipPath("xl", target)
            val sheetXml = entries[normalized] ?: entries["xl/worksheets/sheet${i + 1}.xml"] ?: continue
            result.add(sheetName to parseWorksheetToCsv(sheetXml, sharedStrings))
        }
        if (result.isEmpty()) throw IllegalArgumentException("XLSX 中未找到可读取的工作表")
        return result
    }

    fun sheetsToZip(sheets: List<Pair<String, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val usedNames = mutableSetOf<String>()
            for ((rawName, csv) in sheets) {
                val clean = rawName.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").ifBlank { "Sheet" }
                var entryName = "$clean.csv"
                var suffix = 1
                while (!usedNames.add(entryName)) {
                    entryName = "${clean}_$suffix.csv"
                    suffix++
                }
                putZipEntry(zip, entryName, toUtf8CsvBytes(csv))
            }
        }
        return out.toByteArray()
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val doc = newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val siNodes = doc.getElementsByTagNameNS(NS_MAIN, "si")
        val list = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            val el = siNodes.item(i) as? Element ?: continue
            list.add(collectTText(el))
        }
        return list
    }

    private fun parseRelationships(xmlBytes: ByteArray): Map<String, String> {
        val doc = newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val rels = doc.getElementsByTagNameNS("*", "Relationship")
        val map = mutableMapOf<String, String>()
        for (i in 0 until rels.length) {
            val el = rels.item(i) as? Element ?: continue
            val id = el.getAttribute("Id")
            val target = el.getAttribute("Target")
            if (id.isNotBlank() && target.isNotBlank()) map[id] = target
        }
        return map
    }

    private fun parseWorksheetToCsv(sheetXml: ByteArray, sharedStrings: List<String>): String {
        val doc = newDocumentBuilder().parse(ByteArrayInputStream(sheetXml))
        val rowNodes = doc.getElementsByTagNameNS(NS_MAIN, "row")
        val grid = mutableListOf<Map<Int, String>>()
        var maxCol = 0

        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as? Element ?: continue
            val cells = rowEl.getElementsByTagNameNS(NS_MAIN, "c")
            val values = mutableMapOf<Int, String>()
            var sequentialCol = 0
            for (j in 0 until cells.length) {
                val cEl = cells.item(j) as? Element ?: continue
                val ref = cEl.getAttribute("r")
                val colIndex = colLettersFromRef(ref)?.let { colLettersToIndex(it) } ?: sequentialCol
                sequentialCol = colIndex + 1
                val value = cellValue(cEl, sharedStrings)
                if (value.isNotEmpty()) {
                    values[colIndex] = value
                    if (colIndex < 16384) maxCol = maxOf(maxCol, colIndex)
                }
            }
            grid.add(values)
        }

        if (maxCol <= 0 && grid.none { it.isNotEmpty() }) return ""
        val sb = StringBuilder()
        for (row in grid) {
            val nonEmptyMax = row.keys.maxOrNull() ?: -1
            val rowLimit = if (nonEmptyMax >= 0) minOf(nonEmptyMax, maxCol) else -1
            if (rowLimit < 0) {
                sb.append('\n')
                continue
            }
            for (c in 0..rowLimit) {
                if (c > 0) sb.append(',')
                sb.append(escapeCsvCell(row[c].orEmpty()))
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    private fun cellValue(cEl: Element, sharedStrings: List<String>): String {
        val type = cEl.getAttribute("t")
        val vNodes = cEl.getElementsByTagNameNS(NS_MAIN, "v")
        val vText = if (vNodes.length > 0) vNodes.item(0)?.textContent.orEmpty() else ""
        return when (type) {
            "s" -> vText.toIntOrNull()?.let { idx -> sharedStrings.getOrNull(idx).orEmpty() }.orEmpty()
            "inlineStr" -> {
                val isNodes = cEl.getElementsByTagNameNS(NS_MAIN, "is")
                if (isNodes.length > 0) (isNodes.item(0) as? Element)?.let { collectTText(it) }.orEmpty() else vText
            }
            "b" -> when (vText.trim()) {
                "1" -> "TRUE"
                "0" -> "FALSE"
                else -> vText
            }
            else -> vText
        }
    }

    // ---------------------------------------------------------------------
    // DOCX text extraction
    // ---------------------------------------------------------------------

    fun docxToText(docxBytes: ByteArray, markdown: Boolean): String {
        val entries = readZipEntries(docxBytes, maxEntryBytes = 32 * 1024 * 1024)
        val docXml = entries["word/document.xml"]
            ?: throw IllegalArgumentException("不是有效的 DOCX 文件（缺少 word/document.xml）")
        val doc = newDocumentBuilder().parse(ByteArrayInputStream(docXml))
        val bodyNodes = doc.getElementsByTagNameNS(NS_W, "body")
        val body = bodyNodes.item(0) as? Element ?: return ""

        val blocks = mutableListOf<String>()
        val children = body.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            when (localNameOf(node)) {
                "p" -> {
                    val text = extractParagraphText(el).trim()
                    val level = paragraphHeadingLevel(el)
                    if (text.isEmpty()) {
                        if (markdown) blocks.add("")
                    } else if (markdown && level != null) {
                        blocks.add("#".repeat(level) + " " + text.replace("\n", " "))
                    } else {
                        blocks.add(text)
                    }
                }
                "tbl" -> {
                    val rowsText = extractTableRows(el)
                    if (rowsText.isNotEmpty()) {
                        if (markdown) {
                            val colCount = rowsText.maxOf { it.size }.coerceAtLeast(1)
                            rowsText.forEachIndexed { index, row ->
                                val padded = (0 until colCount).map { row.getOrElse(it) { "" }.replace("|", "\\|").replace("\n", " ") }
                                blocks.add("| " + padded.joinToString(" | ") + " |")
                                if (index == 0) {
                                    blocks.add("| " + List(colCount) { "---" }.joinToString(" | ") + " |")
                                }
                            }
                        } else {
                            rowsText.forEach { row -> blocks.add(row.joinToString("\t").trimEnd('\t')) }
                        }
                        if (markdown) blocks.add("")
                    }
                }
            }
        }
        val joined = blocks.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
        return if (joined.isEmpty()) "" else "$joined\n"
    }

    private fun extractTableRows(tbl: Element): List<List<String>> {
        val result = mutableListOf<List<String>>()
        val trNodes = tbl.getElementsByTagNameNS(NS_W, "tr")
        for (i in 0 until trNodes.length) {
            val tr = trNodes.item(i) as? Element ?: continue
            // Only cells belonging directly to this row
            val cells = mutableListOf<String>()
            val childNodes = tr.childNodes
            for (j in 0 until childNodes.length) {
                val child = childNodes.item(j)
                if (child.nodeType == Node.ELEMENT_NODE && localNameOf(child) == "tc") {
                    cells.add(extractCellParagraphText(child as Element))
                }
            }
            result.add(cells)
        }
        return result
    }

    private fun extractCellParagraphText(tc: Element): String {
        val parts = mutableListOf<String>()
        val pNodes = tc.getElementsByTagNameNS(NS_W, "p")
        for (i in 0 until pNodes.length) {
            val text = extractParagraphText(pNodes.item(i) as Element).trim()
            if (text.isNotEmpty()) parts.add(text.replace('\n', ' '))
        }
        return parts.joinToString(" ")
    }

    private fun paragraphHeadingLevel(p: Element): Int? {
        val styleNodes = p.getElementsByTagNameNS(NS_W, "pStyle")
        if (styleNodes.length == 0) return null
        val styleEl = styleNodes.item(0) as? Element ?: return null
        val valAttr = styleEl.getAttributeNS(NS_W, "val").ifBlank { styleEl.getAttribute("w:val") }.ifBlank { styleEl.getAttribute("val") }
        val m = Regex("""(?:heading|标题)\s*([1-6])""", RegexOption.IGNORE_CASE).find(valAttr) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    private fun extractParagraphText(p: Element): String {
        val sb = StringBuilder()
        appendRunNodes(p, sb)
        return sb.toString()
    }

    private fun appendRunNodes(node: Node, sb: StringBuilder) {
        when (localNameOf(node)) {
            "t" -> {
                sb.append(node.textContent.orEmpty())
                return
            }
            "tab" -> {
                sb.append('\t')
                return
            }
            "br", "cr" -> {
                sb.append('\n')
                return
            }
            "del", "delText" -> return // ignore tracked-change deletions
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.ELEMENT_NODE) appendRunNodes(child, sb)
        }
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private fun newDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        setXIncludeAware(false)
        isExpandEntityReferences = false
    }.newDocumentBuilder()

    private fun localNameOf(node: Node): String =
        node.localName ?: node.nodeName.substringAfter(':')

    private fun collectTText(el: Element): String {
        val tNodes = el.getElementsByTagNameNS(NS_MAIN, "t")
        val sb = StringBuilder()
        for (i in 0 until tNodes.length) {
            // Skip phonetic guide runs (<rPh>)
            var parent: Node? = tNodes.item(i)?.parentNode
            var inPhonetic = false
            while (parent != null && parent !== el) {
                if (localNameOf(parent) == "rPh") inPhonetic = true
                parent = parent.parentNode
            }
            if (!inPhonetic) sb.append(tNodes.item(i)?.textContent.orEmpty())
        }
        return sb.toString()
    }

    private fun readZipEntries(zipBytes: ByteArray, maxEntryBytes: Int): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
            var count = 0
            while (count < 4000) {
                val entry: ZipEntry = try {
                    zip.nextEntry
                } catch (_: IOException) {
                    null
                } ?: break
                count++
                if (!entry.isDirectory) {
                    val data = readLimited(zip, maxEntryBytes)
                    if (entry.name.length < 256) map[entry.name] = data
                }
                zip.closeEntry()
            }
        }
        return map
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = try {
                input.read(buf)
            } catch (_: IOException) {
                break
            }
            if (n <= 0) break
            total += n
            if (total > maxBytes) throw IOException("文档内部 XML 过大，已中止读取")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun normalizeZipPath(baseDir: String, target: String): String {
        val rawSegments = if (target.startsWith("/")) {
            target.trimStart('/').split('/')
        } else {
            (baseDir.trim('/') + "/" + target).split('/')
        }
        val stack = mutableListOf<String>()
        for (seg in rawSegments) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                else -> stack.add(seg)
            }
        }
        return stack.joinToString("/")
    }

    fun columnLetters(zeroBasedIndex: Int): String {
        var n = zeroBasedIndex + 1
        val sb = StringBuilder()
        while (n > 0) {
            n--
            sb.append(('A'.code + (n % 26)).toChar())
            n /= 26
        }
        return sb.reverse().toString()
    }

    fun colLettersToIndex(letters: String): Int {
        var result = 0
        for (c in letters.uppercase()) {
            if (c !in 'A'..'Z') continue
            result = result * 26 + (c - 'A' + 1)
        }
        return result - 1
    }

    private fun colLettersFromRef(ref: String): String? {
        val letters = ref.takeWhile { it.isLetter() }
        return letters.ifBlank { null }
    }

    private fun sanitizeSheetName(raw: String): String {
        val clean = raw.replace(Regex("""[\\/*?:\[\]]"""), "_").trim().take(31)
        return clean.ifBlank { "Sheet1" }
    }

    fun escapeXml(value: String): String = buildString(value.length + 16) {
        for (c in value) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (c.code >= 0x20 || c == '\n' || c == '\t') append(c)
            }
        }
    }

    private fun putZipEntry(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }
}
