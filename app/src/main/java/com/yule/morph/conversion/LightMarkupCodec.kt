package com.yule.morph.conversion

object LightMarkupCodec {

    // ---------------------------------------------------------------------
    // reStructuredText -> Markdown
    // ---------------------------------------------------------------------

    fun rstToMarkdown(text: String): String {
        if (text.isBlank()) return ""
        val lines = normalizeLines(text)
        val out = ArrayList<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("..") &&
                i + 1 < lines.size && isRstUnderline(lines[i + 1], trimmed)
            ) {
                val level = rstHeadingLevel(lines[i + 1].trim()[0])
                out.add("#".repeat(level) + " " + inlineRst(trimmed))
                i += 2
                continue
            }
            if (trimmed.startsWith("..")) {
                val directive = parseRstDirective(trimmed)
                if (directive != null) {
                    val (name, arg) = directive
                    val (block, next) = collectIndentedBlock(lines, i + 1)
                    i = next
                    val blockContent = dedent(block)
                    when (name) {
                        "note", "warning", "tip", "important", "caution",
                        "attention", "danger", "error", "hint" -> {
                            val content = if (arg.isNotEmpty()) listOf(arg) + blockContent else blockContent
                            if (content.isNotEmpty()) {
                                if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                                for (cl in content) out.add(if (cl.isBlank()) ">" else "> $cl")
                                out.add("")
                            }
                        }
                        "code-block", "code", "sourcecode", "parsed-literal" -> {
                            if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                            val lang = arg.split(Regex("\\s+")).firstOrNull()
                                ?.takeIf { it.isNotEmpty() } ?: ""
                            out.add("```$lang")
                            out.addAll(blockContent)
                            out.add("```")
                            out.add("")
                        }
                        else -> Unit
                    }
                    continue
                }
                val (_, next) = collectIndentedBlock(lines, i + 1)
                i = next
                continue
            }
            if (trimmed.endsWith("::")) {
                val baseLine = trimmed.removeSuffix("::").trimEnd()
                if (baseLine.isNotEmpty()) {
                    val cleaned = if (baseLine.endsWith(":")) baseLine else "$baseLine:"
                    out.add(inlineRst(cleaned))
                }
                out.add("")
                val (block, next) = collectIndentedBlock(lines, i + 1)
                i = next
                if (block.isNotEmpty()) {
                    out.add("```")
                    out.addAll(dedent(block))
                    out.add("```")
                    out.add("")
                }
                continue
            }
            if (trimmed.startsWith("* ") || trimmed.startsWith("- ") || trimmed.startsWith("+ ")) {
                out.add(line.trimEnd())
                i++
                continue
            }
            out.add(if (trimmed.isEmpty()) "" else inlineRst(line.trimEnd()))
            i++
        }
        return normalizeMarkdown(out)
    }

    private fun isRstUnderline(line: String, title: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.length < 3) return false
        if (title.isNotEmpty() && trimmed.length < minOf(3, title.length)) return false
        val first = trimmed[0]
        if (first !in "=-~^\"'`*+#") return false
        return trimmed.all { it == first }
    }

    private fun rstHeadingLevel(ch: Char): Int = when (ch) {
        '=' -> 1
        '-' -> 2
        '~' -> 3
        '^' -> 4
        '"' -> 5
        '\'' -> 6
        else -> 2
    }

    private fun parseRstDirective(trimmed: String): Pair<String, String>? {
        val match = Regex("^\\.\\.\\s+([A-Za-z0-9_-]+)::\\s*(.*)$").matchEntire(trimmed) ?: return null
        return match.groupValues[1].lowercase() to match.groupValues[2].trim()
    }

    private fun inlineRst(text: String): String =
        Regex("``(.+?)``").replace(text) { "`${it.groupValues[1]}`" }

    // ---------------------------------------------------------------------
    // AsciiDoc -> Markdown
    // ---------------------------------------------------------------------

    fun adocToMarkdown(text: String): String {
        if (text.isBlank()) return ""
        val lines = normalizeLines(text)
        val out = ArrayList<String>()
        var i = 0
        var pendingSourceLang: String? = null
        val delimiterRegex = Regex("^-{4,}$")
        val sourceAttrRegex = Regex("^\\[source(?:\\s*,\\s*([^\\]]*))?\\]$")
        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                out.add("")
                i++
                continue
            }
            if (trimmed.startsWith("//")) {
                i++
                continue
            }
            val sourceAttr = sourceAttrRegex.matchEntire(trimmed)
            if (sourceAttr != null) {
                pendingSourceLang = sourceAttr.groupValues[1].trim().takeIf { it.isNotEmpty() } ?: ""
                i++
                continue
            }
            val isDelimiter = delimiterRegex.matches(trimmed)
            if (!isDelimiter) pendingSourceLang = null
            val heading = Regex("^(={1,6})\\s+(.+)$").matchEntire(trimmed)
            if (heading != null) {
                val level = heading.groupValues[1].length
                out.add("#".repeat(level) + " " + inlineAdoc(heading.groupValues[2].trim()))
                i++
                continue
            }
            if (isDelimiter) {
                val lang = pendingSourceLang ?: ""
                pendingSourceLang = null
                val block = ArrayList<String>()
                i++
                while (i < lines.size && !delimiterRegex.matches(lines[i].trim())) {
                    block.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                out.add("```$lang")
                out.addAll(block)
                out.add("```")
                out.add("")
                continue
            }
            val bullet = Regex("^(\\*+)\\s+(.*)$").matchEntire(raw)
            if (bullet != null) {
                val stars = bullet.groupValues[1].length
                val indent = "  ".repeat(stars - 1)
                out.add(indent + "- " + inlineAdoc(bullet.groupValues[2].trimEnd()))
                i++
                continue
            }
            out.add(inlineAdoc(raw.trimEnd()))
            i++
        }
        return normalizeMarkdown(out)
    }

    private fun inlineAdoc(text: String): String {
        var result = text
        result = Regex("(?<![A-Za-z0-9*])\\*([^\\s*](?:[^*\\n]*[^\\s*])?)\\*(?![A-Za-z0-9*])")
            .replace(result) { "**${it.groupValues[1]}**" }
        result = Regex("(?<![A-Za-z0-9_])_([^\\s_](?:[^_\\n]*[^\\s_])?)_(?![A-Za-z0-9_])")
            .replace(result) { "*${it.groupValues[1]}*" }
        return result
    }

    // ---------------------------------------------------------------------
    // Org-mode -> Markdown
    // ---------------------------------------------------------------------

    fun orgToMarkdown(text: String): String {
        if (text.isBlank()) return ""
        val lines = normalizeLines(text)
        val out = ArrayList<String>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.startsWith("#+", ignoreCase = true)) {
                if (trimmed.lowercase().startsWith("#+begin_src")) {
                    val lang = trimmed.substring("#+begin_src".length).trim()
                        .split(Regex("\\s+")).firstOrNull()
                        ?.takeIf { it.isNotEmpty() } ?: ""
                    val block = ArrayList<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("#+end_src", ignoreCase = true)) {
                        block.add(lines[i])
                        i++
                    }
                    if (i < lines.size) i++
                    out.add("```$lang")
                    out.addAll(block)
                    out.add("```")
                    out.add("")
                    continue
                }
                i++
                continue
            }
            if (trimmed.isEmpty()) {
                out.add("")
                i++
                continue
            }
            val heading = Regex("^(\\*+)\\s+(.*)$").matchEntire(trimmed)
            if (heading != null) {
                val level = heading.groupValues[1].length.coerceIn(1, 6)
                out.add("#".repeat(level) + " " + inlineOrg(heading.groupValues[2].trim()))
                i++
                continue
            }
            val bullet = Regex("^(\\s*)[-+]\\s+(.*)$").matchEntire(raw)
            if (bullet != null) {
                out.add(bullet.groupValues[1] + "- " + inlineOrg(bullet.groupValues[2].trimEnd()))
                i++
                continue
            }
            out.add(inlineOrg(raw.trimEnd()))
            i++
        }
        return normalizeMarkdown(out)
    }

    private fun inlineOrg(text: String): String {
        var result = text
        result = Regex("\\[\\[([^\\]]+)\\]\\[([^\\]]+)\\]\\]")
            .replace(result) { "[${it.groupValues[2]}](${it.groupValues[1]})" }
        result = Regex("\\[\\[([^\\]]+)\\]\\]")
            .replace(result) { it.groupValues[1] }
        result = Regex("(?<![A-Za-z0-9=~])([=~])([^\\s=~](?:[^=~\\n]*[^\\s=~])?)\\1(?![A-Za-z0-9=~])")
            .replace(result) { "`${it.groupValues[2]}`" }
        result = Regex("(?<![A-Za-z0-9*])\\*([^\\s*](?:[^*\\n]*[^\\s*])?)\\*(?![A-Za-z0-9*])")
            .replace(result) { "**${it.groupValues[1]}**" }
        result = Regex("(?<![A-Za-z0-9/])/([^\\s/](?:[^/\\n]*[^\\s/])?)/(?![A-Za-z0-9/])")
            .replace(result) { "*${it.groupValues[1]}*" }
        return result
    }

    // ---------------------------------------------------------------------
    // Shared helpers + dispatcher
    // ---------------------------------------------------------------------

    private fun normalizeLines(text: String): List<String> =
        text.replace("\r\n", "\n").replace('\r', '\n').lines()

    private fun collectIndentedBlock(lines: List<String>, start: Int): Pair<List<String>, Int> {
        val block = ArrayList<String>()
        var i = start
        var lastNonBlank = start - 1
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                block.add("")
                i++
                continue
            }
            if (line.startsWith(" ") || line.startsWith("\t")) {
                block.add(line)
                lastNonBlank = i
                i++
            } else {
                break
            }
        }
        if (lastNonBlank < start) return emptyList<String>() to start
        val endIndex = lastNonBlank + 1
        return block.take(endIndex - start) to endIndex
    }

    private fun dedent(lines: List<String>): List<String> {
        val trimmed = lines.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
        if (trimmed.isEmpty()) return emptyList()
        val nonBlank = trimmed.filter { it.isNotBlank() }
        val minIndent = nonBlank.minOf { line ->
            line.takeWhile { it == ' ' || it == '\t' }.length
        }
        return trimmed.map { if (it.isBlank()) "" else it.drop(minIndent) }
    }

    private fun normalizeMarkdown(lines: List<String>): String {
        val sb = StringBuilder()
        var blankCount = 0
        for (line in lines) {
            val trimmedEnd = line.trimEnd()
            if (trimmedEnd.isEmpty()) {
                blankCount++
                if (blankCount == 1 && sb.isNotEmpty()) sb.append('\n')
            } else {
                blankCount = 0
                sb.append(trimmedEnd).append('\n')
            }
        }
        val body = sb.toString().trimEnd('\n')
        return if (body.isEmpty()) "" else body + "\n"
    }

    fun convert(sourceToken: String, targetToken: String, text: String): Pair<String, String> {
        val md = when (sourceToken.trim().uppercase()) {
            "RST" -> rstToMarkdown(text)
            "ADOC", "ASCIIDOC" -> adocToMarkdown(text)
            "ORG" -> orgToMarkdown(text)
            else -> throw IllegalArgumentException("Unsupported markup source: $sourceToken")
        }
        return when (targetToken.trim().lowercase()) {
            "html" -> MarkupDataCodec.markdownToHtml(md, "Morph 转换文档") to "html"
            "txt", "text" -> MarkupDataCodec.markdownToPlainText(md) to "txt"
            "md", "markdown" -> md to "md"
            else -> throw IllegalArgumentException("Unsupported markup target: $targetToken")
        }
    }
}
