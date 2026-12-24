package com.yule.morph.conversion

import java.io.File
import java.io.IOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.xml.sax.InputSource

class FontAndDataCodecTest {

    // ---------------------------------------------------------------------
    // FontCodec
    // ---------------------------------------------------------------------

    @Test
    fun realVariableFontTtfWoffRoundTripIsLosslessPerTable() {
        val fontFile = listOf(
            File("src/main/res/font/google_sans_flex.ttf"),
            File("app/src/main/res/font/google_sans_flex.ttf")
        ).firstOrNull { it.isFile }
        assertNotNull("Bundled font google_sans_flex.ttf not found", fontFile)

        val original = fontFile!!.readBytes()
        val woff = FontCodec.ttfToWoff(original)
        assertEquals("wOFF", String(woff, 0, 4, Charsets.ISO_8859_1))
        assertEquals(woff.size, ByteBuffer.wrap(woff).order(ByteOrder.BIG_ENDIAN).getInt(8))
        val dirTags = parseWoffDirectory(woff).map { it.tag }
        assertEquals("WOFF 1.0 directory must be sorted by tag", dirTags.sorted(), dirTags)

        val roundTripped = FontCodec.woffToTtf(woff)
        val originalTables = parseSfntTables(original)
        val roundTrippedTables = parseSfntTables(roundTripped)
        assertEquals(originalTables.size, roundTrippedTables.size)
        assertEquals(originalTables.keys.sorted(), roundTrippedTables.keys.sorted())
        for ((tag, originalTable) in originalTables) {
            val roundTable = roundTrippedTables[tag]
            assertNotNull("Missing table $tag after round-trip", roundTable)
            if (tag == "head") {
                assertArrayEquals(
                    "head table (excluding checkSumAdjustment) mismatch",
                    normalizeHeadAdjustment(originalTable),
                    normalizeHeadAdjustment(roundTable!!)
                )
            } else {
                assertArrayEquals("Table $tag mismatch after round-trip", originalTable, roundTable!!)
            }
        }
        assertEquals(0xB1B0AFBAL, sfntChecksum(roundTripped))
    }

    @Test
    fun syntheticFontUsesCustomTagEscapeAndUncompressedFallback() {
        val head = ByteArray(54).also { bytes ->
            ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putInt(4, 0x00020000)
        }
        val name = "MorphFont".repeat(60).toByteArray(Charsets.UTF_8)
        val random = ByteArray(512).also { Random(42).nextBytes(it) }
        val flavor = ByteBuffer.wrap("OTTO".toByteArray(Charsets.ISO_8859_1)).order(ByteOrder.BIG_ENDIAN).int
        val synthetic = buildSyntheticTtf(
            flavor,
            listOf("head" to head, "name" to name, "ZZZZ" to random)
        )

        val woff = FontCodec.ttfToWoff(synthetic)
        assertEquals("wOFF", String(woff, 0, 4, Charsets.ISO_8859_1))
        assertEquals(flavor, ByteBuffer.wrap(woff).order(ByteOrder.BIG_ENDIAN).getInt(4))

        val directory = parseWoffDirectory(woff)
        assertEquals(3, directory.size)
        // Strict WOFF 1.0 layout: fixed 20-byte directory starting at byte 44, first field UInt32 tag.
        assertEquals(44 + 20 * 3, ByteBuffer.wrap(woff).order(ByteOrder.BIG_ENDIAN).getInt(44 + 4))
        val firstTagAt44 = String(woff, 44, 4, Charsets.ISO_8859_1)
        assertTrue("Directory must be sorted by tag", firstTagAt44 == "ZZZZ" || firstTagAt44 == "head" || firstTagAt44 == "name")
        val nameEntry = directory.first { it.tag == "name" }
        assertTrue("name table should be compressed", nameEntry.compLength < nameEntry.origLength)
        val customEntry = directory.first { it.tag == "ZZZZ" }
        assertEquals(random.size, customEntry.compLength)
        assertEquals(random.size, customEntry.origLength)

        val back = FontCodec.woffToTtf(woff)
        assertEquals("OTTO", String(back, 0, 4, Charsets.ISO_8859_1))
        val backTables = parseSfntTables(back)
        assertEquals(setOf("head", "name", "ZZZZ"), backTables.keys)
        assertArrayEquals(name, backTables["name"]!!)
        assertArrayEquals(random, backTables["ZZZZ"]!!)
        assertArrayEquals(normalizeHeadAdjustment(head), normalizeHeadAdjustment(backTables["head"]!!))
        assertEquals(0xB1B0AFBAL, sfntChecksum(back))
    }

