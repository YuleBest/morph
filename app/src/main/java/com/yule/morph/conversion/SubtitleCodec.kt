package com.yule.morph.conversion

import java.util.Locale

enum class SubtitleFormat(val extension: String, val label: String, val mimeType: String) {
    SRT("srt", "SRT 字幕", "text/plain"),
    VTT("vtt", "WebVTT 字幕", "text/vtt"),
    ASS("ass", "ASS 字幕", "text/plain"),
    LRC("lrc", "LRC 歌词", "text/plain"),
    SMI("smi", "SAMI 字幕 (.smi)", "text/plain"),
    TTML("ttml", "TTML 字幕 (.ttml)", "text/plain"),
    MICRODVD("sub", "MicroDVD 字幕 (.sub)", "text/plain")
}

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

object SubtitleCodec {
    private val lrcTagRegex = Regex("""\[(\d{2}):(\d{2})[.:](\d{2,3})\]""")
    private val assOverrideRegex = Regex("""\{[^}]*\}""")
    private val htmlTagRegex = Regex("""<[^>]+>""")

    fun parseFormatToken(token: String?): SubtitleFormat = when (token?.lowercase()) {
        "vtt" -> SubtitleFormat.VTT
        "ass" -> SubtitleFormat.ASS
        "lrc" -> SubtitleFormat.LRC
        "smi" -> SubtitleFormat.SMI
        "ttml" -> SubtitleFormat.TTML
        "sub" -> SubtitleFormat.MICRODVD
        else -> SubtitleFormat.SRT
    }

    fun detectFormat(text: String, fallbackExtension: String = ""): SubtitleFormat {
        val head = text.take(8192)
        return when {
            head.trimStart().startsWith("WEBVTT") -> SubtitleFormat.VTT
            head.contains("<SAMI", ignoreCase = true) || Regex("""<SYNC\b[^>]*Start\s*=""", RegexOption.IGNORE_CASE).containsMatchIn(head) ->
                SubtitleFormat.SMI
            head.contains("http://www.w3.org/ns/ttml") || (head.trimStart().startsWith("<tt") && head.contains("begin=")) ->
                SubtitleFormat.TTML
            head.contains("[Script Info]") || head.contains("[V4+ Styles]") || Regex("(?m)^Dialogue:").containsMatchIn(head) ->
                SubtitleFormat.ASS
            Regex("""(?m)^\s*\d{1,2}:\d{2}:\d{2}[,.]\d{3}\s*-->""").containsMatchIn(head) -> SubtitleFormat.SRT
            lrcTagRegex.containsMatchIn(head) -> SubtitleFormat.LRC
            Regex("""(?m)^\s*\{\d+\}\{\d+\}""").containsMatchIn(head) -> SubtitleFormat.MICRODVD
            else -> when (fallbackExtension.lowercase()) {
                "vtt" -> SubtitleFormat.VTT
                "ass", "ssa" -> SubtitleFormat.ASS
                "lrc" -> SubtitleFormat.LRC
                "smi" -> SubtitleFormat.SMI
                "ttml", "xml" -> if (head.contains("<p ") && head.contains("begin=")) SubtitleFormat.TTML else SubtitleFormat.SRT
                "sub" -> SubtitleFormat.MICRODVD
                else -> SubtitleFormat.SRT
            }
        }
    }

