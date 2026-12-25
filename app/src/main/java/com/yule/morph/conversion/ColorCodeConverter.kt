package com.yule.morph.conversion

import kotlin.math.roundToInt

data class RgbColor(val r: Int, val g: Int, val b: Int) {
    init {
        require(r in 0..255 && g in 0..255 && b in 0..255) { "RGB 各分量须在 0~255 之间" }
    }
}

data class HslColor(val h: Double, val s: Double, val l: Double)
data class HsvColor(val h: Double, val s: Double, val v: Double)
data class CmykColor(val c: Double, val m: Double, val y: Double, val k: Double)

/** Pure offline color conversion for HEX, RGB, HSL, HSV, CMYK. */
object ColorCodeConverter {
    fun toHex(c: RgbColor): String = String.format(java.util.Locale.US, "#%02X%02X%02X", c.r, c.g, c.b)

    fun argbLong(c: RgbColor): Long = 0xFF000000L or (c.r.toLong() shl 16) or (c.g.toLong() shl 8) or c.b.toLong()

    fun parseHex(raw: String): RgbColor? {
        var s = raw.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        if (s.length == 3 && s.all { it.isHexDigit() }) {
            s = buildString { s.forEach { append(it); append(it) } }
        }
        if (s.length != 6 || !s.all { it.isHexDigit() }) return null
        val v = s.toLong(16).toInt()
        return RgbColor((v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF)
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    fun parseNumbers(raw: String, expected: Int): List<Double>? {
        val clean = raw.trim()
            .replace(Regex("(?i)^(rgb|hsl|hsv|cmyk)"), "")
            .replace("(", " ").replace(")", " ")
            .replace("%", " ")
            .replace("°", " ")
            .replace("，", ",")
        val parts = clean.split(Regex("[,\\s]+")).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size != expected) return null
        val nums = parts.map { it.toDoubleOrNull() ?: return null }
        return nums
    }

    fun parseRgb(raw: String): RgbColor? {
        val nums = parseNumbers(raw, 3) ?: return null
        val ints = nums.map { it.roundToInt() }
        return if (ints.all { it in 0..255 }) RgbColor(ints[0], ints[1], ints[2]) else null
    }

    fun formatRgb(c: RgbColor): String = "${c.r}, ${c.g}, ${c.b}"
    fun formatHsl(h: HslColor): String = "${trimNum(h.h)}, ${trimNum(h.s)}, ${trimNum(h.l)}"
    fun formatHsv(h: HsvColor): String = "${trimNum(h.h)}, ${trimNum(h.s)}, ${trimNum(h.v)}"
    fun formatCmyk(c: CmykColor): String = "${trimNum(c.c)}, ${trimNum(c.m)}, ${trimNum(c.y)}, ${trimNum(c.k)}"

    private fun trimNum(v: Double): String {
        val rounded = (v * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    }

    fun rgbToHsl(c: RgbColor): HslColor {
        val r = c.r / 255.0; val g = c.g / 255.0; val b = c.b / 255.0
        val maxC = maxOf(r, g, b); val minC = minOf(r, g, b)
        val l = (maxC + minC) / 2.0
        val delta = maxC - minC
        if (delta == 0.0) return HslColor(0.0, 0.0, l * 100.0)
        val s = delta / (1.0 - kotlin.math.abs(2.0 * l - 1.0))
        val h = when (maxC) {
            r -> 60.0 * (((g - b) / delta) % 6.0)
            g -> 60.0 * ((b - r) / delta + 2.0)
            else -> 60.0 * ((r - g) / delta + 4.0)
        }
        val hNorm = ((h % 360.0) + 360.0) % 360.0
        return HslColor(hNorm, s * 100.0, l * 100.0)
    }

    fun hslToRgb(hDeg: Double, sPct: Double, lPct: Double): RgbColor {
        val h = ((hDeg % 360.0) + 360.0) % 360.0
        val s = sPct.coerceIn(0.0, 100.0) / 100.0
        val l = lPct.coerceIn(0.0, 100.0) / 100.0
        val c = (1 - kotlin.math.abs(2 * l - 1)) * s
        val x = c * (1 - kotlin.math.abs((h / 60.0) % 2.0 - 1))
        val m = l - c / 2
        val (r1, g1, b1) = when {
            h < 60 -> Triple(c, x, 0.0)
            h < 120 -> Triple(x, c, 0.0)
            h < 180 -> Triple(0.0, c, x)
            h < 240 -> Triple(0.0, x, c)
            h < 300 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        return RgbColor(((r1 + m) * 255).roundToInt().coerceIn(0, 255), ((g1 + m) * 255).roundToInt().coerceIn(0, 255), ((b1 + m) * 255).roundToInt().coerceIn(0, 255))
    }

    fun rgbToHsv(c: RgbColor): HsvColor {
        val r = c.r / 255.0; val g = c.g / 255.0; val b = c.b / 255.0
        val maxC = maxOf(r, g, b); val minC = minOf(r, g, b)
        val delta = maxC - minC
        val h = when {
            delta == 0.0 -> 0.0
            maxC == r -> 60.0 * (((g - b) / delta) % 6.0)
            maxC == g -> 60.0 * ((b - r) / delta + 2.0)
            else -> 60.0 * ((r - g) / delta + 4.0)
        }
        val hNorm = ((h % 360.0) + 360.0) % 360.0
        val s = if (maxC == 0.0) 0.0 else delta / maxC
        return HsvColor(hNorm, s * 100.0, maxC * 100.0)
    }

    fun hsvToRgb(hDeg: Double, sPct: Double, vPct: Double): RgbColor {
        val h = ((hDeg % 360.0) + 360.0) % 360.0
        val s = sPct.coerceIn(0.0, 100.0) / 100.0
        val v = vPct.coerceIn(0.0, 100.0) / 100.0
        val c = v * s
        val x = c * (1 - kotlin.math.abs((h / 60.0) % 2.0 - 1))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60 -> Triple(c, x, 0.0)
            h < 120 -> Triple(x, c, 0.0)
            h < 180 -> Triple(0.0, c, x)
            h < 240 -> Triple(0.0, x, c)
            h < 300 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        return RgbColor(((r1 + m) * 255).roundToInt().coerceIn(0, 255), ((g1 + m) * 255).roundToInt().coerceIn(0, 255), ((b1 + m) * 255).roundToInt().coerceIn(0, 255))
    }

    fun rgbToCmyk(c: RgbColor): CmykColor {
        val r = c.r / 255.0; val g = c.g / 255.0; val b = c.b / 255.0
        val maxC = maxOf(r, g, b)
        val k = 1.0 - maxC
        if (k >= 0.999999999) return CmykColor(0.0, 0.0, 0.0, 100.0)
        val cc = (1 - r - k) / (1 - k)
        val cm = (1 - g - k) / (1 - k)
        val cy = (1 - b - k) / (1 - k)
        return CmykColor(cc * 100, cm * 100, cy * 100, k * 100)
    }

    fun cmykToRgb(cPct: Double, mPct: Double, yPct: Double, kPct: Double): RgbColor {
        val c = cPct.coerceIn(0.0, 100.0) / 100.0
        val m = mPct.coerceIn(0.0, 100.0) / 100.0
        val y = yPct.coerceIn(0.0, 100.0) / 100.0
        val k = kPct.coerceIn(0.0, 100.0) / 100.0
        return RgbColor(
            (255.0 * (1 - c) * (1 - k)).roundToInt().coerceIn(0, 255),
            (255.0 * (1 - m) * (1 - k)).roundToInt().coerceIn(0, 255),
            (255.0 * (1 - y) * (1 - k)).roundToInt().coerceIn(0, 255)
        )
    }

    /** Material-inspired palette rows (hex strings) for direct color selection. */
    val paletteRows: List<List<String>> = listOf(
        listOf("FFFFFF", "FAFAFA", "F5F5F5", "EEEEEE", "E0E0E0", "BDBDBD", "9E9E9E", "757575", "616161", "424242", "212121", "000000"),
        listOf("FFEBEE", "FFCDD2", "EF9A9A", "E57373", "EF5350", "F44336", "E53935", "D32F2F", "C62828", "B71C1C", "FF8A80", "FF5252"),
        listOf("FCE4EC", "F8BBD0", "F48FB1", "F06292", "EC407A", "E91E63", "D81B60", "C2185B", "AD1457", "880E4F", "FF80AB", "FF4081"),
        listOf("F3E5F5", "E1BEE7", "CE93D8", "BA68C8", "AB47BC", "9C27B0", "8E24AA", "7B1FA2", "6A1B9A", "4A148C", "EA80FC", "E040FB"),
        listOf("EDE7F6", "D1C4E9", "B39DDB", "9575CD", "7E57C2", "673AB7", "5E35B1", "512DA8", "4527A0", "311B92", "B388FF", "7C4DFF"),
        listOf("E8EAF6", "C5CAE9", "9FA8DA", "7986CB", "5C6BC0", "3F51B5", "3949AB", "303F9F", "283593", "1A237E", "8C9EFF", "536DFE"),
        listOf("E3F2FD", "BBDEFB", "90CAF9", "64B5F6", "42A5F5", "2196F3", "1E88E5", "1976D2", "1565C0", "0D47A1", "82B1FF", "448AFF"),
        listOf("E0F7FA", "B2EBF2", "80DEEA", "4DD0E1", "26C6DA", "00BCD4", "00ACC1", "0097A7", "00838F", "006064", "84FFFF", "18FFFF"),
        listOf("E0F2F1", "B2DFDB", "80CBC4", "4DB6AC", "26A69A", "009688", "00897B", "00796B", "00695C", "004D40", "A7FFEB", "64FFDA"),
        listOf("E8F5E9", "C8E6C9", "A5D6A7", "81C784", "66BB6A", "4CAF50", "43A047", "388E3C", "2E7D32", "1B5E20", "B9F6CA", "69F0AE"),
        listOf("FFFDE7", "FFF9C4", "FFF59D", "FFF176", "FFEE58", "FFEB3B", "FDD835", "FBC02D", "F9A825", "F57F17", "FFFF8D", "FFFF00"),
        listOf("FFF3E0", "FFE0B2", "FFCC80", "FFB74D", "FFA726", "FF9800", "FB8C00", "F57C00", "EF6C00", "E65100", "FFD180", "FFAB40")
    ).map { row -> row.map { "#$it" } }
}
