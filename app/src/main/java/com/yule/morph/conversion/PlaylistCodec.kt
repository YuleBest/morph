package com.yule.morph.conversion

import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

enum class PlaylistFormat(val extension: String, val label: String) {
    M3U("m3u", "M3U 播放列表"),
    PLS("pls", "PLS 播放列表"),
    XSPF("xspf", "XSPF 播放列表")
}

data class PlaylistTrack(
    val location: String,
    val title: String = "",
    val durationSeconds: Int? = null
)

object PlaylistCodec {
    fun parseFormatToken(token: String?): PlaylistFormat = when (token?.lowercase()) {
        "pls" -> PlaylistFormat.PLS
        "xspf" -> PlaylistFormat.XSPF
        else -> PlaylistFormat.M3U
    }

    fun detectFormat(text: String, fallbackExtension: String = ""): PlaylistFormat {
        val t = text.trimStart()
        return when {
            t.startsWith("[playlist]", ignoreCase = true) || Regex("(?m)^File\\d+=", RegexOption.IGNORE_CASE).containsMatchIn(t) ->
                PlaylistFormat.PLS
            t.startsWith("<?xml") && "<playlist" in t && ("xspf" in t.lowercase() || t.endsWith(".xml")) -> PlaylistFormat.XSPF
            t.contains("<trackList", ignoreCase = true) -> PlaylistFormat.XSPF
            t.startsWith("#EXTM3U") || t.contains("#EXTINF:") -> PlaylistFormat.M3U
            else -> when (fallbackExtension.lowercase()) {
                "pls" -> PlaylistFormat.PLS
                "xspf" -> PlaylistFormat.XSPF
                else -> PlaylistFormat.M3U
            }
        }
    }

    fun parse(text: String, format: PlaylistFormat): List<PlaylistTrack> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return when (format) {
            PlaylistFormat.M3U -> parseM3u(normalized)
            PlaylistFormat.PLS -> parsePls(normalized)
            PlaylistFormat.XSPF -> parseXspf(normalized)
        }
    }

    fun serialize(tracks: List<PlaylistTrack>, format: PlaylistFormat): String = when (format) {
        PlaylistFormat.M3U -> {
            val sb = StringBuilder("#EXTM3U\n")
            for (t in tracks) {
                val dur = t.durationSeconds ?: -1
                sb.append("#EXTINF:").append(dur).append(',').append(t.title.ifBlank { t.location }).append('\n')
                    .append(t.location).append('\n')
            }
            sb.toString()
        }
        PlaylistFormat.PLS -> {
            val sb = StringBuilder("[playlist]\n")
            tracks.forEachIndexed { index, t ->
                val n = index + 1
                sb.append("File").append(n).append('=').append(t.location.replace('\n', ' ')).append('\n')
                    .append("Title").append(n).append('=').append(t.title.ifBlank { t.location }.replace('\n', ' ')).append('\n')
                    .append("Length").append(n).append('=').append(t.durationSeconds ?: -1).append('\n')
            }
            sb.append("NumberOfEntries=").append(tracks.size).append("\nVersion=2\n")
            sb.toString()
        }
        PlaylistFormat.XSPF -> {
            val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            sb.append("<playlist version=\"1\" xmlns=\"http://xspf.org/ns/0/\"><trackList>\n")
            for (t in tracks) {
                sb.append("  <track><location>").append(OfficeTextCodec.escapeXml(t.location)).append("</location>")
                    .append("<title>").append(OfficeTextCodec.escapeXml(t.title)).append("</title>")
                if (t.durationSeconds != null && t.durationSeconds >= 0) {
                    sb.append("<duration>").append(t.durationSeconds * 1000L).append("</duration>")
                }
                sb.append("</track>\n")
            }
            sb.append("</trackList></playlist>\n")
            sb.toString()
        }
    }

    private fun parseM3u(text: String): List<PlaylistTrack> {
        val tracks = mutableListOf<PlaylistTrack>()
        var pendingTitle = ""
        var pendingDur: Int? = null
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                    val info = line.removePrefix("#EXTINF:").let { line.substringAfter(':') }
                    val durPart = info.substringBefore(',', "")
                    pendingDur = durPart.trim().toIntOrNull()?.takeIf { it >= 0 }
                    pendingTitle = info.substringAfter(',', "").trim()
                }
                continue
            }
            tracks.add(PlaylistTrack(line, pendingTitle, pendingDur))
            pendingTitle = ""
            pendingDur = null
        }
        return tracks
    }

    private fun parsePls(text: String): List<PlaylistTrack> {
        val files = sortedMapOf<Int, String>()
        val titles = mutableMapOf<Int, String>()
        val lengths = mutableMapOf<Int, Int>()
        for (raw in text.lines()) {
            val line = raw.trim()
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1).trim()
            val m = Regex("""^(File|Title|Length)(\d+)$""", RegexOption.IGNORE_CASE).find(key) ?: continue
            val idx = m.groupValues[2].toIntOrNull() ?: continue
            when (m.groupValues[1].lowercase()) {
                "file" -> files[idx] = value
                "title" -> titles[idx] = value
                "length" -> lengths[idx] = value.toIntOrNull()?.takeIf { it >= 0 } ?: -1
            }
        }
        return files.values.mapIndexed { i, loc ->
            val idx = files.keys.elementAt(i)
            PlaylistTrack(loc, titles[idx].orEmpty(), lengths[idx]?.takeIf { it >= 0 })
        }
    }

    private fun parseXspf(text: String): List<PlaylistTrack> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
        val tracks = mutableListOf<PlaylistTrack>()
        val all = doc.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? Element ?: continue
            if (localName(el) != "track") continue
            var loc = ""
            var title = ""
            var dur: Int? = null
            val children = el.childNodes
            for (j in 0 until children.length) {
                val child = children.item(j)
                if (child.nodeType != Node.ELEMENT_NODE) continue
                val childEl = child as Element
                when (localName(childEl)) {
                    "location" -> loc = childEl.textContent.trim()
                    "title" -> title = childEl.textContent.trim()
                    "duration" -> {
                        val ms = childEl.textContent.trim().toLongOrNull()
                        if (ms != null && ms >= 0) dur = (ms / 1000L).toInt()
                    }
                }
            }
            if (loc.isNotBlank()) tracks.add(PlaylistTrack(loc, title, dur))
        }
        return tracks
    }

    private fun localName(node: Node): String = (node.localName ?: node.nodeName).substringAfter(':')
}