    @Test
    fun invalidWoffThrowsIOException() {
        try {
            FontCodec.woffToTtf("not a woff file".toByteArray())
            fail("Expected IOException for invalid WOFF signature")
        } catch (_: IOException) {
            assertTrue(true)
        }
    }

    // ---------------------------------------------------------------------
    // StructuredDataCodec: XML <-> JSON
    // ---------------------------------------------------------------------

    @Test
    fun xmlJsonXmlRoundTripPreservesAttributesRepeatedChildrenAndText() {
        val xml = """
            <catalog version="2">
              <book id="1">
                <title>Hello &amp; &lt;World&gt;</title>
                <tag>a</tag>
                <tag>b</tag>
              </book>
              <book id="2">
                <title>World</title>
              </book>
            </catalog>
        """.trimIndent()

        val json = StructuredDataCodec.xmlToJson(xml)
        val root = Json.parseToJsonElement(json).jsonObject
        val catalog = root["catalog"]!!.jsonObject
        assertEquals("2", catalog["@version"]!!.jsonPrimitive.content)
        val books = catalog["book"] as JsonArray
        assertEquals(2, books.size)
        val first = books[0].jsonObject
        assertEquals("1", first["@id"]!!.jsonPrimitive.content)
        assertEquals("Hello & <World>", first["title"]!!.jsonPrimitive.content)
        val tags = first["tag"] as JsonArray
        assertEquals(listOf("a", "b"), tags.map { it.jsonPrimitive.content })
        val second = books[1].jsonObject
        assertEquals("World", second["title"]!!.jsonPrimitive.content)

        val backXml = StructuredDataCodec.jsonToXml(json)
        assertTrue(backXml.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"))
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(InputSource(StringReader(backXml)))
        val rootElement = document.documentElement
        assertEquals("catalog", rootElement.tagName)
        assertEquals("2", rootElement.getAttribute("version"))
        val bookNodes = rootElement.getElementsByTagName("book")
        assertEquals(2, bookNodes.length)
        val firstBook = bookNodes.item(0) as org.w3c.dom.Element
        assertEquals("1", firstBook.getAttribute("id"))
        val firstBookTags = firstBook.getElementsByTagName("tag")
        assertEquals(2, firstBookTags.length)
        assertEquals("a", firstBookTags.item(0).textContent)
        assertEquals("b", firstBookTags.item(1).textContent)
        val titleNodes = rootElement.getElementsByTagName("title")
        assertEquals("Hello & <World>", titleNodes.item(0).textContent)
        assertEquals("World", titleNodes.item(1).textContent)

        val leafJson = StructuredDataCodec.xmlToJson("<note>hi</note>")
        val leafObj = Json.parseToJsonElement(leafJson).jsonObject
        assertEquals("hi", leafObj["note"]!!.jsonPrimitive.content)
        val leafXml = StructuredDataCodec.jsonToXml(leafJson)
        val leafDoc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(InputSource(StringReader(leafXml)))
        assertEquals("note", leafDoc.documentElement.tagName)
        assertEquals("hi", leafDoc.documentElement.textContent)
    }

    // ---------------------------------------------------------------------
    // StructuredDataCodec: INI, Properties, TOML
    // ---------------------------------------------------------------------

    @Test
    fun iniJsonRoundTripPreservesRootAndSectionValues() {
        val ini = """
            ; comment line
            # another comment
            app = demo
            [server]
            host = localhost
            port = 8080
            name = "My Server"
        """.trimIndent()

        val json = StructuredDataCodec.iniToJson(ini)
        val root = Json.parseToJsonElement(json).jsonObject
        assertEquals("demo", root["app"]!!.jsonPrimitive.content)
        val server = root["server"]!!.jsonObject
        assertEquals("localhost", server["host"]!!.jsonPrimitive.content)
        assertEquals("8080", server["port"]!!.jsonPrimitive.content)
        assertEquals("My Server", server["name"]!!.jsonPrimitive.content)

        val iniBack = StructuredDataCodec.jsonToIni(json)
        assertTrue(iniBack.contains("[server]"))
        assertTrue(iniBack.contains("app=demo"))
        val jsonBack = StructuredDataCodec.iniToJson(iniBack)
        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(jsonBack))
    }

