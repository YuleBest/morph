package com.yule.morph.storage

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.yule.morph.conversion.fileExtensionOf
import com.yule.morph.job.InputFileInfo
import java.io.File
import java.io.IOException

object JobWorkspace {
    private const val ROOT_FOLDER = "morph_jobs"

    fun rootDir(context: Context): File = File(context.filesDir, ROOT_FOLDER)

    fun createJobDir(context: Context, taskId: String): File {
        val dir = File(rootDir(context), taskId)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("无法创建任务工作目录")
        }
        return dir
    }

    fun cleanAllWorkDirs(context: Context) {
        rootDir(context).listFiles()?.forEach { deleteRecursively(it) }
    }

    fun deleteRecursively(file: File?) {
        if (file == null || !file.exists()) return
        runCatching {
            if (file.isDirectory) file.listFiles()?.forEach { deleteRecursively(it) }
            file.delete()
        }
    }

    fun stageInput(context: Context, input: InputFileInfo, workDir: File, index: Int): File {
        val uri = Uri.parse(input.uri)
        val ext = fileExtensionOf(input.displayName).ifBlank { "bin" }
        val target = File(workDir, "input_$index.$ext")
        val freeBytes = workDir.usableSpace
        if (input.sizeBytes > 0 && freeBytes > 0 && freeBytes < input.sizeBytes * 3 / 2) {
            throw IOException("设备剩余存储空间不足，无法暂存输入文件（可用约 ${freeBytes / (1024 * 1024)} MB）")
        }
        val resolver = context.contentResolver
        val inputStream = resolver.openInputStream(uri)
            ?: throw IOException("无法读取输入文件：${input.displayName}")
        inputStream.use { stream ->
            target.outputStream().buffered(64 * 1024).use { output ->
                stream.copyTo(output, bufferSize = 64 * 1024)
            }
        }
        if (!target.isFile || target.length() == 0L) {
            throw IOException("输入文件为空或读取失败：${input.displayName}")
        }
        return target
    }

    /** Prepares special container inputs (ICNS, HEIC, AVIF) into ordinary PNG so FFmpeg can decode them. */
    fun ensureDecodableForFfmpeg(staged: File, workDir: File): File {
        val ext = fileExtensionOf(staged.name)
        if (ext == "icns") {
            val data = staged.readBytes()
            val png = com.yule.morph.conversion.IcnsCodec.extractLargestPng(data)
                ?: throw IOException("该 ICNS 文件未包含标准 PNG 图标数据")
            val out = File(workDir, staged.nameWithoutExtension + "_from_icns.png")
            out.writeBytes(png)
            return out
        }
        if (ext == "avif") {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                throw IllegalArgumentException("AVIF 图片解码需要 Android 12（API 31）及以上系统")
            }
            return decodeToPng(staged, workDir)
        }
        if (ext != "heic" && ext != "heif") return staged
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw IllegalArgumentException("HEIC 图片需要 Android 10（API 29）及以上系统才能本地解码")
        }
        return decodeToPng(staged, workDir)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun decodeToPng(sourceFile: File, workDir: File): File {
        val source = ImageDecoder.createSource(sourceFile)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.isMutableRequired = true
        }
        try {
            val out = File(workDir, sourceFile.nameWithoutExtension + "_decoded.png")
            out.outputStream().buffered().use { outStream ->
                val ok = bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, outStream)
                if (!ok) throw IOException("HEIC 转 PNG 失败")
            }
            return out
        } finally {
            bitmap.recycle()
        }
    }
}
