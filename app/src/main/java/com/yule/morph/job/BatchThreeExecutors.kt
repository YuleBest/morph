package com.yule.morph.job

import android.content.Context
import com.yule.morph.conversion.ArchiveCodec
import com.yule.morph.conversion.AudioOutputFormat
import com.yule.morph.conversion.EmlCodec
import com.yule.morph.conversion.FfmpegCommandBuilder
import com.yule.morph.conversion.FfmpegException
import com.yule.morph.conversion.FfmpegRunner
import com.yule.morph.conversion.FormatDetector
import com.yule.morph.conversion.GeoCodec
import com.yule.morph.conversion.MeshCodec
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.conversion.VcfIcsCodec
import com.yule.morph.storage.JobWorkspace
import com.yule.morph.storage.OutputCategory
import com.yule.morph.storage.OutputCommitter
import com.yule.morph.storage.SavedOutput
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job

object BatchThreeExecutors {
    private const val MAX_TEXT_BYTES = 80L * 1024L * 1024L

    private fun resolveSource(forced: String?, staged: File, displayName: String): SourceFormat {
        forced?.let { raw -> runCatching { SourceFormat.valueOf(raw) }.getOrNull()?.let { return it } }
        val head = staged.inputStream().use { it.readNBytes(256 * 1024) }
        return FormatDetector.detect(head, displayName).format
    }

    private fun readText(file: File): String {
        if (file.length() > MAX_TEXT_BYTES) throw IllegalArgumentException("文本文件超过 80MB 处理上限")
        return FormatDetector.decodeTextWithFallback(file.readBytes())
    }

    suspend fun runVcfOrIcs(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少通讯录/日程文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val text = readText(staged)
        val base = task.outputBaseName.ifBlank { info.baseName }
        val token = task.targetToken?.lowercase().orEmpty()

        return when (task.mode) {
            ConversionMode.VCF -> if (token == "vcf") {
                val vcf = VcfIcsCodec.csvToVcf(text)
                val out = File(workDir, "contacts.vcf").apply { writeText(vcf, Charsets.UTF_8) }
                OutputCommitter.commit(context, out, base, "vcf", "text/vcard", OutputCategory.DOWNLOADS, customTreeUri)
            } else {
                val csv = VcfIcsCodec.vcfToCsv(text)
                val out = File(workDir, "contacts.csv").apply { writeText("\uFEFF$csv", Charsets.UTF_8) }
                OutputCommitter.commit(context, out, base, "csv", "text/csv", OutputCategory.DOWNLOADS, customTreeUri)
            }
            else -> if (token == "ics") {
                val ics = VcfIcsCodec.csvToIcs(text)
                val out = File(workDir, "calendar.ics").apply { writeText(ics, Charsets.UTF_8) }
                OutputCommitter.commit(context, out, base, "ics", "text/calendar", OutputCategory.DOWNLOADS, customTreeUri)
            } else {
                val csv = VcfIcsCodec.icsToCsv(text)
                val out = File(workDir, "events.csv").apply { writeText("\uFEFF$csv", Charsets.UTF_8) }
                OutputCommitter.commit(context, out, base, "csv", "text/csv", OutputCategory.DOWNLOADS, customTreeUri)
            }
        }
    }

    suspend fun runGeo(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少地理数据文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val text = readText(staged)
        val source = resolveSource(task.forcedSourceFormat, staged, info.displayName)
        val srcFmt = when (source) {
            SourceFormat.GEOJSON, SourceFormat.KML, SourceFormat.GPX -> source
            else -> when (info.extension) {
                "kml" -> SourceFormat.KML
                "gpx" -> SourceFormat.GPX
                else -> SourceFormat.GEOJSON
            }
        }
        val token = task.targetToken?.lowercase() ?: "geojson"
        val result = GeoCodec.convert(srcFmt, token, text)
        val (ext, mime) = when (token) {
            "kml" -> "kml" to "application/vnd.google-earth.kml+xml"
            "gpx" -> "gpx" to "application/gpx+xml"
            "csv" -> "csv" to "text/csv"
            else -> "geojson" to "application/geo+json"
        }
        val out = File(workDir, "geo_out.$ext")
        out.writeText(if (ext == "csv") "\uFEFF$result" else result, Charsets.UTF_8)
        return OutputCommitter.commit(context, out, task.outputBaseName.ifBlank { info.baseName }, ext, mime, OutputCategory.DOWNLOADS, customTreeUri)
    }

