package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

object MeshCodec {
    data class Vec3(val x: Float, val y: Float, val z: Float)
    data class Mesh(val vertices: List<Vec3>, val faces: List<Triple<Int, Int, Int>>)

    fun parseStl(bytes: ByteArray): Mesh {
        val isBinary = bytes.size >= 84 && run {
            val buf = ByteBuffer.wrap(bytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN)
            val count = buf.int
            count >= 0 && bytes.size.toLong() == 84L + count.toLong() * 50L
        } || (bytes.size >= 84 && !String(bytes, 0, 5, Charsets.US_ASCII).equals("solid", ignoreCase = true) &&
            ByteBuffer.wrap(bytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int >= 0 &&
            bytes.size.toLong() >= 84L + ByteBuffer.wrap(bytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() * 50L)

        return if (isBinary) parseStlBinary(bytes) else parseStlAscii(bytes.toString(Charsets.UTF_8))
    }

    private fun parseStlBinary(bytes: ByteArray): Mesh {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(80)
        val count = buf.int
        if (count < 0 || bytes.size.toLong() < 84L + count.toLong() * 50L) {
            throw IllegalArgumentException("二进制 STL 文件长度与三角形数量不匹配")
        }
        val verts = ArrayList<Vec3>()
        val faces = ArrayList<Triple<Int, Int, Int>>()
        val dedup = HashMap<String, Int>()
        fun idxOf(v: Vec3): Int {
            val key = "${"%.5f".format(Locale.US, v.x)},${"%.5f".format(Locale.US, v.y)},${"%.5f".format(Locale.US, v.z)}"
            return dedup.getOrPut(key) { verts.size.also { verts.add(v) } }
        }
        repeat(count) {
            buf.position(buf.position() + 12) // skip stored facet normal (recomputed on export)
            val a = Vec3(buf.float, buf.float, buf.float)
            val b = Vec3(buf.float, buf.float, buf.float)
            val c = Vec3(buf.float, buf.float, buf.float)
            buf.position(buf.position() + 2)
            val ia = idxOf(a); val ib = idxOf(b); val ic = idxOf(c)
            if (ia != ib && ib != ic && ia != ic) faces.add(Triple(ia, ib, ic))
        }
        return Mesh(verts, faces)
    }

    private fun parseStlAscii(text: String): Mesh {
        val rawVerts = mutableListOf<Vec3>()
        val rawVerts = mutableListOf<Vec3>()
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("vertex ", ignoreCase = true)) {
                val p = t.split(Regex("\\s+"))
                val x = p.getOrNull(1)?.toFloatOrNull()
                val y = p.getOrNull(2)?.toFloatOrNull()
                val z = p.getOrNull(3)?.toFloatOrNull()
                if (x != null && y != null && z != null) rawVerts.add(Vec3(x, y, z))
            }
        }
        if (rawVerts.size < 3) throw IllegalArgumentException("STL 中没有有效的三角形顶点数据")
        val cleanVerts = ArrayList<Vec3>()
        val cleanFaces = ArrayList<Triple<Int, Int, Int>>()
        val map = HashMap<String, Int>()
        fun mapIdx(v: Vec3): Int {
            val key = "${"%.5f".format(Locale.US, v.x)},${"%.5f".format(Locale.US, v.y)},${"%.5f".format(Locale.US, v.z)}"
            return map.getOrPut(key) { cleanVerts.size.also { cleanVerts.add(v) } }
        }
        var i = 0
        while (i + 2 < rawVerts.size) {
            val a = mapIdx(rawVerts[i]); val b = mapIdx(rawVerts[i + 1]); val c = mapIdx(rawVerts[i + 2])
            if (a != b && b != c && a != c) cleanFaces.add(Triple(a, b, c))
            i += 3
        }
        return Mesh(cleanVerts, cleanFaces)
    }

    fun parseObj(text: String): Mesh {
        val verts = mutableListOf<Vec3>()
        val faces = mutableListOf<Triple<Int, Int, Int>>()
        for (raw in text.lineSequence()) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val parts = line.split(Regex("\\s+"))
            when (parts[0]) {
                "v" -> {
                    if (parts.size >= 4) {
                        val x = parts[1].toFloatOrNull() ?: continue
                        val y = parts[2].toFloatOrNull() ?: continue
                        val z = parts[3].toFloatOrNull() ?: continue
                        verts.add(Vec3(x, y, z))
                    }
                }
                "f" -> {
                    if (parts.size < 4) continue
                    val idxs = parts.drop(1).map { tok ->
                        val rawIdx = tok.substringBefore('/').toIntOrNull()
                            ?: throw IllegalArgumentException("OBJ 面索引无效：$tok")
                        val idx = if (rawIdx < 0) verts.size + rawIdx else rawIdx - 1
                        if (idx !in verts.indices) throw IllegalArgumentException("OBJ 面引用了不存在的顶点索引：$rawIdx")
                        idx
                    }
                    for (k in 1 until idxs.size - 1) {
                        if (idxs[0] != idxs[k] && idxs[k] != idxs[k + 1] && idxs[0] != idxs[k + 1]) {
                            faces.add(Triple(idxs[0], idxs[k], idxs[k + 1]))
                        }
                    }
                }
            }
        }
        if (verts.isEmpty() || faces.isEmpty()) throw IllegalArgumentException("OBJ 文件中没有可转换的顶点和面")
        return Mesh(verts, faces)
    }

    fun toObj(mesh: Mesh): String {
        if (mesh.faces.isEmpty()) throw IllegalArgumentException("模型没有三角形面片，无法导出 OBJ")
        val sb = StringBuilder("# Exported by Morph\n")
        for (v in mesh.vertices) {
            sb.append(String.format(Locale.US, "v %.6f %.6f %.6f\n", v.x, v.y, v.z))
        }
        for ((a, b, c) in mesh.faces) {
            sb.append("f ${a + 1} ${b + 1} ${c + 1}\n")
        }
        return sb.toString()
    }

    fun toStlBinary(mesh: Mesh): ByteArray {
        if (mesh.faces.isEmpty()) throw IllegalArgumentException("模型没有三角形面片，无法导出 STL")
        val baos = ByteArrayOutputStream(84 + mesh.faces.size * 50)
        val header = ByteArray(80)
        val label = "Morph binary STL".toByteArray(Charsets.US_ASCII)
        System.arraycopy(label, 0, header, 0, label.size)
        baos.write(header)
        val headCount = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(mesh.faces.size).array()
        baos.write(headCount)
        for ((ia, ib, ic) in mesh.faces) {
            val a = mesh.vertices[ia]; val b = mesh.vertices[ib]; val c = mesh.vertices[ic]
            val ux = b.x - a.x; val uy = b.y - a.y; val uz = b.z - a.z
            val vx = c.x - a.x; val vy = c.y - a.y; val vz = c.z - a.z
            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx
            val len = kotlin.math.sqrt((nx * nx + ny * ny + nz * nz).toDouble()).toFloat().takeIf { it > 1e-12f } ?: 1f
            val rec = ByteBuffer.allocate(50).order(ByteOrder.LITTLE_ENDIAN)
                .putFloat(nx / len).putFloat(ny / len).putFloat(nz / len)
                .putFloat(a.x).putFloat(a.y).putFloat(a.z)
                .putFloat(b.x).putFloat(b.y).putFloat(b.z)
                .putFloat(c.x).putFloat(c.y).putFloat(c.z)
                .putShort(0)
                .array()
            baos.write(rec)
        }
        return baos.toByteArray()
    }
}
