package com.yule.morph.conversion

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Minimal unencrypted PalmDOC MOBI text extractor (uncompressed or PalmDOC LZ77 text records).
 * Does not support Huff/CDIC compression or DRM.
 */
object MobiLiteReader {
    private const val MAX_TEXT_BYTES = 256L * 1024L * 1024L

    fun extractText(bytes: ByteArray): String {
        require(bytes.size >= 78) { "MOBI 文件太小，不是有效的 PalmDB/MOBI 文件" }
        val numRecords = u16be(bytes, 76)
        require(numRecords >= 2) { "MOBI 记录数不足" }

        val offsets = IntArray(numRecords)
        for (i in 0 until numRecords) {
            val pos = 78 + i * 8
            val offLong = u32be(bytes, pos)
            require(offLong in 0 until bytes.size.toLong() + 1) { "MOBI 记录偏移越界" }
            offsets[i] = offLong.toInt()
        }

        val rec0Start = offsets[0]
        val rec0End = offsets.getOrNull(1)?.takeIf { it >= rec0Start } ?: throw IllegalArgumentException("MOBI 首记录损坏")
        val rec0 = bytes.copyOfRange(rec0Start, minOf(rec0End, bytes.size))
        require(rec0.size >= 16) { "MOBI 记录 0 头部不完整" }

        val compression = u16be(rec0, 0)
        val textLength = u32be(rec0, 4)
        if (textLength > MAX_TEXT_BYTES || textLength <= 0L) {
            throw IllegalArgumentException("MOBI 文本长度无效或过大")
        }
        val textRecordCount = u16be(rec0, 8).coerceAtLeast(1)
        val encryption = u16be(rec0, 12)
        require(encryption == 0) { "该 MOBI 带 DRM 或加密保护，不支持转换" }
        when (compression) {
            17480 -> throw IllegalArgumentException("该 MOBI 使用 Huff/CDIC 高级压缩，暂不支持（支持未压缩与 PalmDOC 文本）")
            1, 2 -> Unit
            else -> throw IllegalArgumentException("不支持的 MOBI 压缩类型：$compression")
        }

        val encodingCode = if (rec0.size >= 32 && asciiAt(rec0, 16, "MOBI")) u32be(rec0, 28) else 65001L
        val out = DynamicByteBuffer()
        val lastTextIdx = minOf(textRecordCount.toInt(), numRecords - 1)
        var written = 0L

        for (idx in 1..lastTextIdx) {
            val start = offsets[idx]
            val end = if (idx + 1 < numRecords) maxOf(start, offsets[idx + 1]) else bytes.size
            if (start !in 0 until bytes.size || end !in start..bytes.size) break
            val rawChunk = bytes.copyOfRange(start, end)
            val decodedChunk = if (compression == 2) palmDocUnpack(rawChunk) else rawChunk
            val remaining = (textLength - written).toInt()
            if (remaining <= 0) break
            val toWrite = minOf(decodedChunk.size, remaining)
            out.writeBytes(decodedChunk, 0, toWrite)
            written += toWrite
            if (written >= textLength) break
        }

        val textBytes = out.toByteArray().let { arr ->
            var end = arr.size
            while (end > 0 && arr[end - 1] == 0.toByte()) end--
            arr.copyOf(end)
        }
        val rawText = when (encodingCode) {
            65001L -> String(textBytes, StandardCharsets.UTF_8)
            1252L -> String(textBytes, Charset.forName("windows-1252"))
            else -> FormatDetector.decodeTextWithFallback(textBytes)
        }.trim()

        val cleaned = if (rawText.contains('<') && rawText.contains('>')) {
            MarkupDataCodec.htmlToPlainText(rawText)
        } else {
            rawText.replace(Regex("\n{3,}"), "\n\n")
        }.trim()

        require(cleaned.isNotEmpty()) { "未能从该 MOBI 中提取到可读文本" }
        return "$cleaned\n"
    }

    /**
     * Exact PalmDOC LZ77 unpack (reference semantics verified against KindleUnpack):
     *  - 0x01..0x08: copy the next N literal bytes
     *  - 0x09..0x7F: literal byte
     *  - 0xC0..0xFF: space (0x20) followed by (byte XOR 0x80)
     *  - 0x80..0xBF + next byte: 11-bit back-distance m and 3-bit length (m -> (code>>3)&0x7ff, n -> (code&7)+3)
     */
    internal fun palmDocUnpack(input: ByteArray): ByteArray {
        val out = DynamicByteBuffer()
        var p = 0
        while (p < input.size) {
            val c = input[p].toInt() and 0xFF
            p++
            when {
                c in 1..8 -> {
                    if (p + c > input.size) break
                    out.writeBytes(input, p, c)
                    p += c
                }
                c < 128 -> out.writeByte(c)
                c >= 192 -> {
                    out.writeByte(0x20)
                    out.writeByte(c xor 0x80)
                }
                else -> {
                    if (p >= input.size) break
                    val code = (c shl 8) or (input[p].toInt() and 0xFF)
                    p++
                    val m = (code ushr 3) and 0x7FF
                    val n = (code and 7) + 3
                    if (m <= 0 || m > out.size) {
                        throw IllegalArgumentException("PalmDOC 压缩流回引偏移损坏")
                    }
                    for (i in 0 until n) {
                        out.writeByte(out.byteAtDistance(m).toInt() and 0xFF)
                    }
                }
            }
        }
        return out.toByteArray()
    }

    private class DynamicByteBuffer {

        private var data = ByteArray(16 * 1024)
        var size: Int = 0
            private set

        fun writeByte(value: Int) {
            ensureCapacity(size + 1)
            data[size++] = value.toByte()
        }

        fun writeBytes(src: ByteArray, offset: Int, count: Int) {
            ensureCapacity(size + count)
            src.copyInto(data, size, offset, offset + count)
            size += count
        }

        fun byteAtDistance(distance: Int): Byte = data[size - distance]

        fun toByteArray(): ByteArray = data.copyOf(size)

        private fun ensureCapacity(target: Int) {
            if (target <= data.size) return
            var newCap = data.size * 2
            while (newCap < target) newCap *= 2
            data = data.copyOf(newCap)
        }
    }

    private fun u16be(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun u32be(bytes: ByteArray, offset: Int): Long {
        if (offset + 4 > bytes.size) return 0L
        return ((bytes[offset].toInt() and 0xFF).toLong() shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF).toLong() shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF).toLong() shl 8) or
            (bytes[offset + 3].toInt().toLong() and 0xFFL)
    }

    private fun asciiAt(bytes: ByteArray, offset: Int, text: String): Boolean {
        if (offset + text.length > bytes.size) return false
        for (i in text.indices) {
            if ((bytes[offset + i].toInt() and 0xFF) != text[i].code) return false
        }
        return true
    }
}