    suspend fun runMesh(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 3D 模型文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        if (staged.length() > 512L * 1024 * 1024) throw IllegalArgumentException("3D 模型文件超过 512MB")
        onProgress(null)
        val token = task.targetToken?.lowercase() ?: "obj"
        val base = task.outputBaseName.ifBlank { info.baseName }
        if (token == "stl") {
            val mesh = MeshCodec.parseObj(readText(staged))
            val out = File(workDir, "model.stl").apply { writeBytes(MeshCodec.toStlBinary(mesh)) }
            return OutputCommitter.commit(context, out, base, "stl", "model/stl", OutputCategory.DOWNLOADS, customTreeUri)
        } else {
            val mesh = MeshCodec.parseStl(staged.readBytes())
            val out = File(workDir, "model.obj").apply { writeText(MeshCodec.toObj(mesh), Charsets.UTF_8) }
            return OutputCommitter.commit(context, out, base, "obj", "text/plain", OutputCategory.DOWNLOADS, customTreeUri)
        }
    }

    suspend fun runEml(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 EML 邮件文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        if (staged.length() > 512L * 1024 * 1024) throw IllegalArgumentException("邮件文件超过 512MB")
        onProgress(null)
        val msg = EmlCodec.parse(staged.readBytes())
        val token = task.targetToken?.lowercase() ?: "html"
        val base = task.outputBaseName.ifBlank { info.baseName }

        return when (token) {
            "txt" -> {
                val out = File(workDir, "mail.txt").apply { writeText(EmlCodec.toTxt(msg), Charsets.UTF_8) }
                OutputCommitter.commit(context, out, base, "txt", "text/plain", OutputCategory.DOWNLOADS, customTreeUri)
            }
            "zip" -> {
                val out = File(workDir, "attachments.zip")
                ZipOutputStream(out.outputStream().buffered()).use { zip ->
                    if (msg.attachments.isEmpty()) {
                        zip.putNextEntry(ZipEntry("邮件正文.txt"))
                        zip.write(EmlCodec.toTxt(msg).toByteArray(Charsets.UTF_8))
                        zip.closeEntry()
                    } else {
                        val usedNames = mutableSetOf<String>()
                        for (att in msg.attachments) {
                            currentCoroutineContext().ensureActive()
                            var name = ArchiveCodec.sanitizeRelativePath(att.fileName).replace('/', '_')
                            var n = 1
                            while (!usedNames.add(name)) {
                                val dot = name.lastIndexOf('.')
                                name = if (dot > 0) "${name.substring(0, dot)}_$n${name.substring(dot)}" else "${name}_$n"
                                n++
                            }
                            zip.putNextEntry(ZipEntry(name))
                            zip.write(att.bytes)
                            zip.closeEntry()
                        }
                    }
                }
                OutputCommitter.commit(context, out, base, "zip", "application/zip", OutputCategory.DOWNLOADS, customTreeUri)
            }
            else -> {
                val out = File(workDir, "mail.html").apply { writeText(EmlCodec.toHtml(msg), Charsets.UTF_8) }
                OutputCommitter.commit(context, out, base, "html", "text/html", OutputCategory.DOWNLOADS, customTreeUri)
            }
        }
    }

