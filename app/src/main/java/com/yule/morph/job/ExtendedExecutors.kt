package com.yule.morph.job

import android.content.Context
import com.yule.morph.conversion.FfmpegCommandBuilder
import com.yule.morph.conversion.FfmpegRunner
import com.yule.morph.conversion.FormatDetector
import com.yule.morph.conversion.ImageMath
import com.yule.morph.conversion.OfficeTextCodec
import com.yule.morph.conversion.SubtitleCodec
import com.yule.morph.storage.JobWorkspace
import com.yule.morph.storage.OutputCategory
import com.yule.morph.storage.OutputCommitter
import com.yule.morph.storage.SavedOutput
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExtendedExecutors {
    private const val MAX_TEXT_INPUT_BYTES = 200L * 1024L * 1024L

    suspend fun runVideoToGif(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入视频")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val params = task.videoParams ?: VideoMediaParams()
        val outFile = File(workDir, "video_output.gif")
        FfmpegRunner.run(
            FfmpegCommandBuilder.buildVideoToGif(
                FfmpegRunner.resolveBinary(context).absolutePath, staged.absolutePath, outFile.absolutePath, params
            ),
            MediaProbe.videoDurationUsOfFile(staged),
            onProgress
        )
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { info.baseName }, "gif", "image/gif",
            OutputCategory.PICTURES, customTreeUri
        )
    }

    suspend fun runVideoToFrames(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入视频")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val params = task.videoParams ?: VideoMediaParams()
        val framesDir = File(workDir, "video_frames").apply { mkdirs() }
        val ext = if (params.frameJpeg) "jpg" else "png"
        val pattern = File(framesDir, "frame_%04d.$ext").absolutePath

        FfmpegRunner.run(
            FfmpegCommandBuilder.buildVideoToFrames(
                FfmpegRunner.resolveBinary(context).absolutePath, staged.absolutePath, pattern, params
            ),
            MediaProbe.videoDurationUsOfFile(staged),
            onProgress
        )
        val frames = framesDir.listFiles { f -> f.isFile && f.extension.lowercase() in setOf("png", "jpg") }
            ?.sortedBy { it.name }.orEmpty()
        if (frames.isEmpty()) throw IOException("没有抽取到画面（可减小抽帧间隔重试）")

        val zipFile = File(workDir, "video_frames.zip")
        zipFiles(frames, zipFile)
        return OutputCommitter.commit(
            context, zipFile, task.outputBaseName.ifBlank { info.baseName }, "zip", "application/zip",
            OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runGifToApng(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入 GIF")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val vp = task.videoParams ?: VideoMediaParams(maxDimension = 720)
        val outFile = File(workDir, "apng_output.png")
        FfmpegRunner.run(
            FfmpegCommandBuilder.buildGifToApng(
                FfmpegRunner.resolveBinary(context).absolutePath, staged.absolutePath, outFile.absolutePath,
                vp.maxDimension, vp.loopForever
            ),
            MediaProbe.videoDurationUsOfFile(staged),
            onProgress
        )
        return commitApng(context, outFile, task.outputBaseName, info, customTreeUri)
    }

    suspend fun runApngToGif(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入 APNG")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val vp = task.videoParams ?: VideoMediaParams(maxDimension = null)
        val outFile = File(workDir, "from_apng.gif")
        FfmpegRunner.run(
            FfmpegCommandBuilder.buildApngToGif(
                FfmpegRunner.resolveBinary(context).absolutePath, staged.absolutePath, outFile.absolutePath,
                vp.maxDimension, vp.loopForever
            ),
            MediaProbe.videoDurationUsOfFile(staged),
            onProgress
        )
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { info.baseName }, "gif", "image/gif",
            OutputCategory.PICTURES, customTreeUri
        )
    }

    suspend fun runImagesToApng(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        if (task.inputs.isEmpty()) throw IllegalArgumentException("合成 APNG 至少需要 1 张图片")
        val gifParams = task.gifParams ?: GifParams(maxDimension = 720)
        val fps = gifParams.fps.coerceIn(1, 50)
        val staged = task.inputs.mapIndexed { i, info -> JobWorkspace.stageInput(context, info, workDir, i) }
        val prepared = staged.map { JobWorkspace.ensureDecodableForFfmpeg(it, workDir) }
        val firstSize = MediaProbe.orientedImageSize(prepared.first())
        val (tw, th) = if (firstSize != null && (gifParams.maxDimension ?: 0) > 0) {
            ImageMath.fitWithin(firstSize.first, firstSize.second, gifParams.maxDimension)
        } else {
            null to null
        }
        val concatFile = File(workDir, "apng_concat.txt")
        concatFile.writeText(FfmpegCommandBuilder.buildConcatListFile(prepared.map { it.absolutePath }, 1.0 / fps))
        val outFile = File(workDir, "images_apng.png")
        FfmpegRunner.run(
            FfmpegCommandBuilder.buildImagesToApng(
                FfmpegRunner.resolveBinary(context).absolutePath, concatFile.absolutePath,
                outFile.absolutePath, gifParams, tw, th
            ),
            (prepared.size * 1_000_000L / fps).coerceAtLeast(100_000L),
            onProgress
        )
        return commitApng(context, outFile, task.outputBaseName, task.inputs.first(), customTreeUri)
    }

    suspend fun runImagesToPdf(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        if (task.inputs.isEmpty()) throw IllegalArgumentException("合成 PDF 至少需要 1 张图片")
        onProgress(null)
        val prepDir = File(workDir, "pdf_prep").apply { mkdirs() }
        val staged = task.inputs.mapIndexed { i, info -> JobWorkspace.stageInput(context, info, prepDir, i) }
        val decodable = staged.map { JobWorkspace.ensureDecodableForFfmpeg(it, prepDir) }
        val outFile = File(workDir, "images_output.pdf")
        PdfImageConverter.imagesToPdf(decodable, task.pdfParams ?: PdfParams(), outFile)
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName, "pdf", "application/pdf",
            OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runPdfToImages(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入 PDF")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val params = task.pdfParams ?: PdfParams()
        val targetJpg = task.targetToken?.lowercase() == "jpg" || (task.targetToken == null && params.jpgOutput)
        val renderedDir = File(workDir, "pdf_pages")
        val files = PdfImageConverter.pdfToImages(staged, renderedDir, params, targetJpg, onProgress)
        if (files.isEmpty()) throw IOException("没有渲染出任何 PDF 页面")

        if (params.saveAsZip) {
            val zipFile = File(workDir, "pdf_pages.zip")
            zipFiles(files, zipFile)
            return OutputCommitter.commit(
                context, zipFile, task.outputBaseName.ifBlank { info.baseName }, "zip", "application/zip",
                OutputCategory.DOWNLOADS, customTreeUri
            )
        }

        val ext = if (targetJpg) "jpg" else "png"
        val mime = if (targetJpg) "image/jpeg" else "image/png"
        val base = task.outputBaseName.ifBlank { info.baseName }
        var first: SavedOutput? = null
        val allSaved = mutableListOf<SavedOutput>()
        files.forEachIndexed { index, pageFile ->
            val saved = OutputCommitter.commit(
                context, pageFile, "${base}_p${index + 1}", ext, mime, OutputCategory.PICTURES, customTreeUri
            )
            allSaved += saved
            if (first == null) first = saved
        }
        val f = first ?: throw IOException("未保存任何页面图片")
        return f.copy(displayPath = "${f.displayPath.substringBeforeLast('/')}（共 ${files.size} 张，首张 ${f.displayPath.substringAfterLast('/')}）", sizeBytes = allSaved.sumOf { it.sizeBytes.coerceAtLeast(0L) }, allOutputs = allSaved)
    }

    suspend fun runSubtitle(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        // Blocking lightweight text work on IO dispatcher via small thread? Caller runs suspend; read directly is fast for subtitles.
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少字幕文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val text = FormatDetector.decodeTextWithFallback(readSmallBytes(staged))
        onProgress(null)
        val forcedName = task.forcedSourceFormat
        val sourceFormat = when (forcedName) {
            "SRT" -> com.yule.morph.conversion.SubtitleFormat.SRT
            "VTT" -> com.yule.morph.conversion.SubtitleFormat.VTT
            "ASS" -> com.yule.morph.conversion.SubtitleFormat.ASS
            "LRC" -> com.yule.morph.conversion.SubtitleFormat.LRC
            "SMI" -> com.yule.morph.conversion.SubtitleFormat.SMI
            "TTML" -> com.yule.morph.conversion.SubtitleFormat.TTML
            "MICRODVD" -> com.yule.morph.conversion.SubtitleFormat.MICRODVD
            else -> SubtitleCodec.detectFormat(text, info.extension)
        }
        val fps = task.subtitleParams?.fps ?: 25.0
        val cues = SubtitleCodec.parse(text, sourceFormat, fps)
        if (cues.isEmpty()) throw IllegalArgumentException("未解析到字幕条目，可在上方手动修改「源格式」后重试")
        val target = SubtitleCodec.parseFormatToken(task.targetToken)
        val strip = task.subtitleParams?.stripTags ?: true
        val outText = SubtitleCodec.serialize(cues, target, strip, fps)
        val outFile = File(workDir, "subtitle_out.${target.extension}")
        outFile.writeText(outText, Charsets.UTF_8)
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { info.baseName },
            target.extension, target.mimeType, OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runXlsxToCsv(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 XLSX 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val sheets = OfficeTextCodec.xlsxToCsvSheets(readSmallBytes(staged))
        val base = task.outputBaseName.ifBlank { info.baseName }
        return if (sheets.size == 1) {
            val outFile = File(workDir, "sheet.csv")
            outFile.writeBytes(OfficeTextCodec.toUtf8CsvBytes(sheets[0].second))
            OutputCommitter.commit(context, outFile, base, "csv", "text/csv", OutputCategory.DOWNLOADS, customTreeUri)
        } else {
            val zipFile = File(workDir, "sheets.zip")
            zipFile.writeBytes(OfficeTextCodec.sheetsToZip(sheets))
            OutputCommitter.commit(context, zipFile, base, "zip", "application/zip", OutputCategory.DOWNLOADS, customTreeUri)
        }
    }

    suspend fun runCsvToXlsx(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 CSV 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val text = FormatDetector.decodeTextWithFallback(readSmallBytes(staged))
        val xlsxBytes = OfficeTextCodec.csvToXlsx(text, sheetName = info.baseName)
        val outFile = File(workDir, "sheet_out.xlsx")
        outFile.writeBytes(xlsxBytes)
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { info.baseName }, "xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runDocxToText(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 DOCX 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val isMarkdown = task.targetToken?.lowercase() == "md"
        val text = OfficeTextCodec.docxToText(readSmallBytes(staged), markdown = isMarkdown)
        val ext = if (isMarkdown) "md" else "txt"
        val mime = if (isMarkdown) "text/markdown" else "text/plain"
        val outFile = File(workDir, "docx_out.$ext")
        outFile.writeText(text, Charsets.UTF_8)
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { info.baseName }, ext, mime,
            OutputCategory.DOWNLOADS, customTreeUri
        )
    }

    suspend fun runVector(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 SVG 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val svgText = VectorImageConverter.readSvgText(staged)
        val token = task.targetToken?.lowercase() ?: "png"
        val outFile = File(workDir, "vector_out.$token")
        VectorImageConverter.convert(svgText, outFile, token, task.vectorParams ?: VectorParams())
        val (mime, category) = when (token) {
            "png" -> "image/png" to OutputCategory.PICTURES
            "pdf" -> "application/pdf" to OutputCategory.DOWNLOADS
            else -> "image/svg+xml" to OutputCategory.DOWNLOADS
        }
        return OutputCommitter.commit(
            context, outFile, task.outputBaseName.ifBlank { info.baseName }, token, mime, category, customTreeUri
        )
    }

    internal suspend fun zipFiles(files: List<File>, zipFile: File) {
        ZipOutputStream(zipFile.outputStream().buffered(64 * 1024)).use { zip ->
            for (file in files) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                zip.putNextEntry(ZipEntry(file.name).apply { time = System.currentTimeMillis() })
                file.inputStream().use { it.copyTo(zip, 32 * 1024) }
                zip.closeEntry()
            }
        }
    }

    private fun readSmallBytes(file: File): ByteArray {
        if (file.length() > MAX_TEXT_INPUT_BYTES) throw IllegalArgumentException("文件超过 200MB，不适合文本/表格转换")
        return file.readBytes()
    }

    private fun commitApng(
        context: Context, outFile: File, baseName: String, firstInput: InputFileInfo, customTreeUri: String?
    ): SavedOutput = OutputCommitter.commit(
        context, outFile, baseName.ifBlank { firstInput.baseName }, "png", "image/png",
        OutputCategory.PICTURES, customTreeUri
    )
}
