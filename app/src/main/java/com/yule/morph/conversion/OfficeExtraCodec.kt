package com.yule.morph.conversion

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

object OfficeExtraCodec {
    private const val NS_TABLE = "urn:oasis:names:tc:opendocument:xmlns:table:1.0"
    private const val NS_TEXT = "urn:oasis:names:tc:opendocument:xmlns:text:1.0"
    private const val MAX_ENTRY_BYTES = 32 * 1024 * 1024

    private val SLIDE_NAME_REGEX = Regex("""ppt/slides/slide(\d+)\.xml""")
    private val NOTES_NAME_REGEX = Regex("""ppt/notesSlides/notesSlide(\d+)\.xml""")

    // ---------------------------------------------------------------------
    // PPTX
    // ---------------------------------------------------------------------

    fun pptxToText(bytes: ByteArray, markdown: Boolean): String {
        val entries = readZipEntries(bytes)
        val slides = mutableListOf<Pair<Int, ByteArray>>()
        val notes = mutableMapOf<Int, ByteArray>()
        for ((name, data) in entries) {
            val slideMatch = SLIDE_NAME_REGEX.matchEntire(name)
            if (slideMatch != null) {
                val number = slideMatch.groupValues[1].toIntOrNull() ?: continue
                slides.add(number to data)
                continue
            }
            val notesMatch = NOTES_NAME_REGEX.matchEntire(name)
            if (notesMatch != null) {
                val number = notesMatch.groupValues[1].toIntOrNull() ?: continue
                notes[number] = data
            }
        }
        slides.sortBy { it.first }

        val slideBlocks = mutableListOf<String>()
        for ((number, slideBytes) in slides) {
            val slideDoc = parseSecureXml(slideBytes)
            val bodyParagraphs = collectPptxParagraphs(slideDoc)
            val noteParagraphs = notes[number]?.let { noteBytes ->
                collectPptxParagraphs(parseSecureXml(noteBytes))
            }.orEmpty()
            if (bodyParagraphs.isEmpty() && noteParagraphs.isEmpty()) continue

            val blocks = mutableListOf<String>()
            if (markdown) {
                blocks.add("## 第 $number 页")
                if (bodyParagraphs.isNotEmpty()) {
                    blocks.add(bodyParagraphs.joinToString("\n\n"))
                }
                if (noteParagraphs.isNotEmpty()) {
                    val noteLines = noteParagraphs.joinToString("\n") { "> $it" }
                    blocks.add("> 备注：\n$noteLines")
                }
            } else {
                blocks.add("【第 $number 页】")
                if (bodyParagraphs.isNotEmpty()) {
                    blocks.add(bodyParagraphs.joinToString("\n"))
                }
                if (noteParagraphs.isNotEmpty()) {
                    noteParagraphs.forEach { blocks.add("备注：$it") }
                }
            }
            slideBlocks.add(blocks.joinToString("\n\n"))
        }

        val result = slideBlocks.joinToString("\n\n").trim()
        if (result.isEmpty()) throw IllegalArgumentException("PPTX 中未提取到文字内容")
        return result
    }

    private fun collectPptxParagraphs(doc: Document): List<String> {
        val result = mutableListOf<String>()
        val pNodes = doc.getElementsByTagNameNS("*", "p")
        for (i in 0 until pNodes.length) {
            val p = pNodes.item(i) as? Element ?: continue
            val text = collectDrawingMlText(p).trim()
            if (text.isNotEmpty()) result.add(text)
        }
        return result
    }

