package com.yule.morph.conversion

import com.yule.morph.job.PresetOptionsSpec
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.InflaterInputStream
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EncryptedZipTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** Independent PKWARE ZipCrypto byte-cipher check (does not call zip4j crypto code). */
    private class ZipCryptoCipher(password: ByteArray) {
        private var k0 = 0x12345678
        private var k1 = 0x23456789
        private var k2 = 0x34567890

        companion object {
            private val TAB = IntArray(256) { n ->
                var c = n
                repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else (c ushr 1) }
                c
            }

            private fun crcByte(crc: Int, b: Int): Int = (crc ushr 8) xor TAB[(crc xor b) and 0xFF]
        }

        init {
            password.forEach { update(it.toInt() and 0xFF) }
        }

        private fun update(b: Int) {
            k0 = crcByte(k0, b)
            k1 = (k1 + (k0 and 0xFF)) * 134775813 + 1
            k2 = crcByte(k2, (k1 ushr 24) and 0xFF)
        }

        fun decryptByte(c: Int): Int {
            val t = k2 or 2
            val plain = c xor (((t * (t xor 1)) ushr 8) and 0xFF)
            update(plain)
            return plain
        }
    }

    @Test
    fun packZipWithPasswordCreatesRealZipCryptoZipAndExtractsWithPassword() {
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

        // Independent spec-level verification: decrypt first entry via PKWARE ZipCrypto algorithm + zlib Inflater.
        val zf = net.lingala.zip4j.ZipFile(outZip, password.toCharArray())
        val firstHeader = zf.fileHeaders.first { it.fileName == "notes/a.txt" }
        val raw = outZip.readBytes()
        val off = firstHeader.offsetLocalHeader.toInt()
        assertEquals(0x04034B50, java.nio.ByteBuffer.wrap(raw, off, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int)
        val flags = java.nio.ByteBuffer.wrap(raw, off + 6, 2).order(java.nio.ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        assertTrue("General purpose flag bit 0 (encryption) must be set", flags and 0x1 != 0)
        val nameLen = java.nio.ByteBuffer.wrap(raw, off + 26, 2).order(java.nio.ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        val extraLen = java.nio.ByteBuffer.wrap(raw, off + 28, 2).order(java.nio.ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        val dataStart = off + 30 + nameLen + extraLen
        val compSize = firstHeader.compressedSize.toInt()
        val cipher = raw.copyOfRange(dataStart, dataStart + compSize)

        val dec = ZipCryptoCipher(password.toByteArray(StandardCharsets.UTF_8))
        val plainAll = ByteArray(cipher.size) { dec.decryptByte(cipher[it].toInt() and 0xFF).toByte() }
        val compressedData = plainAll.copyOfRange(12, plainAll.size) // skip 12-byte encryption header
        val inflated = InflaterInputStream(ByteArrayInputStream(compressedData), java.util.zip.Inflater(true)).readBytes()
        assertEquals("hello alpha", String(inflated, StandardCharsets.UTF_8))
        assertEquals(firstHeader.crc, CRC32().apply { update(inflated) }.value)

        // Full round-trip extraction through ArchiveCodec (zip4j)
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
        assertEquals(1, ArchiveCodec.extract(plainZip, File(temp.root, "plain_out")).size)

        val packZipPreset = TargetCatalog.byId("pack_zip")!!
        val res = PresetOptionsSpec.validate(
            packZipPreset,
            buildJsonObject { put("password", "abc123") }
        )
        assertEquals("abc123", res.options.archivePassword)
        assertTrue(res.errors.isEmpty())

        val pack7z = TargetCatalog.byId("pack_7z")!!
        val bad7z = PresetOptionsSpec.validate(
            pack7z,
            buildJsonObject { put("archivePassword", "abc123") }
        )
        assertTrue(bad7z.errors.any { it.contains("pack_zip") })
    }
}
