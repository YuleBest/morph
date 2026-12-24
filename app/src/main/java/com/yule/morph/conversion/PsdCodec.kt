package com.yule.morph.conversion

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.InflaterInputStream

data class PsdImage(val width: Int, val height: Int, val argb: IntArray)

object PsdCodec {
    private const val MAX_DIMENSION = 30000L
    private const val MAX_PIXELS = 100_000_000L

    fun parseComposite(bytes: ByteArray): PsdImage {
        val c = Cursor(bytes)
        val signature = c.readAscii(4)
        if (signature != "8BPS") throw IllegalArgumentException("不是有效的 PSD 文件（签名不匹配）")
        val version = c.readU16()
        if (version != 1) throw IllegalArgumentException("不支持的 PSD 版本：$version（仅支持标准 PSD）")
        c.skip(6) // reserved

        val channels = c.readU16()
        if (channels !in 1..16) throw IllegalArgumentException("PSD 通道数无效：$channels")
        val height = c.readU32()
        val width = c.readU32()
        if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            throw IllegalArgumentException("PSD 图像尺寸无效：${width}x${height}")
        }
        if (width * height > MAX_PIXELS) {
            throw IllegalArgumentException("PSD 图像过大：${width}x${height}")
        }
        val depth = c.readU16()
        if (depth != 8) throw IllegalArgumentException("仅支持 8 位深度的 PSD（当前 ${depth} 位）")
        val colorMode = c.readU16()
        if (colorMode != 3 && colorMode != 1) {
            throw IllegalArgumentException("不支持的 PSD 颜色模式：$colorMode（仅支持 RGB 和灰度）")
        }

        c.skip(c.readU32()) // color mode data
        c.skip(c.readU32()) // image resources
        c.skip(c.readU32()) // layer and mask info

        val compression = c.readU16()
        val w = width.toInt()
        val h = height.toInt()
        val pixels = w * h
        val grayscale = colorMode == 1 || channels == 1
        val needAlphaPlane = channels >= 4

        val needed = mutableSetOf<Int>()
        if (grayscale) {
            needed.add(0)
            if (needAlphaPlane) needed.add(3)
        } else {
            needed.add(0)
            if (channels >= 2) needed.add(1)
            if (channels >= 3) needed.add(2)
            if (needAlphaPlane) needed.add(3)
        }
        val planes = arrayOfNulls<ByteArray>(channels)

        when (compression) {
            0 -> readRawPlanes(c, channels, pixels, needed, planes)
            1 -> readRlePlanes(c, channels, w, h, needed, planes)
            2 -> readZipPlanes(c, channels, pixels, needed, planes)
            else -> throw IllegalArgumentException("不支持的 PSD 压缩方式：$compression")
        }

        val rPlane = planes[0] ?: throw IOException("PSD 缺少颜色通道")
        val gPlane = if (channels >= 2) planes.getOrNull(1) else null
        val bPlane = if (channels >= 3) planes.getOrNull(2) else null
        val aPlane = if (needAlphaPlane) planes.getOrNull(3) else null

