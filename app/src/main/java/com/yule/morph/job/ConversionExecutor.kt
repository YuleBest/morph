package com.yule.morph.job

import android.content.Context
import com.yule.morph.conversion.FfmpegCommandBuilder
import com.yule.morph.conversion.FfmpegException
import com.yule.morph.conversion.FfmpegRunner
import com.yule.morph.conversion.ImageMath
import com.yule.morph.conversion.ImageOutputFormat
import com.yule.morph.data.SettingsRepository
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

object ConversionExecutor {
    suspend fun execute(
        context: Context,
        task: ConversionTask,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val workDir = JobWorkspace.createJobDir(context, task.id)
        workDir.listFiles()?.forEach { JobWorkspace.deleteRecursively(it) }
        try {
            val customTreeUri = SettingsRepository.outputTreeUri.value
            return when (task.mode) {
                ConversionMode.AUDIO -> runAudio(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.IMAGE -> runImage(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.GIF_TO_WEBP -> runGifToWebp(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.GIF_TO_FRAMES -> runGifToFrames(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.IMAGES_TO_GIF -> runImagesToGif(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.VIDEO_TO_GIF -> ExtendedExecutors.runVideoToGif(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.VIDEO_TO_FRAMES -> ExtendedExecutors.runVideoToFrames(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.GIF_TO_APNG -> ExtendedExecutors.runGifToApng(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.APNG_TO_GIF -> ExtendedExecutors.runApngToGif(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.IMAGES_TO_APNG -> ExtendedExecutors.runImagesToApng(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.IMAGES_TO_PDF -> ExtendedExecutors.runImagesToPdf(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PDF_TO_IMAGES -> ExtendedExecutors.runPdfToImages(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.SUBTITLE -> ExtendedExecutors.runSubtitle(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.XLSX_TO_CSV -> ExtendedExecutors.runXlsxToCsv(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.CSV_TO_XLSX -> ExtendedExecutors.runCsvToXlsx(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.DOCX_TO_TEXT -> ExtendedExecutors.runDocxToText(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.VECTOR -> ExtendedExecutors.runVector(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.EBOOK -> BatchTwoExecutors.runEbook(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.CBZ_TO_PDF -> BatchTwoExecutors.runCbzToPdf(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PDF_TO_CBZ -> BatchTwoExecutors.runPdfToCbz(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PDF_MERGE -> BatchTwoExecutors.runPdfMerge(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PDF_EXTRACT -> BatchTwoExecutors.runPdfExtract(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.ARCHIVE_PACK -> BatchTwoExecutors.runArchivePack(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.ARCHIVE_EXTRACT -> BatchTwoExecutors.runArchiveExtract(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PALETTE -> BatchTwoExecutors.runPalette(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PLAYLIST -> BatchTwoExecutors.runPlaylist(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.MARKUP_DATA -> BatchTwoExecutors.runMarkupData(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.VCF, ConversionMode.ICS -> BatchThreeExecutors.runVcfOrIcs(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.GEO -> BatchThreeExecutors.runGeo(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.MESH -> BatchThreeExecutors.runMesh(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.EML -> BatchThreeExecutors.runEml(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.AUDIO_TOOL -> BatchThreeExecutors.runAudioTool(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PDF_ROTATE -> BatchThreeExecutors.runPdfRotate(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PDF_SPLIT -> BatchThreeExecutors.runPdfSplit(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.OFFICE_EXTRA -> BatchFourExecutors.runOfficeExtra(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.PSD -> BatchFourExecutors.runPsd(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.QR -> BatchFourExecutors.runQr(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.FONT_CONVERT -> BatchFourExecutors.runFontConvert(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.STRUCTURED_DATA -> BatchFourExecutors.runStructuredData(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.LIGHT_MARKUP -> BatchFourExecutors.runLightMarkup(context, task, workDir, customTreeUri, onProgress)
                ConversionMode.MHTML -> BatchFourExecutors.runMhtml(context, task, workDir, customTreeUri, onProgress)
            }
        } finally {
            JobWorkspace.deleteRecursively(workDir)
        }
    }

    private suspend fun runAudio(
        context: Context,
        task: ConversionTask,
        workDir: File,
        customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val inputInfo = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入音频文件")
        val staged = JobWorkspace.stageInput(context, inputInfo, workDir, 0)
        val durationUs = MediaProbe.audioDurationUsOfFile(staged)
        val params = task.audioParams ?: AudioParams()
        val outFile = File(workDir, "output.${params.format.extension}")
        val bin = FfmpegRunner.resolveBinary(context).absolutePath

        FfmpegRunner.run(
            command = FfmpegCommandBuilder.buildAudio(bin, staged.absolutePath, outFile.absolutePath, params),
            durationUs = durationUs,
            onProgress = onProgress
        )
        return OutputCommitter.commit(
            context = context,
            sourceFile = outFile,
            baseName = task.outputBaseName.ifBlank { inputInfo.baseName },
            extension = params.format.extension,
            mimeType = params.format.mimeType,
            category = OutputCategory.MUSIC,
            customTreeUri = customTreeUri
        )
    }

    private suspend fun runImage(
        context: Context,
        task: ConversionTask,
        workDir: File,
        customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val inputInfo = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入图片文件")
        val staged = JobWorkspace.stageInput(context, inputInfo, workDir, 0)
        val decodable = JobWorkspace.ensureDecodableForFfmpeg(staged, workDir)
        val params = task.imageParams ?: ImageParams()
        val outFile = File(workDir, "output.${params.format.extension}")

        if (params.format == ImageOutputFormat.ICO || params.format == ImageOutputFormat.ICNS) {
            onProgress(null)
            if (params.format == ImageOutputFormat.ICNS) {
                IconRenderer.renderIcns(decodable, outFile)
            } else {
                IconRenderer.renderIco(decodable, outFile)
            }
            return OutputCommitter.commit(
                context = context,
                sourceFile = outFile,
                baseName = task.outputBaseName.ifBlank { inputInfo.baseName },
                extension = params.format.extension,
                mimeType = params.format.mimeType,
                category = OutputCategory.DOWNLOADS,
                customTreeUri = customTreeUri
            )
        }

        var targetW: Int? = null
        var targetH: Int? = null
        val maxDim = params.maxDimension?.takeIf { it > 0 }
        if (maxDim != null) {
            val size = MediaProbe.orientedImageSize(decodable)
            if (size != null) {
                val (w, h) = ImageMath.fitWithin(
                    size.first, size.second, maxDim,
                    allowUpscale = false,
                    even = params.format == ImageOutputFormat.JPG
                )
                targetW = w
                targetH = h
            }
        }

        val bin = FfmpegRunner.resolveBinary(context).absolutePath
        FfmpegRunner.run(
            command = FfmpegCommandBuilder.buildStaticImage(
                binaryPath = bin,
                inputPath = decodable.absolutePath,
                outputPath = outFile.absolutePath,
                params = params,
                targetWidth = targetW,
                targetHeight = targetH,
                scaleOverride = null
            ),
            durationUs = null,
            onProgress = onProgress
        )
        val category = if (params.format.inSystemGallery) OutputCategory.PICTURES else OutputCategory.DOWNLOADS
        return OutputCommitter.commit(
            context = context,
            sourceFile = outFile,
            baseName = task.outputBaseName.ifBlank { inputInfo.baseName },
            extension = params.format.extension,
            mimeType = params.format.mimeType,
            category = category,
            customTreeUri = customTreeUri
        )
    }

    private suspend fun runGifToWebp(
        context: Context,
        task: ConversionTask,
        workDir: File,
        customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val inputInfo = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入 GIF 文件")
        val staged = JobWorkspace.stageInput(context, inputInfo, workDir, 0)
        val imageParams = (task.imageParams ?: ImageParams(format = ImageOutputFormat.WEBP)).copy(format = ImageOutputFormat.WEBP)
        val durationUs = MediaProbe.videoDurationUsOfFile(staged)
        val size = MediaProbe.orientedImageSize(staged)
        val (targetW, targetH) = if (size != null && (imageParams.maxDimension ?: 0) > 0) {
            val (w, h) = ImageMath.fitWithin(size.first, size.second, imageParams.maxDimension)
            w to h
        } else {
            null to null
        }

        val outFile = File(workDir, "output.webp")
        val bin = FfmpegRunner.resolveBinary(context).absolutePath
        FfmpegRunner.run(
            command = FfmpegCommandBuilder.buildGifToWebp(
                bin, staged.absolutePath, outFile.absolutePath, imageParams, targetW, targetH
            ),
            durationUs = durationUs,
            onProgress = onProgress
        )
        return OutputCommitter.commit(
            context = context,
            sourceFile = outFile,
            baseName = task.outputBaseName.ifBlank { inputInfo.baseName },
            extension = "webp",
            mimeType = "image/webp",
            category = OutputCategory.PICTURES,
            customTreeUri = customTreeUri
        )
    }

    private suspend fun runGifToFrames(
        context: Context,
        task: ConversionTask,
        workDir: File,
        customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val inputInfo = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入 GIF 文件")
        val staged = JobWorkspace.stageInput(context, inputInfo, workDir, 0)
        val gifParams = task.gifParams ?: GifParams()
        val framesDir = File(workDir, "frames").apply { mkdirs() }
        val ext = if (gifParams.exportJpeg) "jpg" else "png"
        val pattern = File(framesDir, "frame_%04d.$ext").absolutePath

        val bin = FfmpegRunner.resolveBinary(context).absolutePath
        FfmpegRunner.run(
            command = FfmpegCommandBuilder.buildGifToPngFrames(
                bin, staged.absolutePath, pattern,
                jpegQuality = if (gifParams.exportJpeg) gifParams.frameQuality else null
            ),
            durationUs = MediaProbe.videoDurationUsOfFile(staged),
            onProgress = onProgress
        )

        val frameFiles = framesDir.listFiles { f ->
            f.isFile && f.extension.lowercase() in setOf("png", "jpg")
        }?.sortedBy { it.name }.orEmpty()
        if (frameFiles.isEmpty()) {
            throw FfmpegException(0, "未从该 GIF 中提取到任何帧")
        }

        val zipFile = File(workDir, "frames_output.zip")
        ZipOutputStream(zipFile.outputStream().buffered(64 * 1024)).use { zip ->
            frameFiles.forEach { frame ->
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                zip.putNextEntry(ZipEntry(frame.name).apply { time = task.createdAt })
                frame.inputStream().use { it.copyTo(zip, 32 * 1024) }
                zip.closeEntry()
            }
        }

        return OutputCommitter.commit(
            context = context,
            sourceFile = zipFile,
            baseName = task.outputBaseName.ifBlank { inputInfo.baseName },
            extension = "zip",
            mimeType = "application/zip",
            category = OutputCategory.DOWNLOADS,
            customTreeUri = customTreeUri
        )
    }

    private suspend fun runImagesToGif(
        context: Context,
        task: ConversionTask,
        workDir: File,
        customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        if (task.inputs.size < 2) throw IllegalArgumentException("图片合成 GIF 至少需要 2 张图片")
        val gifParams = task.gifParams ?: GifParams()
        val fps = gifParams.fps.coerceIn(1, 50)

        val stagedFiles = task.inputs.mapIndexed { index, info ->
            JobWorkspace.stageInput(context, info, workDir, index)
        }
        val firstSize = MediaProbe.orientedImageSize(stagedFiles.first())
        val (targetW, targetH) = if (firstSize != null && (gifParams.maxDimension ?: 0) > 0) {
            val (w, h) = ImageMath.fitWithin(firstSize.first, firstSize.second, gifParams.maxDimension)
            w to h
        } else {
            null to null
        }

        val concatFile = File(workDir, "concat_list.txt")
        concatFile.writeText(
            FfmpegCommandBuilder.buildConcatListFile(stagedFiles.map { it.absolutePath }, 1.0 / fps)
        )

        val estimatedDurationUs = (task.inputs.size * 1_000_000L / fps).coerceAtLeast(100_000L)
        val outFile = File(workDir, "output.gif")
        val bin = FfmpegRunner.resolveBinary(context).absolutePath
        FfmpegRunner.run(
            command = FfmpegCommandBuilder.buildImagesToGif(
                bin, concatFile.absolutePath, outFile.absolutePath, gifParams, targetW, targetH
            ),
            durationUs = estimatedDurationUs,
            onProgress = onProgress
        )

        return OutputCommitter.commit(
            context = context,
            sourceFile = outFile,
            baseName = task.outputBaseName,
            extension = "gif",
            mimeType = "image/gif",
            category = OutputCategory.PICTURES,
            customTreeUri = customTreeUri
        )
    }

}
