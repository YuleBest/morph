package com.yule.morph.job

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.yule.morph.conversion.FontCodec
import com.yule.morph.conversion.FormatDetector
import com.yule.morph.conversion.LightMarkupCodec
import com.yule.morph.conversion.MhtmlCodec
import com.yule.morph.conversion.OfficeExtraCodec
import com.yule.morph.conversion.OfficeTextCodec
import com.yule.morph.conversion.PngCodec
import com.yule.morph.conversion.PsdCodec
import com.yule.morph.conversion.QrCodec
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.conversion.StructuredDataCodec
import com.yule.morph.storage.JobWorkspace
import com.yule.morph.storage.OutputCategory
import com.yule.morph.storage.OutputCommitter
import com.yule.morph.storage.SavedOutput
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import java.io.ByteArrayInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

object BatchFourExecutors {
    private fun detectSource(task: ConversionTask, staged: File, displayName: String): SourceFormat {
        task.forcedSourceFormat?.let { raw ->
            runCatching { SourceFormat.valueOf(raw) }.getOrNull()?.let { return it }
        }
        val head = staged.inputStream().use { it.readNBytes(256 * 1024) }
        return FormatDetector.detect(head, displayName).format
    }

    suspend fun runOfficeExtra(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少办公文档文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        currentCoroutineContext().ensureActive()
        val bytes = staged.readBytes()
        val source = detectSource(task, staged, info.displayName)
        val token = task.targetToken?.lowercase() ?: "txt"

        val (text, ext) = when {
            source == SourceFormat.PPTX || info.extension == "pptx" -> {
                val md = token == "md"
                OfficeExtraCodec.pptxToText(bytes, markdown = md) to (if (md) "md" else "txt")
            }
            else -> {
                val spreadsheet = isSpreadsheetOdf(bytes, info.extension)
                OfficeExtraCodec.odfExtract(bytes, isSpreadsheet = spreadsheet, targetToken = token)
            }
        }
        val outFile = File(workDir, "office_out.$ext")
        if (ext == "csv") outFile.writeBytes(OfficeTextCodec.toUtf8CsvBytes(text)) else outFile.writeText(text, Charsets.UTF_8)
        val mime = when (ext) {
            "csv" -> "text/csv"
            "md" -> "text/markdown"
            else -> "text/plain"
        }
        return OutputCommitter.commit(context, outFile, task.outputBaseName.ifBlank { info.baseName }, ext, mime, OutputCategory.DOWNLOADS, customTreeUri)
    }

