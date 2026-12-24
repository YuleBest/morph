package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

data class PaletteColor(val r: Int, val g: Int, val b: Int) {
    init {
        require(r in 0..255 && g in 0..255 && b in 0..255)
    }

    val hex: String
        get() = String.format(Locale.US, "#%02X%02X%02X", r, g, b)

    companion object {
        fun fromHex(raw: String): PaletteColor? {
            val clean = raw.trim().removePrefix("#")
            if (clean.length != 6 || !clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
            return runCatching {
                PaletteColor(clean.substring(0, 2).toInt(16), clean.substring(2, 4).toInt(16), clean.substring(4, 6).toInt(16))
            }.getOrNull()
        }
    }
}

enum class PaletteFormat(val extension: String, val label: String, val mimeType: String) {
    GPL("gpl", "GIMP 调色板 (.gpl)", "text/plain"),
    PAL("pal", "Windows 调色板 (.pal)", "application/octet-stream"),
    ACT("act", "Adobe 色表 (.act)", "application/octet-stream"),
    HEX("txt", "HEX 颜色列表 (.txt)", "text/plain"),
    JSON("json", "调色板 JSON (.json)", "application/json")
}

object PaletteCodec {
    fun parseFormatToken(token: String?): PaletteFormat = when (token?.lowercase()) {
        "pal" -> PaletteFormat.PAL
        "act" -> PaletteFormat.ACT
        "txt", "hex" -> PaletteFormat.HEX
        "json" -> PaletteFormat.JSON
        else -> PaletteFormat.GPL
    }

    fun detectFormat(bytes: ByteArray, fallbackExt: String = ""): PaletteFormat {
        if (bytes.size >= 12 && asciiAt(bytes, 0, "RIFF") && asciiAt(bytes, 8, "PAL ")) return PaletteFormat.PAL
        if (bytes.size in 768..772 && fallbackExt.equals("act", true)) return PaletteFormat.ACT
        if (bytes.size >= 768 && fallbackExt.equals("act", true)) return PaletteFormat.ACT
        val text = FormatDetector.decodeTextWithFallback(bytes).trimStart()
        return when {
            text.startsWith("JASC-PAL", ignoreCase = true) -> {
                // JASC PAL also uses .pal extension; PAL format serializer handles text/binary by content only for read
                PaletteFormat.PAL
            }
            text.startsWith("GIMP Palette", ignoreCase = true) -> PaletteFormat.GPL
            text.startsWith("[") -> PaletteFormat.JSON
            text.lines().firstOrNull { it.isNotBlank() }?.let { it.trim().removePrefix("#").length == 6 && PaletteColor.fromHex(it) != null } == true ->
                PaletteFormat.HEX
            else -> when (fallbackExt.lowercase()) {
                "act" -> PaletteFormat.ACT
                "pal" -> PaletteFormat.PAL
                "json" -> PaletteFormat.JSON
                "txt" -> PaletteFormat.HEX
                else -> PaletteFormat.GPL
            }
        }
    }

    fun parse(bytes: ByteArray, format: PaletteFormat): List<PaletteColor> = when (format) {
        PaletteFormat.GPL -> parseGpl(FormatDetector.decodeTextWithFallback(bytes))
        PaletteFormat.ACT -> parseAct(bytes)
        PaletteFormat.PAL -> {
            val text = FormatDetector.decodeTextWithFallback(bytes)
            if (text.trimStart().startsWith("JASC-PAL", ignoreCase = true)) parseJascPal(text) else parseRiffPal(bytes)
        }
        PaletteFormat.HEX -> parseHexList(FormatDetector.decodeTextWithFallback(bytes))
        PaletteFormat.JSON -> parseJson(FormatDetector.decodeTextWithFallback(bytes))
    }

    fun serialize(colors: List<PaletteColor>, format: PaletteFormat): ByteArray = when (format) {
        PaletteFormat.GPL -> {
            val sb = StringBuilder("GIMP Palette\nName: Morph\nColumns: 16\n#\n")
            for (c in colors) {
                sb.append(String.format(Locale.US, "%3d %3d %3d\t%s\n", c.r, c.g, c.b, c.hex))
            }
            sb.toString().toByteArray(StandardCharsets.UTF_8)
        }
        PaletteFormat.PAL -> serializeRiffPal(colors)
        PaletteFormat.ACT -> serializeAct(colors)
        PaletteFormat.HEX -> {
            val sb = StringBuilder()
            for (c in colors) sb.append(c.hex).append('\n')
            sb.toString().toByteArray(StandardCharsets.UTF_8)
        }
        PaletteFormat.JSON -> {
            val arr = JsonArray(colors.map { JsonPrimitive(it.hex) })
            Json { prettyPrint = true }.encodeToString(JsonArray.serializer(), arr).toByteArray(StandardCharsets.UTF_8)
        }
    }

