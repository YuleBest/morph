package com.yule.morph.conversion

import java.io.ByteArrayOutputStream

/**
 * ICNS container codec: stores PNG-compressed icon entries with big-endian lengths.
 */
object IcnsCodec {
    val ICON_SIZES: List<Int> = listOf(16, 32, 64, 128, 256, 512, 1024)

    private val sizeToType = mapOf(
        16 to "icp4",
        32 to "icp5",
        64 to "icp6",
        128 to "ic07",
        256 to "ic08",
        512 to "ic09",
        1024 to "ic10"
    )

    fun pack(pngImages: List<ByteArray>, sizes: List<Int> = ICON_SIZES): ByteArray {
        require(pngImages.isNotEmpty()) { "ICNS 至少需要一张图片" }
        require(pngImages.size == sizes.size) { "图片数量与尺寸数量不匹配" }

        val body = ByteArrayOutputStream()
        pngImages.forEachIndexed { index, png ->
            val type = sizeToType[sizes[index]] ?: "ic07"
            writeAscii(body, type)
            writeBe32(body, png.size + 8)
            body.write(png)
        }
        val bodyBytes = body.toByteArray()
        val out = ByteArrayOutputStream()
        writeAscii(out, "icns")
        writeBe32(out, bodyBytes.size + 8)
        out.write(bodyBytes)
        return out.toByteArray()
    }

    /** Extracts the largest embedded PNG block (modern ic07/ic08/ic09/ic10/icp* entries). */
    fun extractLargestPng(data: ByteArray): ByteArray? {
        if (data.size < 8 || !asciiAt(data, 0, "icns")) return null
        val totalLength = readBe32(data, 4)
        val limit = minOf(data.size, if (totalLength >= 8) totalLength else data.size)
        var offset = 8
        var best: ByteArray? = null
        while (offset + 8 <= limit) {
            val entryLength = readBe32(data, offset + 4)
            if (entryLength < 8 || offset + entryLength > limit) break
            val payloadOffset = offset + 8
            val payloadSize = entryLength - 8
            if (payloadSize > 24 && isPngSignature(data, payloadOffset)) {
                if (best == null || payloadSize > best!!.size) {
                    best = data.copyOfRange(payloadOffset, payloadOffset + payloadSize)
                }
            }
            offset += entryLength
        }
        return best
    }

    private fun isPngSignature(data: ByteArray, offset: Int): Boolean {
        val sig = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (i in sig.indices) {
            if ((data[offset + i].toInt() and 0xFF) != sig[i]) return false
        }
        return true
    }

    private fun asciiAt(data: ByteArray, offset: Int, value: String): Boolean {
        if (offset + value.length > data.size) return false
        for (i in value.indices) {
            if ((data[offset + i].toInt() and 0xFF) != value[i].code) return false
        }
        return true
    }

    private fun writeAscii(out: ByteArrayOutputStream, value: String) {
        for (c in value) out.write(c.code and 0xFF)
    }

    private fun writeBe32(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun readBe32(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
}
