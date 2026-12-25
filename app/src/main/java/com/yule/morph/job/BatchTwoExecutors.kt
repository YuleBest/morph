package com.yule.morph.job

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import android.content.Context
import com.yule.morph.conversion.ArchiveCodec
import com.yule.morph.conversion.ArchivePackFormat
import com.yule.morph.conversion.EbookTextCodec
import com.yule.morph.conversion.FormatDetector
import com.yule.morph.conversion.MarkupDataCodec
import com.yule.morph.conversion.OfficeTextCodec
import com.yule.morph.conversion.PaletteCodec
import com.yule.morph.conversion.PaletteFormat
import com.yule.morph.conversion.PlaylistCodec
import com.yule.morph.conversion.PlaylistFormat
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.storage.JobWorkspace
import com.yule.morph.storage.OutputCategory
import com.yule.morph.storage.OutputCommitter
import com.yule.morph.storage.SavedOutput
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object BatchTwoExecutors {
    private const val MAX_BOOK_INPUT_BYTES = 300L * 1024L * 1024L

    suspend fun runEbook(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少电子书/文本输入文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        if (staged.length() > MAX_BOOK_INPUT_BYTES) throw IllegalArgumentException("文件超过 300MB，不适合电子书转换")
        onProgress(null)
        val bytes = staged.readBytes()
        val autoSource = FormatDetector.detect(bytes.copyOf(minOf(bytes.size, 256 * 1024)), info.displayName).format
        val source = resolveSourceOverride(task.forcedSourceFormat, autoSource)

        val doc = EbookTextCodec.readBook(bytes, source, info.baseName)
        val token = task.targetToken?.lowercase() ?: "txt"
        val base = task.outputBaseName.ifBlank { info.baseName }
        val outFile = File(workDir, "book_out.$token")

        return when (token) {
            "epub" -> {
                outFile.writeBytes(EbookTextCodec.toEpubBytes(doc))
                OutputCommitter.commit(context, outFile, base, "epub", "application/epub+zip", OutputCategory.DOWNLOADS, customTreeUri)
            }
            "html" -> {
                outFile.writeText(EbookTextCodec.toHtml(doc), Charsets.UTF_8)
                OutputCommitter.commit(context, outFile, base, "html", "text/html", OutputCategory.DOWNLOADS, customTreeUri)
            }
            "md" -> {
                outFile.writeText(EbookTextCodec.toMarkdown(doc), Charsets.UTF_8)
                OutputCommitter.commit(context, outFile, base, "md", "text/markdown", OutputCategory.DOWNLOADS, customTreeUri)
            }
            else -> {
                outFile.writeText(EbookTextCodec.toTxt(doc), Charsets.UTF_8)
                OutputCommitter.commit(context, outFile, base, "txt", "text/plain", OutputCategory.DOWNLOADS, customTreeUri)
            }
        }
    }

    suspend fun runCbzToPdf(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 CBZ 漫画文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val extractDir = File(workDir, "cbz_extract")
        val items = ArchiveCodec.extract(staged, extractDir)
        val imageFiles = items
            .filter { it.file.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "bmp", "gif") }
            .sortedWith { a, b -> ArchiveCodec.naturalCompare(a.originalRelativeName, b.originalRelativeName) }
            .map { it.file }

        if (imageFiles.isEmpty()) {
            throw IllegalArgumentException("压缩包内未找到 JPG/PNG/WebP/BMP/GIF 图片，无法合成漫画 PDF")
        }
        val outPdf = File(workDir, "comic.pdf")
        PdfImageConverter.imagesToPdf(
            imageFiles,
            (task.pdfParams ?: PdfParams()).copy(a4Page = true),
            outPdf
        )
        return OutputCommitter.commit(
            context, outPdf, task.outputBaseName.ifBlank { info.baseName }, "pdf", "application/pdf",
            OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runPdfToCbz(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 PDF 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val params = task.pdfParams ?: PdfParams(pageRange = "", renderWidthPx = 1600)
        val renderDir = File(workDir, "cbz_pages")
        val rendered = PdfImageConverter.pdfToImages(
            staged, renderDir, params.copy(jpgOutput = true), jpg = true, onProgress = onProgress
        ).sortedBy { it.name }

        val cbzFile = File(workDir, "comic.cbz")
        ZipOutputStream(FileOutputStream(cbzFile).buffered(64 * 1024)).use { zip ->
            for (page in rendered) {
                zip.putNextEntry(ZipEntry(page.name))
                page.inputStream().use { it.copyTo(zip, 64 * 1024) }
                zip.closeEntry()
            }
        }
        return OutputCommitter.commit(
            context, cbzFile, task.outputBaseName.ifBlank { info.baseName }, "cbz", "application/vnd.comicbook+zip",
            OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runPdfMerge(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        if (task.inputs.size < 2) throw IllegalArgumentException("合并 PDF 至少需要选择 2 个 PDF 文件")
        val staged = task.inputs.mapIndexed { i, info -> JobWorkspace.stageInput(context, info, workDir, i) }
        onProgress(null)
        val outFile = File(workDir, "merged.pdf")
        PdfBoxTool.mergePdfs(context, staged, outFile)
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName, "pdf", "application/pdf", OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runPdfExtract(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 PDF 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val outFile = File(workDir, "extracted_pages.pdf")
        PdfBoxTool.extractPages(context, staged, task.pdfParams?.pageRange ?: "", outFile)
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { info.baseName }, "pdf", "application/pdf",
            OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runArchivePack(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        if (task.inputs.isEmpty()) throw IllegalArgumentException("没有要打包的文件")
        val stageDir = File(workDir, "pack_in").apply { mkdirs() }
        val staged = task.inputs.mapIndexed { i, info -> JobWorkspace.stageInput(context, info, stageDir, i) }
        onProgress(null)
        val entries = staged.mapIndexed { index, file ->
            cleanBaseFileName(task.inputs[index].displayName) to file
        }
        val format = when (task.targetToken?.lowercase()) {
            "7z" -> ArchivePackFormat.SEVEN_Z
            "tar" -> ArchivePackFormat.TAR
            "tar.gz" -> ArchivePackFormat.TAR_GZ
            "tar.xz" -> ArchivePackFormat.TAR_XZ
            else -> ArchivePackFormat.ZIP
        }
        val outFile = File(workDir, "packed.${format.extension}")
        val job = currentCoroutineContext().job
        val checkCancel: () -> Unit = { job.ensureActive() }
        val packPassword = task.archiveParams?.password?.takeIf { it.isNotBlank() }
        if (packPassword != null && format != ArchivePackFormat.ZIP) {
            throw IllegalArgumentException("当前仅「打包 ZIP」支持密码加密（${format.label} 不支持密码）；请改用「打包 ZIP」预设")
        }
        when (format) {
            ArchivePackFormat.ZIP -> ArchiveCodec.packZip(entries, outFile, checkCancelled = checkCancel, password = packPassword)
            ArchivePackFormat.SEVEN_Z -> ArchiveCodec.packSevenZ(entries, outFile, checkCancelled = checkCancel)
            ArchivePackFormat.TAR -> ArchiveCodec.packTar(entries, outFile, gzip = false, checkCancelled = checkCancel)
            ArchivePackFormat.TAR_GZ -> ArchiveCodec.packTar(entries, outFile, gzip = true, checkCancelled = checkCancel)
            ArchivePackFormat.TAR_XZ -> ArchiveCodec.packTarXz(entries, outFile, checkCancelled = checkCancel)
        }
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { "archive" }, format.extension, format.mimeType,
            OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runArchiveExtract(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少压缩包文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val job = currentCoroutineContext().job
        val items = try {
            ArchiveCodec.extract(
                staged, File(workDir, "extracted"),
                task.archiveParams?.password?.ifBlank { null },
                checkCancelled = { job.ensureActive() },
                sourceDisplayName = info.displayName
            )
        } catch (t: Throwable) {
            job.ensureActive()
            throw t
        }

        if (items.size > 300) {
            val zipOut = File(workDir, "extracted_bundle.zip")
            ArchiveCodec.packZip(items.map { it.file.name to it.file }, zipOut, checkCancelled = { job.ensureActive() })
            val saved = OutputCommitter.commit(
                context, zipOut, task.outputBaseName, "zip", "application/zip", OutputCategory.DOWNLOADS, customTreeUri
            )
            return saved.copy(displayPath = "${saved.displayPath}（共 ${items.size} 个解压文件，已合并打包）")
        }
        if (items.size == 1) {
            val single = items.first()
            val (base, ext) = splitBaseAndExt(single.file.name)
            return OutputCommitter.commit(
                context, single.file, base, ext, FileActions.guessMimeFromName(single.file.name),
                OutputCategory.DOWNLOADS, customTreeUri
            )
        }

        val sub = task.outputBaseName.ifBlank { info.baseName }
        var first: SavedOutput? = null
        val allSaved = mutableListOf<SavedOutput>()
        for (item in items) {
            currentCoroutineContext().ensureActive()
            val (base, ext) = splitBaseAndExt(item.file.name)
            val saved = OutputCommitter.commit(
                context, item.file, base, ext, FileActions.guessMimeFromName(item.file.name),
                OutputCategory.DOWNLOADS, customTreeUri, subFolder = sub
            )
            allSaved += saved
            if (first == null) first = saved
        }
        val f = first ?: throw IOException("没有可保存的解压文件")
        return f.copy(displayPath = "${f.displayPath.substringBeforeLast('/')}/（共 ${items.size} 个文件）", sizeBytes = allSaved.sumOf { it.sizeBytes.coerceAtLeast(0L) }, allOutputs = allSaved)
    }

    suspend fun runPalette(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少调色板文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val bytes = staged.readBytes()
        onProgress(null)
        val source = when (task.forcedSourceFormat) {
            "PAL_GPL" -> PaletteFormat.GPL
            "PAL_RIFF" -> PaletteFormat.PAL
            "PAL_ACT" -> PaletteFormat.ACT
            else -> PaletteCodec.detectFormat(bytes, info.extension)
        }
        val colors = PaletteCodec.parse(bytes, source)
        if (colors.isEmpty()) throw IllegalArgumentException("未解析到任何颜色值")

        val token = task.targetToken ?: "gpl"
        val base = task.outputBaseName.ifBlank { info.baseName }
        if (token == "swatch") {
            val outPng = File(workDir, "swatch.png")
            PaletteSwatchRenderer.render(colors, outPng)
            return OutputCommitter.commit(context, outPng, base, "png", "image/png", OutputCategory.PICTURES, customTreeUri)
        }
        val format = when (token) {
            "pal" -> PaletteFormat.PAL
            "act" -> PaletteFormat.ACT
            "hex" -> PaletteFormat.HEX
            "json" -> PaletteFormat.JSON
            else -> PaletteFormat.GPL
        }
        val outFile = File(workDir, "palette_out.${format.extension}")
        outFile.writeBytes(PaletteCodec.serialize(colors, format))
        return OutputCommitter.commit(context, outFile, base, format.extension, format.mimeType, OutputCategory.DOWNLOADS, customTreeUri)
    }

    suspend fun runPlaylist(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少播放列表文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val text = FormatDetector.decodeTextWithFallback(staged.readBytes())
        onProgress(null)
        val source = when (task.forcedSourceFormat) {
            "M3U" -> PlaylistFormat.M3U
            "PLS" -> PlaylistFormat.PLS
            "XSPF" -> PlaylistFormat.XSPF
            else -> PlaylistCodec.detectFormat(text, info.extension)
        }
        val tracks = PlaylistCodec.parse(text, source)
        if (tracks.isEmpty()) throw IllegalArgumentException("播放列表为空或格式无法识别，可在上方手动指定源格式")
        val target = PlaylistCodec.parseFormatToken(task.targetToken)
        val outText = PlaylistCodec.serialize(tracks, target)
        val outFile = File(workDir, "playlist.${target.extension}")
        outFile.writeText(outText, Charsets.UTF_8)
        val mime = when (target) {
            PlaylistFormat.M3U -> "audio/mpegurl"
            PlaylistFormat.PLS -> "audio/x-scpls"
            PlaylistFormat.XSPF -> "application/xspf+xml"
        }
        return OutputCommitter.commit(context, outFile, task.outputBaseName.ifBlank { info.baseName }, target.extension, mime, OutputCategory.DOWNLOADS, customTreeUri)
    }

    suspend fun runMarkupData(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少文本/数据输入文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val bytes = staged.readBytes()
        val text = FormatDetector.decodeTextWithFallback(bytes)
        onProgress(null)
        val autoSource = FormatDetector.detect(bytes.copyOf(minOf(bytes.size, 64 * 1024)), info.displayName).format
        val source = resolveSourceOverride(task.forcedSourceFormat, autoSource)
        val (outText, outExt) = MarkupDataCodec.convertMarkupOrData(source, task.targetToken ?: "txt", text)
        val outFile = File(workDir, "data_out.$outExt")
        if (outExt == "csv") {
            outFile.writeBytes(OfficeTextCodec.toUtf8CsvBytes(outText))
        } else {
            outFile.writeText(outText, Charsets.UTF_8)
        }
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { info.baseName }, outExt,
            FileActions.guessMimeFromName("a.$outExt"), OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    private fun resolveSourceOverride(forced: String?, fallback: SourceFormat): SourceFormat {
        if (forced == null) return fallback
        return runCatching { SourceFormat.valueOf(forced) }.getOrDefault(fallback)
    }

    private fun cleanBaseFileName(name: String): String {
        val clean = name.replace('\\', '/').substringAfterLast('/').trim()
        return clean.ifBlank { "file" }
    }

    private fun splitBaseAndExt(name: String): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        return if (dot in 1 until name.lastIndex) {
            name.substring(0, dot) to name.substring(dot + 1)
        } else {
            name to "bin"
        }
    }
}