        val argb = IntArray(pixels)
        for (i in 0 until pixels) {
            val r: Int
            val g: Int
            val b: Int
            if (grayscale) {
                val gray = rPlane[i].toInt() and 0xFF
                r = gray
                g = gray
                b = gray
            } else {
                r = rPlane[i].toInt() and 0xFF
                g = if (gPlane != null) gPlane[i].toInt() and 0xFF else 0
                b = if (bPlane != null) bPlane[i].toInt() and 0xFF else 0
            }
            val a = if (aPlane != null) aPlane[i].toInt() and 0xFF else 255
            argb[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return PsdImage(w, h, argb)
    }

    private fun readRawPlanes(
        c: Cursor,
        channels: Int,
        pixels: Int,
        needed: Set<Int>,
        planes: Array<ByteArray?>
    ) {
        for (ch in 0 until channels) {
            if (ch in needed) {
                val plane = ByteArray(pixels)
                c.readInto(plane)
                planes[ch] = plane
            } else {
                c.skip(pixels.toLong())
            }
        }
    }

    private fun readRlePlanes(
        c: Cursor,
        channels: Int,
        width: Int,
        height: Int,
        needed: Set<Int>,
        planes: Array<ByteArray?>
    ) {
        val rowCounts = IntArray(channels * height)
        for (i in rowCounts.indices) rowCounts[i] = c.readU16()
        for (ch in 0 until channels) {
            val plane = if (ch in needed) ByteArray(width * height) else null
            for (y in 0 until height) {
                val rowLength = rowCounts[ch * height + y]
                val rowBytes = ByteArray(rowLength)
                c.readInto(rowBytes)
                if (plane != null) {
                    val row = decodePackBitsRow(rowBytes, width)
                    System.arraycopy(row, 0, plane, y * width, width)
                }
            }
            if (plane != null) planes[ch] = plane
        }
    }

    private fun readZipPlanes(
        c: Cursor,
        channels: Int,
        pixels: Int,
        needed: Set<Int>,
        planes: Array<ByteArray?>
    ) {
        val remaining = c.remainingBytes()
        val inflater = InflaterInputStream(ByteArrayInputStream(c.bytes, c.pos, remaining))
        inflater.use { input ->
            for (ch in 0 until channels) {
                if (ch in needed) {
                    val plane = ByteArray(pixels)
                    readFully(input, plane, pixels)
                    planes[ch] = plane
                } else {
                    val buf = ByteArray(minOf(8192, maxOf(1, pixels)))
                    var left = pixels
                    while (left > 0) {
                        val toRead = minOf(buf.size, left)
                        readFully(input, buf, toRead)
                        left -= toRead
                    }
                }
            }
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val n = input.read(buffer, offset, length - offset)
            if (n < 0) throw IOException("PSD 压缩数据不完整")
            offset += n
        }
    }

    private fun decodePackBitsRow(row: ByteArray, width: Int): ByteArray {
        val input = ByteArrayInputStream(row)
        val out = ByteArray(width)
        var outPos = 0
        while (outPos < width) {
            val b = input.read()
            if (b < 0) throw IOException("PSD RLE 行数据不足")
            if (b <= 127) {
                val count = b + 1
                if (outPos + count > width) throw IOException("PSD RLE 行数据溢出")
                for (i in 0 until count) {
                    val v = input.read()
                    if (v < 0) throw IOException("PSD RLE 行数据不足")
                    out[outPos++] = v.toByte()
                }
            } else if (b == 128) {
                // no-op
            } else {
                val count = 257 - b
                if (outPos + count > width) throw IOException("PSD RLE 行数据溢出")
                val v = input.read()
                if (v < 0) throw IOException("PSD RLE 行数据不足")
                for (i in 0 until count) {
                    out[outPos++] = v.toByte()
                }
            }
        }
        return out
    }

    private class Cursor(val bytes: ByteArray) {
        var pos = 0

        fun remainingBytes(): Int = bytes.size - pos

        private fun ensure(n: Int) {
            if (n < 0 || n > bytes.size - pos) throw IOException("PSD 数据不完整")
        }

        fun readU8(): Int {
            ensure(1)
            return bytes[pos++].toInt() and 0xFF
        }

        fun readU16(): Int = (readU8() shl 8) or readU8()

        fun readU32(): Long = (readU16().toLong() shl 16) or readU16().toLong()

        fun readAscii(n: Int): String {
            ensure(n)
            val s = String(bytes, pos, n, Charsets.US_ASCII)
            pos += n
            return s
        }

        fun skip(n: Long) {
            if (n < 0 || n > (bytes.size - pos).toLong()) throw IOException("PSD 数据不完整")
            pos += n.toInt()
        }

        fun readInto(target: ByteArray) {
            ensure(target.size)
            System.arraycopy(bytes, pos, target, 0, target.size)
            pos += target.size
        }
    }
}