    fun parse(text: String, format: SubtitleFormat, fps: Double = 25.0): List<SubtitleCue> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return when (format) {
            SubtitleFormat.SRT, SubtitleFormat.VTT -> parseArrowCues(normalized)
            SubtitleFormat.ASS -> parseAss(normalized)
            SubtitleFormat.LRC -> parseLrc(normalized)
            SubtitleFormat.SMI -> parseSmi(normalized)
            SubtitleFormat.TTML -> parseTtml(normalized)
            SubtitleFormat.MICRODVD -> parseMicroDvd(normalized, fps)
        }
    }

    fun serialize(cues: List<SubtitleCue>, target: SubtitleFormat, stripTags: Boolean = true, fps: Double = 25.0): String =
        when (target) {
            SubtitleFormat.SRT -> serializeSrt(cues, stripTags)
            SubtitleFormat.VTT -> "WEBVTT\n\n" + serializeBody(cues, SubtitleFormat.VTT, stripTags)
            SubtitleFormat.ASS -> serializeAss(cues, stripTags)
            SubtitleFormat.LRC -> serializeLrc(cues, stripTags)
            SubtitleFormat.SMI -> serializeSmi(cues, stripTags)
            SubtitleFormat.TTML -> serializeTtml(cues, stripTags)
            SubtitleFormat.MICRODVD -> serializeMicroDvd(cues, stripTags, fps)
        }

    private fun parseMicroDvd(text: String, fps: Double): List<SubtitleCue> {
        require(fps > 0) { "帧率必须大于 0" }
        val out = mutableListOf<SubtitleCue>()
        val regex = Regex("""^\s*\{(\d+)\}\{(\d+)\}(.*)$""")
        for (line in text.split('\n')) {
            val m = regex.find(line) ?: continue
            val sf = m.groupValues[1].toLongOrNull() ?: continue
            val ef = m.groupValues[2].toLongOrNull() ?: continue
            val startMs = kotlin.math.round(sf * 1000.0 / fps).toLong()
            val endMs = kotlin.math.round(ef * 1000.0 / fps).toLong().coerceAtLeast(startMs)
            val raw = m.groupValues[3].trimEnd('\r').replace('|', '\n')
            out.add(SubtitleCue(startMs, endMs, cleanText(raw, stripTags = false).ifBlank { raw.trim() }))
        }
        return out.sortedBy { it.startMs }
    }

    private fun serializeMicroDvd(cues: List<SubtitleCue>, stripTags: Boolean, fps: Double): String {
        require(fps > 0) { "帧率必须大于 0" }
        val sb = StringBuilder()
        for (c in cues) {
            val sf = kotlin.math.round(c.startMs * fps / 1000.0).toLong()
            val ef = kotlin.math.round(c.endMs * fps / 1000.0).toLong().coerceAtLeast(sf + 1)
            val clean = if (stripTags) c.text.replace(Regex("""\{[^}]*\}"""), "") else c.text
            val body = clean.trim().replace('\n', '|')
            sb.append('{').append(sf).append("}{").append(ef).append('}').append(body).append('\n')
        }
        return sb.toString()
    }

    fun cleanText(text: String, stripTags: Boolean): String {
        if (!stripTags) return text
        return text.replace(assOverrideRegex, "")
            .replace(htmlTagRegex, "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun parseArrowCues(text: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        var current: SubtitleCue? = null
        for (line in text.split('\n')) {
            val trimmed = line.trim()
            if (trimmed.contains("-->")) {
                val left = trimmed.substringBefore("-->").trim().split(Regex("\\s+")).lastOrNull().orEmpty()
                val right = trimmed.substringAfter("-->").trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                val start = parseArrowTimestamp(left)
                val end = parseArrowTimestamp(right)
                if (start != null && end != null) {
                    current?.let { cues.add(it) }
                    current = SubtitleCue(start, end, "")
                    continue
                }
            }
            val active = current
            if (active != null) {
                if (trimmed.isEmpty()) {
                    cues.add(active)
                    current = null
                } else if (active.text.isEmpty()) {
                    current = active.copy(text = line.trimEnd())
                } else {
                    current = active.copy(text = active.text + "\n" + line.trimEnd())
                }
            }
        }
        current?.let { cues.add(it) }
        return cues.filter { it.text.isNotBlank() || it.endMs > it.startMs }
    }

    private fun parseAss(text: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        var inEvents = false
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            val isDialogue = line.startsWith("Dialogue:", ignoreCase = true)
            if (!inEvents && !isDialogue) continue
            if (!isDialogue) continue
            val parts = line.substringAfter(':').split(',', limit = 10)
            if (parts.size < 10) continue
            val start = parseAssTimestamp(parts[1].trim()) ?: continue
            val end = parseAssTimestamp(parts[2].trim()) ?: continue
            val dialogue = parts[9].replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
            cues.add(SubtitleCue(start, end, dialogue))
        }
        return cues
    }

    private fun parseLrc(text: String): List<SubtitleCue> {
        data class Raw(val start: Long, val text: String)
        val raw = mutableListOf<Raw>()
        for (line in text.lines()) {
            val matches = lrcTagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue
            val lyric = line.substring(matches.last().range.last + 1).trim()
            for (m in matches) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val fracStr = m.groupValues[3]
                val frac = if (fracStr.length == 3) fracStr.toLong() else fracStr.toLong() * 10L
                raw.add(Raw(min * 60_000L + sec * 1000L + frac, lyric))
            }
        }
        val sorted = raw.sortedBy { it.start }
        return sorted.mapIndexed { index, item ->
            val end = sorted.getOrNull(index + 1)?.start?.takeIf { it > item.start } ?: (item.start + 3000L)
            SubtitleCue(item.start, end, item.text)
        }
    }

    private fun serializeSrt(cues: List<SubtitleCue>, stripTags: Boolean): String {
        val sb = StringBuilder()
        cues.forEachIndexed { index, cue ->
            val body = cleanText(cue.text, stripTags)
            sb.append(index + 1).append('\n')
                .append(formatTimestamp(cue.startMs, ',')).append(" --> ").append(formatTimestamp(cue.endMs, ','))
                .append('\n').append(body).append("\n\n")
        }
        return sb.toString()
    }

    private fun serializeBody(cues: List<SubtitleCue>, target: SubtitleFormat, stripTags: Boolean): String {
        val sb = StringBuilder()
        for (cue in cues) {
            val sep = if (target == SubtitleFormat.SRT) ',' else '.'
            sb.append(formatTimestamp(cue.startMs, sep)).append(" --> ").append(formatTimestamp(cue.endMs, sep))
                .append('\n').append(cleanText(cue.text, stripTags)).append("\n\n")
        }
        return sb.toString()
    }

    private fun serializeAss(cues: List<SubtitleCue>, stripTags: Boolean): String {
        val sb = StringBuilder()
        sb.append("[Script Info]\n")
            .append("ScriptType: v4.00+\n")
            .append("PlayResX: 1920\n")
            .append("PlayResY: 1080\n")
            .append("WrapStyle: 0\n")
            .append("ScaledBorderAndShadow: yes\n\n")
            .append("[V4+ Styles]\n")
            .append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
            .append("Style: Default,Arial,48,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,1,2,10,10,10,1\n\n")
            .append("[Events]\n")
            .append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
        for (cue in cues) {
            val body = cleanText(cue.text, stripTags).replace("\n", "\\N")
            sb.append("Dialogue: 0,").append(formatAssTime(cue.startMs)).append(',').append(formatAssTime(cue.endMs))
                .append(",Default,,0,0,0,,").append(body).append('\n')
        }
        return sb.toString()
    }

    private fun serializeLrc(cues: List<SubtitleCue>, stripTags: Boolean): String {
        val sb = StringBuilder()
        for (cue in cues.sortedBy { it.startMs }) {
            val line = cleanText(cue.text, stripTags).replace('\n', ' ').trim()
            val totalMin = cue.startMs / 60_000L
            val sec = (cue.startMs % 60_000L) / 1000L
            val centi = (cue.startMs % 1000L) / 10L
            sb.append(String.format(Locale.US, "[%02d:%02d.%02d]", totalMin, sec, centi))
                .append(line).append('\n')
        }
        return sb.toString()
    }

    private fun parseArrowTimestamp(raw: String): Long? {
        val cleaned = raw.trim()
        val parts = cleaned.split(':', ',', '.')
        if (parts.size !in 3..4) return null
        return try {
            val hours: Long
            val minutes: Long
            val seconds: Long
            val millis: Long
            if (parts.size == 4) {
                hours = parts[0].toLong(); minutes = parts[1].toLong(); seconds = parts[2].toLong()
                millis = parts[3].padEnd(3, '0').take(3).toLong()
            } else {
                hours = 0L; minutes = parts[0].toLong(); seconds = parts[1].toLong()
                millis = parts[2].padEnd(3, '0').take(3).toLong()
            }
            hours * 3_600_000L + minutes * 60_000L + seconds * 1000L + millis
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun parseAssTimestamp(raw: String): Long? {
        val parts = raw.trim().split(':')
        if (parts.size != 3) return null
        return try {
            val h = parts[0].toLong()
            val m = parts[1].toLong()
            val secParts = parts[2].split('.', ',')
            val s = secParts[0].toLong()
            val centi = secParts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLong() ?: 0L
            h * 3_600_000L + m * 60_000L + s * 1000L + centi * 10L
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun formatAssTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val h = safe / 3_600_000L
        val m = (safe % 3_600_000L) / 60_000L
        val s = (safe % 60_000L) / 1000L
        val cc = (safe % 1000L) / 10L
        return String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, cc)
    }

    private fun formatTimestamp(ms: Long, decimalSeparator: Char): String {
        val safe = ms.coerceAtLeast(0L)
        val h = safe / 3_600_000L
        val m = (safe % 3_600_000L) / 60_000L
        val s = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d$decimalSeparator%03d", h, m, s, millis)
    }

    // ------------------------------------------------------------------
    // SAMI (.smi)
    // ------------------------------------------------------------------

    private val smiSyncRegex = Regex(
        """<SYNC\b[^>]*?Start\s*=\s*"?(\d+)"?[^>]*>(.*?)(?=<SYNC\b|</BODY>|\z)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private fun parseSmi(text: String): List<SubtitleCue> {
        data class Block(val start: Long, val text: String)
        val blocks = smiSyncRegex.findAll(text).map { match ->
            val start = match.groupValues[1].toLongOrNull() ?: 0L
            val rawBody = match.groupValues[2]
            Block(start, cleanSmiBody(rawBody))
        }.toList().sortedBy { it.start }

        return blocks.mapIndexedNotNull { index, block ->
            if (block.text.isBlank()) return@mapIndexedNotNull null
            val nextStart = blocks.getOrNull(index + 1)?.start
            val end = if (nextStart != null && nextStart > block.start) nextStart else block.start + 3000L
            SubtitleCue(block.start, end, block.text)
        }
    }

    private fun cleanSmiBody(raw: String): String {
        var s = raw.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        s = s.replace(htmlTagRegex, "")
        s = s.replace("&nbsp;", " ", ignoreCase = true).replace("&#160;", " ")
            .replace("&amp;", "&", ignoreCase = true).replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true).replace("&quot;", "\"", ignoreCase = true)
        return s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun serializeSmi(cues: List<SubtitleCue>, stripTags: Boolean): String {
        val sb = StringBuilder()
        sb.append("<SAMI>\n<HEAD><STYLE TYPE=\"text/css\"><!--P { font-family: Sans-serif; font-size: 16pt; }--></STYLE></HEAD>\n<BODY>\n")
        sb.append("<SYNC Start=0><P>&nbsp;</P>\n")
        for (cue in cues) {
            val body = escapeHtmlInline(cleanText(cue.text, stripTags).replace("\n", "<br>"))
            sb.append("<SYNC Start=").append(cue.startMs).append("><P>").append(body).append("</P>\n")
        }
        val lastEnd = cues.maxOfOrNull { it.endMs } ?: 0L
        sb.append("<SYNC Start=").append(lastEnd).append("><P>&nbsp;</P>\n</BODY>\n</SAMI>\n")
        return sb.toString()
    }

    // ------------------------------------------------------------------
    // TTML (.ttml / .xml)
    // ------------------------------------------------------------------

    private fun parseTtml(xmlText: String): List<SubtitleCue> {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(java.io.ByteArrayInputStream(xmlText.toByteArray(Charsets.UTF_8)))
        val all = doc.getElementsByTagName("*")
        data class Raw(val start: Long, val end: Long?, val text: String)
        val rawList = mutableListOf<Raw>()
        for (i in 0 until all.length) {
            val el = all.item(i) as? org.w3c.dom.Element ?: continue
            val name = (el.localName ?: el.nodeName).substringAfter(':')
            if (name != "p") continue
            val begin = parseTtmlTime(el.getAttribute("begin")) ?: continue
            val explicitEnd = el.getAttribute("end").takeIf { it.isNotBlank() }?.let { parseTtmlTime(it) }
            val dur = el.getAttribute("dur").takeIf { it.isNotBlank() }?.let { parseTtmlTime(it) }?.let { startMsDur -> startMsDur + begin }
            val textSb = StringBuilder()
            appendTtmlText(el, textSb)
            val clean = textSb.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            rawList.add(Raw(begin, explicitEnd ?: dur, clean))
        }
        val sorted = rawList.sortedBy { it.start }
        return sorted.mapIndexedNotNull { index, r ->
            if (r.text.isBlank()) return@mapIndexedNotNull null
            val nextStart = sorted.getOrNull(index + 1)?.start
            val end = r.end?.takeIf { it > r.start }
                ?: nextStart?.takeIf { it > r.start }
                ?: (r.start + 3000L)
            SubtitleCue(r.start, end, r.text)
        }
    }

    private fun appendTtmlText(node: org.w3c.dom.Node, sb: StringBuilder) {
        when (node.nodeType) {
            org.w3c.dom.Node.TEXT_NODE, org.w3c.dom.Node.CDATA_SECTION_NODE -> {
                sb.append(node.nodeValue.orEmpty())
                return
            }
        }
        val name = (node.localName ?: node.nodeName).substringAfter(':')
        if (name == "br") {
            sb.append('\n')
            return
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == org.w3c.dom.Node.ELEMENT_NODE || child.nodeType == org.w3c.dom.Node.TEXT_NODE ||
                child.nodeType == org.w3c.dom.Node.CDATA_SECTION_NODE
            ) {
                appendTtmlText(child, sb)
            }
        }
        if (name == "span" || name == "p") sb.append(' ')
    }

    private fun serializeTtml(cues: List<SubtitleCue>, stripTags: Boolean): String {
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<tt xmlns=\"http://www.w3.org/ns/ttml\" xml:lang=\"zh-CN\"><body><div>\n")
        for (cue in cues) {
            val body = cleanText(cue.text, stripTags).split('\n').joinToString("<br/>") { escapeXmlText(it) }
            sb.append("<p begin=\"").append(formatTimestamp(cue.startMs, '.')).append("\" end=\"")
                .append(formatTimestamp(cue.endMs, '.')).append("\">").append(body).append("</p>\n")
        }
        sb.append("</div></body></tt>\n")
        return sb.toString()
    }

    internal fun parseTtmlTime(raw: String): Long? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        return when {
            t.endsWith("ms", ignoreCase = true) -> t.removeSuffix("ms").trim().toDoubleOrNull()?.toLong()
            t.endsWith("s", ignoreCase = true) -> (t.dropLast(1).trim().toDoubleOrNull()?.let { it * 1000.0 })?.toLong()
            t.endsWith("m", ignoreCase = true) -> (t.dropLast(1).trim().toDoubleOrNull()?.let { it * 60_000.0 })?.toLong()
            t.contains(':') -> {
                val parts = t.split(':')
                when (parts.size) {
                    3 -> {
                        val h = parts[0].toLongOrNull() ?: return null
                        val m = parts[1].toLongOrNull() ?: return null
                        val secPart = parts[2]
                        val s = secPart.substringBefore('.').substringBefore(',').toLongOrNull() ?: return null
                        val fracDigits = when {
                            secPart.contains('.') -> secPart.substringAfter('.').filter { it.isDigit() }
                            secPart.contains(',') -> secPart.substringAfter(',').filter { it.isDigit() }
                            else -> ""
                        }
                        val ms = fracDigits.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                        h * 3_600_000L + m * 60_000L + s * 1000L + ms
                    }
                    2 -> {
                        val m = parts[0].toLongOrNull() ?: return null
                        val secPart = parts[1]
                        val s = secPart.substringBefore('.').toLongOrNull() ?: return null
                        val fracDigits = secPart.substringAfter('.', "").filter { it.isDigit() }
                        val ms = fracDigits.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                        m * 60_000L + s * 1000L + ms
                    }
                    else -> null
                }
            }
            else -> t.toDoubleOrNull()?.let { (it * 1000.0).toLong() }
        }
    }

    private fun escapeHtmlInline(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun escapeXmlText(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
