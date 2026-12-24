package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Base64

object EmlCodec {
    data class Attachment(
        val fileName: String,
        val mimeType: String,
        val bytes: ByteArray,
        val contentId: String? = null
    )

    data class Message(
        val subject: String,
        val from: String,
        val to: String,
        val date: String,
        val textBody: String?,
        val htmlBody: String?,
        val attachments: List<Attachment>
    )

    private class PartResult {
        var textBody: String? = null
        var htmlBody: String? = null
        val attachments = mutableListOf<Attachment>()
    }

    fun parse(bytes: ByteArray): Message {
        val raw = String(bytes, Charsets.ISO_8859_1)
        val (headerBlock, _) = splitHeadersBody(raw)
        val headers = parseHeaders(headerBlock)
        val res = PartResult()
        collectPart(raw, res, 0)
        val subject = decodeHeader(headers["subject"].orEmpty())
        val from = decodeHeader(headers["from"].orEmpty())
        val to = decodeHeader(headers["to"].orEmpty())
        val date = headers["date"].orEmpty().trim()
        return Message(subject, from, to, date, res.textBody, res.htmlBody, res.attachments)
    }

    private fun splitHeadersBody(raw: String): Pair<String, String> {
        val rn = raw.indexOf("\r\n\r\n")
        val ln = raw.indexOf("\n\n")
        return when {
            rn >= 0 && (ln < 0 || rn <= ln) -> raw.substring(0, rn) to raw.substring(rn + 4)
            ln >= 0 -> raw.substring(0, ln) to raw.substring(ln + 2)
            else -> raw to ""
        }
    }

