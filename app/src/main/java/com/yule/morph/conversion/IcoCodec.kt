package com.yule.morph.conversion

import java.io.ByteArrayOutputStream

/**
 * Packs PNG-encoded images into a Windows ICO container (PNG-in-ICO format, supported by Windows Vista+).
 * Width/height entries of 256 are stored as 0 in the directory record per the ICO specification.
 */
object IcoCodec {
    fun pack(pngImages: List<ByteArray>, sizes: List<Int>): ByteArray {
        require(sizes.isNotEmpty()) { "ICO must contain at least one image" }
        require(sizes.size == pngImages.size) { "Sizes and images count must match" }
        require(sizes.all { it in 1..256 }) { "ICO sizes must be in 1..256" }

        val out = ByteArrayOutputStream()
        writeLe16(out, 0) // reserved
        writeLe16(out, 1) // type = icon
        writeLe16(out, sizes.size)

        var offset = 6 + 16 * sizes.size
        sizes.forEachIndexed { index, size ->
            val png = pngImages[index]
            out.write(if (size == 256) 0 else size)
            out.write(if (size == 256) 0 else size)
            out.write(0) // palette color count (0 for truecolor)
            out.write(0) // reserved
            writeLe16(out, 1) // color planes
            writeLe16(out, 32) // bits per pixel
            writeLe32(out, png.size)
            writeLe32(out, offset)
            offset += png.size
        }

        pngImages.forEach { out.write(it) }
        return out.toByteArray()
    }

    fun readDirectoryEntry(data: ByteArray, index: Int): IntArray {
        val base = 6 + index * 16
        return intArrayOf(
            data[base].toInt() and 0xFF,
            data[base + 1].toInt() and 0xFF,
            readLe32(data, base + 8),
            readLe32(data, base + 12)
        )
    }

    private fun writeLe16(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    private fun writeLe32(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }

    private fun readLe32(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
}
