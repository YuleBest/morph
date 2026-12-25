package com.yule.morph.conversion

import com.github.junrar.Archive
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CancellationException
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.tukaani.xz.XZInputStream
import org.tukaani.xz.XZOutputStream

enum class ArchivePackFormat(val extension: String, val label: String, val mimeType: String) {
    ZIP("zip", "ZIP", "application/zip"),
    SEVEN_Z("7z", "7Z", "application/x-7z-compressed"),
    TAR("tar", "TAR", "application/x-tar"),
    TAR_GZ("tar.gz", "TAR.GZ", "application/gzip"),
    TAR_XZ("tar.xz", "TAR.XZ", "application/x-xz")
}

data class ExtractedItem(
    val file: File,
    val originalRelativeName: String
) {
    val sizeBytes: Long get() = file.length()
}

object ArchiveCodec {
    private const val MAX_TOTAL_EXTRACT_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB safety budget
    private const val MAX_SINGLE_ENTRY_BYTES = 1024L * 1024L * 1024L // 1 GB per entry

    // ---------------------------------------------------------------------
    // Safe name helpers (pure JVM, unit-testable)
    // ---------------------------------------------------------------------

    fun sanitizeRelativePath(raw: String): String {
        val cleaned = raw.replace('\\', '/')
        val segments = cleaned.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .map { seg ->
                seg.replace(Regex("""[\p{Cntrl}]"""), "_")
                    .trimEnd('.', ' ')
                    .ifBlank { "_" }
            }
        return if (segments.isEmpty()) "file" else segments.joinToString("/")
    }

    fun dedupEntryNames(rawNames: List<String>): List<String> {
        val used = mutableSetOf<String>()
        return rawNames.map { raw ->
            val safe = sanitizeRelativePath(raw)
            var candidate = safe
            var n = 1
            while (!used.add(candidate.lowercase())) {
                val dot = safe.lastIndexOf('.')
                candidate = if (dot > 0) {
                    "${safe.substring(0, dot)} ($n)${safe.substring(dot)}"
                } else {
                    "$safe ($n)"
                }
                n++
            }
            candidate
        }
    }

    fun isJunkEntry(name: String): Boolean {
        val normalized = name.replace('\\', '/')
        return normalized.startsWith("__MACOSX/") || normalized == ".DS_Store" || normalized.endsWith("/.DS_Store")
    }

    // ---------------------------------------------------------------------
    // Packing
    // ---------------------------------------------------------------------