    @Test
    fun propertiesUnicodeAndEscapesRoundTrip() {
        val propertiesText =
            "app.name=Morph\\nTool\nmessage=\\u4f60\\u597d\ngreeting=hello world\nspecial=a\\=b\\:c\n"
        val json = StructuredDataCodec.propertiesToJson(propertiesText)
        val root = Json.parseToJsonElement(json).jsonObject
        assertEquals("Morph\nTool", root["app.name"]!!.jsonPrimitive.content)
        assertEquals("你好", root["message"]!!.jsonPrimitive.content)
        assertEquals("hello world", root["greeting"]!!.jsonPrimitive.content)
        assertEquals("a=b:c", root["special"]!!.jsonPrimitive.content)

        val written = StructuredDataCodec.jsonToProperties(json)
        assertTrue(written.contains("\\u4F60\\u597D"))
        assertTrue(written.contains("app.name=Morph\\nTool"))
        val jsonBack = StructuredDataCodec.propertiesToJson(written)
        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(jsonBack))
    }

    @Test
    fun tomlJsonTomlRoundTripSemanticallyEqual() {
        val toml = """
            title = "Morph"
            enabled = true
            count = 1_000
            ratio = 3.5
            tags = ["a", "b", "c"]

            [server]
            host = "localhost"
            port = 8080
            secure = true
            greeting = "line1\nline2 \"quoted\" \\ slash \u4F60"

            [server.limits]
            max = 10
        """.trimIndent()

        val json = StructuredDataCodec.tomlToJson(toml)
        val root = Json.parseToJsonElement(json).jsonObject
        assertEquals("Morph", root["title"]!!.jsonPrimitive.content)
        assertTrue(root["enabled"]!!.jsonPrimitive.boolean)
        assertEquals(1000L, root["count"]!!.jsonPrimitive.long)
        assertEquals(3.5, root["ratio"]!!.jsonPrimitive.double, 0.0001)
        assertEquals(
            listOf("a", "b", "c"),
            root["tags"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
        val server = root["server"]!!.jsonObject
        assertEquals("localhost", server["host"]!!.jsonPrimitive.content)
        assertEquals(8080L, server["port"]!!.jsonPrimitive.long)
        assertTrue(server["secure"]!!.jsonPrimitive.boolean)
        assertEquals(
            "line1\nline2 \"quoted\" \\ slash 你",
            server["greeting"]!!.jsonPrimitive.content
        )
        val limits = server["limits"]!!.jsonObject
        assertEquals(10L, limits["max"]!!.jsonPrimitive.long)

        val tomlBack = StructuredDataCodec.jsonToToml(json)
        assertTrue(tomlBack.contains("[server]"))
        assertTrue(tomlBack.contains("[server.limits]"))
        val jsonBack = StructuredDataCodec.tomlToJson(tomlBack)
        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(jsonBack))
    }

    @Test
    fun tomlInlineTableDottedKeysLiteralStringsAndArraysWork() {
        val toml = """
            a.b = 42
            arr = [1, 2, 3]
            point = { x = 1, y = 2 }
            lit = 'raw\n'
            flag = false
        """.trimIndent()
        val root = Json.parseToJsonElement(StructuredDataCodec.tomlToJson(toml)).jsonObject
        assertEquals(42L, root["a"]!!.jsonObject["b"]!!.jsonPrimitive.long)
        assertEquals(listOf(1L, 2L, 3L), root["arr"]!!.jsonArray.map { it.jsonPrimitive.long })
        val point = root["point"]!!.jsonObject
        assertEquals(1L, point["x"]!!.jsonPrimitive.long)
        assertEquals(2L, point["y"]!!.jsonPrimitive.long)
        assertEquals("raw\\n", root["lit"]!!.jsonPrimitive.content)
        assertFalse(root["flag"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun invalidTomlThrowsCleanly() {
        val invalidInputs = listOf(
            "[broken\nkey = ",
            "key = [1, 2",
            "bad = @@@"
        )
        for (input in invalidInputs) {
            try {
                StructuredDataCodec.tomlToJson(input)
                fail("Expected IllegalArgumentException for invalid TOML: $input")
            } catch (_: IllegalArgumentException) {
                assertTrue(true)
            }
        }
    }

    @Test
    fun structuredConvertDispatchesAndReturnsExtensions() {
        val (xmlOut, xmlExt) = StructuredDataCodec.convert(
            "JSON",
            "xml",
            """{"note":{"#text":"hi","@lang":"en"}}"""
        )
        assertEquals("xml", xmlExt)
        assertTrue(xmlOut.startsWith("<?xml"))

        val (jsonOut, jsonExt) = StructuredDataCodec.convert("XML", "json", "<note lang=\"en\">hi</note>")
        assertEquals("json", jsonExt)
        val note = Json.parseToJsonElement(jsonOut).jsonObject["note"]!!.jsonObject
        assertEquals("en", note["@lang"]!!.jsonPrimitive.content)
        assertEquals("hi", note["#text"]!!.jsonPrimitive.content)

        val (tomlOut, tomlExt) = StructuredDataCodec.convert(
            "JSON",
            "toml",
            """{"server":{"port":8080,"host":"localhost"}}"""
        )
        assertEquals("toml", tomlExt)
        assertTrue(tomlOut.contains("[server]"))

        val (propsOut, propsExt) = StructuredDataCodec.convert("JSON", "properties", """{"greeting":"你好"}""")
        assertEquals("properties", propsExt)
        assertTrue(propsOut.contains("\\u4F60\\u597D"))

        val (iniOut, iniExt) = StructuredDataCodec.convert(
            "TOML",
            "ini",
            "[server]\nport = 8080\nhost = \"localhost\"\n"
        )
        assertEquals("ini", iniExt)
        assertTrue(iniOut.contains("[server]"))

        val (identityJson, identityExt) = StructuredDataCodec.convert("JSON", "json", """{"a":1}""")
        assertEquals("json", identityExt)
        assertTrue(identityJson.contains("\n"))
        assertEquals(Json.parseToJsonElement("""{"a":1}"""), Json.parseToJsonElement(identityJson))
    }

    // ---------------------------------------------------------------------
    // LightMarkupCodec
    // ---------------------------------------------------------------------

    @Test
    fun rstToMarkdownHandlesHeadingsInlineCodeLiteralAndNote() {
        val rst = """
            Title
            =====

            Section
            -------

            Some ``code`` and **bold**.

            * one
            * two

            Example::

                val x = 1

            .. note::
                Remember this.
        """.trimIndent()

        val md = LightMarkupCodec.rstToMarkdown(rst)
        assertTrue(md.contains("# Title"))
        assertTrue(md.contains("## Section"))
        assertTrue(md.contains("`code`"))
        assertTrue(md.contains("**bold**"))
        assertTrue(md.contains("* one"))
        assertTrue(md.contains("```"))
        assertTrue(md.contains("val x = 1"))
        assertTrue(md.contains("> Remember this."))
        assertEquals("", LightMarkupCodec.rstToMarkdown(""))
    }

    @Test
    fun adocToMarkdownHandlesHeadingsBoldItalicBulletsAndSourceBlock() {
        val adoc = """
            = Doc Title
            // hidden comment
            == Section Two

            Some *bold* and _italic_ text.

            * item one
            * item two

            [source,kotlin]
            ----
            fun main() {}
            ----
        """.trimIndent()

        val md = LightMarkupCodec.adocToMarkdown(adoc)
        assertTrue(md.contains("# Doc Title"))
        assertTrue(md.contains("## Section Two"))
        assertTrue(md.contains("**bold**"))
        assertTrue(md.contains("*italic*"))
        assertTrue(md.contains("- item one"))
        assertTrue(md.contains("- item two"))
        assertTrue(md.contains("```kotlin"))
        assertTrue(md.contains("fun main() {}"))
        assertFalse(md.contains("hidden comment"))
        assertEquals("", LightMarkupCodec.adocToMarkdown(""))
    }

    @Test
    fun orgToMarkdownHandlesHeadingsInlineLinksBulletsAndSourceBlock() {
        val org = """
            #+title: My Doc
            * Heading One
            ** Heading Two

            Some =code= and ~inline~ and *bold* and /italic/.
            See [[https://example.com][Example]] and [[https://plain.example]].

            - item a
            + item b

            #+begin_src python
            print("hi")
            #+end_src
        """.trimIndent()

        val md = LightMarkupCodec.orgToMarkdown(org)
        assertTrue(md.contains("# Heading One"))
        assertTrue(md.contains("## Heading Two"))
        assertTrue(md.contains("`code`"))
        assertTrue(md.contains("`inline`"))
        assertTrue(md.contains("**bold**"))
        assertTrue(md.contains("*italic*"))
        assertTrue(md.contains("[Example](https://example.com)"))
        assertTrue(md.contains("https://plain.example"))
        assertTrue(md.contains("- item a"))
        assertTrue(md.contains("- item b"))
        assertTrue(md.contains("```python"))
        assertTrue(md.contains("print(\"hi\")"))
        assertFalse(md.contains("#+title"))
        assertEquals("", LightMarkupCodec.orgToMarkdown(""))
    }

    @Test
    fun lightMarkupConvertReturnsExpectedFormats() {
        val rst = "Title\n=====\n\nHello **world**."
        val (html, htmlExt) = LightMarkupCodec.convert("RST", "html", rst)
        assertEquals("html", htmlExt)
        assertTrue(html.contains("<h1>Title</h1>"))
        assertTrue(html.contains("<strong>world</strong>"))

        val (txt, txtExt) = LightMarkupCodec.convert("ORG", "txt", "* Heading\n\nSome *bold* text.")
        assertEquals("txt", txtExt)
        assertTrue(txt.contains("Heading"))
        assertFalse(txt.contains("**"))

        val (md, mdExt) = LightMarkupCodec.convert("ADOC", "md", "= Title\n\nHello.")
        assertEquals("md", mdExt)
        assertTrue(md.contains("# Title"))
    }

    // ---------------------------------------------------------------------
    // Test helpers
    // ---------------------------------------------------------------------

    private fun parseSfntTables(bytes: ByteArray): Map<String, ByteArray> {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val numTables = bb.getShort(4).toInt() and 0xFFFF
        val result = LinkedHashMap<String, ByteArray>()
        for (i in 0 until numTables) {
            val base = 12 + i * 16
            val tag = String(bytes, base, 4, Charsets.ISO_8859_1)
            val offset = bb.getInt(base + 8)
            val length = bb.getInt(base + 12)
            result[tag] = bytes.copyOfRange(offset, offset + length)
        }
        return result
    }

    private fun normalizeHeadAdjustment(head: ByteArray): ByteArray {
        if (head.size < 12) return head
        val copy = head.copyOf()
        for (i in 8..11) copy[i] = 0
        return copy
    }

    private fun sfntChecksum(data: ByteArray, zeroHeadAdjustment: Boolean = false): Long {
        val paddedSize = (data.size + 3) / 4 * 4
        val padded = data.copyOf(paddedSize)
        if (zeroHeadAdjustment && padded.size >= 12) {
            for (i in 8..11) padded[i] = 0
        }
        var sum = 0L
        val bb = ByteBuffer.wrap(padded).order(ByteOrder.BIG_ENDIAN)
        var i = 0
        while (i < padded.size) {
            sum = (sum + (bb.getInt(i).toLong() and 0xFFFFFFFFL)) and 0xFFFFFFFFL
            i += 4
        }
        return sum
    }

    private fun buildSyntheticTtf(flavor: Int, tables: List<Pair<String, ByteArray>>): ByteArray {
        val sorted = tables.sortedBy { it.first }
        val n = sorted.size
        val entrySelector = 31 - Integer.numberOfLeadingZeros(n)
        val searchRange = (1 shl entrySelector) * 16
        val rangeShift = n * 16 - searchRange
        var offset = 12 + 16 * n
        val offsets = IntArray(n)
        for (i in 0 until n) {
            offsets[i] = offset
            offset += (sorted[i].second.size + 3) / 4 * 4
        }
        val out = ByteArray(offset)
        val bb = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(flavor)
        bb.putShort(n.toShort())
        bb.putShort(searchRange.toShort())
        bb.putShort(entrySelector.toShort())
        bb.putShort(rangeShift.toShort())
        val headIndex = sorted.indexOfFirst { it.first == "head" }
        for (i in 0 until n) {
            val (tag, data) = sorted[i]
            val checksum = sfntChecksum(data, zeroHeadAdjustment = tag == "head")
            bb.put(tag.toByteArray(Charsets.ISO_8859_1))
            bb.putInt(checksum.toInt())
            bb.putInt(offsets[i])
            bb.putInt(data.size)
            data.copyInto(out, offsets[i])
        }
        if (headIndex >= 0 && sorted[headIndex].second.size >= 12) {
            val headOffset = offsets[headIndex]
            for (i in 8..11) out[headOffset + i] = 0
            val totalChecksum = sfntChecksum(out)
            val adjustment = ((0xB1B0AFBAL - totalChecksum) and 0xFFFFFFFFL).toInt()
            ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN).putInt(headOffset + 8, adjustment)
        }
        return out
    }

    private data class WoffDirEntry(
        val tag: String,
        val offset: Int,
        val compLength: Int,
        val origLength: Int
    )

    private fun parseWoffDirectory(woff: ByteArray): List<WoffDirEntry> {
        val bb = ByteBuffer.wrap(woff).order(ByteOrder.BIG_ENDIAN)
        val numTables = bb.getShort(12).toInt() and 0xFFFF
        val entries = ArrayList<WoffDirEntry>()
        repeat(numTables) { i ->
            val p = 44 + i * 20
            val tag = String(woff, p, 4, Charsets.ISO_8859_1)
            entries.add(
                WoffDirEntry(
                    tag = tag,
                    offset = bb.getInt(p + 4),
                    compLength = bb.getInt(p + 8),
                    origLength = bb.getInt(p + 12)
                )
            )
        }
        return entries
    }
}
