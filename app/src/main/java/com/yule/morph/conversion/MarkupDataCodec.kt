package com.yule.morph.conversion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.commonmark.renderer.text.TextContentRenderer
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

object MarkupDataCodec {
    private val prettyJson = Json { prettyPrint = true }

    // ---------------------------------------------------------------------
    // Markdown / HTML / Plain text
    // ---------------------------------------------------------------------

    fun markdownToHtml(md: String, title: String = ""): String {
        val doc = Parser.builder().build().parse(md)
        val body = HtmlRenderer.builder().build().render(doc)
        val safeTitle = OfficeTextCodec.escapeXml(title.ifBlank { "Document" })
        return """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"/><title>$safeTitle</title>
            <style>body{max-width:760px;margin:2rem auto;padding:0 1rem;font-family:sans-serif;line-height:1.65}pre{background:#f4f4f6;padding:12px;border-radius:6px;overflow:auto}code{font-family:monospace}table{border-collapse:collapse}td,th{border:1px solid #ccc;padding:6px}blockquote{border-left:3px solid #bbb;margin-left:0;padding-left:12px;color:#555}</style>
            </head><body>
            $body
            </body></html>
        """.trimIndent()
    }

    fun markdownToPlainText(md: String): String =
        TextContentRenderer.builder().build().render(Parser.builder().build().parse(md)).trim() + "\n"

    fun htmlToMarkdown(html: String): String {
        val doc = Jsoup.parse(html)
        doc.select("script, style, noscript").remove()
        val sb = StringBuilder()
        renderMarkdownNode(doc.body(), sb)
        return sb.toString()
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex(""" *\n *"""), "\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim() + "\n"
    }

    fun htmlToPlainText(html: String): String = markdownToPlainText(htmlToMarkdown(html))

