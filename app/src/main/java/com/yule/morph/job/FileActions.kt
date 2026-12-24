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
            "m4a" -> "audio/mp4"
            "tif", "tiff" -> "image/tiff"
            "ico" -> "image/x-icon"
            else -> "*/*"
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
            ConversionMode.PDF_TO_IMAGES -> if (task.targetToken == "jpg" || task.pdfParams?.jpgOutput == true) "image/jpeg" else "image/png"
            ConversionMode.SUBTITLE -> "text/plain"
            ConversionMode.XLSX_TO_CSV -> "text/csv"
            ConversionMode.CSV_TO_XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            ConversionMode.DOCX_TO_TEXT -> "text/plain"
            ConversionMode.VECTOR -> when (task.targetToken) {
                "png" -> "image/png"
                "pdf" -> "application/pdf"
                else -> "image/svg+xml"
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