    private fun isSpreadsheetOdf(bytes: ByteArray, extension: String): Boolean {
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var count = 0
                while (count++ < 20) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == "mimetype") {
                        val text = String(zip.readBytes().take(200).toByteArray(), Charsets.UTF_8)
                        return text.contains("spreadsheet", ignoreCase = true)
                    }
                    zip.closeEntry()
                }
            }
        } catch (_: Exception) {
            // Fall back to file extension.
        }
        return extension.equals("ods", ignoreCase = true)
    }

    suspend fun runPsd(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 PSD 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val img = PsdCodec.parseComposite(staged.readBytes())
        currentCoroutineContext().ensureActive()
        val base = task.outputBaseName.ifBlank { info.baseName }
        return if (task.targetToken?.lowercase() == "jpg") {
            val out = File(workDir, "psd_out.jpg")
            val bitmap = Bitmap.createBitmap(img.width, img.height, Bitmap.Config.ARGB_8888)
            try {
                bitmap.setPixels(img.argb, 0, img.width, 0, 0, img.width, img.height)
                FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            } finally {
                bitmap.recycle()
            }
            OutputCommitter.commit(context, out, base, "jpg", "image/jpeg", OutputCategory.PICTURES, customTreeUri)
        } else {
            val pngBytes = PngCodec.encodeRgba(img.width, img.height, img.argb)
            val out = File(workDir, "psd_out.png").apply { writeBytes(pngBytes) }
            OutputCommitter.commit(context, out, base, "png", "image/png", OutputCategory.PICTURES, customTreeUri)
        }
    }

    suspend fun runMhtml(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少 MHTML 文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val bytes = staged.readBytes()
        val token = task.targetToken?.lowercase() ?: "html"
        val base = task.outputBaseName.ifBlank { info.baseName }
        return if (token == "txt") {
            val out = File(workDir, "mhtml.txt").apply { writeText(MhtmlCodec.mhtmlToText(bytes), Charsets.UTF_8) }
            OutputCommitter.commit(context, out, base, "txt", "text/plain", OutputCategory.DOWNLOADS, customTreeUri)
        } else {
            val out = File(workDir, "mhtml.html").apply { writeText(MhtmlCodec.mhtmlToHtml(bytes), Charsets.UTF_8) }
            OutputCommitter.commit(context, out, base, "html", "text/html", OutputCategory.DOWNLOADS, customTreeUri)
        }
    }

    suspend fun runFontConvert(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少字体文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val bytes = staged.readBytes()
        val token = task.targetToken?.lowercase() ?: "woff"
        return if (token == "ttf") {
            val out = File(workDir, "font_out.ttf").apply { writeBytes(FontCodec.woffToTtf(bytes)) }
            OutputCommitter.commit(context, out, task.outputBaseName.ifBlank { info.baseName }, "ttf", "font/ttf", OutputCategory.DOWNLOADS, customTreeUri)
        } else {
            val out = File(workDir, "font_out.woff").apply { writeBytes(FontCodec.ttfToWoff(bytes)) }
            OutputCommitter.commit(context, out, task.outputBaseName.ifBlank { info.baseName }, "woff", "font/woff", OutputCategory.DOWNLOADS, customTreeUri)
        }
    }

    suspend fun runStructuredData(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少配置文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val text = FormatDetector.decodeTextWithFallback(staged.readBytes())
        val source = detectSource(task, staged, info.displayName)
        val sourceName = when (source) {
            SourceFormat.XML, SourceFormat.JSON, SourceFormat.INI, SourceFormat.PROPERTIES, SourceFormat.TOML -> source.name
            else -> when (info.extension) {
                "xml" -> "XML"
                "ini" -> "INI"
                "properties" -> "PROPERTIES"
                "toml" -> "TOML"
                else -> "JSON"
            }
        }
        val (outText, outExt) = StructuredDataCodec.convert(sourceName, task.targetToken?.lowercase() ?: "json", text)
        val outFile = File(workDir, "data_out.$outExt").apply { writeText(outText, Charsets.UTF_8) }
        val mime = when (outExt) {
            "json" -> "application/json"
            "xml" -> "application/xml"
            else -> "text/plain"
        }
        return OutputCommitter.commit(context, outFile, task.outputBaseName.ifBlank { info.baseName }, outExt, mime, OutputCategory.DOWNLOADS, customTreeUri)
    }

    suspend fun runLightMarkup(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少标记文本文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val text = FormatDetector.decodeTextWithFallback(staged.readBytes())
        val source = detectSource(task, staged, info.displayName)
        val sourceName = when (source) {
            SourceFormat.RST, SourceFormat.ADOC, SourceFormat.ORG -> source.name
            else -> when (info.extension) {
                "adoc", "asciidoc" -> "ADOC"
                "org" -> "ORG"
                else -> "RST"
            }
        }
        val (outText, outExt) = LightMarkupCodec.convert(sourceName, task.targetToken?.lowercase() ?: "md", text)
        val outFile = File(workDir, "markup_out.$outExt").apply { writeText(outText, Charsets.UTF_8) }
        val mime = when (outExt) {
            "html" -> "text/html"
            "md" -> "text/markdown"
            else -> "text/plain"
        }
        return OutputCommitter.commit(context, outFile, task.outputBaseName.ifBlank { info.baseName }, outExt, mime, OutputCategory.DOWNLOADS, customTreeUri)
    }

    suspend fun runQr(
        context: Context, task: ConversionTask, workDir: File, customTreeUri: String?,
        onProgress: suspend (Float?) -> Unit
    ): SavedOutput {
        val info = task.inputs.firstOrNull() ?: throw IllegalArgumentException("缺少输入文件")
        val staged = JobWorkspace.stageInput(context, info, workDir, 0)
        onProgress(null)
        val token = task.targetToken?.lowercase() ?: "qr_png"
        val base = task.outputBaseName.ifBlank { info.baseName }

        if (token == "qr_txt") {
            val bitmap = BitmapFactory.decodeFile(staged.absolutePath)
                ?: throw IllegalArgumentException("无法解码该图片文件")
            try {
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                val decoded = QrCodec.decodeFromArgb(w, h, pixels)
                    ?: throw IllegalArgumentException("未识别到二维码/条码，请换一张更清晰完整的截图")
                val out = File(workDir, "qr_content.txt").apply { writeText(decoded + "\n", Charsets.UTF_8) }
                return OutputCommitter.commit(context, out, base, "txt", "text/plain", OutputCategory.DOWNLOADS, customTreeUri)
            } finally {
                bitmap.recycle()
            }
        } else {
            val content = task.qrText.trim().ifBlank {
                FormatDetector.decodeTextWithFallback(staged.readBytes()).trim()
            }
            val pngBytes = QrCodec.generateQrPng(content, 768)
            val out = File(workDir, "qr_code.png").apply { writeBytes(pngBytes) }
            return OutputCommitter.commit(context, out, base, "png", "image/png", OutputCategory.PICTURES, customTreeUri)
        }
    }
}
