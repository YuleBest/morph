package com.yule.morph.storage

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.yule.morph.conversion.OutputNaming
import java.io.File
import java.io.FileInputStream
import java.io.IOException

enum class OutputCategory(val label: String) {
    MUSIC("Music/Morph"),
    PICTURES("Pictures/Morph"),
    DOWNLOADS("Download/Morph")
}

data class SavedOutput(
    val uri: String,
    val displayPath: String,
    val sizeBytes: Long,
    val allOutputs: List<SavedOutput> = emptyList()
)

object OutputCommitter {
    fun commit(
        context: Context,
        sourceFile: File,
        baseName: String,
        extension: String,
        mimeType: String,
        category: OutputCategory,
        customTreeUri: String?,
        subFolder: String? = null
    ): SavedOutput {
        if (!sourceFile.isFile) {
            throw IOException("没有生成有效输出文件")
        }
        val cleanBase = OutputNaming.sanitizeBaseName(baseName)
        val cleanExt = extension.removePrefix(".").lowercase()
        val cleanSub = subFolder?.trim()?.takeIf { it.isNotEmpty() }?.let { OutputNaming.sanitizeBaseName(it) }

        if (!customTreeUri.isNullOrBlank()) {
            return commitToTree(context, sourceFile, cleanBase, cleanExt, mimeType, Uri.parse(customTreeUri), cleanSub)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            commitToMediaStore(context, sourceFile, cleanBase, cleanExt, mimeType, category, cleanSub)
        } else {
            commitLegacyStorage(context, sourceFile, cleanBase, cleanExt, mimeType, category, cleanSub)
        }
    }

    private fun commitToTree(
        context: Context,
        sourceFile: File,
        baseName: String,
        extension: String,
        mimeType: String,
        treeUri: Uri,
        subFolder: String?
    ): SavedOutput {
        val rootDir = DocumentFile.fromTreeUri(context, treeUri)
        if (rootDir == null || !rootDir.canWrite()) {
            throw SecurityException("自定义保存目录不可写，请在设置中重新选择保存位置")
        }
        var parentDir: DocumentFile = rootDir
        if (subFolder != null) {
            val existing = rootDir.findFile(subFolder)
            parentDir = when {
                existing != null && existing.isDirectory -> existing
                existing != null -> throw IOException("自定义目录下已存在同名文件，无法创建子文件夹：$subFolder")
                else -> rootDir.createDirectory(subFolder) ?: throw IOException("无法在自定义目录创建子文件夹：$subFolder")
            }
        }
        val parentName = if (subFolder != null) "自定义目录/$subFolder" else "自定义目录"

        var candidate = ""
        var targetDoc: DocumentFile? = null
        for (attempt in 0 until 1000) {
            candidate = OutputNaming.candidateName(baseName, extension, attempt)
            if (parentDir.findFile(candidate) == null) {
                targetDoc = parentDir.createFile(mimeType, candidate)
                if (targetDoc != null) break
            }
        }
        val doc = targetDoc ?: throw IOException("无法在目录创建输出文件")
        try {
            writeToUri(context, doc.uri, sourceFile)
        } catch (t: Throwable) {
            runCatching { doc.delete() }
            throw t
        }
        return SavedOutput(doc.uri.toString(), "$parentName/$candidate", sourceFile.length())
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun commitToMediaStore(
        context: Context,
        sourceFile: File,
        baseName: String,
        extension: String,
        mimeType: String,
        category: OutputCategory,
        subFolder: String?
    ): SavedOutput {
        val collection = when (category) {
            OutputCategory.MUSIC -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            OutputCategory.PICTURES -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            OutputCategory.DOWNLOADS -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val topFolder = when (category) {
            OutputCategory.MUSIC -> Environment.DIRECTORY_MUSIC
            OutputCategory.PICTURES -> Environment.DIRECTORY_PICTURES
            OutputCategory.DOWNLOADS -> Environment.DIRECTORY_DOWNLOADS
        }
        val relBase = "$topFolder/Morph" + (if (subFolder != null) "/$subFolder" else "")
        val relativePath = "$relBase/"
        val resolver = context.contentResolver

        var candidate = ""
        var outputUri: Uri? = null
        for (attempt in 0 until 1000) {
            val name = OutputNaming.candidateName(baseName, extension, attempt)
            val existing = runCatching {
                resolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                    arrayOf(name, relativePath),
                    null
                )?.use { cursor -> cursor.moveToFirst() } ?: false
            }.getOrDefault(false)
            if (existing) continue

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            outputUri = resolver.insert(collection, values)
            if (outputUri != null) {
                candidate = name
                break
            }
        }

        val uri = outputUri ?: throw IOException("无法写入系统媒体库（MediaStore insert 失败）")
        try {
            writeToUri(context, uri, sourceFile)
            val doneValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }

        val displayPath = "$relBase/$candidate"
        return SavedOutput(uri.toString(), displayPath, sourceFile.length())
    }

    private fun commitLegacyStorage(
        context: Context,
        sourceFile: File,
        baseName: String,
        extension: String,
        mimeType: String,
        category: OutputCategory,
        subFolder: String?
    ): SavedOutput {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            throw SecurityException("Android 8/9 保存到公共目录需要存储权限，请在系统弹窗中授权，或在设置中选择自定义保存目录")
        }

        val topFolder = when (category) {
            OutputCategory.MUSIC -> Environment.DIRECTORY_MUSIC
            OutputCategory.PICTURES -> Environment.DIRECTORY_PICTURES
            OutputCategory.DOWNLOADS -> Environment.DIRECTORY_DOWNLOADS
        }
        val relBase = "$topFolder/Morph" + (if (subFolder != null) "/$subFolder" else "")
        val parent = File(Environment.getExternalStoragePublicDirectory(topFolder), "Morph")
            .let { if (subFolder != null) File(it, subFolder) else it }
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("无法创建输出目录：${parent.absolutePath}")
        }
        var target: File? = null
        var candidate = ""
        for (attempt in 0 until 1000) {
            val name = OutputNaming.candidateName(baseName, extension, attempt)
            val f = File(parent, name)
            if (!f.exists() && f.createNewFile()) {
                target = f
                candidate = name
                break
            }
        }
        val outFile = target ?: throw IOException("无法在公共目录创建输出文件")
        try {
            FileInputStream(sourceFile).use { input ->
                outFile.outputStream().buffered(64 * 1024).use { output -> input.copyTo(output, 64 * 1024) }
            }
        } catch (t: Throwable) {
            runCatching { outFile.delete() }
            throw t
        }
        MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
        return SavedOutput(
            uri = Uri.fromFile(outFile).toString(),
            displayPath = "$relBase/$candidate",
            sizeBytes = outFile.length()
        )
    }

    private fun writeToUri(context: Context, uri: Uri, sourceFile: File) {
        val out = context.contentResolver.openOutputStream(uri, "w")
            ?: throw IOException("无法打开输出流")
        out.use { output ->
            FileInputStream(sourceFile).use { input ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }
    }
}
