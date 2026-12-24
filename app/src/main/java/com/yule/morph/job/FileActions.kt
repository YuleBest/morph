package com.yule.morph.job

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

object FileActions {
    fun fromUri(context: Context, uri: Uri): InputFileInfo {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        val mime = resolver.getType(uri)
        val resolvedName = name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "file_${System.currentTimeMillis() % 100_000}"
        val finalMime = mime ?: guessMimeFromName(resolvedName)
        return InputFileInfo(
            uri = uri.toString(),
            displayName = resolvedName,
            mimeType = finalMime,
            sizeBytes = size
        )
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 0L -> "未知大小"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }

    fun guessMimeFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        return when (ext) {
            "flac" -> "audio/flac"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            "m4a", "alac" -> "audio/mp4"
            "tif", "tiff" -> "image/tiff"
            "ico" -> "image/x-icon"
            "icns" -> "image/icns"
            "qoi" -> "image/qoi"
            "tga" -> "image/x-targa"
            "pcx" -> "image/x-pcx"
            "epub" -> "application/epub+zip"
            "cbz" -> "application/vnd.comicbook+zip"
            "7z" -> "application/x-7z-compressed"
            "tar" -> "application/x-tar"
            "gz" -> "application/gzip"
            "txt", "srt", "ass", "smi" -> "text/plain"
            "vtt" -> "text/vtt"
            "md" -> "text/markdown"
            "html", "htm" -> "text/html"
            "json" -> "application/json"
            "yaml", "yml" -> "text/yaml"
            "csv" -> "text/csv"
            "svg" -> "image/svg+xml"
            "svgz" -> "image/svg+xml"
            else -> "*/*"
        }
    }

    /** Builds a direct ACTION_VIEW intent for notification actions (works after process/service death). */
    fun buildOpenIntent(context: Context, task: ConversionTask): Intent? {
        val uriStr = task.outputUri ?: return null
        val mime = guessMimeForTask(task)
        val uri = toShareableUri(context, uriStr) ?: return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newRawUri("output", uri)
        }
    }

    fun openOutput(context: Context, task: ConversionTask): Boolean {
        val uriStr = task.outputUri ?: return false
        val mime = guessMimeForTask(task)
        val uri = toShareableUri(context, uriStr) ?: return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("output", uri)
            }
            context.startActivity(Intent.createChooser(intent, "打开文件"))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareOutput(context: Context, task: ConversionTask): Boolean {
        val uriStr = task.outputUri ?: return false
        val mime = guessMimeForTask(task)
        val uri = toShareableUri(context, uriStr) ?: return false
        return try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("output", uri)
            }
            context.startActivity(Intent.createChooser(send, "分享转换结果"))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun guessMimeForTask(task: ConversionTask): String {
        if (task.outputDisplayPath?.endsWith(".zip", ignoreCase = true) == true) return "application/zip"
        task.audioParams?.let { if (task.mode == ConversionMode.AUDIO) return it.format.mimeType }
        task.imageParams?.let { params ->
            if (task.mode == ConversionMode.IMAGE || task.mode == ConversionMode.GIF_TO_WEBP) {
                return params.format.mimeType
            }
        }
        return when (task.mode) {
            ConversionMode.GIF_TO_WEBP -> "image/webp"
            ConversionMode.GIF_TO_FRAMES, ConversionMode.VIDEO_TO_FRAMES -> "application/zip"
            ConversionMode.IMAGES_TO_GIF, ConversionMode.VIDEO_TO_GIF, ConversionMode.APNG_TO_GIF -> "image/gif"
            ConversionMode.GIF_TO_APNG, ConversionMode.IMAGES_TO_APNG -> "image/png"
            ConversionMode.AUDIO -> task.audioParams?.format?.mimeType ?: "audio/*"
            ConversionMode.IMAGE -> task.imageParams?.format?.mimeType ?: "image/*"
            ConversionMode.IMAGES_TO_PDF -> "application/pdf"
            ConversionMode.PDF_TO_IMAGES -> if (task.pdfParams?.saveAsZip != false) "application/zip" else (if (task.targetToken == "jpg" || task.pdfParams?.jpgOutput == true) "image/jpeg" else "image/png")
            ConversionMode.SUBTITLE -> "text/plain"
            ConversionMode.XLSX_TO_CSV -> if (task.outputDisplayPath?.endsWith(".zip") == true) "application/zip" else "text/csv"
            ConversionMode.CSV_TO_XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            ConversionMode.DOCX_TO_TEXT -> "text/plain"
            ConversionMode.VECTOR -> when (task.targetToken) {
                "png" -> "image/png"
                "pdf" -> "application/pdf"
                else -> "image/svg+xml"
            }
            ConversionMode.EBOOK -> when (task.targetToken) {
                "epub" -> "application/epub+zip"
                "html" -> "text/html"
                "md" -> "text/markdown"
                else -> "text/plain"
            }
            ConversionMode.CBZ_TO_PDF, ConversionMode.PDF_MERGE, ConversionMode.PDF_EXTRACT -> "application/pdf"
            ConversionMode.PDF_TO_CBZ -> "application/vnd.comicbook+zip"
            ConversionMode.ARCHIVE_PACK -> when (task.targetToken) {
                "7z" -> "application/x-7z-compressed"
                "tar" -> "application/x-tar"
                "tar.gz" -> "application/gzip"
                else -> "application/zip"
            }
            ConversionMode.ARCHIVE_EXTRACT -> task.outputDisplayPath?.let { guessMimeFromName(it.substringAfterLast('/')) } ?: "*/*"
            ConversionMode.PALETTE -> when (task.targetToken) {
                "swatch" -> "image/png"
                "json" -> "application/json"
                else -> "text/plain"
            }
            ConversionMode.PLAYLIST -> "text/plain"
            ConversionMode.MARKUP_DATA -> when (task.targetToken) {
                "html" -> "text/html"
                "json" -> "application/json"
                "csv" -> "text/csv"
                "yaml" -> "text/yaml"
                else -> "text/plain"
            }
            ConversionMode.VCF -> if (task.targetToken == "vcf") "text/vcard" else "text/csv"
            ConversionMode.ICS -> if (task.targetToken == "ics") "text/calendar" else "text/csv"
            ConversionMode.GEO -> when (task.targetToken) {
                "kml" -> "application/vnd.google-earth.kml+xml"
                "gpx" -> "application/gpx+xml"
                "csv" -> "text/csv"
                else -> "application/geo+json"
            }
            ConversionMode.MESH -> if (task.targetToken == "stl") "model/stl" else "text/plain"
            ConversionMode.EML -> when (task.targetToken) {
                "zip" -> "application/zip"
                "txt" -> "text/plain"
                else -> "text/html"
            }
            ConversionMode.AUDIO_TOOL -> when (task.targetToken) {
                "merge_flac" -> "audio/flac"
                else -> "audio/mp4"
            }
            ConversionMode.PDF_ROTATE -> "application/pdf"
            ConversionMode.PDF_SPLIT -> "application/zip"
            ConversionMode.OFFICE_EXTRA -> when (task.targetToken) {
                "csv" -> "text/csv"
                "md" -> "text/markdown"
                else -> "text/plain"
            }
            ConversionMode.PSD -> if (task.targetToken == "jpg") "image/jpeg" else "image/png"
            ConversionMode.QR -> if (task.targetToken == "qr_txt") "text/plain" else "image/png"
            ConversionMode.FONT_CONVERT -> if (task.targetToken == "ttf") "font/ttf" else "font/woff"
            ConversionMode.STRUCTURED_DATA -> when (task.targetToken) {
                "json" -> "application/json"
                "xml" -> "application/xml"
                else -> "text/plain"
            }
            ConversionMode.MHTML -> if (task.targetToken == "txt") "text/plain" else "text/html"
            ConversionMode.LIGHT_MARKUP -> when (task.targetToken) {
                "html" -> "text/html"
                "md" -> "text/markdown"
                else -> "text/plain"
            }
        }
    }

    private fun toShareableUri(context: Context, uriString: String): Uri? {
        val parsed = Uri.parse(uriString)
        return when (parsed.scheme) {
            "file" -> {
                val path = parsed.path ?: return null
                runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
                }.getOrNull()
            }
            else -> parsed
        }
    }
}
