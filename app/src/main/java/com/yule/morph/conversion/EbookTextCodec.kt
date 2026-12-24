package com.yule.morph.conversion

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.jsoup.Jsoup
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

data class BookChapter(val title: String, val text: String)

data class BookDocument(val title: String, val chapters: List<BookChapter>)

object EbookTextCodec {
    const val EPUB_MIMETYPE = "application/epub+zip"

    fun readBook(bytes: ByteArray, format: SourceFormat, fallbackTitle: String): BookDocument = when (format) {
        SourceFormat.EPUB -> readEpub(bytes, fallbackTitle)
        SourceFormat.FB2 -> readFb2(bytes, fallbackTitle)
        SourceFormat.MOBI -> BookDocument(fallbackTitle, listOf(BookChapter(fallbackTitle, MobiLiteReader.extractText(bytes).trim())))
        SourceFormat.HTML -> {
            val html = FormatDetector.decodeTextWithFallback(bytes)
            BookDocument(fallbackTitle, listOf(BookChapter(fallbackTitle, MarkupDataCodec.htmlToPlainText(html).trim())))
        }
        SourceFormat.MARKDOWN -> {
            val md = FormatDetector.decodeTextWithFallback(bytes)
            BookDocument(fallbackTitle, listOf(BookChapter(fallbackTitle, MarkupDataCodec.markdownToPlainText(md).trim())))
        }
        else -> {
            val text = FormatDetector.decodeTextWithFallback(bytes).trim()
            BookDocument(fallbackTitle, listOf(BookChapter(fallbackTitle, text)))
        }
    }

    fun toTxt(doc: BookDocument): String {
        val sb = StringBuilder()
        if (doc.title.isNotBlank()) sb.append(doc.title.trim()).append("\n\n")
        doc.chapters.forEachIndexed { index, ch ->
            if (ch.title.isNotBlank() && ch.title != doc.title) sb.append(ch.title.trim()).append("\n\n")
            sb.append(ch.text.trim()).append(if (index < doc.chapters.lastIndex) "\n\n\n" else "\n")
        }
        return sb.toString()
    }

    fun toMarkdown(doc: BookDocument): String {
        val sb = StringBuilder()
        if (doc.title.isNotBlank()) sb.append("# ").append(doc.title.trim()).append("\n\n")
        doc.chapters.forEach { ch ->
            if (ch.title.isNotBlank()) sb.append("## ").append(ch.title.trim()).append("\n\n")
            sb.append(ch.text.trim()).append("\n\n")
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun toHtml(doc: BookDocument): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"/><title>")
            .append(OfficeTextCodec.escapeXml(doc.title.ifBlank { "Book" }))
            .append("</title></head><body>\n")
        if (doc.title.isNotBlank()) sb.append("<h1>").append(OfficeTextCodec.escapeXml(doc.title.trim())).append("</h1>\n")
        for (ch in doc.chapters) {
            if (ch.title.isNotBlank()) sb.append("<h2>").append(OfficeTextCodec.escapeXml(ch.title.trim())).append("</h2>\n")
            appendParagraphsHtml(sb, ch.text)
        }
        sb.append("</body></html>\n")
        return sb.toString()
    }

