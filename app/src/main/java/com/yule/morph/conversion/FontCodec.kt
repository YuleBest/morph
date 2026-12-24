package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * WOFF 1.0 <-> SFNT (TTF/OTF) converter implemented per W3C WOFF 1.0 Recommendation:
 * - Header: 44 bytes big-endian; reserved = 0; meta/priv offsets = 0.
 * - TableDirectoryEntry: fixed 20 bytes each: UInt32 tag (4-char ASCII), UInt32 offset,
 *   UInt32 compLength, UInt32 origLength, UInt32 origChecksum. NO tagIndex table (that's WOFF2).
 * - Directory entries sorted by ascending unsigned tag value; font data tables stored 4-byte aligned
 *   in the original input order with compLength <= origLength (zlib compressed only when smaller).
 */
object FontCodec {
    private const val WOFF_HEADER_SIZE = 44
    private const val WOFF_ENTRY_SIZE = 20
    private const val WOFF_SIGNATURE = "wOFF"
    private const val MAX_TABLES = 1024
    private const val MAX_FONT_BYTES = 512L * 1024L * 1024L

    private data class SfntRecord(
        val tag: String,
        val checkSum: Long,
        val data: ByteArray
    )

    private data class WoffOutEntry(
        val tag: String,
        val dataOffset: Int,
        val compLength: Int,
        val origLength: Int,
        val origCheckSum: Long
    )

    fun ttfToWoff(ttf: ByteArray): ByteArray {
        if (ttf.size.toLong() > MAX_FONT_BYTES) throw IOException("字体文件过大")
        val (flavor, records) = parseSfnt(ttf)
        val numTables = records.size

        // Compress in original table order so font data blocks keep input order (spec Section 6).
        val storedData = records.map { rec ->
            val compressed = compress(rec.data)
            if (compressed.size < rec.data.size) compressed else rec.data
        }
        var dataCursor = WOFF_HEADER_SIZE + WOFF_ENTRY_SIZE * numTables
        val dataOffsets = IntArray(numTables)
        for (i in storedData.indices) {
            dataOffsets[i] = dataCursor
            dataCursor += align4(storedData[i].size)
        }
        val totalLength = dataCursor
        val totalSfntSize = 12 + 16 * numTables + records.sumOf { align4(it.data.size) }

        var majorVersion = 1
        var minorVersion = 0
        val head = records.firstOrNull { it.tag == "head" }?.data
        if (head != null && head.size >= 8) {
            val revision = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN).getInt(4)
            majorVersion = (revision ushr 16) and 0xFFFF
            minorVersion = revision and 0xFFFF
        }

        // Directory entries sorted ascending by unsigned tag order, keeping original data offsets.
        val orderByTag = records.indices.sortedWith { a, b -> compareTags(records[a].tag, records[b].tag) }
        val out = ByteArray(totalLength)
        WOFF_SIGNATURE.toByteArray(Charsets.ISO_8859_1).copyInto(out, 0)
        val bb = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(4, flavor)
        bb.putInt(8, totalLength)
        bb.putShort(12, numTables.toShort())
        bb.putShort(14, 0)
        bb.putInt(16, totalSfntSize)
        bb.putShort(20, majorVersion.toShort())
        bb.putShort(22, minorVersion.toShort())
        // metaOffset/metaLength/metaOrigLength/privOffset/privLength default to 0 in zero-initialized array

        for ((dirIdx, srcIdx) in orderByTag.withIndex()) {
            val rec = records[srcIdx]
            val entryPos = WOFF_HEADER_SIZE + dirIdx * WOFF_ENTRY_SIZE
            val tagBytes = rec.tag.toByteArray(Charsets.ISO_8859_1)
            require(tagBytes.size == 4) { "非法 SFNT 标签：${rec.tag}" }
            tagBytes.copyInto(out, entryPos)
            bb.putInt(entryPos + 4, dataOffsets[srcIdx])
            bb.putInt(entryPos + 8, storedData[srcIdx].size)
            bb.putInt(entryPos + 12, rec.data.size)
            bb.putInt(entryPos + 16, rec.checkSum.toInt())
            storedData[srcIdx].copyInto(out, dataOffsets[srcIdx])
        }
        return out
    }

    fun woffToTtf(woff: ByteArray): ByteArray {
        if (woff.size < WOFF_HEADER_SIZE) throw IOException("WOFF 文件头长度不足")
        if (String(woff, 0, 4, Charsets.ISO_8859_1) != WOFF_SIGNATURE) {
            throw IOException("不是有效的 WOFF 文件（缺少 wOFF 签名）")
        }
        val bb = ByteBuffer.wrap(woff).order(ByteOrder.BIG_ENDIAN)
        val flavor = bb.getInt(4)
        val numTables = bb.getShort(12).toInt() and 0xFFFF
        val reserved = bb.getShort(14).toInt() and 0xFFFF
        if (numTables !in 1..MAX_TABLES) throw IOException("WOFF 表数量异常：$numTables")
        if (reserved != 0) throw IOException("WOFF reserved 字段非 0，文件格式不合规")
        if (WOFF_HEADER_SIZE + WOFF_ENTRY_SIZE * numTables > woff.size) throw IOException("WOFF 目录被截断")

        val dataStartMin = WOFF_HEADER_SIZE + WOFF_ENTRY_SIZE * numTables
        val records = ArrayList<SfntRecord>(numTables)
        for (i in 0 until numTables) {
            val p = WOFF_HEADER_SIZE + i * WOFF_ENTRY_SIZE
            val tag = String(woff, p, 4, Charsets.ISO_8859_1)
            val offset = bb.getInt(p + 4).toLong() and 0xFFFFFFFFL
            val compLength = bb.getInt(p + 8).toLong() and 0xFFFFFFFFL
            val origLength = bb.getInt(p + 12).toLong() and 0xFFFFFFFFL
            val origCheckSum = bb.getInt(p + 16).toLong() and 0xFFFFFFFFL
            if (origLength > 128L * 1024L * 1024L) throw IOException("WOFF 表 '$tag' 过大")
            if (offset < dataStartMin || offset + compLength > woff.size.toLong()) {
                throw IOException("WOFF 表 '$tag' 数据范围越界")
            }
            if (compLength > origLength) throw IOException("WOFF 表 '$tag' 压缩长度大于原始长度，文件损坏")
            val data = if (compLength < origLength) {
                inflateTable(woff, offset.toInt(), compLength.toInt(), origLength.toInt(), tag)
            } else {
                woff.copyOfRange(offset.toInt(), (offset + compLength).toInt())
            }
            records.add(SfntRecord(tag, origCheckSum, data))
        }

        val sorted = records.sortedWith { a, b -> compareTags(a.tag, b.tag) }
        val n = sorted.size
        val entrySelector = 31 - Integer.numberOfLeadingZeros(n)
        val searchRange = (1 shl entrySelector) * 16
        val rangeShift = n * 16 - searchRange

        var cursor = 12 + 16 * n
        val offsets = IntArray(n)
        for (i in 0 until n) {
            offsets[i] = cursor
            cursor += align4(sorted[i].data.size)
        }
        val out = ByteArray(cursor)
        val obb = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        obb.putInt(0, flavor)
        obb.putShort(4, n.toShort())
        obb.putShort(6, searchRange.toShort())
        obb.putShort(8, entrySelector.toShort())
        obb.putShort(10, rangeShift.toShort())

        var headIndex = -1
        for (i in 0 until n) {
            val rec = sorted[i]
            if (rec.tag == "head") headIndex = i
            val checksum = tableChecksum(rec.data, zeroHeadAdjustment = rec.tag == "head")
            rec.tag.toByteArray(Charsets.ISO_8859_1).copyInto(out, 12 + i * 16)
            obb.putInt(12 + i * 16 + 4, checksum.toInt())
            obb.putInt(12 + i * 16 + 8, offsets[i])
            obb.putInt(12 + i * 16 + 12, rec.data.size)
            rec.data.copyInto(out, offsets[i])
        }

        if (headIndex >= 0 && sorted[headIndex].data.size >= 12) {
            val headOffset = offsets[headIndex]
            out[headOffset + 8] = 0
            out[headOffset + 9] = 0
            out[headOffset + 10] = 0
            out[headOffset + 11] = 0
            val totalChecksum = tableChecksum(out, false)
            val adjustment = ((0xB1B0AFBAL - totalChecksum) and 0xFFFFFFFFL).toInt()
            obb.putInt(headOffset + 8, adjustment)
        }
        return out
    }

    private fun parseSfnt(bytes: ByteArray): Pair<Int, List<SfntRecord>> {
        if (bytes.size < 12) throw IOException("SFNT 字体头长度不足")
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val flavor = bb.getInt(0)
        val numTables = bb.getShort(4).toInt() and 0xFFFF
        if (numTables !in 1..MAX_TABLES) throw IOException("SFNT 表数量异常：$numTables")
        if (12L + numTables * 16L > bytes.size.toLong()) throw IOException("SFNT 目录被截断")
        val records = ArrayList<SfntRecord>(numTables)
        for (i in 0 until numTables) {
            val base = 12 + i * 16
            val tag = String(bytes, base, 4, Charsets.ISO_8859_1)
            val checkSum = bb.getInt(base + 4).toLong() and 0xFFFFFFFFL
            val offset = bb.getInt(base + 8).toLong() and 0xFFFFFFFFL
            val length = bb.getInt(base + 12).toLong() and 0xFFFFFFFFL
            if (offset + length > bytes.size.toLong()) throw IOException("SFNT 表 '$tag' 越界")
            records.add(SfntRecord(tag, checkSum, bytes.copyOfRange(offset.toInt(), (offset + length).toInt())))
        }
        return flavor to records
    }

    private fun compress(data: ByteArray): ByteArray {
        if (data.isEmpty()) return data
        val deflater = Deflater(6)
        try {
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream(data.size)
            val buffer = ByteArray(4096)
            while (!deflater.finished()) {
                val written = deflater.deflate(buffer)
                if (written <= 0) break
                out.write(buffer, 0, written)
            }
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun inflateTable(woff: ByteArray, offset: Int, compLength: Int, origLength: Int, tag: String): ByteArray {
        val inflater = Inflater()
        try {
            inflater.setInput(woff, offset, compLength)
            val result = ByteArray(origLength)
            val scratch = ByteArray(256)
            var total = 0
            var extra = 0
            while (!inflater.finished()) {
                val produced = if (total < origLength) {
                    inflater.inflate(result, total, origLength - total)
                } else {
                    inflater.inflate(scratch)
                }
                if (produced == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary() || total >= origLength) break
                } else if (total < origLength) {
                    total += produced
                } else {
                    extra += produced
                }
            }
            if (total != origLength || extra != 0 || !inflater.finished()) {
                throw IOException("WOFF 表 '$tag' 解压大小不符（期望 $origLength，实得 $total）")
            }
            return result
        } finally {
            inflater.end()
        }
    }

    private fun tableChecksum(data: ByteArray, zeroHeadAdjustment: Boolean): Long {
        val padded = data.copyOf(align4(data.size))
        if (zeroHeadAdjustment && padded.size >= 12) {
            padded[8] = 0; padded[9] = 0; padded[10] = 0; padded[11] = 0
        }
        var sum = 0L
        val bb = ByteBuffer.wrap(padded).order(ByteOrder.BIG_ENDIAN)
        var i = 0
        while (i < padded.size) {
            sum = (sum + (bb.getInt(i).toLong() and 0xFFFFFFFFL)) and 0xFFFFFFFFL
            i += 4
        }
        return sum
    }

    private fun compareTags(a: String, b: String): Int {
        val length = minOf(a.length, b.length)
        for (i in 0 until length) {
            val ca = a[i].code and 0xFF
            val cb = b[i].code and 0xFF
            if (ca != cb) return ca - cb
        }
        return a.length - b.length
    }

    private fun align4(value: Int): Int = (value + 3) and 3.inv()
}
