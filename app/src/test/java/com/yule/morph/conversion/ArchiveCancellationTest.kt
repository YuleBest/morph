package com.yule.morph.conversion

import java.io.File
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveCancellationTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun zipExtractionAbortsWithCancellationExceptionWhenCancelledMidWay() {
        val dir = temp.newFolder("src")
        val files = (1..6).map { idx ->
            File(dir, "item_$idx.bin").apply { writeBytes(ByteArray(4096) { (it % 251).toByte() }) }
        }
        val zipFile = File(temp.root, "bundle.zip")
        ArchiveCodec.packZip(files.mapIndexed { idx, f -> "sub/item_${idx + 1}.bin" to f }, zipFile)

        var checks = 0
        try {
            ArchiveCodec.extract(
                archiveFile = zipFile,
                destDir = temp.newFolder("dest"),
                checkCancelled = {
                    checks++
                    if (checks >= 4) throw CancellationException("cancelled by test")
                }
            )
            fail("Expected CancellationException")
        } catch (ce: CancellationException) {
            assertTrue("Cancellation should happen early, checks=$checks", checks >= 4 && checks < 20)
        }
    }
}
