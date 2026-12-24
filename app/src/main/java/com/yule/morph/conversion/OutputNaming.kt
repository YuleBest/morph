package com.yule.morph.conversion

object OutputNaming {
    private val illegalChars = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val whitespace = Regex("""\s+""")

    fun sanitizeBaseName(raw: String): String {
        val cleaned = raw.replace(illegalChars, "_").replace(whitespace, " ").trim().trim('.')
        return cleaned.ifBlank { "morph_output" }.take(80)
    }

    /** attempt = 0 -> "name.ext", attempt = 1 -> "name (1).ext". */
    fun candidateName(baseName: String, extension: String, attempt: Int): String {
        val cleanExt = extension.removePrefix(".")
        return if (attempt <= 0) {
            "$baseName.$cleanExt"
        } else {
            "$baseName ($attempt).$cleanExt"
        }
    }
}