    fun toEpubBytes(doc: BookDocument): ByteArray {
        val bookTitle = doc.title.trim().ifBlank { "Book" }
        val chapters = doc.chapters.ifEmpty { listOf(BookChapter(bookTitle, "")) }
        val uuid = UUID.nameUUIDFromBytes(bookTitle.toByteArray(StandardCharsets.UTF_8)).toString()

        val containerXml = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>"""

        val opfSb = StringBuilder()
        opfSb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            .append("<package xmlns=\"http://www.idpf.org/2007/opf\" unique-identifier=\"BookId\" version=\"2.0\">\n")
            .append("  <metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:opf=\"http://www.idpf.org/2007/opf\">\n")
            .append("    <dc:title>").append(OfficeTextCodec.escapeXml(bookTitle)).append("</dc:title>\n")
            .append("    <dc:identifier id=\"BookId\" opf:scheme=\"UUID\">urn:uuid:").append(uuid).append("</dc:identifier>\n")
            .append("    <dc:language>zh</dc:language>\n")
            .append("  </metadata>\n  <manifest>\n")
            .append("    <item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>\n")
        chapters.forEachIndexed { index, _ ->
            opfSb.append("    <item id=\"ch").append(index + 1).append("\" href=\"chapter_").append(index + 1)
                .append(".xhtml\" media-type=\"application/xhtml+xml\"/>\n")
        }
        opfSb.append("  </manifest>\n  <spine toc=\"ncx\">\n")
        chapters.forEachIndexed { index, _ ->
            opfSb.append("    <itemref idref=\"ch").append(index + 1).append("\"/>\n")
        }
        opfSb.append("  </spine>\n</package>\n")

        val ncxSb = StringBuilder()
        ncxSb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            .append("<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\">\n")
            .append("  <head><meta name=\"dtb:uid\" content=\"").append(uuid).append("\"/></head>\n")
            .append("  <docTitle><text>").append(OfficeTextCodec.escapeXml(bookTitle)).append("</text></docTitle>\n")
            .append("  <navMap>\n")
        chapters.forEachIndexed { index, ch ->
            ncxSb.append("    <navPoint id=\"navPoint-").append(index + 1).append("\" playOrder=\"").append(index + 1).append("\">\n")
                .append("      <navLabel><text>").append(OfficeTextCodec.escapeXml(ch.title.ifBlank { "第 ${index + 1} 章" }))
                .append("</text></navLabel>\n")
                .append("      <content src=\"chapter_").append(index + 1).append(".xhtml\"/>\n")
                .append("    </navPoint>\n")
        }
        ncxSb.append("  </navMap>\n</ncx>\n")

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            // EPUB spec: mimetype must be the very first entry, uncompressed (STORED).
            val mimeBytes = EPUB_MIMETYPE.toByteArray(StandardCharsets.US_ASCII)
            val crc = CRC32().apply { update(mimeBytes) }.value
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                this.crc = crc
            }
            zip.putNextEntry(mimeEntry)
            zip.write(mimeBytes)
            zip.closeEntry()

            putDeflated(zip, "META-INF/container.xml", containerXml.toByteArray(StandardCharsets.UTF_8))
            putDeflated(zip, "OEBPS/content.opf", opfSb.toString().toByteArray(StandardCharsets.UTF_8))
            putDeflated(zip, "OEBPS/toc.ncx", ncxSb.toString().toByteArray(StandardCharsets.UTF_8))
            chapters.forEachIndexed { index, ch ->
                val xhtml = buildChapterXhtml(ch.title, ch.text)
                putDeflated(zip, "OEBPS/chapter_${index + 1}.xhtml", xhtml.toByteArray(StandardCharsets.UTF_8))
            }
        }
        return out.toByteArray()
    }

    private fun buildChapterXhtml(title: String, text: String): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
            .append("<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>")
            .append(OfficeTextCodec.escapeXml(title.ifBlank { "Chapter" }))
            .append("</title></head><body>\n")
        if (title.isNotBlank()) sb.append("<h2>").append(OfficeTextCodec.escapeXml(title)).append("</h2>\n")
        appendParagraphsHtml(sb, text)
        sb.append("</body></html>\n")
        return sb.toString()
    }

    private fun appendParagraphsHtml(sb: StringBuilder, text: String) {
        val paragraphs = text.trim().split(Regex("\n{2,}"))
        for (p in paragraphs) {
            val clean = p.trim()
            if (clean.isEmpty()) continue
            sb.append("<p>").append(OfficeTextCodec.escapeXml(clean).replace("\n", "<br/>")).append("</p>\n")
        }
    }

    private fun readEpub(bytes: ByteArray, fallbackTitle: String): BookDocument {
        val entries = readZipMap(bytes)
        val containerXml = entries["META-INF/container.xml"]
        var opfPath: String? = null
        if (containerXml != null) {
            val doc = parseXml(containerXml)
            val rootfiles = elementsByLocalName(doc, "rootfile")
            if (rootfiles.isNotEmpty()) {
                opfPath = rootfiles[0].getAttribute("full-path")?.trim()?.removePrefix("/")?.takeIf { it.isNotEmpty() }
            }
        }
        val resolvedOpfPath = opfPath ?: entries.keys.firstOrNull { it.endsWith(".opf") }
            ?: throw IllegalArgumentException("EPUB 缺少 container.xml 与 OPF 目录文件")
        val opfBytes = entries[resolvedOpfPath] ?: throw IllegalArgumentException("EPUB 中找不到 OPF 文件：$resolvedOpfPath")

        val opfDir = if (resolvedOpfPath.contains('/')) resolvedOpfPath.substringBeforeLast('/') else ""
        val opfDoc = parseXml(opfBytes)

        val manifest = mutableMapOf<String, Pair<String, String>>()
        for (el in elementsByLocalName(opfDoc, "item")) {
            val id = el.getAttribute("id").orEmpty()
            val hrefRaw = el.getAttribute("href").orEmpty()
            if (id.isBlank() || hrefRaw.isBlank()) continue
            val decodedHref = decodeHref(hrefRaw.substringBefore('#'))
            manifest[id] = Pair(resolveZipRelativePath(opfDir, decodedHref), el.getAttribute("media-type").orEmpty())
        }

        val spinePaths = LinkedHashSet<String>()
        for (ref in elementsByLocalName(opfDoc, "itemref")) {
            val idref = ref.getAttribute("idref").orEmpty()
            val target = manifest[idref]?.first
            if (target != null) spinePaths.add(target)
        }
        if (spinePaths.isEmpty()) {
            manifest.values
                .filter { it.second.contains("html", ignoreCase = true) || it.first.endsWith(".xhtml") || it.first.endsWith(".html") }
                .map { it.first }.sorted().forEach { spinePaths.add(it) }
        }

        val metaTitles = elementsByLocalName(opfDoc, "title")
        val metaTitle = metaTitles.firstOrNull { it.textContent.isNotBlank() }?.textContent?.trim().orEmpty()
        val chapters = mutableListOf<BookChapter>()
        for (path in spinePaths.take(500)) {
            val chapterBytes = entries[path] ?: continue
            val xhtml = FormatDetector.decodeTextWithFallback(chapterBytes)
            val doc = Jsoup.parse(xhtml)
            val chTitle = doc.title().trim().ifBlank { "章节 ${chapters.size + 1}" }
            val plain = MarkupDataCodec.htmlToPlainText(xhtml).trim()
            if (plain.isNotEmpty()) chapters.add(BookChapter(chTitle, plain))
        }
        if (chapters.isEmpty()) throw IllegalArgumentException("EPUB 中未提取到可读章节文字")
        return BookDocument(metaTitle.ifBlank { fallbackTitle }, chapters)
    }

    private fun readFb2(bytes: ByteArray, fallbackTitle: String): BookDocument {
        val rawText = FormatDetector.decodeTextWithFallback(bytes)
        val withoutDoctype = rawText.replace(Regex("""<!DOCTYPE(?:[^>"']|"[^"]*"|'[^']*')*>"""), "")
        val doc = parseXml(withoutDoctype.toByteArray(StandardCharsets.UTF_8))

        val bookTitle = elementsByLocalName(doc, "book-title")
            .firstOrNull { it.textContent.isNotBlank() }?.textContent?.trim().orEmpty()
            .ifBlank { fallbackTitle }

        val body = elementsByLocalName(doc, "body").firstOrNull() ?: doc.documentElement
        val chapters = mutableListOf<BookChapter>()
        val looseParagraphs = mutableListOf<String>()
        val children = body.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            when (localName(el)) {
                "section" -> {
                    val title = directChildByName(el, "title")?.textContent?.trim().orEmpty()
                    val paragraphs = pTextsUnder(el)
                    if (paragraphs.isNotEmpty() || title.isNotBlank()) {
                        chapters.add(BookChapter(title.ifBlank { "第 ${chapters.size + 1} 节" }, paragraphs.joinToString("\n\n")))
                    }
                }
                "p" -> {
                    val t = el.textContent.trim()
                    if (t.isNotEmpty()) looseParagraphs.add(t)
                }
            }
        }
        if (looseParagraphs.isNotEmpty()) {
            chapters.add(0, BookChapter(bookTitle, looseParagraphs.joinToString("\n\n")))
        }
        if (chapters.isEmpty()) {
            val fallback = pTextsUnder(body).joinToString("\n\n")
            if (fallback.isNotBlank()) chapters.add(BookChapter(bookTitle, fallback))
        }
        if (chapters.isEmpty()) throw IllegalArgumentException("FB2 中未提取到正文段落")
        return BookDocument(bookTitle, chapters)
    }

    private fun pTextsUnder(el: Element): List<String> {
        val nodes = el.getElementsByTagNameNS("*", "p")
        val list = ArrayList<String>()
        for (i in 0 until nodes.length) {
            val text = nodes.item(i)?.textContent?.trim().orEmpty()
            if (text.isNotEmpty()) list.add(text)
        }
        return list
    }

    private fun directChildByName(el: Element, name: String): Element? {
        val children = el.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.ELEMENT_NODE && localName(child) == name) return child as Element
        }
        return null
    }

    private fun elementsByLocalName(root: Document, name: String): List<Element> {
        val result = mutableListOf<Element>()
        val all = root.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? Element ?: continue
            if (localName(el) == name) result.add(el)
        }
        return result
    }

    private fun localName(node: Node): String = (node.localName ?: node.nodeName).substringAfter(':')

    private fun decodeHref(raw: String): String = runCatching {
        URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
    }.getOrDefault(raw)

    private fun parseXml(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            setXIncludeAware(false)
            isExpandEntityReferences = false
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun readZipMap(bytes: ByteArray): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var count = 0
            while (count < 4000) {
                val entry = try {
                    zip.nextEntry
                } catch (_: IOException) {
                    null
                } ?: break
                count++
                if (!entry.isDirectory && entry.name.length < 512) {
                    map[entry.name] = readLimited(zip, 24 * 1024 * 1024)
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
            if (total > maxBytes) throw IOException("EPUB 内部章节文件过大")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun putDeflated(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }
}
