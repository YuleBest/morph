package com.yule.morph.conversion

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveCodecTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun zipSevenZAndTarRoundTripPreserveContent() {
        val srcDir = temp.newFolder("src")
        val f1 = File(srcDir, "a.txt").apply { writeText("Hello 中文\n", Charsets.UTF_8) }
        val f2 = File(srcDir, "b.bin").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5, 0, -1)) }
        val pairs = listOf("dir/a.txt" to f1, "dir/sub/b.bin" to f2)

        for (format in ArchivePackFormat.entries) {
            val out = File(temp.root, "packed_${format.name}.${format.extension}")
            when (format) {
                ArchivePackFormat.ZIP -> ArchiveCodec.packZip(pairs, out)
                ArchivePackFormat.SEVEN_Z -> ArchiveCodec.packSevenZ(pairs, out)
                ArchivePackFormat.TAR -> ArchiveCodec.packTar(pairs, out, gzip = false)
                ArchivePackFormat.TAR_GZ -> ArchiveCodec.packTar(pairs, out, gzip = true)
                ArchivePackFormat.TAR_XZ -> ArchiveCodec.packTarXz(pairs, out)
            }
            assertTrue("$format output should exist", out.length() > 0)
            val destDir = temp.newFolder("extract_${format.name}")
            val items = ArchiveCodec.extract(out, destDir)
            assertEquals("format=$format items=$items", 2, items.size)
            val byName = items.associateBy { it.originalRelativeName }
            assertTrue("format=$format missing a.txt, keys=${byName.keys}", byName.containsKey("dir/a.txt"))
            assertTrue("format=$format missing sub/b.bin, keys=${byName.keys}", byName.containsKey("dir/sub/b.bin"))
            assertEquals("Hello 中文\n", byName.getValue("dir/a.txt").file.readText(Charsets.UTF_8))
            assertTrue(byName.getValue("dir/sub/b.bin").file.readBytes().contentEquals(f2.readBytes()))
        }
    }

    @Test
    fun singleGzDecompressesToInnerFileName() {
        val gz = File(temp.root, "note.txt.gz")
        val inner = File(temp.root, "note_source.txt").apply { writeText("gz payload") }
        java.io.FileOutputStream(gz).use { fos ->
            org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream(fos).use { it.write(inner.readBytes()) }
        }
        val dest = temp.newFolder("gz_out")
        val items = ArchiveCodec.extract(gz, dest)
        assertEquals(1, items.size)
        assertEquals("note.txt", items[0].originalRelativeName)
        assertEquals("gz payload", items[0].file.readText())
    }

    @Test
    fun zipSlipEntriesAreContainedInsideDestination() {
        val zipFile = File(temp.root, "evil.zip")
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("../../outside.txt"))
            zip.write("evil".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("/abs/path/ok.txt"))
            zip.write("ok".toByteArray())
            zip.closeEntry()
        }
        val dest = temp.newFolder("safe_dest")
        val items = ArchiveCodec.extract(zipFile, dest)
        assertEquals(2, items.size)
        for (item in items) {
            assertTrue(item.file.canonicalPath.startsWith(dest.canonicalPath + File.separator))
            assertTrue(item.file.isFile)
        }
        // Nothing escaped next to dest folder
        assertTrue(!File(dest.parentFile, "outside.txt").exists())
    }

    @Test
    fun dedupAndNaturalSortWork() {
        assertEquals(listOf("a.txt", "a (1).txt", "a (2).txt"), ArchiveCodec.dedupEntryNames(listOf("a.txt", "./a.txt", "a.txt")))
        val sorted = listOf("page10.jpg", "page2.jpg", "page1.jpg").sortedWith { a, b -> ArchiveCodec.naturalCompare(a, b) }
        assertEquals(listOf("page1.jpg", "page2.jpg", "page10.jpg"), sorted)
    }
}