    private fun parseGpl(text: String): List<PaletteColor> {
        val result = mutableListOf<PaletteColor>()
        val regex = Regex("""^\s*(\d{1,3})\s+(\d{1,3})\s+(\d{1,3})(?:\s+.*)?$""")
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.contains(":")) continue
            val m = regex.find(line) ?: continue
            val r = m.groupValues[1].toInt()
            val g = m.groupValues[2].toInt()
            val b = m.groupValues[3].toInt()
            if (r in 0..255 && g in 0..255 && b in 0..255) result.add(PaletteColor(r, g, b))
        }
        return result
    }

    private fun parseAct(bytes: ByteArray): List<PaletteColor> {
        require(bytes.size >= 768) { "ACT 调色板文件长度不足（至少 768 字节）" }
        var count = 256
        if (bytes.size >= 772) {
            val n = (bytes[768].toInt() and 0xFF) or ((bytes[769].toInt() and 0xFF) shl 8)
            if (n in 1..256) count = n
        }
        val result = ArrayList<PaletteColor>(count)
        for (i in 0 until count) {
            val base = i * 3
            result.add(PaletteColor(bytes[base].toInt() and 0xFF, bytes[base + 1].toInt() and 0xFF, bytes[base + 2].toInt() and 0xFF))
        }
        return result
    }

    private fun serializeAct(colors: List<PaletteColor>): ByteArray {
        val list = colors.distinct().take(256)
        val out = ByteArray(772)
        list.forEachIndexed { i, c ->
            val base = i * 3
            out[base] = c.r.toByte()
            out[base + 1] = c.g.toByte()
            out[base + 2] = c.b.toByte()
        }
        out[768] = (list.size and 0xFF).toByte()
        out[769] = ((list.size shr 8) and 0xFF).toByte()
        out[770] = 0xFF.toByte()
        out[771] = 0xFF.toByte()
        return out
    }

    private fun parseJascPal(text: String): List<PaletteColor> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<PaletteColor>()
        for (line in lines.drop(3)) {
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 3) continue
            val r = parts[0].toIntOrNull() ?: continue
            val g = parts[1].toIntOrNull() ?: continue
            val b = parts[2].toIntOrNull() ?: continue
            if (r in 0..255 && g in 0..255 && b in 0..255) result.add(PaletteColor(r, g, b))
        }
        return result
    }

    private fun parseRiffPal(bytes: ByteArray): List<PaletteColor> {
        require(bytes.size >= 24 && asciiAt(bytes, 0, "RIFF") && asciiAt(bytes, 8, "PAL ")) { "不是有效的 RIFF PAL 调色板" }
        val count = (bytes[22].toInt() and 0xFF) or ((bytes[23].toInt() and 0xFF) shl 8)
        val result = mutableListOf<PaletteColor>()
        for (i in 0 until count) {
            val base = 24 + i * 4
            if (base + 4 > bytes.size) break
            result.add(PaletteColor(bytes[base + 1].toInt() and 0xFF, bytes[base + 2].toInt() and 0xFF, bytes[base + 3].toInt() and 0xFF))
        }
        return result
    }

    private fun serializeRiffPal(colors: List<PaletteColor>): ByteArray {
        val list = colors.take(256)
        val chunkDataSize = 4 + list.size * 4
        val totalSize = 20 + chunkDataSize
        val out = ByteArrayOutputStream()
        writeAscii(out, "RIFF")
        writeLe32(out, totalSize - 8)
        writeAscii(out, "PAL ")
        writeAscii(out, "data")
        writeLe32(out, chunkDataSize)
        out.write(0x00) // version 0x0300 LE
        out.write(0x03)
        out.write(list.size and 0xFF)
        out.write((list.size shr 8) and 0xFF)
        for (c in list) {
            out.write(0) // flags
            out.write(c.r)
            out.write(c.g)
            out.write(c.b)
        }
        return out.toByteArray()
    }

    private fun parseHexList(text: String): List<PaletteColor> {
        val regex = Regex("""#?([0-9A-Fa-f]{6})\b""")
        val result = mutableListOf<PaletteColor>()
        for (line in text.lines()) {
            val m = regex.find(line) ?: continue
            PaletteColor.fromHex(m.groupValues[1])?.let { result.add(it) }
        }
        return result
    }

    private fun parseJson(text: String): List<PaletteColor> {
        val arr = runCatching { Json.parseToJsonElement(text) as? JsonArray }.getOrNull()
            ?: throw IllegalArgumentException("调色板 JSON 需要是颜色数组，如 [\"#FF0000\", ...]")
        return arr.mapNotNull { element ->
            (element as? JsonPrimitive)?.content?.let { PaletteColor.fromHex(it) }
        }
    }

    private fun asciiAt(data: ByteArray, offset: Int, value: String): Boolean {
        if (offset + value.length > data.size) return false
        for (i in value.indices) {
            if ((data[offset + i].toInt() and 0xFF) != value[i].code) return false
        }
        return true
    }

    private fun writeAscii(out: ByteArrayOutputStream, value: String) {
        for (c in value) out.write(c.code and 0xFF)
    }

    private fun writeLe32(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }
}
