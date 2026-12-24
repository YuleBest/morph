package com.yule.morph.conversion

import java.util.Locale

enum class SubtitleFormat(val extension: String, val label: String, val mimeType: String) {
    SRT("srt", "SRT 字幕", "text/plain"),
    VTT("vtt", "WebVTT 字幕", "text/vtt"),
    ASS("ass", "ASS 字幕", "text/plain"),
    LRC("lrc", "LRC 歌词", "text/plain")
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
        else -> SubtitleFormat.SRT
    }

    fun detectFormat(text: String, fallbackExtension: String = ""): SubtitleFormat {
        val head = text.take(8192)
        return when {
            head.trimStart().startsWith("WEBVTT") -> SubtitleFormat.VTT
            head.contains("[Script Info]") || head.contains("[V4+ Styles]") || Regex("(?m)^Dialogue:").containsMatchIn(head) ->
                SubtitleFormat.ASS
            Regex("""(?m)^\s*\d{1,2}:\d{2}:\d{2}[,.]\d{3}\s*-->""").containsMatchIn(head) -> SubtitleFormat.SRT
            lrcTagRegex.containsMatchIn(head) -> SubtitleFormat.LRC
            else -> when (fallbackExtension.lowercase()) {
                "vtt" -> SubtitleFormat.VTT
                "ass", "ssa" -> SubtitleFormat.ASS
                "lrc" -> SubtitleFormat.LRC
                else -> SubtitleFormat.SRT
            }
        }
    }

    fun parse(text: String, format: SubtitleFormat): List<SubtitleCue> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return when (format) {
            SubtitleFormat.SRT, SubtitleFormat.VTT -> parseArrowCues(normalized)
            SubtitleFormat.ASS -> parseAss(normalized)
            SubtitleFormat.LRC -> parseLrc(normalized)
        }
    }

    fun serialize(cues: List<SubtitleCue>, target: SubtitleFormat, stripTags: Boolean = true): String =
        when (target) {
            SubtitleFormat.SRT -> serializeSrt(cues, stripTags)
            SubtitleFormat.VTT -> "WEBVTT\n\n" + serializeBody(cues, SubtitleFormat.VTT, stripTags)
            SubtitleFormat.ASS -> serializeAss(cues, stripTags)
            SubtitleFormat.LRC -> serializeLrc(cues, stripTags)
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
}
