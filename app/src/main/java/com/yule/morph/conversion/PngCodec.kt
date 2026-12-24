package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

object PngCodec {
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    fun encodeRgba(width: Int, height: Int, argb: IntArray): ByteArray {
        require(width > 0 && height > 0) { "PNG 尺寸必须为正数" }
        require(argb.size.toLong() == width.toLong() * height.toLong()) {
            "像素数组长度与图像尺寸不匹配"
        }

        val raw = ByteArrayOutputStream()
        for (y in 0 until height) {
            raw.write(0) // filter type: None
            val rowBase = y * width
            for (x in 0 until width) {
                val pixel = argb[rowBase + x]
                raw.write((pixel ushr 16) and 0xFF)
                raw.write((pixel ushr 8) and 0xFF)
                raw.write(pixel and 0xFF)
                raw.write((pixel ushr 24) and 0xFF)
            }
        }

        val compressed = ByteArrayOutputStream()
        DeflaterOutputStream(compressed).use { it.write(raw.toByteArray()) }

        val out = ByteArrayOutputStream()
        out.write(PNG_SIGNATURE)

        val ihdr = ByteArray(13)
        putU32(ihdr, 0, width)
        putU32(ihdr, 4, height)
        ihdr[8] = 8 // bit depth
        ihdr[9] = 6 // color type: RGBA
        ihdr[10] = 0 // compression
        ihdr[11] = 0 // filter
        ihdr[12] = 0 // interlace
        writeChunk(out, "IHDR", ihdr)
        writeChunk(out, "IDAT", compressed.toByteArray())
        writeChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        writeU32(out, data.size.toLong())
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        writeU32(out, crc.value)
    }

    private fun writeU32(out: ByteArrayOutputStream, value: Long) {
        out.write(((value ushr 24) and 0xFF).toInt())
        out.write(((value ushr 16) and 0xFF).toInt())
        out.write(((value ushr 8) and 0xFF).toInt())
        out.write((value and 0xFF).toInt())
    }

    private fun putU32(target: ByteArray, offset: Int, value: Int) {
        target[offset] = ((value ushr 24) and 0xFF).toByte()
        target[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 3] = (value and 0xFF).toByte()
    }
}
