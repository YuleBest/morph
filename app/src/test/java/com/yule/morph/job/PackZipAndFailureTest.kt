package com.yule.morph.job

import com.yule.morph.conversion.ArchiveCodec
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackZipAndFailureTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun packZipUsesJdkWriterAndProducesValidUtf8Zip() {
        val srcDir = tmp.newFolder("src")
        val f1 = File(srcDir, "图片 a.png").apply { writeBytes(ByteArray(512) { (it % 251).toByte() }) }
        val f2 = File(srcDir, "文档.txt").apply { writeText("你好 Morph", Charsets.UTF_8) }
        val outZip = File(tmp.root, "out.zip")

        ArchiveCodec.packZip(listOf("dir/" + f1.name to f1, f2.name to f2, f2.name to f2), outZip, level = 6)
        assertTrue(outZip.length() > 0)

        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(outZip.inputStream()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                entries[e.name] = zin.readBytes()
                e = zin.nextEntry
            }
        }
        assertEquals(3, entries.size)
        assertTrue(entries.keys.any { it.contains("图片 a.png") })
        assertTrue(entries.keys.contains("文档.txt"))
        val textEntry = entries.entries.first { it.key.startsWith("文档") && entries.keys.count { k -> k.startsWith("文档") } == 2 }
        assertEquals("你好 Morph", textEntry.value.toString(Charsets.UTF_8))
    }

    @Test
    fun describeRootFailureUnwrapsInitializerErrorChain() {
        val err = ExceptionInInitializerError(IllegalStateException("zip codec factory missing"))
        val msg = err.describeRootFailure()
        assertTrue(msg.contains("zip codec factory missing"))
        assertTrue(msg.length < 500)
    }
}