    fun packZip(
        files: List<Pair<String, File>>,
        outputFile: File,
        level: Int = 6,
        checkCancelled: () -> Unit = {},
        password: String? = null
    ) {
        require(files.isNotEmpty()) { "没有可打包的文件" }
        outputFile.parentFile?.mkdirs()
        val names = dedupEntryNames(files.map { it.first })
        if (!password.isNullOrBlank()) {
            // JDK ZipOutputStream cannot encrypt; zip4j ZipOutputStream streams encrypted entries with exact entry paths.
            net.lingala.zip4j.io.outputstream.ZipOutputStream(
                java.io.FileOutputStream(outputFile).buffered(64 * 1024),
                password.toCharArray(),
                Charsets.UTF_8
            ).use { zipOut ->
                files.forEachIndexed { index, (_, file) ->
                    checkCancelled()
                    val safeName = names[index].replace('\\', '/').trimStart('/')
                    val params = net.lingala.zip4j.model.ZipParameters().apply {
                        setCompressionMethod(net.lingala.zip4j.model.enums.CompressionMethod.DEFLATE)
                        setEncryptFiles(true)
                        setEncryptionMethod(net.lingala.zip4j.model.enums.EncryptionMethod.ZIP_STANDARD)
                        setFileNameInZip(safeName)
                        setEntrySize(file.length())
                        setWriteExtendedLocalFileHeader(true)
                        val mod = file.lastModified()
                        if (mod > 0L) setLastModifiedFileTime(mod)
                    }
                    zipOut.putNextEntry(params)
                    try {
                        file.inputStream().use { input -> input.copyTo(zipOut, 64 * 1024) }
                        zipOut.closeEntry()
                    } catch (e: Throwable) {
                        checkCancelled()
                        throw e
                    }
                }
            }
            return
        }
        // Use JDK ZipOutputStream for unencrypted ZIPs: robust under R8 and produces standard UTF-8 ZIP entries.
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(outputFile).buffered(64 * 1024)).use { out ->
            out.setLevel(level.coerceIn(0, 9))
            files.forEachIndexed { index, (_, file) ->
                checkCancelled()
                val safeName = names[index].replace('\\', '/').trimStart('/')
                val entry = java.util.zip.ZipEntry(safeName)
                val mod = file.lastModified()
                if (mod > 0L) entry.time = mod
                out.putNextEntry(entry)
                file.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                out.closeEntry()
            }
            out.finish()
        }
    }

    fun packSevenZ(files: List<Pair<String, File>>, outputFile: File, checkCancelled: () -> Unit = {}) {
        require(files.isNotEmpty()) { "没有可打包的文件" }
        val names = dedupEntryNames(files.map { it.first })
        val out = SevenZOutputFile(outputFile)
        try {
            files.forEachIndexed { index, (_, file) ->
                checkCancelled()
                val entry = org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry()
                entry.name = names[index]
                entry.size = file.length()
                out.putArchiveEntry(entry)
                file.inputStream().use { input -> out.write(input) }
                out.closeArchiveEntry()
            }
            out.finish()
        } finally {
            out.close()
        }
    }

    fun packTar(files: List<Pair<String, File>>, outputFile: File, gzip: Boolean, checkCancelled: () -> Unit = {}) {
        require(files.isNotEmpty()) { "没有可打包的文件" }
        val names = dedupEntryNames(files.map { it.first })
        val baseStream = FileOutputStream(outputFile)
        val stream: OutputStream = if (gzip) GzipCompressorOutputStream(baseStream) else baseStream
        TarArchiveOutputStream(stream).use { out ->
            out.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            files.forEachIndexed { index, (_, file) ->
                checkCancelled()
                val entry = TarArchiveEntry(names[index])
                entry.size = file.length()
                out.putArchiveEntry(entry)
                file.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                out.closeArchiveEntry()
            }
            out.finish()
        }
    }

    // ---------------------------------------------------------------------
    // Extraction (bounded budget, safe paths)
    // ---------------------------------------------------------------------

    fun packTarXz(files: List<Pair<String, File>>, outputFile: File, checkCancelled: () -> Unit = {}) {
        require(files.isNotEmpty()) { "没有可打包的文件" }
        val names = dedupEntryNames(files.map { it.first })
        XZOutputStream(FileOutputStream(outputFile), org.tukaani.xz.LZMA2Options()).use { xz ->
            TarArchiveOutputStream(xz).use { out ->
                out.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                files.forEachIndexed { index, (_, file) ->
                    checkCancelled()
                    val entry = TarArchiveEntry(names[index])
                    entry.size = file.length()
                    out.putArchiveEntry(entry)
                    file.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                    out.closeArchiveEntry()
                }
                out.finish()
            }
        }
    }

    fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val si = i
                val sj = j
                while (i < a.length && a[i].isDigit()) i++
                while (j < b.length && b[j].isDigit()) j++
                val na = a.substring(si, i).trimStart('0').ifBlank { "0" }
                val nb = b.substring(sj, j).trimStart('0').ifBlank { "0" }
                if (na.length != nb.length) return na.length - nb.length
                val cmp = na.compareTo(nb)
                if (cmp != 0) return cmp
            } else {
                if (ca != cb) return ca.code - cb.code
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }

    fun extract(archiveFile: File, destDir: File, password: String? = null, checkCancelled: () -> Unit = {}, sourceDisplayName: String = archiveFile.name): List<ExtractedItem> {
        destDir.mkdirs()
        val head = ByteArray(16)
        val n = FileInputStream(archiveFile).use { it.read(head) }
        val headArr = if (n > 0) head.copyOf(n) else ByteArray(0)
        val nameLower = archiveFile.name.lowercase()
        val ext = fileExtensionOf(nameLower)

        val budget = LongBudget(MAX_TOTAL_EXTRACT_BYTES)
        val results = mutableListOf<ExtractedItem>()

        when {
            headArr.size >= 4 && headArr[0] == 'P'.code.toByte() && headArr[1] == 'K'.code.toByte() -> {
                extractZip(archiveFile, password, destDir, budget, results, checkCancelled)
            }
            headArr.size >= 6 && headArr[0] == 0x37.toByte() && headArr[1] == 0x7A.toByte() -> {
                extractSevenZ(archiveFile, destDir, budget, results, checkCancelled)
            }
            headArr.size >= 4 && headArr[0] == 0x52.toByte() && headArr[1] == 0x61.toByte() &&
                headArr[2] == 0x72.toByte() && headArr[3] == '!'.code.toByte() -> {
                extractRar(archiveFile, password, destDir, budget, results, checkCancelled)
            }
            nameLower.endsWith(".tar") || headArr.hasUstarAt257() -> {
                extractTar(archiveFile, isGzip = false, destDir = destDir, budget = budget, results = results, checkCancelled = checkCancelled)
            }
            (headArr.size >= 2 && (headArr[0].toInt() and 0xFF) == 0x1F && (headArr[1].toInt() and 0xFF) == 0x8B) ||
                nameLower.endsWith(".tgz") || nameLower.endsWith(".tar.gz") -> {
                // Content-sniff inner TAR vs single GZIP stream (independent of staged file name like input_0.gz)
                val raw = BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)
                val gzIn = GzipCompressorInputStream(raw)
                try {
                    val (stream, isTarInside) = peekTarStream(gzIn)
                    if (isTarInside) {
                        extractTarInput(TarArchiveInputStream(stream), destDir, budget, results, checkCancelled)
                    } else {
                        val innerName = singleCompressedInnerName(sourceDisplayName, listOf(".tgz", ".gz"))
                        val target = nextAvailableFile(destDir, sanitizeRelativePath(innerName).replace('/', '_'))
                        FileOutputStream(target).use { fos ->
                            copyBounded(stream, BudgetOutputStream(fos, budget, MAX_SINGLE_ENTRY_BYTES, checkCancelled), checkCancelled)
                        }
                        results.add(ExtractedItem(target, innerName))
                    }
                } finally {
                    runCatching { gzIn.close() }
                    runCatching { raw.close() }
                }
            }
            ext == "tar" -> extractTar(archiveFile, isGzip = false, destDir = destDir, budget = budget, results = results, checkCancelled = checkCancelled)
            asciiHeadBzh(headArr) || nameLower.endsWith(".bz2") || nameLower.endsWith(".tbz2") || nameLower.endsWith(".tar.bz2") -> {
                val raw = BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)
                val bzIn = BZip2CompressorInputStream(raw)
                try {
                    val (stream, isTarInside) = peekTarStream(bzIn)
                    if (isTarInside) {
                        extractTarInput(TarArchiveInputStream(stream), destDir, budget, results, checkCancelled)
                    } else {
                        val innerName = singleCompressedInnerName(sourceDisplayName, listOf(".tbz2", ".bz2"))
                        val safeInner = innerName.substringAfterLast('/').ifBlank { "decompressed.bin" }
                        val target = nextAvailableFile(destDir, sanitizeRelativePath(safeInner).replace('/', '_'))
                        FileOutputStream(target).use { fos ->
                            copyBounded(stream, BudgetOutputStream(fos, budget, MAX_SINGLE_ENTRY_BYTES, checkCancelled), checkCancelled)
                        }
                        results.add(ExtractedItem(target, sanitizeRelativePath(safeInner)))
                    }
                } finally {
                    runCatching { bzIn.close() }
                    runCatching { raw.close() }
                }
            }
            startsWithXz(headArr) || nameLower.endsWith(".xz") || nameLower.endsWith(".txz") || nameLower.endsWith(".tar.xz") -> {
                val raw = BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)
                val xzIn = XZInputStream(raw)
                try {
                    val (stream, isTarInside) = peekTarStream(xzIn)
                    if (isTarInside) {
                        extractTarInput(TarArchiveInputStream(stream), destDir, budget, results, checkCancelled)
                    } else {
                        val innerName = singleCompressedInnerName(sourceDisplayName, listOf(".txz", ".xz"))
                        val target = nextAvailableFile(destDir, sanitizeRelativePath(innerName).replace('/', '_'))
                        FileOutputStream(target).use { fos ->
                            copyBounded(stream, BudgetOutputStream(fos, budget, MAX_SINGLE_ENTRY_BYTES, checkCancelled), checkCancelled)
                        }
                        results.add(ExtractedItem(target, innerName))
                    }
                } finally {
                    runCatching { xzIn.close() }
                    runCatching { raw.close() }
                }
            }
            else -> throw IllegalArgumentException("无法识别的压缩包格式（支持 ZIP / 7z / RAR / TAR / GZ / BZ2 / XZ 解压）")
        }

        checkCancelled()
        if (results.isEmpty()) throw IllegalArgumentException("压缩包内没有可解压的文件")
        return results
    }

    private fun extractZip(file: File, password: String?, destDir: File, budget: LongBudget, results: MutableList<ExtractedItem>, checkCancelled: () -> Unit) {
        val hasPassword = !password.isNullOrBlank()
        val zf = if (hasPassword) net.lingala.zip4j.ZipFile(file, password!!.toCharArray()) else net.lingala.zip4j.ZipFile(file)
        val encrypted = runCatching { zf.isEncrypted }.getOrDefault(false)
        if (encrypted && !hasPassword) {
            throw IllegalArgumentException("该 ZIP 压缩包已设置密码保护，请在「解压密码 / archivePassword」中填写密码后重试")
        }
        val headers = zf.fileHeaders
        for (entry in headers) {
            checkCancelled()
            val entryName = entry.fileName ?: continue
            if (entry.isDirectory) continue
            if (isJunkEntry(entryName)) continue
            if (entry.uncompressedSize > MAX_SINGLE_ENTRY_BYTES) {
                throw IOException("单个文件过大（超过 1GB 解压上限）：$entryName")
            }
            val rel = sanitizeRelativePath(entryName)
            val outFile = nextAvailableFile(destDir, rel.replace('/', '_'))
            try {
                zf.getInputStream(entry).use { input ->
                    FileOutputStream(outFile).use { fos ->
                        copyBounded(input, BudgetOutputStream(fos, budget, MAX_SINGLE_ENTRY_BYTES, checkCancelled), checkCancelled)
                    }
                }
            } catch (t: Throwable) {
                outFile.delete()
                checkCancelled()
                if (hasPassword && (t is net.lingala.zip4j.exception.ZipException || t is java.io.IOException)) {
                    throw IllegalArgumentException("解压加密文件失败（可能是解压密码错误或文件损坏）：$entryName")
                }
                throw t
            }
            results.add(ExtractedItem(outFile, rel))
        }
    }

    private fun extractSevenZ(file: File, destDir: File, budget: LongBudget, results: MutableList<ExtractedItem>, checkCancelled: () -> Unit) {
        val sevenZ = SevenZFile(file)
        try {
            while (true) {
                checkCancelled()
                val entry = sevenZ.getNextEntry() ?: break
                if (entry.isDirectory) continue
                if (isJunkEntry(entry.name)) continue
                if (entry.size > MAX_SINGLE_ENTRY_BYTES) {
                    throw IOException("单个文件过大（超过 1GB 解压上限）：${entry.name}")
                }
                val rel = sanitizeRelativePath(entry.name)
                val outFile = nextAvailableFile(destDir, rel.replace('/', '_'))
                try {
                    FileOutputStream(outFile).use { fos ->
                        copyBounded(SevenZEntryInput(sevenZ), BudgetOutputStream(fos, budget, MAX_SINGLE_ENTRY_BYTES, checkCancelled), checkCancelled)
                    }
                } catch (t: Throwable) {
                    outFile.delete()
                    if (t is CancellationException || t is IOException) throw t
                    throw IOException("7z 解压失败（若为加密包则暂不支持密码）：${t.message ?: ""}")
                }
                results.add(ExtractedItem(outFile, rel))
            }
        } catch (t: Throwable) {
            if (t is CancellationException || t is IllegalArgumentException || t is IOException) throw t
            throw IOException("7z 解压失败（若为加密包则暂不支持）：${t.message ?: "文件损坏"}")
        } finally {
            sevenZ.close()
        }
    }

    private fun extractTar(
        file: File, isGzip: Boolean, destDir: File, budget: LongBudget, results: MutableList<ExtractedItem>,
        checkCancelled: () -> Unit
    ) {
        val raw = BufferedInputStream(FileInputStream(file), 64 * 1024)
        val stream = if (isGzip) GzipCompressorInputStream(raw) else raw
        TarArchiveInputStream(stream).use { tar ->
            extractTarInput(tar, destDir, budget, results, checkCancelled)
        }
    }

    private fun extractTarInput(
        tar: TarArchiveInputStream, destDir: File, budget: LongBudget, results: MutableList<ExtractedItem>,
        checkCancelled: () -> Unit
    ) {
        try {
            while (true) {
                checkCancelled()
                val entry: TarArchiveEntry = tar.getNextTarEntry() ?: break
                if (entry.isDirectory) continue
                if (isJunkEntry(entry.name)) continue
                if (entry.size > MAX_SINGLE_ENTRY_BYTES) {
                    throw IOException("单个文件过大（超过 1GB 解压上限）：${entry.name}")
                }
                val rel = sanitizeRelativePath(entry.name)
                val outFile = nextAvailableFile(destDir, rel.replace('/', '_'))
                try {
                    FileOutputStream(outFile).use { fos ->
                        copyBounded(tar, BudgetOutputStream(fos, budget, MAX_SINGLE_ENTRY_BYTES, checkCancelled), checkCancelled)
                    }
                } catch (t: Throwable) {
                    outFile.delete()
                    throw t
                }
                results.add(ExtractedItem(outFile, rel))
            }
        } finally {
            runCatching { tar.close() }
        }
    }

    private fun ascii(h: ByteArray, off: Int, s: String): Boolean = off + s.length <= h.size && s.indices.all { h[off + it] == s[it].code.toByte() }
    private fun peekTarStream(stream: java.io.InputStream): Pair<java.io.InputStream, Boolean> {
        val buffered = if (stream is BufferedInputStream) stream else BufferedInputStream(stream, 64 * 1024)
        buffered.mark(4096)
        val head = ByteArray(512)
        var total = 0
        while (total < head.size) {
            val r = buffered.read(head, total, head.size - total)
            if (r < 0) break
            total += r
        }
        buffered.reset()
        return buffered to looksLikeTarHeader(head, total)
    }

    private fun looksLikeTarHeader(block: ByteArray, len: Int): Boolean {
        if (len < 512 || block.size < 512) return false
        if (String(block, 257, 5, Charsets.US_ASCII) == "ustar") return true
        val checksumField = String(block, 148, 8, Charsets.US_ASCII).trim { it == '\u0000' || it == ' ' }
        val stored = checksumField.toLongOrNull(8) ?: return false
        if (stored <= 0L) return false
        var sum = 0L
        for (i in 0 until 512) {
            sum += if (i in 148..155) 32L else (block[i].toInt() and 0xFF).toLong()
        }
        return stored == sum
    }

    private fun singleCompressedInnerName(sourceDisplayName: String, suffixes: List<String>): String {
        val base = sourceDisplayName.substringAfterLast('/').ifBlank { sourceDisplayName }
        for (s in suffixes) {
            if (base.endsWith(s, ignoreCase = true)) {
                return base.dropLast(s.length).ifBlank { "decompressed" }
            }
        }
        return if (base.contains('.')) base else "$base.bin"
    }

    private fun asciiHeadBzh(h: ByteArray): Boolean = ascii(h, 0, "BZh") && h.size > 3 && (h[3].toInt() and 0xFF) in 0x31..0x39
    private fun startsWithXz(h: ByteArray): Boolean = h.size >= 6 && (h[0].toInt() and 0xFF) == 0xFD && h[1] == '7'.code.toByte() &&
        h[2] == 'z'.code.toByte() && h[3] == 'X'.code.toByte() && h[4] == 'Z'.code.toByte() && h[5] == 0.toByte()

    private fun extractRar(
        file: File, password: String?, destDir: File, budget: LongBudget, results: MutableList<ExtractedItem>,
        checkCancelled: () -> Unit
    ) {
        val rar = if (!password.isNullOrBlank()) Archive(file, password) else Archive(file)
        try {
            val headers = rar.fileHeaders ?: emptyList()
            for (fh in headers) {
                checkCancelled()
                if (fh.isDirectory) continue
                val rawName = fh.fileNameW?.takeIf { it.isNotBlank() } ?: fh.fileName ?: "file"
                if (isJunkEntry(rawName)) continue
                if (fh.isEncrypted) {
                    throw IllegalArgumentException("RAR 内文件已加密，暂不支持解压加密 RAR")
                }
                val rel = sanitizeRelativePath(rawName)
                val outFile = nextAvailableFile(destDir, rel.replace('/', '_'))
                try {
                    FileOutputStream(outFile).use { fos ->
                        val limited = BudgetOutputStream(fos, budget, MAX_SINGLE_ENTRY_BYTES, checkCancelled)
                        rar.extractFile(fh, limited)
                    }
                } catch (t: Throwable) {
                    outFile.delete()
                    if (t is CancellationException || t is IllegalArgumentException || t is IOException) throw t
                    throw IOException("RAR 解压失败：${t.message ?: "可能需要密码或文件损坏"}")
                }
                results.add(ExtractedItem(outFile, rel))
            }
        } finally {
            rar.close()
        }
    }

    private class LongBudget(var remaining: Long)

    private class BudgetOutputStream(
        private val delegate: OutputStream,
        private val totalBudget: LongBudget,
        private val singleLimit: Long,
        private val checkCancelled: () -> Unit = {}
    ) : FilterOutputStream(delegate) {
        private var written = 0L

        override fun write(b: Int) {
            checkBudget(1L)
            delegate.write(b)
            written++
            totalBudget.remaining--
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            checkBudget(len.toLong())
            delegate.write(b, off, len)
            written += len
            totalBudget.remaining -= len
        }

        private fun checkBudget(add: Long) {
            checkCancelled()
            if (written + add > singleLimit) throw IOException("单个解压文件超过 1GB 上限，已停止解压")
            if (totalBudget.remaining < add) throw IOException("解压总量超过 2GB 安全上限（防止压缩炸弹），已停止解压")
        }
    }

    private class SevenZEntryInput(private val sevenZ: SevenZFile) : java.io.InputStream() {
        override fun read(): Int = sevenZ.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = sevenZ.read(b, off, len)
    }

    private fun copyBounded(input: java.io.InputStream, output: OutputStream, checkCancelled: () -> Unit = {}) {
        val buf = ByteArray(32 * 1024)
        while (true) {
            checkCancelled()
            val n = input.read(buf)
            if (n <= 0) break
            output.write(buf, 0, n)
        }
    }


    private fun nextAvailableFile(dir: File, baseName: String): File {
        val safe = baseName.replace('/', '_')
        var candidate = File(dir, safe)
        var counter = 1
        val dot = safe.lastIndexOf('.')
        while (candidate.exists()) {
            val name = if (dot > 0) "${safe.substring(0, dot)} ($counter)${safe.substring(dot)}" else "$safe ($counter)"
            candidate = File(dir, name)
            counter++
        }
        return candidate
    }

    private fun ByteArray.hasUstarAt257(): Boolean {
        if (size < 262) return false
        return asciiAt(257, "ustar")
    }

    private fun ByteArray.asciiAt(offset: Int, text: String): Boolean {
        if (offset + text.length > size) return false
        for (i in text.indices) {
            if ((this[offset + i].toInt() and 0xFF) != text[i].code) return false
        }
        return true
    }
}
