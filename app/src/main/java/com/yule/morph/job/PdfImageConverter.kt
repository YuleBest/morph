package com.yule.morph.job

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import com.yule.morph.conversion.PageRangeParser
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PdfImageConverter {
    fun imagesToPdf(stagedFiles: List<File>, params: PdfParams, outputPdf: File) {
        require(stagedFiles.isNotEmpty()) { "合成 PDF 至少需要一张图片" }
        val doc = PdfDocument()
        try {
            stagedFiles.forEachIndexed { index, file ->
                val bitmap = decodeBounded(file, maxSide = 2400)
                    ?: throw IOException("无法解码第 ${index + 1} 张图片用于生成 PDF")
                try {
                    val pageW: Int
                    val pageH: Int
                    if (params.a4Page) {
                        pageW = 595
                        pageH = 842
                    } else {
                        pageW = (bitmap.width * 72f / 144f).roundToInt().coerceAtLeast(36)
                        pageH = (bitmap.height * 72f / 144f).roundToInt().coerceAtLeast(36)
                    }
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                    val page = doc.startPage(pageInfo)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)

                    val marginPt = if (params.a4Page) {
                        when (params.marginPreset) {
                            0 -> 0
                            2 -> 36
                            else -> 18
                        }
                    } else {
                        0
                    }
                    val availW = (pageW - marginPt * 2).coerceAtLeast(1).toFloat()
                    val availH = (pageH - marginPt * 2).coerceAtLeast(1).toFloat()
                    val scale = min(availW / bitmap.width, availH / bitmap.height)
                    val drawW = bitmap.width * scale
                    val drawH = bitmap.height * scale
                    val left = (pageW - drawW) / 2f
                    val top = (pageH - drawH) / 2f
                    val dest = RectF(left, top, left + drawW, top + drawH)
                    canvas.drawBitmap(bitmap, null, dest, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    doc.finishPage(page)
                } finally {
                    bitmap.recycle()
                }
            }
            outputPdf.parentFile?.mkdirs()
            FileOutputStream(outputPdf).use { out -> doc.writeTo(out) }
        } finally {
            doc.close()
        }
        if (!outputPdf.isFile || outputPdf.length() <= 0L) {
            throw IOException("PDF 生成失败（输出为空）")
        }
    }

    suspend fun pdfToImages(
        pdfFile: File,
        outputDir: File,
        params: PdfParams,
        jpg: Boolean,
        onProgress: suspend (Float?) -> Unit
    ): List<File> {
        outputDir.mkdirs()
        val pfd = try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (t: Throwable) {
            throw IOException("无法打开 PDF 文件：${t.message ?: "文件损坏或无权访问"}")
        }
        var renderer: PdfRenderer? = null
        try {
            try {
                renderer = PdfRenderer(pfd)
            } catch (se: SecurityException) {
                throw IllegalArgumentException("该 PDF 有密码保护，请先在 PDF 阅读器中解除密码后再转换")
            } catch (t: Throwable) {
                throw IOException("PDF 解析失败（文件可能损坏）：${t.message ?: ""}")
            }
            val pageCount = renderer.pageCount
            val pages = PageRangeParser.parse(params.pageRange, pageCount)
            val targetW = params.renderWidthPx.coerceIn(320, 4096)
            val rendered = mutableListOf<File>()

            for ((seq, pageIndex) in pages.withIndex()) {
                currentCoroutineContext().ensureActive()
                val page = renderer.openPage(pageIndex)
                try {
                    val pageW = page.width.coerceAtLeast(1)
                    val pageH = page.height.coerceAtLeast(1)
                    val targetH = (pageH.toFloat() * targetW / pageW).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(bitmap).drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val ext = if (jpg) "jpg" else "png"
                        val outFile = File(outputDir, "page_${String.format("%04d", pageIndex + 1)}.$ext")
                        FileOutputStream(outFile).use { out ->
                            bitmap.compress(
                                if (jpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG,
                                if (jpg) 92 else 100,
                                out
                            )
                        }
                        rendered.add(outFile)
                    } finally {
                        bitmap.recycle()
                    }
                } finally {
                    page.close()
                }
                onProgress((seq + 1).toFloat() / pages.size)
            }
            return rendered
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd.close() }
        }
    }

    private fun decodeBounded(file: File, maxSide: Int): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeImageDecoderBounded(file, maxSide) ?: decodeSampled(file, maxSide)
        } else {
            decodeSampled(file, maxSide)
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeImageDecoderBounded(file: File, maxSide: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val size = info.size
            val ratio = minOf(1f, maxSide.toFloat() / max(size.width, size.height))
            if (ratio < 1f) {
                decoder.setTargetSize(
                    (size.width * ratio).roundToInt().coerceAtLeast(1),
                    (size.height * ratio).roundToInt().coerceAtLeast(1)
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()

    private fun decodeSampled(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }
}
