package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.tukaani.xz.XZOutputStream

class BatchThreeCodecsTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun vcfRoundTripsContactsWithUnfoldingAndEscapes() {
        val vcf = """
            BEGIN:VCARD
            VERSION:3.0
            N:张;三;;;
            FN:张
             三
            TEL;TYPE=CELL:13800138000
            TEL;TYPE=WORK:010-12345678
            EMAIL:zhang@example.com
            ORG:Example\, Inc
            NOTE:第一行\n第二行;分号
            END:VCARD
            BEGIN:VCARD
            VERSION:3.0
            FN:Alice
            EMAIL:alice@example.com
            END:VCARD
        """.trimIndent()

        assertEquals(SourceFormat.VCF, FormatDetector.detect(vcf.toByteArray(), "c.vcf").format)
        val cards = VcfIcsCodec.parseVcf(vcf)
        assertEquals(2, cards.size)
        assertEquals("张三", cards[0].fn)
        assertEquals(listOf("13800138000"), cards[0].mobiles)
        assertEquals(listOf("010-12345678"), cards[0].phones)
        assertEquals("Example, Inc", cards[0].org)
        assertEquals("第一行\n第二行;分号", cards[0].note)

        val csv = VcfIcsCodec.vcfToCsv(vcf)
        val vcfBack = VcfIcsCodec.csvToVcf(csv)
        val cards2 = VcfIcsCodec.parseVcf(vcfBack)
        assertEquals(2, cards2.size)
        assertEquals("13800138000", cards2[0].mobiles.first())
        assertEquals("zhang@example.com", cards2[0].emails.first())
    }

    @Test
    fun icsRoundTripsEventsWithFoldedSummary() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:abc123
            DTSTART:20261224T153000Z
            DTEND:20261224T163000Z
            SUMMARY:产品评
             审会\,第一期
            LOCATION:会议室A
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        assertEquals(SourceFormat.ICS, FormatDetector.detect(ics.toByteArray(), "e.ics").format)
        val events = VcfIcsCodec.parseIcs(ics)
        assertEquals(1, events.size)
        assertEquals("产品评审会,第一期", events[0].summary)
        assertEquals("2026-12-24 15:30 UTC", events[0].start)

        val csv = VcfIcsCodec.icsToCsv(ics)
        val ics2 = VcfIcsCodec.csvToIcs(csv)
        val events2 = VcfIcsCodec.parseIcs(ics2)
        assertEquals(1, events2.size)
        assertEquals("产品评审会,第一期", events2[0].summary)
        assertEquals("会议室A", events2[0].location)
    }

    @Test
    fun geoJsonKmlGpxCrossConvertAndDetect() {
        val geoJson = """
            {"type":"FeatureCollection","features":[
              {"type":"Feature","properties":{"name":"起点"},"geometry":{"type":"Point","coordinates":[116.397,39.909,50]}},
              {"type":"Feature","properties":{"name":"路线A"},"geometry":{"type":"LineString","coordinates":[[116.0,39.0],[117.0,39.5]]}}
            ]}
        """.trimIndent()
        assertEquals(SourceFormat.GEOJSON, FormatDetector.detect(geoJson.toByteArray(), "map.geojson").format)
        assertEquals(SourceFormat.GEOJSON, FormatDetector.detect(geoJson.toByteArray(), "map.json").format)

        val kml = GeoCodec.convert(SourceFormat.GEOJSON, "kml", geoJson)
        assertEquals(SourceFormat.KML, FormatDetector.detect(kml.toByteArray(), "a.kml").format)
        val backFromKml = GeoCodec.convert(SourceFormat.KML, "geojson", kml)
        assertTrue(backFromKml.contains("116.397") && backFromKml.contains("起点"))

        val gpx = GeoCodec.convert(SourceFormat.GEOJSON, "gpx", geoJson)
        assertEquals(SourceFormat.GPX, FormatDetector.detect(gpx.toByteArray(), "a.gpx").format)
        val fromGpx = GeoCodec.convert(SourceFormat.GPX, "kml", gpx)
        assertTrue(fromGpx.contains("116.0") || fromGpx.contains("116.397"))

        val csv = GeoCodec.convert(SourceFormat.KML, "csv", kml)
        assertTrue(csv.contains("经度") && csv.lines().size >= 4)
    }

    @Test
    fun stlAndObjConvertWithNegativeIndicesAndRoundTrip() {
        val obj = """
            # test cube corner
            v 0 0 0
            v 1 0 0
            v 0 1 0
            v 0 0 1
            f 1 2 3
            f -4 -3 -1
            f 1 3 4
        """.trimIndent()
        assertEquals(SourceFormat.OBJ, FormatDetector.detect(obj.toByteArray(), "m.obj").format)
        val mesh = MeshCodec.parseObj(obj)
        assertEquals(4, mesh.vertices.size)
        assertEquals(3, mesh.faces.size)

        val stlBytes = MeshCodec.toStlBinary(mesh)
        assertEquals(84 + 3 * 50, stlBytes.size)
        val meshBack = MeshCodec.parseStl(stlBytes)
        assertEquals(mesh.faces.size, meshBack.faces.size)
        assertTrue(meshBack.vertices.size >= 4)

        val asciiStl = """
            solid tri
              facet normal 0 0 1
                outer loop
                  vertex 0 0 0
                  vertex 1 0 0
                  vertex 0 1 0
                endloop
              endfacet
            endsolid tri
        """.trimIndent()
        assertEquals(SourceFormat.STL, FormatDetector.detect(asciiStl.toByteArray(), "tri.stl").format)
        val fromAscii = MeshCodec.parseStl(asciiStl.toByteArray())
        assertEquals(1, fromAscii.faces.size)
        val objBack = MeshCodec.toObj(fromAscii)
        assertTrue(objBack.contains("f 1 2 3"))
    }

    @Test
    fun emlParsesMultipartQpAndBase64Attachments() {
        val qpBody = "Hello =E4=BD=A0=E5=A5=BD\r\nline two=0D=0A"
        val pdfBytes = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x0A, 1, 2, 3)
        val b64 = java.util.Base64.getEncoder().encodeToString(pdfBytes)
        val raw = buildString {
            append("From: =?UTF-8?B?5byg5LiJ?= <zhang@example.com>\r\n")
            append("To: me@example.com\r\n")
            append("Subject: =?UTF-8?B?5rWL6K+V6YKu5Lu2?=\r\n")
            append("MIME-Version: 1.0\r\n")
            append("Content-Type: multipart/mixed; boundary=\"BOUND123\"\r\n")
            append("\r\n")
            append("--BOUND123\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Transfer-Encoding: quoted-printable\r\n")
            append("\r\n")
            append(qpBody).append("\r\n")
            append("--BOUND123\r\n")
            append("Content-Type: application/pdf; name=\"test.pdf\"\r\n")
            append("Content-Disposition: attachment; filename=\"=?UTF-8?B?5oql5ZGKLnBkZg==?=\"\r\n")
            append("Content-Transfer-Encoding: base64\r\n")
            append("\r\n")
            append(b64).append("\r\n")
            append("--BOUND123--\r\n")
        }
        val bytes = raw.toByteArray(Charsets.ISO_8859_1)
        assertEquals(SourceFormat.EML, FormatDetector.detect(bytes, "msg.eml").format)
        val msg = EmlCodec.parse(bytes)
        assertEquals("测试邮件", msg.subject)
        assertTrue(msg.from.contains("张三"))
        assertEquals("Hello 你好\r\nline two\r\n", msg.textBody)
        assertEquals(1, msg.attachments.size)
        assertEquals("报告.pdf", msg.attachments[0].fileName)
        assertTrue(msg.attachments[0].bytes.contentEquals(pdfBytes))

        val html = EmlCodec.toHtml(msg)
        assertTrue(html.contains("测试邮件") && html.contains("报告.pdf"))
        val txt = EmlCodec.toTxt(msg)
        assertTrue(txt.contains("Hello 你好"))
    }

    @Test
    fun audioToolCommandsAndTimeParsingAreWellFormed() {
        assertEquals("atempo=1.500", FfmpegCommandBuilder.atempoChain(1.5f))
        assertEquals("atempo=0.5,atempo=0.5", FfmpegCommandBuilder.atempoChain(0.25f))
        val chain3 = FfmpegCommandBuilder.atempoChain(3.0f)
        assertTrue(chain3.startsWith("atempo=2.0,"))

        assertEquals(90.0, FfmpegCommandBuilder.parseTimeSeconds("1:30")!!, 0.001)
        assertEquals(65.5, FfmpegCommandBuilder.parseTimeSeconds("1:05.5")!!, 0.001)
        assertEquals(3661.0, FfmpegCommandBuilder.parseTimeSeconds("1:01:01")!!, 0.001)
        assertEquals(15.0, FfmpegCommandBuilder.parseTimeSeconds("15")!!, 0.001)

        val trim = FfmpegCommandBuilder.buildAudioTrim("/bin/ff", "in.mp3", "out.m4a", AudioOutputFormat.M4A, 10.0, 20.0)
        assertTrue(trim.contains("-ss") && trim.contains("10.000") && trim.contains("-t") && trim.contains("20.000"))

        val listContent = FfmpegCommandBuilder.buildConcatWavListFile(listOf("/a/1.wav", "/b/2.wav"))
        assertEquals("file '/a/1.wav'\nfile '/b/2.wav'\n", listContent)
    }

    @Test
    fun xzAndBzip2PackExtractRoundTrips() {
        val src = File(temp.newFolder("b3src"), "文档.txt")
        src.writeText("Morph 第三批 XZ / BZ2 测试内容\n", Charsets.UTF_8)

        // TAR.XZ pack -> extract
        val tarXz = File(temp.root, "out.tar.xz")
        ArchiveCodec.packTarXz(listOf("inner/doc.txt" to src), tarXz)
        assertEquals(SourceFormat.XZ, FormatDetector.detect(tarXz.readBytes(), "out.tar.xz").format)
        val outDir = temp.newFolder("b3out1")
        val extracted = ArchiveCodec.extract(tarXz, outDir)
        assertEquals(1, extracted.size)
        assertTrue(extracted[0].file.readText(Charsets.UTF_8).contains("第三批 XZ"))

        // Single-file XZ stream -> extract
        val xzFile = File(temp.root, "doc.txt.xz")
        XZOutputStream(xzFile.outputStream(), org.tukaani.xz.LZMA2Options()).use { xz -> xz.write(src.readBytes()) }
        val outXz = temp.newFolder("b3out2")
        val extXz = ArchiveCodec.extract(xzFile, outXz)
        assertEquals(1, extXz.size)
        assertEquals(src.readText(), extXz[0].file.readText(Charsets.UTF_8))

        // Single-file BZ2 stream -> extract
        val bzFile = File(temp.root, "doc.txt.bz2")
        BZip2CompressorOutputStream(bzFile.outputStream()).use { bz -> bz.write(src.readBytes()) }
        assertEquals(SourceFormat.BZ2, FormatDetector.detect(bzFile.readBytes(), "doc.txt.bz2").format)
        val outBz = temp.newFolder("b3out3")
        val extBz = ArchiveCodec.extract(bzFile, outBz)
        assertEquals(1, extBz.size)
        assertEquals(src.readText(), extBz[0].file.readText(Charsets.UTF_8))
    }

    @Test
    fun newPresetsHaveValidCompatibilityAndTargets() {
        assertTrue(TargetCatalog.all.size >= 102)
        assertTrue(TargetCatalog.isCompatible(TargetCatalog.byId("stl_obj")!!, SourceFormat.STL))
        assertFalse(TargetCatalog.isCompatible(TargetCatalog.byId("stl_obj")!!, SourceFormat.OBJ))
        assertTrue(TargetCatalog.isCompatible(TargetCatalog.byId("eml_zip")!!, SourceFormat.EML))
        assertTrue(TargetCatalog.isCompatible(TargetCatalog.byId("archive_extract")!!, SourceFormat.BZ2))
        assertTrue(TargetCatalog.isCompatible(TargetCatalog.byId("archive_extract")!!, SourceFormat.XZ))
        assertNotNull(TargetCatalog.byId("pdf_rotate"))
        assertNotNull(TargetCatalog.byId("audio_merge_mp3"))
    }
}
