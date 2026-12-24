package com.yule.morph.conversion

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkupDataCodecTest {
    @Test
    fun markdownToHtmlAndTextWork() {
        val md = "# 标题\n\n正文 **加粗** 和 [链接](https://example.com)\n\n- 项目一\n- 项目二"
        val (html, ext) = MarkupDataCodec.convertMarkupOrData(SourceFormat.MARKDOWN, "html", md)
        assertEquals("html", ext)
        assertTrue(html.contains("<h1>标题</h1>"))
        assertTrue(html.contains("href=\"https://example.com\""))

        val (txt, txtExt) = MarkupDataCodec.convertMarkupOrData(SourceFormat.MARKDOWN, "txt", md)
        assertEquals("txt", txtExt)
        assertFalse(txt.contains("**"))
        assertTrue(txt.contains("标题"))
    }

    @Test
    fun htmlToMarkdownAndPlainStripsScripts() {
        val html = "<html><head><script>evil()</script></head><body><h1>Title</h1><p>Hello <strong>World</strong></p><ul><li>One</li><li>Two</li></ul></body></html>"
        val md = MarkupDataCodec.htmlToMarkdown(html)
        assertTrue(md.contains("# Title"))
        assertTrue(md.contains("**World**"))
        assertTrue(md.contains("- One"))
        assertFalse(md.contains("evil"))

        val plain = MarkupDataCodec.htmlToPlainText(html)
        assertTrue(plain.contains("Hello"))
        assertFalse(plain.contains("<"))
        assertFalse(plain.contains("evil"))
    }

    @Test
    fun csvJsonRoundTripPreservesStructure() {
        val csv = "姓名,备注\n张三,\"你好, 世界\"\n李四,42"
        val json = MarkupDataCodec.csvToJson(csv)
        val csvBack = MarkupDataCodec.jsonToCsv(json)
        assertEquals(
            Json.parseToJsonElement(MarkupDataCodec.csvToJson(csv)),
            Json.parseToJsonElement(MarkupDataCodec.csvToJson(csvBack))
        )
    }

    @Test
    fun jsonYamlRoundTripSemanticEquality() {
        val json = """{"name":"Morph","version":2,"tags":["audio","image"],"nested":{"ok":true}}"""
        val yaml = MarkupDataCodec.jsonToYaml(json)
        val back = MarkupDataCodec.yamlToJson(yaml)
        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(back))
    }

    @Test
    fun snakeYamlUsesSafeConstructorAgainstClassInstantiation() {
        try {
            MarkupDataCodec.yamlToJson("!!java.util.Date {}")
            throw AssertionError("Expected SnakeYAML SafeConstructor to reject arbitrary Java tags")
        } catch (e: Exception) {
            assertTrue(true)
        }
    }
}
