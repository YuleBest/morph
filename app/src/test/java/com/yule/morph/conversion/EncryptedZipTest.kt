package com.yule.morph.conversion

import com.yule.morph.job.PresetOptionsSpec
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile as JdkZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EncryptedZipTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun packZipWithPasswordCreatesEncryptedZipReadableByJdkAndExtractsWithPassword() {
        val f1 = temp.newFile("a.txt").apply { writeText("hello alpha", Charsets.UTF_8) }
        val f2 = temp.newFile("b.txt").apply { writeText("第二段内容", Charsets.UTF_8) }
        val outZip = File(temp.root, "enc.zip")
        val password = "s3cr3tPass"

        ArchiveCodec.packZip(
            listOf("notes/a.txt" to f1, "b.txt" to f2),
            outZip,
            password = password
        )

        assertTrue("Output ZIP must be marked encrypted", net.lingala.zip4j.ZipFile(outZip).isEncrypted)

        // Standard JDK ZipFile supports traditional ZipCrypto encryption and should decrypt it directly.
        JdkZipFile(outZip).use { jdk ->
            val entries = jdk.entries().toList()
            assertEquals(2, entries.size)
            assertTrue(entries.map { it.name }.containsAll(listOf("notes/a.txt", "b.txt")))
            val aEntry = jdk.getEntry("notes/a.txt")
            val text = jdk.getInputStream(aEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            assertEquals("hello alpha", text)
        }

        // Extract with correct password restores original contents
        val dest = File(temp.root, "out_ok").apply { mkdirs() }
        val extracted = ArchiveCodec.extract(outZip, dest, password = password)
        assertEquals(2, extracted.size)
        val contents = extracted.associate { it.originalRelativeName to it.file.readText(Charsets.UTF_8) }
        assertEquals("hello alpha", contents["notes/a.txt"])
        assertEquals("第二段内容", contents["b.txt"])
    }

    @Test
    fun encryptedZipRejectsMissingOrWrongPasswordClearly() {
        val f1 = temp.newFile("data.txt").apply { writeText("classified") }
        val outZip = File(temp.root, "enc2.zip")
        ArchiveCodec.packZip(listOf("data.txt" to f1), outZip, password = "correct-pw")

        try {
            ArchiveCodec.extract(outZip, File(temp.root, "no_pw"), password = null)
            fail("Expected exception when extracting encrypted ZIP without password")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("密码"))
        }

        try {
            ArchiveCodec.extract(outZip, File(temp.root, "bad_pw"), password = "wrong-pw")
            fail("Expected exception for wrong password")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().isNotBlank())
        }
    }

    @Test
    fun unencryptedZipUnchangedAndPresetOptionMapsPasswordAliasAndRejects7zPassword() {
        val f1 = temp.newFile("plain.txt").apply { writeText("plain") }
        val plainZip = File(temp.root, "plain.zip")
        ArchiveCodec.packZip(listOf("plain.txt" to f1), plainZip)
        assertTrue(!net.lingala.zip4j.ZipFile(plainZip).isEncrypted)
        JdkZipFile(plainZip).use { assertEquals(1, it.entries().toList().size) }

        val packZipPreset = TargetCatalog.byId("pack_zip")!!
        val res = PresetOptionsSpec.validate(
            packZipPreset,
            kotlinx.serialization.json.buildJsonObject { kotlinx.serialization.json.put("password", "abc123") }
        )
        assertEquals("abc123", res.options.archivePassword)
        assertTrue(res.errors.isEmpty())

        val pack7z = TargetCatalog.byId("pack_7z")!!
        val bad7z = PresetOptionsSpec.validate(
            pack7z,
            kotlinx.serialization.json.buildJsonObject { kotlinx.serialization.json.put("archivePassword", "abc123") }
        )
        assertTrue(bad7z.errors.any { it.contains("pack_zip") })
    }
}
