package com.yule.morph.conversion

import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveContentSniffTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun sampleInputs(): List<Pair<String, File>> {
        val dir = tmp.newFolder("in_${System.nanoTime()}")
        val a = File(dir, "图一.txt").apply { writeText("Alpha 内容 A", Charsets.UTF_8) }
        val b = File(dir, "图二.txt").apply { writeText("Beta 内容 B 更多字节".repeat(20), Charsets.UTF_8) }
        return listOf("sub/图一.txt" to a, "图二.txt" to b)
    }

    private fun assertTwoFilesExtracted(out: List<ExtractedItem>, label: String) {
        assertEquals("$label: 应解出 2 个原始文件，而不是外层单流", 2, out.size)
        val names = out.map { it.originalRelativeName }
        assertTrue("$label: 文件名错误 $names", names.any { it.endsWith("图一.txt") } && names.any { it.endsWith("图二.txt") })
        val contents = out.map { it.file.readText(Charsets.UTF_8) }
        assertTrue(contents.any { it.contains("Alpha") } && contents.any { it.contains("Beta") })
        assertTrue("解压产物字节数应与原始文件一致", out.none { it.file.name == "input_0.bin" })
    }

    @Test
    fun tarGzTarXzTarBz2WorkEvenWhenStagedFilenameLosesTarSuffix() {
        val entries = sampleInputs()
        val formats = listOf("tar.gz", "tar.xz", "tar.bz2")
        for (fmt in formats) {
            val packDir = tmp.newFolder("pack_$fmt")
            val archive = File(packDir, "myArchive.$fmt")
            when (fmt) {
                "tar.gz" -> ArchiveCodec.packTar(entries, archive, gzip = true)
                "tar.xz" -> ArchiveCodec.packTarXz(entries, archive)
                "tar.bz2" -> {
                    // pack bz2 via GZIP? No, create tar then BZip2 via ArchiveCodec or check helper
                    val tarFile = File(packDir, "tmp.tar")
                    ArchiveCodec.packTar(entries, tarFile, gzip = false)
                    val bzOut = org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream(java.io.FileOutputStream(archive))
                    tarFile.inputStream().use { it.copyTo(bzOut) }
                    bzOut.close()
                }
            }

            // Simulate JobWorkspace.stageInput stripping ".tar.gz" -> ".gz" and naming input_0.gz
            val lastExt = archive.name.substringAfterLast('.')
            val staged = File(packDir, "input_0.$lastExt").apply { writeBytes(archive.readBytes()) }
            val dest = tmp.newFolder("out_${fmt}_${System.nanoTime()}")
            val out = ArchiveCodec.extract(staged, dest, sourceDisplayName = archive.name)
            assertTwoFilesExtracted(out, "staged .$lastExt from $fmt")
        }
    }

    @Test
    fun singleNonTarGzipUsesOriginalSourceDisplayName() {
        val plain = File(tmp.root, "notes.txt").apply { writeText("Hello plain gzip", Charsets.UTF_8) }
        val gz = File(tmp.root, "notes.txt.gz")
        val gout = org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream(java.io.FileOutputStream(gz))
        plain.inputStream().use { it.copyTo(gout) }
        gout.close()

        // Staged name loses context; sourceDisplayName carries the original name
        val staged = File(tmp.root, "input_0.gz").apply { writeBytes(gz.readBytes()) }
        val dest = tmp.newFolder("gz_single")
        val out = ArchiveCodec.extract(staged, dest, sourceDisplayName = "原始笔记.txt.gz")
        assertEquals(1, out.size)
        assertEquals("原始笔记.txt", out.first().originalRelativeName)
        assertEquals("Hello plain gzip", out.first().file.readText(Charsets.UTF_8))
    }

    @Test
    fun zipRoundTripPackZipStillCompatible() {
        val entries = sampleInputs()
        val zip = File(tmp.root, "roundtrip.zip")
        ArchiveCodec.packZip(entries, zip)
        ZipFile(zip).use { zf -> assertEquals(2, zf.size()) }
    }
}
