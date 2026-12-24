package com.yule.morph.conversion

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Pure JVM RFC 2426 (vCard) and RFC 5545 (iCalendar) subset codec for contact/calendar <-> CSV conversion.
 */
object VcfIcsCodec {
    data class VCard(
        val fn: String = "",
        val lastName: String = "",
        val firstName: String = "",
        val phones: List<String> = emptyList(),
        val mobiles: List<String> = emptyList(),
        val emails: List<String> = emptyList(),
        val org: String = "",
        val title: String = "",
        val url: String = "",
        val note: String = ""
    )

    data class VEvent(
        val summary: String = "",
        val start: String = "",
        val end: String = "",
        val location: String = "",
        val description: String = "",
        val uid: String = ""
    )

    private val CONTACT_HEADERS = listOf("姓名", "姓", "名", "电话", "手机", "邮箱", "公司", "职位", "网址", "备注")
    private val EVENT_HEADERS = listOf("标题", "开始", "结束", "地点", "描述", "UID")

    internal fun unfold(text: String): List<String> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return normalized.replace(Regex("\n[ \t]"), "").split('\n').map { it.trimEnd(' ') }.filter { it.isNotBlank() }
    }

    private fun splitUnescaped(value: String, delim: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var escaped = false
        for (c in value) {
            when {
                escaped -> { sb.append('\\').append(c); escaped = false }
                c == '\\' -> escaped = true
                c == delim -> { out.add(sb.toString()); sb.setLength(0) }
                else -> sb.append(c)
            }
        }
        if (escaped) sb.append('\\')
        out.add(sb.toString())
        return out
    }

    private fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                val n = value[i + 1]
                when (n) {
                    'n', 'N' -> append('\n')
                    '\\' -> append('\\')
                    ';' -> append(';')
                    ',' -> append(',')
                    else -> { append('\\'); append(n) }
                }
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }

    fun escapeText(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\n", "\\n")
        .replace("\r", "")
        .replace(";", "\\;")
        .replace(",", "\\,")

    private fun propertyNameAndParams(line: String): Pair<String, Map<String, String>> {
        val colon = line.indexOf(':')
        if (colon < 0) return line.trim().uppercase() to emptyMap()
        val left = line.substring(0, colon)
        val segs = splitUnescaped(left, ';')
        val name = segs.firstOrNull().orEmpty().trim().uppercase()
        val params = mutableMapOf<String, String>()
        for (seg in segs.drop(1)) {
            val eq = seg.indexOf('=')
            if (eq > 0) {
                params[seg.substring(0, eq).trim().uppercase()] =
                    seg.substring(eq + 1).trim().trim('"')
            } else if (seg.isNotBlank()) {
                params["TYPE"] = (params["TYPE"]?.let { "$it," } ?: "") + seg.trim()
            }
        }
        return name to params
    }

    fun parseVcf(text: String): List<VCard> {
        val lines = unfold(text)
        val cards = mutableListOf<VCard>()
        var inCard = false
        var fn = ""
        var last = ""
        var first = ""
        val phones = mutableListOf<String>()
        val mobiles = mutableListOf<String>()
        val emails = mutableListOf<String>()
        var org = ""
        var title = ""
        var url = ""
        var note = ""

        fun flush() {
            cards.add(VCard(fn, last, first, phones.toList(), mobiles.toList(), emails.toList(), org, title, url, note))
        }

        for (line in lines) {
            when {
                line.equals("BEGIN:VCARD", ignoreCase = true) -> {
                    inCard = true; fn = ""; last = ""; first = ""
                    phones.clear(); mobiles.clear(); emails.clear()
                    org = ""; title = ""; url = ""; note = ""
                }
                line.equals("END:VCARD", ignoreCase = true) -> {
                    if (inCard) {
                        if (fn.isBlank()) fn = listOf(last, first).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "未命名" }
                        flush()
                    }
                    inCard = false
                }
                inCard -> {
                    val colon = line.indexOf(':')
                    if (colon < 0) continue
                    val (name, params) = propertyNameAndParams(line)
                    val value = unescape(line.substring(colon + 1).trim())
                    val types = params["TYPE"].orEmpty()
                    when (name) {
                        "FN" -> if (value.isNotBlank()) fn = value
                        "N" -> {
                            val parts = splitUnescaped(line.substring(colon + 1), ';')
                            last = unescape(parts.getOrElse(0) { "" }).trim()
                            first = unescape(parts.getOrElse(1) { "" }).trim()
                        }
                        "TEL" -> {
                            if (types.contains("CELL", ignoreCase = true)) mobiles.add(value)
                            else phones.add(value)
                        }
                        "EMAIL" -> emails.add(value)
                        "ORG" -> org = value.split(';').firstOrNull().orEmpty().trim()
                        "TITLE" -> title = value
                        "URL" -> if (url.isBlank()) url = value
                        "NOTE" -> note = value
                    }
                }
            }
        }
        return cards
    }

    fun vcfToCsv(text: String): String {
        val cards = parseVcf(text)
        if (cards.isEmpty()) return CONTACT_HEADERS.joinToString(",") { OfficeTextCodec.escapeCsvCell(it) } + "\n"
        val sb = StringBuilder()
        sb.append(CONTACT_HEADERS.joinToString(",") { OfficeTextCodec.escapeCsvCell(it) }).append('\n')
        for (c in cards) {
            val cells = listOf(c.fn, c.lastName, c.firstName, c.phones.joinToString(" / "), c.mobiles.joinToString(" / "),
                c.emails.joinToString(" / "), c.org, c.title, c.url, c.note)
            sb.append(cells.joinToString(",") { OfficeTextCodec.escapeCsvCell(it) }).append('\n')
        }
        return sb.toString()
    }

    private fun findColumn(headers: List<String>, keywords: List<String>): Int {
        headers.forEachIndexed { idx, h ->
            val clean = h.trim().trimStart('\uFEFF').lowercase().replace(" ", "").replace("_", "")
            if (keywords.any { clean == it.lowercase() }) return idx
        }
        headers.forEachIndexed { idx, h ->
            val clean = h.trim().trimStart('\uFEFF').lowercase()
            if (keywords.any { clean.contains(it.lowercase()) }) return idx
        }
        return -1
    }

    fun csvToVcf(csvText: String): String {
        val rows = OfficeTextCodec.parseCsv(csvText)
        if (rows.isEmpty()) throw IllegalArgumentException("CSV 内容为空，无法转换为通讯录")
        val header = rows.first()
        val cFn = findColumn(header, listOf("姓名", "name", "fn", "full name"))
        val cLast = findColumn(header, listOf("姓", "lastname", "last", "family name"))
        val cFirst = findColumn(header, listOf("名", "firstname", "first", "given name"))
        val cPhone = findColumn(header, listOf("电话", "phone", "tel", "telephone"))
        val cMobile = findColumn(header, listOf("手机", "mobile", "cell"))
        val cEmail = findColumn(header, listOf("邮箱", "email", "mail"))
        val cOrg = findColumn(header, listOf("公司", "organization", "org", "company"))
        val cTitle = findColumn(header, listOf("职位", "title", "role"))
        val cUrl = findColumn(header, listOf("网址", "url", "website", "link"))
        val cNote = findColumn(header, listOf("备注", "note", "notes", "comment"))
        if (cFn < 0 && cFirst < 0 && cLast < 0 && cPhone < 0 && cMobile < 0 && cEmail < 0) {
            throw IllegalArgumentException("CSV 表头需包含 姓名 / 电话 / 手机 / 邮箱 等字段")
        }
        fun cell(row: List<String>, idx: Int) = if (idx >= 0) row.getOrElse(idx) { "" }.trim() else ""
        val sb = StringBuilder()
        for (row in rows.drop(1)) {
            if (row.all { it.isBlank() }) continue
            val last = cell(row, cLast)
            val first = cell(row, cFirst)
            val fn = cell(row, cFn).ifBlank { listOf(last, first).filter { it.isNotBlank() }.joinToString(" ") }
            sb.appendLine("BEGIN:VCARD")
            sb.appendLine("VERSION:3.0")
            sb.appendLine("N:${escapeText(last)};${escapeText(first)};;;")
            if (fn.isNotBlank()) sb.appendLine("FN:${escapeText(fn)}")
            val tel = cell(row, cPhone)
            if (tel.isNotBlank()) sb.appendLine("TEL;TYPE=VOICE:${escapeText(tel)}")
            val mobile = cell(row, cMobile)
            if (mobile.isNotBlank()) sb.appendLine("TEL;TYPE=CELL:${escapeText(mobile)}")
            val email = cell(row, cEmail)
            if (email.isNotBlank()) sb.appendLine("EMAIL:${escapeText(email)}")
            val org = cell(row, cOrg)
            if (org.isNotBlank()) sb.appendLine("ORG:${escapeText(org)}")
            val title = cell(row, cTitle)
            if (title.isNotBlank()) sb.appendLine("TITLE:${escapeText(title)}")
            val url = cell(row, cUrl)
            if (url.isNotBlank()) sb.appendLine("URL:${escapeText(url)}")
            val note = cell(row, cNote)
            if (note.isNotBlank()) sb.appendLine("NOTE:${escapeText(note)}")
            sb.appendLine("END:VCARD")
        }
        return foldLines(sb.toString())
    }

    internal fun foldLines(text: String, limit: Int = 72): String {
        val sb = StringBuilder()
        for (rawLine in text.split('\n')) {
            if (rawLine.isEmpty()) continue
            var remaining = rawLine.removeSuffix("\r")
            sb.append(remaining.take(limit))
            remaining = remaining.drop(limit)
            while (remaining.isNotEmpty()) {
                sb.append("\r\n ")
                sb.append(remaining.take(limit))
                remaining = remaining.drop(limit)
            }
            sb.append("\r\n")
        }
        return sb.toString()
    }

    fun parseIcs(text: String): List<VEvent> {
        val lines = unfold(text)
        val events = mutableListOf<VEvent>()
        var inEvent = false
        var summary = ""; var start = ""; var end = ""; var location = ""; var description = ""; var uid = ""
        for (line in lines) {
            when {
                line.equals("BEGIN:VEVENT", ignoreCase = true) -> {
                    inEvent = true; summary = ""; start = ""; end = ""; location = ""; description = ""; uid = ""
                }
                line.equals("END:VEVENT", ignoreCase = true) -> {
                    if (inEvent) events.add(VEvent(summary, formatIcsDate(start), formatIcsDate(end), location, description, uid))
                    inEvent = false
                }
                inEvent -> {
                    val colon = line.indexOf(':')
                    if (colon < 0) continue
                    val (name, params) = propertyNameAndParams(line)
                    val raw = line.substring(colon + 1)
                    when (name) {
                        "SUMMARY" -> summary = unescape(raw)
                        "DTSTART" -> start = raw.trim()
                        "DTEND" -> end = raw.trim()
                        "LOCATION" -> location = unescape(raw)
                        "DESCRIPTION" -> description = unescape(raw)
                        "UID" -> uid = unescape(raw)
                    }
                }
            }
        }
        return events
    }

    internal fun formatIcsDate(raw: String): String {
        val t = raw.trim()
        val m = Regex("^(\\d{4})(\\d{2})(\\d{2})(?:T(\\d{2})(\\d{2})(\\d{2})?(Z)?)?$").matchEntire(t) ?: return t
        val (y, mo, d, hh, mm, ss, z) = m.destructured
        return if (hh.isEmpty()) {
            "$y-$mo-$d"
        } else {
            "$y-$mo-$d $hh:$mm" + if (z == "Z") " UTC" else ""
        }
    }

    internal fun toIcsDate(raw: String): Pair<String, Boolean> {
        val t = raw.trim()
        if (t.isBlank()) return "" to false
        // Try common human formats via java.time formatters first.
        val dateTimePatterns = listOf(
            "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm",
            "yyyy/MM/dd HH:mm", "yyyy/MM/dd HH:mm:ss", "yyyyMMdd'T'HHmmss", "yyyyMMddHHmmss", "yyyyMMdd'T'HHmm"
        )
        for (p in dateTimePatterns) {
            runCatching {
                val dt = LocalDateTime.parse(t.removeSuffix(" UTC").trim(), DateTimeFormatter.ofPattern(p))
                return dt.format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")) to false
            }
        }
        val dateOnlyPatterns = listOf("yyyy-MM-dd", "yyyy/MM/dd", "yyyyMMdd")
        for (p in dateOnlyPatterns) {
            runCatching {
                val d = LocalDate.parse(t, DateTimeFormatter.ofPattern(p))
                return d.format(DateTimeFormatter.ofPattern("yyyyMMdd")) to true
            }
        }
        throw IllegalArgumentException("无法识别日期时间格式：「$t」（示例：2026-12-24 15:30 或 2026-12-24）")
    }

    fun icsToCsv(text: String): String {
        val events = parseIcs(text)
        val sb = StringBuilder()
        sb.append(EVENT_HEADERS.joinToString(",") { OfficeTextCodec.escapeCsvCell(it) }).append('\n')
        for (e in events) {
            val cells = listOf(e.summary, e.start, e.end, e.location, e.description, e.uid)
            sb.append(cells.joinToString(",") { OfficeTextCodec.escapeCsvCell(it) }).append('\n')
        }
        return sb.toString()
    }

    fun csvToIcs(csvText: String): String {
        val rows = OfficeTextCodec.parseCsv(csvText)
        if (rows.isEmpty()) throw IllegalArgumentException("CSV 内容为空")
        val header = rows.first()
        val cSum = findColumn(header, listOf("标题", "summary", "subject", "title", "事件", "名称"))
        val cStart = findColumn(header, listOf("开始", "dtstart", "start", "开始时间"))
        val cEnd = findColumn(header, listOf("结束", "dtend", "end", "结束时间"))
        val cLoc = findColumn(header, listOf("地点", "location", "地址"))
        val cDesc = findColumn(header, listOf("描述", "description", "备注", "note"))
        if (cSum < 0 && cStart < 0) throw IllegalArgumentException("CSV 表头需包含 标题 或 开始 时间字段")
        fun cell(row: List<String>, idx: Int) = if (idx >= 0) row.getOrElse(idx) { "" }.trim() else ""
        val stamp = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"))
        val sb = StringBuilder()
        sb.append("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Morph//Local Calendar Converter//CN\r\nCALSCALE:GREGORIAN\r\n")
        for (row in rows.drop(1)) {
            if (row.all { it.isBlank() }) continue
            sb.append("BEGIN:VEVENT\r\n")
            sb.append("UID:${UUID.randomUUID()}@morph.local\r\nDTSTAMP:$stamp\r\n")
            val sum = cell(row, cSum)
            if (sum.isNotBlank()) sb.append("SUMMARY:${escapeText(sum)}\r\n")
            val startRaw = cell(row, cStart)
            if (startRaw.isNotBlank()) {
                val (s, isDate) = toIcsDate(startRaw)
                sb.append(if (isDate) "DTSTART;VALUE=DATE:$s\r\n" else "DTSTART:$s\r\n")
            }
            val endRaw = cell(row, cEnd)
            if (endRaw.isNotBlank()) {
                val (e, isDate) = toIcsDate(endRaw)
                sb.append(if (isDate) "DTEND;VALUE=DATE:$e\r\n" else "DTEND:$e\r\n")
            }
            val loc = cell(row, cLoc)
            if (loc.isNotBlank()) sb.append("LOCATION:${escapeText(loc)}\r\n")
            val desc = cell(row, cDesc)
            if (desc.isNotBlank()) sb.append("DESCRIPTION:${escapeText(desc)}\r\n")
            sb.append("END:VEVENT\r\n")
        }
        sb.append("END:VCALENDAR\r\n")
        return foldLines(sb.toString())
    }
}
