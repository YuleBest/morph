package com.yule.morph.ui

enum class FontOption(val value: String) {
    GOOGLE_SANS_FLEX("google_sans_flex"),
    SYSTEM("system"),
    CUSTOM("custom");

    companion object {
        fun fromValue(value: String?): FontOption =
            entries.firstOrNull { it.value == value } ?: GOOGLE_SANS_FLEX
    }
}

/** Pure SFNT/TTF/OTF/TTC magic check before handing a picked file to Android Typeface loader. */
fun looksLikeTrueTypeFont(header: ByteArray): Boolean {
    if (header.size < 4) return false
    val b0 = header[0].toInt() and 0xFF
    val b1 = header[1].toInt() and 0xFF
    val b2 = header[2].toInt() and 0xFF
    val b3 = header[3].toInt() and 0xFF
    if (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) return true
    val tag = String(header, 0, 4, Charsets.ISO_8859_1)
    return tag == "OTTO" || tag == "ttcf" || tag == "true"
}