    private fun collectDrawingMlText(node: Node): String {
        val sb = StringBuilder()
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            if (localNameOf(child) == "t") {
                sb.append(child.textContent.orEmpty())
            } else {
                sb.append(collectDrawingMlText(child))
            }
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------------
    // ODF (.ods / .odt)
    // ---------------------------------------------------------------------

    fun odfExtract(bytes: ByteArray, isSpreadsheet: Boolean, targetToken: String): Pair<String, String> {
        val entries = readZipEntries(bytes)
        val contentXml = entries["content.xml"]
            ?: throw IllegalArgumentException("不是有效的 ODF 文件（缺少 content.xml）")
        val doc = parseSecureXml(contentXml)
        val target = targetToken.trim().lowercase()
        return if (isSpreadsheet) {
            extractOds(doc, target)
        } else {
            extractOdt(doc, target)
        }
    }

    private fun extractOds(doc: Document, target: String): Pair<String, String> {
        val tables = doc.getElementsByTagNameNS("*", "table")
        val allRows = mutableListOf<List<String>>()
        for (i in 0 until tables.length) {
            val table = tables.item(i) as? Element ?: continue
            val tableRows = mutableListOf<List<String>>()
            val rowElements = directChildElements(table, "table-row")
            for (rowEl in rowElements) {
                val rowRepeat = repeatedCount(rowEl, "number-rows-repeated").coerceAtMost(200)
                val cells = mutableListOf<String>()
                val cellElements = directChildElements(rowEl, "table-cell", "covered-table-cell")
                for (cellEl in cellElements) {
                    if (cells.size >= 512) break
                    val colRepeat = repeatedCount(cellEl, "number-columns-repeated").coerceAtMost(200)
                    val cellText = extractOdsCellText(cellEl)
                    var added = 0
                    while (added < colRepeat && cells.size < 512) {
                        cells.add(cellText)
                        added++
                    }
                }
                while (cells.isNotEmpty() && cells.last().isEmpty()) {
                    cells.removeAt(cells.lastIndex)
                }
                if (cells.isEmpty()) continue
                val rowSnapshot = cells.toList()
                repeat(rowRepeat) { tableRows.add(rowSnapshot) }
            }
            allRows.addAll(tableRows)
        }
        if (allRows.isEmpty()) throw IllegalArgumentException("ODS 中未找到表格数据")

        return if (target == "csv") {
            val csv = allRows.joinToString("\n") { row ->
                row.joinToString(",") { OfficeTextCodec.escapeCsvCell(it) }
            }
            csv to "csv"
        } else {
            val txt = allRows.joinToString("\n") { row -> row.joinToString("\t") }
            txt to "txt"
        }
    }

    private fun extractOdsCellText(cell: Element): String {
        val pNodes = cell.getElementsByTagNameNS("*", "p")
        if (pNodes.length > 0) {
            val parts = mutableListOf<String>()
            for (i in 0 until pNodes.length) {
                val p = pNodes.item(i) as? Element ?: continue
                parts.add(extractOdfText(p))
            }
            return parts.joinToString("\n").trim()
        }
        return cell.textContent.orEmpty().trim()
    }

    private fun extractOdt(doc: Document, target: String): Pair<String, String> {
        if (target == "csv") {
            throw IllegalArgumentException("文字文档不支持导出 CSV，请选择 TXT 或 Markdown")
        }
        val body = doc.getElementsByTagNameNS("*", "body").item(0) as? Element
        var container: Element? = null
        if (body != null) {
            val children = body.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == Node.ELEMENT_NODE && localNameOf(child) == "text") {
                    container = child as Element
                    break
                }
            }
        }
        val root = container ?: body ?: doc.documentElement ?: throw IllegalArgumentException("ODT 中未提取到文字内容")

        val markdown = target == "md"
        val blocks = mutableListOf<String>()
        collectOdtBlocks(root, markdown, blocks)
        val result = blocks.joinToString(if (markdown) "\n\n" else "\n").trim()
        if (result.isEmpty()) throw IllegalArgumentException("ODT 中未提取到文字内容")
        return result to (if (markdown) "md" else "txt")
    }

    private fun collectOdtBlocks(el: Element, markdown: Boolean, blocks: MutableList<String>) {
        val children = el.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val childEl = child as Element
            when (localNameOf(childEl)) {
                "h" -> {
                    val text = extractOdfText(childEl).trim().replace('\n', ' ')
                    if (text.isNotEmpty()) {
                        if (markdown) {
                            val level = outlineLevel(childEl).coerceIn(1, 6)
                            blocks.add("#".repeat(level) + " " + text)
                        } else {
                            blocks.add(text)
                        }
                    }
                }
                "p" -> {
                    val text = extractOdfText(childEl).trim()
                    if (text.isNotEmpty()) blocks.add(text)
                }
                else -> collectOdtBlocks(childEl, markdown, blocks)
            }
        }
    }

    private fun outlineLevel(el: Element): Int {
        val raw = el.getAttributeNS(NS_TEXT, "outline-level")
            .ifBlank { el.getAttribute("text:outline-level") }
            .ifBlank { el.getAttribute("outline-level") }
        return raw.trim().toIntOrNull() ?: 1
    }

    private fun extractOdfText(node: Node): String {
        val sb = StringBuilder()
        appendOdfText(node, sb)
        return sb.toString()
    }

    private fun appendOdfText(node: Node, sb: StringBuilder) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> sb.append(child.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> when (localNameOf(child)) {
                    "line-break" -> sb.append('\n')
                    "s" -> {
                        val rawCount = child.attributes?.getNamedItemNS(NS_TEXT, "c")?.nodeValue
                            ?: child.attributes?.getNamedItem("text:c")?.nodeValue
                        val count = rawCount?.toIntOrNull()?.coerceIn(1, 200) ?: 1
                        sb.append(" ".repeat(count))
                    }
                    "tab" -> sb.append('\t')
                    else -> appendOdfText(child, sb)
                }
            }
        }
    }

    private fun repeatedCount(el: Element, local: String): Int {
        val prefix = when (local) {
            "number-rows-repeated", "number-columns-repeated" -> "table"
            else -> "table"
        }
        val raw = el.getAttributeNS(NS_TABLE, local)
            .ifBlank { el.getAttribute("$prefix:$local") }
            .ifBlank { el.getAttribute(local) }
        return raw.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
    }

    private fun directChildElements(el: Element, vararg names: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = el.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.ELEMENT_NODE && localNameOf(child) in names) {
                result.add(child as Element)
            }
        }
        return result
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private fun parseSecureXml(bytes: ByteArray): Document {
        return newSecureDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun newSecureDocumentBuilder(): DocumentBuilder {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.isExpandEntityReferences = false
        runCatching { factory.isXIncludeAware = false }
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        runCatching { factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
        runCatching { factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(ByteArrayInputStream(ByteArray(0))) }
        return builder
    }

    private fun localNameOf(node: Node): String =
        node.localName ?: node.nodeName.substringAfter(':')

    private fun readZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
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
                    val data = readLimited(zip, MAX_ENTRY_BYTES)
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
}