    suspend fun runAudioTool(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        if (task.inputs.isEmpty()) throw IllegalArgumentException("缺少音频文件")
        val bin = FfmpegRunner.resolveBinary(context).absolutePath
        val token = task.targetToken?.lowercase().orEmpty()
        val base = task.outputBaseName.ifBlank { task.inputs.first().baseName }

        if (token.startsWith("merge_")) {
            val fmt = when (token) {
                "merge_flac" -> AudioOutputFormat.FLAC
                "merge_m4a" -> AudioOutputFormat.M4A
                else -> AudioOutputFormat.MP3
            }
            val wavPaths = mutableListOf<String>()
            for ((i, info) in task.inputs.withIndex()) {
                currentCoroutineContext().ensureActive()
                onProgress(i.toFloat() / (task.inputs.size + 1))
                val staged = JobWorkspace.stageInput(context, info, workDir, i)
                val wav = File(workDir, "norm_${i}.wav")
                FfmpegRunner.run(
                    command = FfmpegCommandBuilder.buildAudioToPcmWav(bin, staged.absolutePath, wav.absolutePath),
                    durationUs = null,
                    onProgress = { }
                )
                wavPaths.add(wav.absolutePath)
            }
            val listFile = File(workDir, "merge_list.txt").apply {
                writeText(FfmpegCommandBuilder.buildConcatWavListFile(wavPaths), Charsets.UTF_8)
            }
            val outFile = File(workDir, "merged.${fmt.extension}")
            FfmpegRunner.run(
                command = FfmpegCommandBuilder.buildAudioConcat(bin, listFile.absolutePath, outFile.absolutePath, fmt),
                durationUs = null,
                onProgress = onProgress
            )
            return OutputCommitter.commit(context, outFile, base, fmt.extension, fmt.mimeType, OutputCategory.MUSIC, customTreeUri)
        }

        val info = task.inputs.first()
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        val format = AudioOutputFormat.M4A
        val outFile = File(workDir, "audio_out.${format.extension}")
        onProgress(null)

        when (token) {
            "speed_m4a" -> {
                val speed = task.audioToolParams?.speed ?: 1.5f
                FfmpegRunner.run(
                    command = FfmpegCommandBuilder.buildAudioSpeed(bin, staged.absolutePath, outFile.absolutePath, format, speed),
                    durationUs = null, onProgress = onProgress
                )
            }
            "trim_m4a" -> {
                val start = FfmpegCommandBuilder.parseTimeSeconds(task.audioToolParams?.startTime ?: "")
                    ?: throw IllegalArgumentException("请填写有效的开始时间（例如 0、15 或 01:30）")
                val endRaw = task.audioToolParams?.endTime?.trim().orEmpty()
                val endSec = if (endRaw.isNotEmpty()) {
                    FfmpegCommandBuilder.parseTimeSeconds(endRaw)
                        ?: throw IllegalArgumentException("结束时间格式无效（示例：90 或 02:30）")
                } else null
                if (endSec != null && endSec <= start) throw IllegalArgumentException("结束时间必须晚于开始时间")
                FfmpegRunner.run(
                    command = FfmpegCommandBuilder.buildAudioTrim(bin, staged.absolutePath, outFile.absolutePath, format, start, endSec?.let { it - start }),
                    durationUs = null, onProgress = onProgress
                )
            }
            "loudnorm_mp3", "loudnorm_m4a" -> {
                val fmt = if (token == "loudnorm_mp3") AudioOutputFormat.MP3 else AudioOutputFormat.M4A
                val targetOut = File(workDir, "loudnorm_out.${fmt.extension}")
                FfmpegRunner.run(
                    command = FfmpegCommandBuilder.buildAudioFilterGraph(bin, staged.absolutePath, targetOut.absolutePath, fmt, filterGraph = "loudnorm=I=-16:TP=-1.5:LRA=11"),
                    durationUs = null, onProgress = onProgress
                )
                return OutputCommitter.commit(context, targetOut, base, fmt.extension, fmt.mimeType, OutputCategory.MUSIC, customTreeUri)
            }
            "denoise_m4a" -> {
                FfmpegRunner.run(
                    command = FfmpegCommandBuilder.buildAudioFilterGraph(bin, staged.absolutePath, outFile.absolutePath, format, filterGraph = "afftdn=nr=12"),
                    durationUs = null, onProgress = onProgress
                )
            }
            "fade_m4a" -> {
                val durUs: Long = runCatching { MediaProbe.audioDurationUsOfFile(staged) }.getOrNull() ?: 0L
                val durSec = if (durUs > 0) durUs / 1_000_000.0 else 60.0
                val p = task.audioToolParams ?: AudioToolParams()
                val fadeIn = p.fadeInSec.coerceIn(0f, 60f)
                val fadeOut = p.fadeOutSec.coerceIn(0f, 60f)
                val filters = mutableListOf<String>()
                if (fadeIn > 0f) filters.add("afade=t=in:st=0:d=$fadeIn")
                if (fadeOut > 0f) {
                    val startOut = (durSec - fadeOut).coerceAtLeast(0.0)
                    filters.add("afade=t=out:st=${"%.3f".format(java.util.Locale.US, startOut)}:d=$fadeOut")
                }
                FfmpegRunner.run(
                    command = FfmpegCommandBuilder.buildAudioFilterGraph(bin, staged.absolutePath, outFile.absolutePath, format, filterGraph = filters.joinToString(",").ifBlank { null }),
                    durationUs = null, onProgress = onProgress
                )
            }
            "gain_m4a" -> {
                val db = task.audioToolParams?.gainDb ?: 3f
                FfmpegRunner.run(
                    command = FfmpegCommandBuilder.buildAudioFilterGraph(bin, staged.absolutePath, outFile.absolutePath, format, filterGraph = "volume=${db}dB"),
                    durationUs = null, onProgress = onProgress
                )
            }
            "clean_m4a" -> {
                FfmpegRunner.run(
                    command = FfmpegCommandBuilder.buildAudioFilterGraph(bin, staged.absolutePath, outFile.absolutePath, format, filterGraph = "highpass=f=80,afftdn=nr=8"),
                    durationUs = null, onProgress = onProgress
                )
            }
            else -> {
                try {
                    FfmpegRunner.run(
                        command = FfmpegCommandBuilder.buildAudioStreamCopyToMp4(bin, staged.absolutePath, outFile.absolutePath),
                        durationUs = null, onProgress = onProgress
                    )
                } catch (e: FfmpegException) {
                    // Codec not supported in MP4 container by stream copy: fallback to AAC re-encode.
                    val params = AudioParams(format = AudioOutputFormat.M4A, bitrate = "192k")
                    FfmpegRunner.run(
                        command = FfmpegCommandBuilder.buildAudio(bin, staged.absolutePath, outFile.absolutePath, params),
                        durationUs = MediaProbe.audioDurationUsOfFile(staged), onProgress = onProgress
                    )
                }
            }
        }

        if (!outFile.isFile || outFile.length() == 0L) throw IOException("音频处理未生成有效输出文件")
        return OutputCommitter.commit(context, outFile, base, format.extension, format.mimeType, OutputCategory.MUSIC, customTreeUri)
    }

    suspend fun runPdfRotate(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 PDF 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val out = File(workDir, "rotated.pdf")
        PdfBoxTool.rotatePages(context, staged, task.pdfParams?.pageRange ?: "", task.pdfParams?.rotationDegrees ?: 90, out)
        return OutputCommitter.commit(context, out, task.outputBaseName.ifBlank { info.baseName }, "pdf", "application/pdf", OutputCategory.DOWNLOADS, customTreeUri)
    }

    suspend fun runPdfSplit(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 PDF 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val zipOut = File(workDir, "pdf_parts.zip")
        val job = currentCoroutineContext().job
        val parts = PdfBoxTool.splitPdfToZip(context, staged, task.pdfParams?.splitPages ?: 1, zipOut) {
            job.ensureActive()
        }
        onProgress(1f)
        val saved = OutputCommitter.commit(context, zipOut, task.outputBaseName.ifBlank { info.baseName }, "zip", "application/zip", OutputCategory.DOWNLOADS, customTreeUri)
        return saved.copy(displayPath = "${saved.displayPath}（共 $parts 份 PDF）")
    }
}
