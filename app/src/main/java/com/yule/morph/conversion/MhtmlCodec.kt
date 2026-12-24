package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.Base64

object MhtmlCodec {
    private const val MAX_DEPTH = 12
    private const val MAX_PARTS = 1000

    private val blankLineRegex = Regex("\\r?\\n\\r?\\n")
    private val lineBreakRegex = Regex("\\r?\\n")
    private val rfc2047Regex = Regex("""=\?([^?]+)\?([BbQq])\?([^?]*)\?=""")
    private val rfc2047GapRegex = Regex("""(\?=)[ \t\r\n]+(?==\?)""")
    private val scriptBlockRegex = Regex("""(?is)<script\b[^>]*>.*?</script\s*>""")
    private val scriptSelfClosingRegex = Regex("""(?is)<script\b[^>]*/\s*>""")
    private val attrRegex = Regex("""(?i)(?<![\w-])(src|href)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val metaCharsetRegex = Regex("""(?is)<meta\b[^>]*\bcharset\s*=""")
    private val headOpenRegex = Regex("""(?is)<head\b[^>]*>""")
    private val htmlOpenRegex = Regex("""(?is)<html\b[^>]*>""")
    private val titleRegex = Regex("""(?is)<title\b[^>]*>.*?</title\s*>""")

    private data class Entity(
        val headers: Map<String, String>,
        val contentType: String,
        val params: Map<String, String>,
        val body: String,
        val children: List<Entity>,
    )

    private class ParseState {
        var count = 0
    }

    private class ParsedDocument(
        val subject: String,
        val selected: Entity,
        val selectedIndex: Int,
        val leaves: List<Entity>,
    )

    fun mhtmlToHtml(bytes: ByteArray): String = buildHtml(parseDocument(bytes))

    fun mhtmlToText(bytes: ByteArray): String {
        val doc = parseDocument(bytes)
        val bodyText = if (doc.selected.contentType == "text/html") {
            MarkupDataCodec.htmlToPlainText(buildHtml(doc))
        } else {
            decodeTextPart(doc.selected)
        }
        val subject = doc.subject.trim()
        return if (subject.isNotEmpty()) "主题：$subject\n\n$bodyText" else bodyText
    }

    // ---------------------------------------------------------------------
    // MIME parsing
    // ---------------------------------------------------------------------

    private fun parseDocument(bytes: ByteArray): ParsedDocument {
        val raw = String(bytes, Charsets.ISO_8859_1)
        val text = if (raw.startsWith("\u00EF\u00BB\u00BF")) raw.substring(3) else raw
        val root = parseEntity(text, 0, ParseState())
        val leaves = ArrayList<Entity>()
        collectLeaves(root, leaves)

        val subject = decodeRfc2047(root.headers["subject"]?.trim().orEmpty())
        val startRaw = root.params["start"]?.trim()
        val startNorm = startRaw?.let { normalizeCidRef(it) }

        var selectedIndex = -1
        if (!startNorm.isNullOrEmpty()) {
            selectedIndex = leaves.indexOfFirst { leaf ->
                val cid = cleanContentId(leaf.headers["content-id"])
                val loc = cleanLocation(leaf.headers["content-location"])
                cid == startNorm || loc == startNorm || loc == startRaw
            }
        }
        if (selectedIndex < 0) {
            selectedIndex = leaves.indexOfFirst { it.contentType == "text/html" }
        }
        if (selectedIndex < 0) {
            selectedIndex = leaves.indexOfFirst { it.contentType == "text/plain" }
        }
        if (selectedIndex < 0) {
            throw IllegalArgumentException("MHTML 中未找到网页正文")
        }
        return ParsedDocument(subject, leaves[selectedIndex], selectedIndex, leaves)
    }

    private fun parseEntity(raw: String, depth: Int, state: ParseState): Entity {
        if (state.count >= MAX_PARTS) {
            return Entity(emptyMap(), "text/plain", emptyMap(), "", emptyList())
        }
        state.count++

        val (headerText, bodyText) = splitHeadersBody(raw)
        val headers = parseHeaders(headerText)
        val (contentType, params) = splitHeaderValue(headers["content-type"] ?: "text/plain")

        if (contentType.startsWith("multipart/") && depth < MAX_DEPTH) {
            val boundary = params["boundary"]
            if (!boundary.isNullOrEmpty()) {
                val rawParts = splitMultipartBody(bodyText, boundary)
                val children = ArrayList<Entity>()
                for (part in rawParts) {
                    if (part.isBlank()) continue
                    if (state.count >= MAX_PARTS) break
                    children.add(parseEntity(part, depth + 1, state))
                }
                return Entity(headers, contentType, params, bodyText, children)
            }
        }
        return Entity(headers, contentType, params, bodyText, emptyList())
    }

    private fun collectLeaves(entity: Entity, out: MutableList<Entity>) {
        if (entity.children.isEmpty()) {
            out.add(entity)
        } else {
            for (child in entity.children) collectLeaves(child, out)
        }
    }

    private fun splitHeadersBody(raw: String): Pair<String, String> {
        val match = blankLineRegex.find(raw)
            ?: return raw to ""
        return raw.substring(0, match.range.first) to raw.substring(match.range.last + 1)
    }

    private fun parseHeaders(rawHeader: String): Map<String, String> {
        if (rawHeader.isBlank()) return emptyMap()
        val unfolded = ArrayList<String>()
        for (line in rawHeader.split(lineBreakRegex)) {
            if (line.isEmpty()) continue
            if ((line[0] == ' ' || line[0] == '\t') && unfolded.isNotEmpty()) {
                unfolded[unfolded.size - 1] = unfolded.last() + " " + line.trim()
            } else {
                unfolded.add(line)
            }
        }
        val map = LinkedHashMap<String, String>()
        for (line in unfolded) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim().lowercase()
            val value = line.substring(idx + 1).trim()
            if (key.isNotEmpty()) map[key] = value
        }
        return map
    }

    private fun splitHeaderValue(value: String): Pair<String, Map<String, String>> {
        val tokens = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var escaped = false
        for (ch in value) {
            if (escaped) {
                sb.append(ch)
                escaped = false
                continue
            }
            if (inQuotes && ch == '\\') {
                sb.append(ch)
                escaped = true
                continue
            }
            if (ch == '"') {
                inQuotes = !inQuotes
                sb.append(ch)
                continue
            }
            if (ch == ';' && !inQuotes) {
                tokens.add(sb.toString())
                sb.clear()
                continue
            }
            sb.append(ch)
        }
        tokens.add(sb.toString())

        val main = tokens.firstOrNull()?.trim()?.lowercase().orEmpty()
        val params = LinkedHashMap<String, String>()
        for (token in tokens.drop(1)) {
            val idx = token.indexOf('=')
            if (idx <= 0) continue
            val key = token.substring(0, idx).trim().lowercase()
            val rawValue = token.substring(idx + 1).trim()
            if (key.isNotEmpty()) params[key] = unquote(rawValue)
        }
        return main to params
    }

    private fun unquote(value: String): String {
        val trimmed = value.trim()
        if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            val inner = trimmed.substring(1, trimmed.length - 1)
            val sb = StringBuilder(inner.length)
            var i = 0
            while (i < inner.length) {
                val c = inner[i]
                if (c == '\\' && i + 1 < inner.length) {
                    sb.append(inner[i + 1])
                    i += 2
                } else {
                    sb.append(c)
                    i++
                }
            }
            return sb.toString()
        }
        return trimmed
    }

    private fun splitMultipartBody(body: String, boundary: String): List<String> {
        val lines = ArrayList<Triple<Int, Int, String>>() // line start, content end, text
        var i = 0
        while (i <= body.length) {
            val nl = body.indexOf('\n', i)
            val lineEndRaw = if (nl < 0) body.length else nl
            val contentEnd = if (lineEndRaw > i && body[lineEndRaw - 1] == '\r') lineEndRaw - 1 else lineEndRaw
            lines.add(Triple(i, contentEnd, body.substring(i, contentEnd)))
            if (nl < 0) break
            i = nl + 1
        }

        val openDelimiter = "--$boundary"
        val closeDelimiter = "--$boundary--"
        val parts = ArrayList<String>()
        var currentStart = -1
        for ((idx, line) in lines.withIndex()) {
            val start = line.first
            val trimmed = line.third.trimEnd(' ', '\t')
            if (trimmed == openDelimiter || trimmed == closeDelimiter) {
                if (currentStart >= 0) {
                    var end = start
                    if (end > currentStart && body[end - 1] == '\n') {
                        end--
                        if (end > currentStart && body[end - 1] == '\r') end--
                    }
                    parts.add(body.substring(currentStart, end))
                }
                if (trimmed == closeDelimiter) {
                    currentStart = -1
                    break
                }
                currentStart = if (idx + 1 < lines.size) lines[idx + 1].first else body.length
            }
        }
        if (currentStart >= 0 && currentStart <= body.length) {
            parts.add(body.substring(currentStart))
        }
        return parts
    }

    // ---------------------------------------------------------------------
    // Decoding
    // ---------------------------------------------------------------------

    private fun decodeRfc2047(value: String): String {
        if (!value.contains("=?")) return value
        val collapsed = rfc2047GapRegex.replace(value, "$1")
        return rfc2047Regex.replace(collapsed) { match ->
            val charsetName = match.groupValues[1].substringBefore('*').ifBlank { "UTF-8" }
            val encoding = match.groupValues[2].uppercase()
            val data = match.groupValues[3]
            val bytes = if (encoding == "B") {
                runCatching { Base64.getMimeDecoder().decode(data) }.getOrNull()
                    ?: runCatching { Base64.getDecoder().decode(data) }.getOrNull()
            } else {
                decodeQBytes(data)
            }
            if (bytes == null) {
                match.value
            } else {
                val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
                String(bytes, charset)
            }
        }
    }

    private fun decodeQBytes(data: String): ByteArray {
        val out = ByteArrayOutputStream(data.length)
        var i = 0
        while (i < data.length) {
            val c = data[i]
            if (c == '_') {
                out.write(' '.code)
                i++
            } else if (c == '=' && i + 2 < data.length) {
                val hi = hexVal(data[i + 1])
                val lo = hexVal(data[i + 2])
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                } else {
                    out.write(c.code and 0xFF)
                    i++
                }
            } else {
                out.write(c.code and 0xFF)
                i++
            }
        }
        return out.toByteArray()
    }

    private fun decodeQuotedPrintable(input: String): ByteArray {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '=') {
                if (i + 2 < input.length && input[i + 1] == '\r' && input[i + 2] == '\n') {
                    i += 3
                    continue
                }
                if (i + 1 < input.length && input[i + 1] == '\n') {
                    i += 2
                    continue
                }
                if (i + 2 < input.length) {
                    val hi = hexVal(input[i + 1])
                    val lo = hexVal(input[i + 2])
                    if (hi >= 0 && lo >= 0) {
                        out.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
                out.write(c.code and 0xFF)
                i++
            } else {
                out.write(c.code and 0xFF)
                i++
            }
        }
        return out.toByteArray()
    }

    private fun hexVal(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private fun decodeBody(part: Entity): ByteArray {
        val encoding = part.headers["content-transfer-encoding"]?.trim()?.lowercase().orEmpty()
        val raw = part.body
        return when {
            encoding.startsWith("base64") -> {
                val compact = raw.filterNot { it.isWhitespace() }
                runCatching { Base64.getMimeDecoder().decode(compact) }.getOrNull()
                    ?: runCatching { Base64.getDecoder().decode(compact) }.getOrNull()
                    ?: raw.toByteArray(Charsets.ISO_8859_1)
            }
            encoding.startsWith("quoted-printable") -> decodeQuotedPrintable(raw)
            else -> raw.toByteArray(Charsets.ISO_8859_1)
        }
    }

    private fun decodeTextPart(part: Entity): String {
        val bytes = decodeBody(part)
        val charsetName = part.params["charset"]?.trim()?.ifBlank { null }
        if (charsetName != null) {
            val charset = runCatching { Charset.forName(charsetName) }.getOrNull()
            if (charset != null) return String(bytes, charset)
        }
        return FormatDetector.decodeTextWithFallback(bytes)
    }

    private fun cleanLocation(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return unquote(trimmed).trim().ifBlank { null }
    }

    private fun cleanContentId(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return trimmed.removePrefix("<").removeSuffix(">").trim().ifBlank { null }
    }

    private fun normalizeCidRef(value: String): String {
        var s = value.trim()
        if (s.startsWith("<") && s.endsWith(">")) s = s.substring(1, s.length - 1).trim()
        if (s.startsWith("cid:", ignoreCase = true)) s = s.substring(4).trim()
        if (s.startsWith("<") && s.endsWith(">")) s = s.substring(1, s.length - 1).trim()
        return s
    }

    private fun extractFilename(part: Entity): String? {
        val disposition = part.headers["content-disposition"] ?: return null
        val (_, params) = splitHeaderValue(disposition)
        val raw = params["filename"] ?: params["filename*"] ?: return null
        val decoded = decodeRfc2047(raw)
        return decoded.trim().ifBlank { null }
    }

    // ---------------------------------------------------------------------
    // HTML post-processing
    // ---------------------------------------------------------------------

    private fun buildHtml(doc: ParsedDocument): String {
        var html = decodeTextPart(doc.selected)
        html = stripScripts(html)

        val resources = LinkedHashMap<String, String>()
        val cidResources = LinkedHashMap<String, String>()
        buildResourceMaps(doc, resources, cidResources)
        html = rewriteResources(html, resources, cidResources)
        html = ensureMetaAndTitle(html, doc.subject.trim())
        return html
    }

    private fun buildResourceMaps(
        doc: ParsedDocument,
        resources: MutableMap<String, String>,
        cidResources: MutableMap<String, String>,
    ) {
        for ((index, leaf) in doc.leaves.withIndex()) {
            if (index == doc.selectedIndex) continue
            if (leaf.contentType == "text/html") continue
            val mime = leaf.contentType.ifBlank { "application/octet-stream" }
            val dataUri = "data:$mime;base64," + Base64.getEncoder().encodeToString(decodeBody(leaf))

            val keys = LinkedHashSet<String>()
            val locRaw = cleanLocation(leaf.headers["content-location"])
            if (locRaw != null) {
                val decodedLoc = runCatching { URLDecoder.decode(locRaw, "UTF-8") }.getOrDefault(locRaw)
                keys.add(locRaw)
                keys.add(decodedLoc)
                keys.add(locRaw.substringAfterLast('/'))
                keys.add(decodedLoc.substringAfterLast('/'))
            }
            val filename = extractFilename(leaf)
            if (filename != null) {
                val decodedFilename = runCatching { URLDecoder.decode(filename, "UTF-8") }.getOrDefault(filename)
                keys.add(filename)
                keys.add(decodedFilename)
            }
            for (key in keys) {
                val k = key.trim()
                if (k.isNotEmpty() && !resources.containsKey(k)) resources[k] = dataUri
            }

            val cid = cleanContentId(leaf.headers["content-id"])
            if (cid != null && !cidResources.containsKey(cid)) cidResources[cid] = dataUri
        }
    }

    private fun resolveResource(
        rawValue: String,
        resources: Map<String, String>,
        cidResources: Map<String, String>,
    ): String? {
        val value = rawValue.trim()
        if (value.isEmpty() || value.startsWith("data:", ignoreCase = true)) return null
        if (value.startsWith("cid:", ignoreCase = true)) {
            val id = normalizeCidRef(value)
            cidResources[id]?.let { return it }
            val decodedId = runCatching { URLDecoder.decode(id, "UTF-8") }.getOrDefault(id)
            cidResources[decodedId]?.let { return it }
            return null
        }
        resources[value]?.let { return it }
        val stripped = value.removePrefix("./")
        resources[stripped]?.let { return it }
        val decoded = runCatching { URLDecoder.decode(stripped, "UTF-8") }.getOrDefault(stripped)
        resources[decoded]?.let { return it }
        for ((key, uri) in resources) {
            if (key.isEmpty()) continue
            if (value.endsWith("/$key") || stripped.endsWith("/$key") || decoded.endsWith("/$key")) {
                return uri
            }
        }
        return null
    }

    private fun stripScripts(html: String): String {
        var out = scriptBlockRegex.replace(html, "")
        out = scriptSelfClosingRegex.replace(out, "")
        return out
    }

    private fun rewriteResources(
        html: String,
        resources: Map<String, String>,
        cidResources: Map<String, String>,
    ): String = attrRegex.replace(html) { match ->
        val attr = match.groupValues[1]
        val doubleQuoted = match.groups[2] != null
        val value = if (doubleQuoted) match.groupValues[2] else match.groupValues[3]
        val shouldTry = attr.equals("src", ignoreCase = true) || value.trim().startsWith("cid:", ignoreCase = true)
        if (!shouldTry) {
            match.value
        } else {
            val resolved = resolveResource(value, resources, cidResources)
            if (resolved == null) {
                match.value
            } else {
                val quote = if (doubleQuoted) "\"" else "'"
                "$attr=$quote$resolved$quote"
            }
        }
    }

    private fun ensureMetaAndTitle(htmlIn: String, subject: String): String {
        var html = htmlIn
        if (!metaCharsetRegex.containsMatchIn(html)) {
            val head = headOpenRegex.find(html)
            if (head != null) {
                val end = head.range.last + 1
                html = html.substring(0, end) + "\n<meta charset=\"utf-8\">" + html.substring(end)
            } else {
                val htmlTag = htmlOpenRegex.find(html)
                if (htmlTag != null) {
                    val end = htmlTag.range.last + 1
                    html = html.substring(0, end) + "<head><meta charset=\"utf-8\"></head>" + html.substring(end)
                } else {
                    html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"></head><body>\n" +
                        html + "\n</body></html>"
                }
            }
        }
        if (subject.isNotBlank() && !titleRegex.containsMatchIn(html)) {
            val safeTitle = OfficeTextCodec.escapeXml(subject)
            val head = headOpenRegex.find(html)
            if (head != null) {
                val end = head.range.last + 1
                html = html.substring(0, end) + "<title>$safeTitle</title>" + html.substring(end)
            } else {
                val htmlTag = htmlOpenRegex.find(html)
                if (htmlTag != null) {
                    val end = htmlTag.range.last + 1
                    html = html.substring(0, end) + "<head><title>$safeTitle</title></head>" + html.substring(end)
                }
            }
        }
        return html
    }
}
