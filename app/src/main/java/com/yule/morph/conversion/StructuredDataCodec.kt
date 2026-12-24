package com.yule.morph.conversion

import java.io.StringReader
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

object StructuredDataCodec {
    private val prettyJson = Json { prettyPrint = true }

    // ---------------------------------------------------------------------
    // XML <-> JSON
    // ---------------------------------------------------------------------

    fun xmlToJson(xmlText: String): String {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.isXIncludeAware = false
        factory.isExpandEntityReferences = false
        setXmlFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true)
        setXmlFeature(factory, "http://xml.org/sax/features/external-general-entities", false)
        setXmlFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false)
        setXmlFeature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        val document = builder.parse(InputSource(StringReader(xmlText)))
        val root = document.documentElement ?: throw IllegalArgumentException("XML has no root element")
        val rootName = root.localName ?: root.tagName
        val obj = JsonObject(linkedMapOf(rootName to elementToJsonValue(root)))
        return prettyJson.encodeToString(JsonElement.serializer(), obj)
    }

    fun jsonToXml(jsonText: String, rootName: String = "root"): String {
        val parsed = Json.parseToJsonElement(jsonText)
        val rootTag: String
        val rootValue: JsonElement
        if (parsed is JsonObject && parsed.size == 1) {
            val entry = parsed.entries.first()
            rootTag = sanitizeXmlName(entry.key, sanitizeXmlName(rootName, "root"))
            rootValue = entry.value
        } else {
            rootTag = sanitizeXmlName(rootName, "root")
            rootValue = parsed
        }
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        appendXmlElement(sb, rootTag, rootValue, 0)
        return sb.toString()
    }

    private fun setXmlFeature(factory: DocumentBuilderFactory, name: String, value: Boolean) {
        try {
            factory.setFeature(name, value)
        } catch (_: Exception) {
            // Feature not supported by this parser implementation.
        }
    }

    private fun childElements(element: Element): List<Element> {
        val result = ArrayList<Element>()
        val nodes = element.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element) result.add(node)
        }
        return result
    }

    private fun directText(element: Element): String {
        val sb = StringBuilder()
        val nodes = element.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) {
                sb.append(node.nodeValue ?: "")
            }
        }
        return sb.toString()
    }

    private fun elementToJsonValue(element: Element): JsonElement {
        val attributes = element.attributes
        val children = childElements(element)
        if ((attributes == null || attributes.length == 0) && children.isEmpty()) {
            return JsonPrimitive(directText(element).trim())
        }
        val map = LinkedHashMap<String, JsonElement>()
        if (attributes != null) {
            for (i in 0 until attributes.length) {
                val attr = attributes.item(i)
                val name = attr.localName ?: attr.nodeName
                map["@$name"] = JsonPrimitive(attr.nodeValue ?: "")
            }
        }
        if (children.isNotEmpty()) {
            val grouped = LinkedHashMap<String, MutableList<JsonElement>>()
            for (child in children) {
                val name = child.localName ?: child.tagName
                grouped.getOrPut(name) { ArrayList() }.add(elementToJsonValue(child))
            }
            for ((name, values) in grouped) {
                map[name] = if (values.size == 1) values[0] else JsonArray(values)
            }
        }
        val text = directText(element).trim()
        if (text.isNotEmpty()) map["#text"] = JsonPrimitive(text)
        return JsonObject(map)
    }

    private fun appendXmlElement(sb: StringBuilder, tag: String, value: JsonElement, depth: Int) {
        val indent = "  ".repeat(depth)
        when (value) {
            is JsonArray -> {
                if (value.isEmpty()) {
                    sb.append(indent).append('<').append(tag).append("/>\n")
                } else {
                    for (item in value) appendXmlElement(sb, tag, item, depth)
                }
            }
            is JsonObject -> {
                val attrs = ArrayList<Pair<String, String>>()
                val children = ArrayList<Pair<String, JsonElement>>()
                var text: String? = null
                for ((key, child) in value) {
                    when {
                        key.startsWith("@") -> {
                            val attrName = sanitizeXmlName(key.substring(1), "attr")
                            attrs.add(attrName to xmlAttributeValue(child))
                        }
                        key == "#text" -> {
                            text = when (child) {
                                is JsonPrimitive -> if (child is JsonNull) "" else child.content
                                else -> child.toString()
                            }
                        }
                        else -> children.add(key to child)
                    }
                }
                sb.append(indent).append('<').append(tag)
                for ((name, attrValue) in attrs) {
                    sb.append(' ').append(name).append("=\"").append(attrValue).append('"')
                }
                if (children.isEmpty() && text == null) {
                    sb.append("/>\n")
                } else if (children.isEmpty()) {
                    sb.append('>')
                        .append(OfficeTextCodec.escapeXml(text ?: ""))
                        .append("</").append(tag).append(">\n")
                } else {
                    sb.append(">\n")
                    if (text != null && text.isNotBlank()) {
                        sb.append("  ".repeat(depth + 1))
                            .append(OfficeTextCodec.escapeXml(text))
                            .append('\n')
                    }
                    for ((childKey, childValue) in children) {
                        val childTag = sanitizeXmlName(childKey, "item")
                        if (childValue is JsonArray) {
                            if (childValue.isEmpty()) {
                                sb.append("  ".repeat(depth + 1))
                                    .append('<').append(childTag).append("/>\n")
                            } else {
                                for (item in childValue) {
                                    appendXmlElement(sb, childTag, item, depth + 1)
                                }
                            }
                        } else {
                            appendXmlElement(sb, childTag, childValue, depth + 1)
                        }
                    }
                    sb.append(indent).append("</").append(tag).append(">\n")
                }
            }
            is JsonPrimitive -> {
                if (value is JsonNull) {
                    sb.append(indent).append('<').append(tag).append("/>\n")
                } else {
                    sb.append(indent).append('<').append(tag).append('>')
                        .append(OfficeTextCodec.escapeXml(value.content))
                        .append("</").append(tag).append(">\n")
                }
            }
        }
    }

    private fun xmlAttributeValue(value: JsonElement): String {
        val raw = when (value) {
            is JsonPrimitive -> if (value is JsonNull) "" else value.content
            else -> value.toString()
        }
        return OfficeTextCodec.escapeXml(raw).replace("\"", "&quot;")
    }

    private fun sanitizeXmlName(raw: String, fallback: String): String {
        val sb = StringBuilder()
        for ((index, ch) in raw.withIndex()) {
            val valid = if (index == 0) {
                ch.isLetter() || ch == '_'
            } else {
                ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == '.'
            }
            sb.append(if (valid) ch else '_')
        }
        if (sb.isEmpty()) return fallback
        if (sb[0].isDigit()) sb.insert(0, '_')
        return sb.toString()
    }

    // ---------------------------------------------------------------------
    // INI <-> JSON
    // ---------------------------------------------------------------------

    fun iniToJson(iniText: String): String {
        val root: MutableMap<String, Any> = LinkedHashMap()
        var current: MutableMap<String, Any> = root
        val lines = iniText.removePrefix("\uFEFF").lines()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                val sectionName = line.substring(1, line.length - 1).trim()
                if (sectionName.isEmpty()) continue
                current = iniEnsureMap(root, sectionName)
                continue
            }
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            if (key.isEmpty()) continue
            val value = unquoteIni(line.substring(eq + 1).trim())
            current[key] = value
        }
        return prettyJson.encodeToString(JsonElement.serializer(), genericMapToJson(root))
    }

    fun jsonToIni(jsonText: String): String {
        val element = Json.parseToJsonElement(jsonText)
        val root = element as? JsonObject ?: throw IllegalArgumentException("INI requires a JSON object")
        val sb = StringBuilder()
        for ((key, value) in root) {
            if (value !is JsonObject) {
                sb.append(key).append('=').append(iniValue(value)).append('\n')
            }
        }
        for ((key, value) in root) {
            if (value is JsonObject) appendIniSection(sb, key, value)
        }
        return sb.toString()
    }

    private fun appendIniSection(sb: StringBuilder, name: String, obj: JsonObject) {
        if (sb.isNotEmpty()) {
            if (!sb.endsWith("\n")) sb.append('\n')
            if (!sb.endsWith("\n\n")) sb.append('\n')
        }
        sb.append('[').append(name).append("]\n")
        for ((key, value) in obj) {
            if (value !is JsonObject) {
                sb.append(key).append('=').append(iniValue(value)).append('\n')
            }
        }
        for ((key, value) in obj) {
            if (value is JsonObject) appendIniSection(sb, "$name.$key", value)
        }
    }

    private fun iniValue(value: JsonElement): String = when (value) {
        is JsonPrimitive -> if (value is JsonNull) "" else value.content
        else -> value.toString()
    }

    private fun unquoteIni(value: String): String {
        if (value.length >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }
        return value
    }

    @Suppress("UNCHECKED_CAST")
    private fun iniEnsureMap(parent: MutableMap<String, Any>, key: String): MutableMap<String, Any> {
        val existing = parent[key]
        if (existing is MutableMap<*, *>) return existing as MutableMap<String, Any>
        val created = LinkedHashMap<String, Any>()
        parent[key] = created
        return created
    }

    private fun genericMapToJson(map: Map<String, Any?>): JsonObject {
        val result = LinkedHashMap<String, JsonElement>()
        for ((key, value) in map) {
            result[key] = when (value) {
                is Map<*, *> -> {
                    val nested = LinkedHashMap<String, Any?>()
                    for ((k, v) in value) nested[k as String] = v
                    genericMapToJson(nested)
                }
                is List<*> -> JsonArray(value.map { item ->
                    if (item == null) JsonNull else JsonPrimitive(item.toString())
                })
                else -> JsonPrimitive(value.toString())
            }
        }
        return JsonObject(result)
    }

    // ---------------------------------------------------------------------
    // Properties <-> JSON
    // ---------------------------------------------------------------------

    fun propertiesToJson(text: String): String {
        val props = Properties()
        props.load(StringReader(text))
        val obj = LinkedHashMap<String, JsonElement>()
        for (name in props.stringPropertyNames().sorted()) {
            obj[name] = JsonPrimitive(props.getProperty(name) ?: "")
        }
        return prettyJson.encodeToString(JsonElement.serializer(), JsonObject(obj))
    }

    fun jsonToProperties(jsonText: String): String {
        val element = Json.parseToJsonElement(jsonText)
        val root = element as? JsonObject ?: throw IllegalArgumentException("Properties requires a JSON object")
        val sb = StringBuilder()
        for (key in root.keys.sorted()) {
            val value = root[key] ?: continue
            val raw = when (value) {
                is JsonPrimitive -> if (value is JsonNull) "" else value.content
                else -> value.toString()
            }
            sb.append(escapeProperties(key, isKey = true))
                .append('=')
                .append(escapeProperties(raw, isKey = false))
                .append('\n')
        }
        return sb.toString()
    }

    private fun escapeProperties(text: String, isKey: Boolean): String {
        val sb = StringBuilder(text.length + 8)
        for ((index, ch) in text.withIndex()) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\u000C' -> sb.append("\\f")
                '=', ':' -> sb.append('\\').append(ch)
                '#', '!' -> if (isKey) sb.append('\\').append(ch) else sb.append(ch)
                ' ' -> if (isKey || index == 0) sb.append("\\ ") else sb.append(' ')
                else -> {
                    if (ch.code < 0x20 || ch.code > 0x7E) {
                        sb.append("\\u")
                            .append(ch.code.toString(16).uppercase().padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------------
    // TOML <-> JSON
    // ---------------------------------------------------------------------

    @Suppress("UNCHECKED_CAST")
    fun tomlToJson(tomlText: String): String {
        val root: MutableMap<String, Any> = LinkedHashMap()
        var current: MutableMap<String, Any> = root
        val lines = tomlText.removePrefix("\uFEFF").lines()
        var index = 0
        while (index < lines.size) {
            val raw = lines[index]
            index++
            val stripped = stripTomlComment(raw).trim()
            if (stripped.isEmpty()) continue
            if (stripped.startsWith("[[") && stripped.endsWith("]]")) {
                val path = parseTomlKeyPath(stripped.substring(2, stripped.length - 2).trim())
                if (path.isEmpty()) throw IllegalArgumentException("Invalid TOML array table header: $raw")
                var parent = root
                for (i in 0 until path.size - 1) {
                    parent = tomlEnsureMap(parent, path[i])
                }
                val last = path.last()
                val list = when (val existing = parent[last]) {
                    null -> ArrayList<Any>().also { parent[last] = it }
                    is MutableList<*> -> existing as MutableList<Any>
                    else -> throw IllegalArgumentException("TOML key '${path.joinToString(".")}' is not an array of tables")
                }
                val table = LinkedHashMap<String, Any>()
                list.add(table)
                current = table
                continue
            }
            if (stripped.startsWith("[") && stripped.endsWith("]")) {
                val path = parseTomlKeyPath(stripped.substring(1, stripped.length - 1).trim())
                if (path.isEmpty()) throw IllegalArgumentException("Invalid TOML table header: $raw")
                var target = root
                for (part in path) {
                    target = tomlEnsureMap(target, part)
                }
                current = target
                continue
            }
            val eq = findTomlEquals(stripped)
            if (eq <= 0) throw IllegalArgumentException("Invalid TOML line: $raw")
            val keyText = stripped.substring(0, eq).trim()
            if (keyText.isEmpty()) throw IllegalArgumentException("Invalid TOML key: $raw")
            var valueText = stripped.substring(eq + 1).trim()
            if (valueText.isEmpty()) throw IllegalArgumentException("Missing TOML value for '$keyText'")
            if ((valueText.startsWith("[") || valueText.startsWith("{")) && !tomlValueBalanced(valueText)) {
                val sb = StringBuilder(valueText)
                while (index < lines.size && !tomlValueBalanced(sb.toString())) {
                    val next = stripTomlComment(lines[index]).trim()
                    index++
                    if (next.isNotEmpty()) sb.append(' ').append(next)
                }
                valueText = sb.toString()
                if (!tomlValueBalanced(valueText)) {
                    throw IllegalArgumentException("Unterminated TOML value for '$keyText'")
                }
            }
            val parsed = TomlValueParser(valueText).parseComplete()
            val path = parseTomlKeyPath(keyText)
            if (path.isEmpty()) throw IllegalArgumentException("Invalid TOML key: $raw")
            var target = current
            for (i in 0 until path.size - 1) {
                target = tomlEnsureMap(target, path[i])
            }
            target[path.last()] = parsed
        }
        return prettyJson.encodeToString(JsonElement.serializer(), tomlToJsonElement(root))
    }

    fun jsonToToml(jsonText: String): String {
        val element = Json.parseToJsonElement(jsonText)
        val root = element as? JsonObject ?: throw IllegalArgumentException("TOML requires a JSON object")
        val sb = StringBuilder()
        writeTomlTable(sb, emptyList(), root, emitHeader = false, arrayHeader = false)
        if (sb.isEmpty()) return ""
        return sb.toString().trimEnd('\n') + "\n"
    }

    private fun writeTomlTable(
        sb: StringBuilder,
        path: List<String>,
        obj: JsonObject,
        emitHeader: Boolean,
        arrayHeader: Boolean
    ) {
        if (emitHeader) {
            if (sb.isNotEmpty()) {
                if (!sb.endsWith("\n")) sb.append('\n')
                if (!sb.endsWith("\n\n")) sb.append('\n')
            }
            val header = path.joinToString(".") { formatTomlKey(it) }
            if (arrayHeader) sb.append("[[").append(header).append("]]\n")
            else sb.append('[').append(header).append("]\n")
        }
        val nested = ArrayList<Pair<String, JsonElement>>()
        for ((key, value) in obj) {
            if (value is JsonObject) {
                nested.add(key to value)
            } else if (value is JsonArray && value.isNotEmpty() && value.all { it is JsonObject }) {
                nested.add(key to value)
            } else {
                sb.append(formatTomlKey(key)).append(" = ").append(formatTomlValue(value)).append('\n')
            }
        }
        for ((key, value) in nested) {
            val childPath = path + key
            when (value) {
                is JsonObject -> writeTomlTable(sb, childPath, value, emitHeader = true, arrayHeader = false)
                is JsonArray -> for (item in value) {
                    writeTomlTable(sb, childPath, item as JsonObject, emitHeader = true, arrayHeader = true)
                }
                else -> Unit
            }
        }
    }

    private fun formatTomlKey(key: String): String =
        if (key.matches(Regex("[A-Za-z0-9_-]+"))) key else "\"${escapeTomlString(key)}\""

    private fun escapeTomlString(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch.code < 0x20 || ch.code == 0x7F) {
                    sb.append("\\u").append(ch.code.toString(16).uppercase().padStart(4, '0'))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun formatTomlValue(value: JsonElement): String = when (value) {
        is JsonPrimitive -> when {
            value is JsonNull -> "\"\""
            value.isString -> "\"${escapeTomlString(value.content)}\""
            else -> value.content
        }
        is JsonArray -> "[" + value.joinToString(", ") { formatTomlValue(it) } + "]"
        is JsonObject -> "{" + value.entries.joinToString(", ") { (key, item) ->
            formatTomlKey(key) + " = " + formatTomlValue(item)
        } + "}"
    }

    // ---------------------------------------------------------------------
    // Conversion dispatcher
    // ---------------------------------------------------------------------

    fun convert(sourceToken: String, targetToken: String, text: String): Pair<String, String> {
        val source = sourceToken.trim().uppercase()
        val target = targetToken.trim().lowercase()
        val extension = if (target == "properties") "properties" else target
        if (source.equals(target, ignoreCase = true)) {
            val normalized = if (source == "JSON") {
                val parsed = Json.parseToJsonElement(text)
                prettyJson.encodeToString(JsonElement.serializer(), parsed)
            } else {
                text
            }
            return normalized to extension
        }
        val json = when (source) {
            "XML" -> xmlToJson(text)
            "JSON" -> prettyJson.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(text))
            "INI" -> iniToJson(text)
            "PROPERTIES" -> propertiesToJson(text)
            "TOML" -> tomlToJson(text)
            else -> throw IllegalArgumentException("Unsupported source format: $sourceToken")
        }
        val result = when (target) {
            "json" -> prettyJson.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(json))
            "xml" -> jsonToXml(json)
            "ini" -> jsonToIni(json)
            "properties" -> jsonToProperties(json)
            "toml" -> jsonToToml(json)
            else -> throw IllegalArgumentException("Unsupported target format: $targetToken")
        }
        return result to extension
    }
}

private fun parseTomlKeyPath(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    val parts = ArrayList<String>()
    var i = 0
    val n = text.length
    while (i < n) {
        while (i < n && text[i].isWhitespace()) i++
        if (i >= n) break
        if (text[i] == '"' || text[i] == '\'') {
            val quote = text[i]
            i++
            val sb = StringBuilder()
            var closed = false
            while (i < n) {
                val ch = text[i]
                if (quote == '"' && ch == '\\') {
                    i++
                    if (i >= n) throw IllegalArgumentException("Unterminated TOML key escape")
                    when (val esc = text[i]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        'u' -> {
                            if (i + 4 >= n) throw IllegalArgumentException("Invalid unicode escape in TOML key")
                            val hex = text.substring(i + 1, i + 5)
                            sb.append(hex.toInt(16).toChar())
                            i += 4
                        }
                        else -> throw IllegalArgumentException("Unsupported TOML escape in key: \\$esc")
                    }
                    i++
                } else if (ch == quote) {
                    i++
                    closed = true
                    break
                } else {
                    sb.append(ch)
                    i++
                }
            }
            if (!closed) throw IllegalArgumentException("Unterminated quoted TOML key")
            parts.add(sb.toString())
        } else {
            val start = i
            while (i < n && text[i] != '.' && !text[i].isWhitespace()) i++
            val token = text.substring(start, i)
            if (token.isEmpty() || !token.matches(Regex("[A-Za-z0-9_-]+"))) {
                throw IllegalArgumentException("Invalid TOML key segment: $token")
            }
            parts.add(token)
        }
        while (i < n && text[i].isWhitespace()) i++
        if (i < n) {
            if (text[i] != '.') throw IllegalArgumentException("Invalid TOML dotted key: $text")
            i++
        }
    }
    return parts
}

@Suppress("UNCHECKED_CAST")
private fun tomlEnsureMap(parent: MutableMap<String, Any>, key: String): MutableMap<String, Any> {
    val existing = parent[key]
    if (existing == null) {
        val created = LinkedHashMap<String, Any>()
        parent[key] = created
        return created
    }
    if (existing is MutableMap<*, *>) {
        return existing as MutableMap<String, Any>
    }
    throw IllegalArgumentException("TOML key '$key' is not a table")
}

private fun stripTomlComment(line: String): String {
    var inBasic = false
    var inLiteral = false
    var escaped = false
    for (i in line.indices) {
        val ch = line[i]
        if (inBasic) {
            if (escaped) escaped = false
            else if (ch == '\\') escaped = true
            else if (ch == '"') inBasic = false
        } else if (inLiteral) {
            if (ch == '\'') inLiteral = false
        } else {
            when (ch) {
                '"' -> inBasic = true
                '\'' -> inLiteral = true
                '#' -> return line.substring(0, i)
            }
        }
    }
    return line
}

private fun findTomlEquals(line: String): Int {
    var inBasic = false
    var inLiteral = false
    var escaped = false
    for (i in line.indices) {
        val ch = line[i]
        if (inBasic) {
            if (escaped) escaped = false
            else if (ch == '\\') escaped = true
            else if (ch == '"') inBasic = false
        } else if (inLiteral) {
            if (ch == '\'') inLiteral = false
        } else {
            when (ch) {
                '"' -> inBasic = true
                '\'' -> inLiteral = true
                '=' -> return i
            }
        }
    }
    return -1
}

private fun tomlValueBalanced(text: String): Boolean {
    var inBasic = false
    var inLiteral = false
    var escaped = false
    var square = 0
    var curly = 0
    for (ch in text) {
        if (inBasic) {
            if (escaped) escaped = false
            else if (ch == '\\') escaped = true
            else if (ch == '"') inBasic = false
        } else if (inLiteral) {
            if (ch == '\'') inLiteral = false
        } else {
            when (ch) {
                '"' -> inBasic = true
                '\'' -> inLiteral = true
                '[' -> square++
                ']' -> square--
                '{' -> curly++
                '}' -> curly--
            }
        }
    }
    return !inBasic && !inLiteral && square == 0 && curly == 0
}

private fun tomlToJsonElement(value: Any?): JsonElement = when (value) {
    is Map<*, *> -> {
        val map = LinkedHashMap<String, JsonElement>()
        for ((k, v) in value) map[k as String] = tomlToJsonElement(v)
        JsonObject(map)
    }
    is List<*> -> JsonArray(value.map { tomlToJsonElement(it) })
    is Boolean -> JsonPrimitive(value)
    is Long -> JsonPrimitive(value)
    is Int -> JsonPrimitive(value.toLong())
    is Double -> JsonPrimitive(value)
    is String -> JsonPrimitive(value)
    null -> JsonNull
    else -> JsonPrimitive(value.toString())
}

private class TomlValueParser(private val text: String) {
    private var pos = 0

    fun parseComplete(): Any {
        val value = parseValue()
        skipWhitespace()
        if (pos != text.length) {
            throw IllegalArgumentException("Unexpected trailing TOML content: '${text.substring(pos)}'")
        }
        return value
    }

    private fun skipWhitespace() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    private fun parseValue(): Any {
        skipWhitespace()
        if (pos >= text.length) throw IllegalArgumentException("Unexpected end of TOML value")
        return when (text[pos]) {
            '"' -> parseBasicString()
            '\'' -> parseLiteralString()
            '[' -> parseArray()
            '{' -> parseInlineTable()
            else -> parseScalar()
        }
    }

    private fun parseBasicString(): String {
        pos++ // opening quote
        val sb = StringBuilder()
        while (pos < text.length) {
            val ch = text[pos]
            if (ch == '"') {
                pos++
                return sb.toString()
            }
            if (ch == '\n' || ch == '\r') {
                throw IllegalArgumentException("Unterminated TOML basic string")
            }
            if (ch == '\\') {
                pos++
                if (pos >= text.length) throw IllegalArgumentException("Unterminated TOML escape")
                when (val esc = text[pos]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'u' -> sb.append(readHex(4).toChar())
                    'U' -> sb.appendCodePoint(readHex(8))
                    else -> throw IllegalArgumentException("Unsupported TOML escape: \\$esc")
                }
                pos++
            } else {
                sb.append(ch)
                pos++
            }
        }
        throw IllegalArgumentException("Unterminated TOML basic string")
    }

    private fun readHex(count: Int): Int {
        if (pos + count >= text.length) throw IllegalArgumentException("Incomplete unicode escape")
        val hex = text.substring(pos + 1, pos + 1 + count)
        pos += count
        return hex.toInt(16)
    }

    private fun parseLiteralString(): String {
        pos++ // opening quote
        val start = pos
        while (pos < text.length && text[pos] != '\'') {
            if (text[pos] == '\n' || text[pos] == '\r') {
                throw IllegalArgumentException("Unterminated TOML literal string")
            }
            pos++
        }
        if (pos >= text.length) throw IllegalArgumentException("Unterminated TOML literal string")
        val result = text.substring(start, pos)
        pos++
        return result
    }

    private fun parseArray(): List<Any> {
        pos++ // [
        val items = ArrayList<Any>()
        skipWhitespace()
        if (pos < text.length && text[pos] == ']') {
            pos++
            return items
        }
        while (true) {
            skipWhitespace()
            if (pos >= text.length) throw IllegalArgumentException("Unterminated TOML array")
            if (text[pos] == ']') {
                pos++
                return items
            }
            items.add(parseValue())
            skipWhitespace()
            if (pos >= text.length) throw IllegalArgumentException("Unterminated TOML array")
            when (text[pos]) {
                ',' -> {
                    pos++
                    skipWhitespace()
                    if (pos < text.length && text[pos] == ']') {
                        pos++
                        return items
                    }
                }
                ']' -> {
                    pos++
                    return items
                }
                else -> throw IllegalArgumentException("Expected ',' or ']' in TOML array at position $pos")
            }
        }
    }

    private fun parseInlineTable(): Map<String, Any> {
        pos++ // {
        val map = LinkedHashMap<String, Any>()
        skipWhitespace()
        if (pos < text.length && text[pos] == '}') {
            pos++
            return map
        }
        while (true) {
            skipWhitespace()
            if (pos >= text.length) throw IllegalArgumentException("Unterminated TOML inline table")
            if (text[pos] == '}') {
                pos++
                return map
            }
            val keyStart = pos
            var inBasic = false
            var inLiteral = false
            var escaped = false
            var foundEq = -1
            while (pos < text.length) {
                val ch = text[pos]
                if (inBasic) {
                    if (escaped) escaped = false
                    else if (ch == '\\') escaped = true
                    else if (ch == '"') inBasic = false
                    pos++
                } else if (inLiteral) {
                    if (ch == '\'') inLiteral = false
                    pos++
                } else {
                    when (ch) {
                        '"' -> {
                            inBasic = true
                            pos++
                        }
                        '\'' -> {
                            inLiteral = true
                            pos++
                        }
                        '=' -> {
                            foundEq = pos
                        }
                        '}' -> throw IllegalArgumentException("Unexpected '}' in TOML inline table")
                        else -> pos++
                    }
                    if (foundEq >= 0) break
                }
            }
            if (foundEq < 0) throw IllegalArgumentException("Missing '=' in TOML inline table")
            val keyText = text.substring(keyStart, foundEq).trim()
            pos = foundEq + 1
            val path = parseTomlKeyPath(keyText)
            if (path.isEmpty()) throw IllegalArgumentException("Invalid key in TOML inline table")
            val value = parseValue()
            var target: MutableMap<String, Any> = map
            for (i in 0 until path.size - 1) {
                target = tomlEnsureMap(target, path[i])
            }
            target[path.last()] = value
            skipWhitespace()
            if (pos >= text.length) throw IllegalArgumentException("Unterminated TOML inline table")
            when (text[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> throw IllegalArgumentException("Expected ',' or '}' in TOML inline table")
            }
        }
    }

    private fun parseScalar(): Any {
        val start = pos
        while (pos < text.length) {
            val ch = text[pos]
            if (ch.isWhitespace() || ch == ',' || ch == ']' || ch == '}') break
            pos++
        }
        val token = text.substring(start, pos)
        if (token.isEmpty()) throw IllegalArgumentException("Invalid TOML value")
        if (token == "true") return true
        if (token == "false") return false
        val lower = token.lowercase()
        if (lower.startsWith("0x")) {
            return token.substring(2).replace("_", "").toLongOrNull(16)
                ?: throw IllegalArgumentException("Invalid TOML hexadecimal integer: $token")
        }
        if (lower.startsWith("0o")) {
            return token.substring(2).replace("_", "").toLongOrNull(8)
                ?: throw IllegalArgumentException("Invalid TOML octal integer: $token")
        }
        if (lower.startsWith("0b")) {
            return token.substring(2).replace("_", "").toLongOrNull(2)
                ?: throw IllegalArgumentException("Invalid TOML binary integer: $token")
        }
        val cleaned = token.replace("_", "")
        val isFloat = cleaned.contains('.') ||
            cleaned.contains('e', ignoreCase = true)
        return if (isFloat) {
            cleaned.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid TOML number: $token")
        } else {
            cleaned.toLongOrNull() ?: throw IllegalArgumentException("Invalid TOML number: $token")
        }
    }
}