    private fun renderMarkdownNode(node: Node, sb: StringBuilder) {
        when (node) {
            is TextNode -> {
                val text = node.wholeText.replace(Regex("""\s+"""), " ")
                sb.append(text)
            }
            is Element -> {
                val tag = node.tagName().lowercase()
                when (tag) {
                    "h1", "h2", "h3", "h4", "h5", "h6" -> {
                        ensureBreaks(sb, 2)
                        val level = tag[1] - '0'
                        sb.append("#".repeat(level)).append(' ')
                        for (child in node.childNodes()) renderMarkdownNode(child, sb)
                        ensureBreaks(sb, 2)
                    }
                    "p" -> {
                        ensureBreaks(sb, 2)
                        for (child in node.childNodes()) renderMarkdownNode(child, sb)
                        ensureBreaks(sb, 2)
                    }
                    "br" -> sb.append('\n')
                    "hr" -> {
                        ensureBreaks(sb, 2)
                        sb.append("---")
                        ensureBreaks(sb, 2)
                    }
                    "a" -> {
                        val inner = StringBuilder()
                        for (child in node.childNodes()) renderMarkdownNode(child, inner)
                        val text = inner.toString().trim()
                        val href = node.attr("href").trim()
                        when {
                            text.isEmpty() -> Unit
                            href.isEmpty() || href.startsWith("javascript:", ignoreCase = true) -> sb.append(text)
                            else -> sb.append('[').append(text).append("](").append(href).append(')')
                        }
                    }
                    "strong", "b" -> wrapInline(node, sb, "**")
                    "em", "i" -> wrapInline(node, sb, "*")
                    "code" -> {
                        val raw = collectRawText(node).trim()
                        if (raw.isNotBlank()) sb.append('`').append(raw).append('`')
                    }
                    "pre" -> {
                        val raw = collectRawText(node).trim('\n')
                        ensureBreaks(sb, 2)
                        sb.append("```\n").append(raw).append("\n```")
                        ensureBreaks(sb, 2)
                    }
                    "li" -> {
                        ensureBreaks(sb, 1)
                        val inner = StringBuilder()
                        for (child in node.childNodes()) renderMarkdownNode(child, inner)
                        val flat = inner.toString().replace(Regex("\\s*\n\\s*"), " ").trim()
                        sb.append("- ").append(flat).append('\n')
                    }
                    "ul", "ol" -> {
                        ensureBreaks(sb, 1)
                        for (child in node.childNodes()) renderMarkdownNode(child, sb)
                        ensureBreaks(sb, 1)
                    }
                    "blockquote" -> {
                        val inner = StringBuilder()
                        for (child in node.childNodes()) renderMarkdownNode(child, inner)
                        val text = inner.toString().trim()
                        if (text.isNotEmpty()) {
                            ensureBreaks(sb, 2)
                            sb.append(text.lines().joinToString("\n") { "> $it" })
                            ensureBreaks(sb, 2)
                        }
                    }
                    "tr" -> {
                        val cells = node.childNodes().filterIsInstance<Element>()
                            .filter { it.tagName().equals("td", true) || it.tagName().equals("th", true) }
                            .map { it.text().trim() }
                        if (cells.isNotEmpty()) {
                            ensureBreaks(sb, 1)
                            sb.append(cells.joinToString(" | ")).append('\n')
                        }
                    }
                    else -> {
                        for (child in node.childNodes()) renderMarkdownNode(child, sb)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun wrapInline(el: Element, sb: StringBuilder, marker: String) {
        val inner = StringBuilder()
        for (child in el.childNodes()) renderMarkdownNode(child, inner)
        val text = inner.toString().trim()
        if (text.isNotEmpty()) sb.append(marker).append(text).append(marker)
    }

    private fun collectRawText(node: Node): String {
        if (node is TextNode) return node.wholeText
        val sb = StringBuilder()
        for (child in node.childNodes()) sb.append(collectRawText(child))
        return sb.toString()
    }

    private fun ensureBreaks(sb: StringBuilder, count: Int) {
        val current = sb.takeLast(10).reversed().takeWhile { it == '\n' }.count()
        if (sb.isNotEmpty() && current < count) sb.append("\n".repeat(count - current))
    }

    // ---------------------------------------------------------------------
    // CSV <-> JSON <-> YAML
    // ---------------------------------------------------------------------

    fun csvToJson(csvText: String): String {
        val rows = OfficeTextCodec.parseCsv(csvText)
        if (rows.isEmpty()) return "[]\n"
        val rawHeaders = rows.first()
        val headers = rawHeaders.mapIndexed { i, h -> h.trim().ifBlank { "column_${i + 1}" } }
            .let { list ->
                val seen = mutableMapOf<String, Int>()
                list.map { name ->
                    val n = seen.getOrDefault(name, 0) + 1
                    seen[name] = n
                    if (n == 1) name else "${name}_$n"
                }
            }
        val array = JsonArray(rows.drop(1).map { row ->
            val obj = LinkedHashMap<String, JsonElement>()
            headers.forEachIndexed { idx, key ->
                obj[key] = JsonPrimitive(row.getOrElse(idx) { "" })
            }
            JsonObject(obj)
        })
        return prettyJson.encodeToString(JsonElement.serializer(), array) + "\n"
    }

    fun jsonToCsv(jsonText: String): String {
        val element = Json.parseToJsonElement(jsonText)
        val records: List<JsonObject> = when (element) {
            is JsonArray -> element.map {
                it as? JsonObject ?: throw IllegalArgumentException("JSON 数组中的元素需要是对象（{...}），不支持纯值列表")
            }
            is JsonObject -> listOf(element)
            else -> throw IllegalArgumentException("JSON 需要是对象数组 [{\"列\":...}] 或单个对象")
        }
        if (records.isEmpty()) return ""
        val columns = LinkedHashSet<String>()
        for (rec in records) {
            for (key in rec.keys) {
                columns.add(key)
                if (columns.size >= 512) break
            }
        }
        val sb = StringBuilder()
        sb.append(columns.joinToString(",") { OfficeTextCodec.escapeCsvCell(it) }).append('\n')
        for (rec in records) {
            val cells = columns.map { key ->
                val value = rec[key]
                val text = when (value) {
                    null, is JsonNull -> ""
                    is JsonPrimitive -> value.content
                    else -> value.toString()
                }
                OfficeTextCodec.escapeCsvCell(text)
            }
            sb.append(cells.joinToString(",")).append('\n')
        }
        return sb.toString()
    }

    fun jsonToYaml(jsonText: String): String {
        val element = Json.parseToJsonElement(jsonText)
        val plain = toPlainJava(element)
        val options = org.yaml.snakeyaml.DumperOptions().apply {
            defaultFlowStyle = org.yaml.snakeyaml.DumperOptions.FlowStyle.BLOCK
        }
        return Yaml(options).dump(plain)
    }

    fun yamlToJson(yamlText: String): String {
        val yaml = Yaml(SafeConstructor(LoaderOptions()))
        val loaded: Any? = yaml.load(yamlText)
        val element = toJsonElement(loaded)
        return prettyJson.encodeToString(JsonElement.serializer(), element) + "\n"
    }

    /** Pure route dispatcher for text/data conversions. Returns (outputText, outputExtension). */
    fun convertMarkupOrData(source: SourceFormat, targetToken: String, input: String): Pair<String, String> =
        when (targetToken.lowercase()) {
            "html" -> if (source == SourceFormat.MARKDOWN) {
                markdownToHtml(input) to "html"
            } else {
                ("<!DOCTYPE html><html><head><meta charset=\"utf-8\"/></head><body>" +
                    input.trim().split(Regex("\n{2,}")).joinToString("\n") { "<p>" + OfficeTextCodec.escapeXml(it.trim()).replace("\n", "<br/>") + "</p>" } +
                    "</body></html>\n") to "html"
            }
            "txt" -> when (source) {
                SourceFormat.MARKDOWN -> markdownToPlainText(input) to "txt"
                SourceFormat.HTML -> htmlToPlainText(input) to "txt"
                else -> input to "txt"
            }
            "md", "markdown" -> (if (source == SourceFormat.HTML) htmlToMarkdown(input) else input) to "md"
            "json" -> when (source) {
                SourceFormat.CSV, SourceFormat.TSV -> csvToJson(input) to "json"
                SourceFormat.YAML -> yamlToJson(input) to "json"
                else -> prettyJson.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(input)) + "\n" to "json"
            }
            "csv" -> jsonToCsv(input) to "csv"
            "yaml" -> jsonToYaml(input) to "yaml"
            else -> throw IllegalArgumentException("不支持的数据转换目标：$targetToken")
        }

    private fun toPlainJava(element: JsonElement): Any? = when (element) {
        is JsonObject -> element.entries.associateTo(LinkedHashMap()) { it.key to toPlainJava(it.value) }
        is JsonArray -> element.map { toPlainJava(it) }.toCollection(ArrayList())
        is JsonNull -> null
        is JsonPrimitive -> {
            if (element.isString) {
                element.content
            } else {
                element.booleanOrNull ?: element.longOrNull ?: element.doubleOrNull ?: element.content
            }
        }
        else -> element.toString()
    }

    private fun toJsonElement(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is Map<*, *> -> {
            val map = LinkedHashMap<String, JsonElement>()
            for ((k, v) in value.entries) map[k.toString()] = toJsonElement(v)
            JsonObject(map)
        }
        is Collection<*> -> JsonArray(value.map { toJsonElement(it) })
        is Boolean -> JsonPrimitive(value)
        is Long, is Int, is Short, is Byte -> JsonPrimitive((value as Number).toLong())
        is Float, is Double -> {
            val d = (value as Number).toDouble()
            if (d.isFinite()) JsonPrimitive(d) else JsonPrimitive(value.toString())
        }
        is String -> JsonPrimitive(value)
        else -> JsonPrimitive(value.toString())
    }
}