    private fun parseHeaders(block: String): Map<String, String> {
        val lines = block.split(Regex("\r?\n"))
        val unfolded = StringBuilder()
        for (line in lines) {
            if (line.startsWith(' ') || line.startsWith('\t')) {
                unfolded.append(' ').append(line.trim())
            } else {
                unfolded.append('\n').append(line)
            }
        }
        val map = LinkedHashMap<String, String>()
        for (line in unfolded.toString().split('\n')) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                val name = line.substring(0, colon).trim().lowercase()
                if (name !in map) map[name] = line.substring(colon + 1).trim()
            }
        }
        return map
    }

    internal fun decodeHeader(value: String): String {
        if (value.isBlank()) return ""
        val joined = value.replace(Regex("(\\?=)[\\s\\r\\n]+(=\\?)"), "$1$2")
        val regex = Regex("=\\?([^?]+)\\?([BbQq])\\?([^?]*)\\?=")
        var lastEnd = 0
        val sb = StringBuilder()
        for (m in regex.findAll(joined)) {
            sb.append(joined.substring(lastEnd, m.range.first))
            val charsetName = m.groupValues[1].trim()
            val enc = m.groupValues[2].uppercase()
            val body = m.groupValues[3]
            val decoded = runCatching {
                val rawBytes = if (enc == "B") Base64.getMimeDecoder().decode(body)
                else decodeQuotedPrintable(body.replace('_', ' ').toByteArray(Charsets.US_ASCII))
                String(rawBytes, runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8))
            }.getOrDefault(body)
            sb.append(decoded)
            lastEnd = m.range.last + 1
        }
        sb.append(joined.substring(lastEnd))
        return sb.toString().trim()
    }

    internal fun decodeQuotedPrintable(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        while (i < input.size) {
            val b = input[i].toInt() and 0xFF
            if (b == '='.code && i + 2 < input.size) {
                val next1 = input[i + 1].toInt() and 0xFF
                if (next1 == '\r'.code && input.getOrNull(i + 2)?.toInt()?.and(0xFF) == '\n'.code) {
                    i += 3; continue
                }
                if (next1 == '\n'.code) { i += 2; continue }
                val hex = input.copyOfRange(i + 1, i + 3).toString(Charsets.US_ASCII)
                val v = hex.toIntOrNull(16)
                if (v != null) {
                    out.write(v)
                    i += 3
                    continue
                }
            }
            out.write(b)
            i++
        }
        return out.toByteArray()
    }

    private fun decodeRfc2231Or2047(raw: String): String {
        val t = raw.trim().trim('"')
        if (t.contains("''")) {
            val charset = t.substringBefore("''").ifBlank { "UTF-8" }
            val encoded = t.substringAfter("''")
            val hexBytes = ByteArrayOutputStream()
            var i = 0
            while (i < encoded.length) {
                if (encoded[i] == '%' && i + 2 < encoded.length) {
                    val v = encoded.substring(i + 1, i + 3).toIntOrNull(16)
                    if (v != null) { hexBytes.write(v); i += 3; continue }
                }
                hexBytes.write(encoded[i].code and 0x7F)
                i++
            }
            val cs = runCatching { Charset.forName(charset) }.getOrDefault(Charsets.UTF_8)
            return String(hexBytes.toByteArray(), cs)
        }
        return decodeHeader(t)
    }

    private fun parseContentType(value: String?): Pair<String, Map<String, String>> {
        if (value.isNullOrBlank()) return "text/plain" to emptyMap()
        val parts = value.split(';')
        val mime = parts.first().trim().lowercase()
        val params = mutableMapOf<String, String>()
        for (p in parts.drop(1)) {
            val eq = p.indexOf('=')
            if (eq > 0) {
                params[p.substring(0, eq).trim().lowercase()] = p.substring(eq + 1).trim().trim('"')
            }
        }
        return mime to params
    }

    private fun decodeBodyBytes(bodyIso: String, transferEncoding: String): ByteArray {
        return when (transferEncoding.lowercase().trim()) {
            "base64" -> {
                val cleaned = bodyIso.filter { !it.isWhitespace() }
                runCatching { Base64.getMimeDecoder().decode(cleaned) }.getOrElse { cleaned.toByteArray(Charsets.US_ASCII) }
            }
            "quoted-printable" -> decodeQuotedPrintable(bodyIso.toByteArray(Charsets.ISO_8859_1))
            else -> bodyIso.toByteArray(Charsets.ISO_8859_1)
        }
    }

    private fun decodeText(bytes: ByteArray, charsetParam: String?): String {
        val cs = charsetParam?.let { runCatching { Charset.forName(it) }.getOrNull() }
        if (cs != null) {
            runCatching { return String(bytes, cs) }
        }
        return FormatDetector.decodeTextWithFallback(bytes)
    }

    private fun collectPart(raw: String, out: PartResult, depth: Int) {
        if (depth > 12) return
        val (headerBlock, body) = splitHeadersBody(raw)
        val headers = parseHeaders(headerBlock)
        val (mime, params) = parseContentType(headers["content-type"])
        val disposition = headers["content-disposition"].orEmpty().lowercase()
        val dispositionFilename = headers["content-disposition"]
            ?.let { Regex("filename\\s*=\\s*(?:\"([^\"]*)\"|([^;\\s]+))", RegexOption.IGNORE_CASE).find(it) }
            ?.let { it.groupValues[1].ifBlank { it.groupValues[2] } }
        val filenameParam = dispositionFilename ?: params["filename"] ?: params["name"]
        val filename = filenameParam?.let { decodeRfc2231Or2047(it) }?.takeIf { it.isNotBlank() }
        val contentId = headers["content-id"]?.trim()?.removePrefix("<")?.removeSuffix(">")

        if (mime.startsWith("multipart/")) {
            val boundary = params["boundary"]?.takeIf { it.isNotBlank() } ?: return
            val delimiter = "--$boundary"
            val lines = body.split(Regex("\r?\n"))
            val chunks = mutableListOf<List<String>>()
            var current: MutableList<String>? = null
            for (line in lines) {
                if (line.trim() == delimiter || line.trim() == "$delimiter--") {
                    current?.let { chunks.add(it) }
                    current = mutableListOf()
                    if (line.trim().endsWith("--")) break
                } else {
                    current?.add(line)
                }
            }
            current?.let { chunks.add(it) }
            for (chunk in chunks) {
                if (chunk.isEmpty()) continue
                val partRaw = chunk.joinToString("\r\n").trimEnd('\r', '\n')
                if (partRaw.isBlank()) continue
                collectPart(partRaw, out, depth + 1)
            }
            return
        }

        val transfer = headers["content-transfer-encoding"].orEmpty()
        val decodedBytes = decodeBodyBytes(body, transfer)
        val isAttachment = disposition.startsWith("attachment") || filename != null ||
            (!mime.startsWith("text/") && !mime.startsWith("multipart/"))

        if (isAttachment) {
            val ext = mime.substringAfterLast('/').takeIf { it.length in 2..5 } ?: "bin"
            val name = filename ?: "attachment_${out.attachments.size + 1}.$ext"
            out.attachments.add(Attachment(safeName(name), mime, decodedBytes, contentId))
        } else {
            val text = decodeText(decodedBytes, params["charset"])
            if (mime == "text/html") {
                if (out.htmlBody == null || text.length > (out.htmlBody?.length ?: 0)) out.htmlBody = sanitizeHtml(text)
            } else if (mime == "text/plain") {
                if (out.textBody == null || text.length > (out.textBody?.length ?: 0)) out.textBody = text
            }
        }
    }

    private fun safeName(name: String): String {
        val clean = name.replace('\\', '/').substringAfterLast('/')
            .replace(Regex("[\\p{Cntrl}<>:\"/\\\\|?*]"), "_").trim().trimEnd('.')
        return clean.take(120).ifBlank { "attachment.bin" }
    }

    private fun sanitizeHtml(html: String): String =
        html.replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<script[^>]*/>"), "")

    fun toHtml(msg: Message): String {
        val bodyContent = when {
            !msg.htmlBody.isNullOrBlank() -> inlineImages(msg.htmlBody, msg.attachments)
            !msg.textBody.isNullOrBlank() -> msg.textBody.split(Regex("\n{2,}"))
                .joinToString("\n") { "<p>${OfficeTextCodec.escapeXml(it.trim()).replace("\n", "<br/>")}</p>" }
            else -> "<p>（邮件正文为空）</p>"
        }
        val attachHtml = if (msg.attachments.isNotEmpty()) {
            "<hr/><h3>附件（${msg.attachments.size} 个，可通过「EML 提取附件 ZIP」导出）</h3><ul>" +
                msg.attachments.joinToString("") {
                    "<li>${OfficeTextCodec.escapeXml(it.fileName)}（${FileActionsFormat(it.bytes.size.toLong())} · ${OfficeTextCodec.escapeXml(it.mimeType)}）</li>"
                } + "</ul>"
        } else ""

        return buildString {
            append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"/><title>")
                .append(OfficeTextCodec.escapeXml(msg.subject.ifBlank { "邮件正文" })).append("</title>\n")
            append("<style>body{font-family:system-ui,sans-serif;max-width:760px;margin:24px auto;padding:0 16px;color:#222;line-height:1.65}")
                .append(".meta{background:#f4f5f8;border-radius:12px;padding:14px 18px;margin-bottom:20px;font-size:14px}.meta div{margin:4px 0}")
                .append("img{max-width:100%}</style></head><body>\n")
            append("<div class=\"meta\">")
                .append("<div><b>主题：</b>").append(OfficeTextCodec.escapeXml(msg.subject)).append("</div>")
                .append("<div><b>发件人：</b>").append(OfficeTextCodec.escapeXml(msg.from)).append("</div>")
                .append("<div><b>收件人：</b>").append(OfficeTextCodec.escapeXml(msg.to)).append("</div>")
                .append("<div><b>日期：</b>").append(OfficeTextCodec.escapeXml(msg.date)).append("</div>")
                .append("</div>\n")
            append(bodyContent).append('\n').append(attachHtml).append("\n</body></html>\n")
        }
    }

    private fun inlineImages(html: String, attachments: List<Attachment>): String {
        var out = html
        for (att in attachments) {
            val cid = att.contentId ?: continue
            if (cid.isBlank()) continue
            val dataUri = "data:${att.mimeType};base64,${Base64.getEncoder().encodeToString(att.bytes)}"
            out = out.replace("cid:$cid", dataUri)
        }
        return out
    }

    private fun FileActionsFormat(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
    }

    fun toTxt(msg: Message): String {
        val plain = msg.textBody?.trim()?.takeIf { it.isNotBlank() }
            ?: msg.htmlBody?.let { MarkupDataCodec.htmlToPlainText(it) }?.trim()?.takeIf { it.isNotBlank() }
            ?: "（无文本正文）"
        val attachNote = if (msg.attachments.isNotEmpty()) {
            "\n\n附件列表（共 ${msg.attachments.size} 个）：\n" + msg.attachments.joinToString("\n") { "  - ${it.fileName}（${it.mimeType}）" }
        } else ""
        return buildString {
            append("主题：${msg.subject}\n发件人：${msg.from}\n收件人：${msg.to}\n日期：${msg.date}\n\n")
            append(plain).append(attachNote).append('\n')
        }
    }
}
