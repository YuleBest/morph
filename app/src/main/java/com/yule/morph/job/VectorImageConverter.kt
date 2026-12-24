package com.yule.morph.job

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import com.caverock.androidsvg.SVG
import com.caverock.androidsvg.SVGParseException
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.roundToInt

object VectorImageConverter {
    fun readSvgText(inputFile: File): String {
        val raw = inputFile.readBytes()
        val isGzip = raw.size >= 2 && (raw[0].toInt() and 0xFF) == 0x1F && (raw[1].toInt() and 0xFF) == 0x8B
        val svgBytes = if (isGzip) {
            GZIPInputStream(inputFile.inputStream()).use { readAll(it) }
        } else {
            raw
        }
        return String(svgBytes, Charsets.UTF_8)
    }

    fun convert(svgText: String, outputFile: File, targetToken: String, params: VectorParams) {
        when (targetToken) {
            "svgz" -> {
                GZIPOutputStream(FileOutputStream(outputFile)).use {
                    it.write(svgText.toByteArray(Charsets.UTF_8))
                }
            }
            "svg" -> outputFile.writeText(svgText, Charsets.UTF_8)
            "png" -> renderPng(svgText, outputFile, params.widthPx)
            "pdf" -> renderPdf(svgText, outputFile, params.widthPx, params.a4Page)
            else -> throw IllegalArgumentException("不支持的矢量输出格式：$targetToken")
        }
        if (!outputFile.isFile || outputFile.length() <= 0L) {
            throw IOException("矢量转换输出为空")
        }
    }

    private fun renderPng(svgText: String, outFile: File, widthPxRaw: Int) {
        val svg = loadSvg(svgText)
        val (srcW, srcH) = svgDimensions(svg)
        val widthPx = widthPxRaw.coerceIn(64, 8192)
        val heightPx = (widthPx.toFloat() * srcH / srcW).roundToInt().coerceIn(1, 8192)
        svg.setDocumentWidth(widthPx.toFloat())
        svg.setDocumentHeight(heightPx.toFloat())

        val picture = svg.renderToPicture(widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawPicture(picture)
            FileOutputStream(outFile).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IOException("SVG 转 PNG 编码失败")
                }
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun renderPdf(svgText: String, outFile: File, widthPxRaw: Int, a4Page: Boolean) {
        val svg = loadSvg(svgText)
        val (srcW, srcH) = svgDimensions(svg)
        val widthPx = widthPxRaw.coerceIn(64, 4096)
        val heightPx = (widthPx.toFloat() * srcH / srcW).roundToInt().coerceIn(1, 4096)
        svg.setDocumentWidth(widthPx.toFloat())
        svg.setDocumentHeight(heightPx.toFloat())
        val picture = svg.renderToPicture(widthPx, heightPx)

        val pageW = if (a4Page) 595 else (widthPx * 72f / 144f).roundToInt().coerceAtLeast(36)
        val pageH = if (a4Page) 842 else (heightPx * 72f / 144f).roundToInt().coerceAtLeast(36)
        val margin = if (a4Page) 24 else 0
        val availW = (pageW - margin * 2).coerceAtLeast(1)
        val availH = (pageH - margin * 2).coerceAtLeast(1)
        val scale = minOf(availW.toFloat() / widthPx, availH.toFloat() / heightPx)
        val drawW = (widthPx * scale).roundToInt()
        val drawH = (heightPx * scale).roundToInt()
        val left = (pageW - drawW) / 2
        val top = (pageH - drawH) / 2

        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            canvas.drawPicture(picture, Rect(left, top, left + drawW, top + drawH))
            doc.finishPage(page)
            FileOutputStream(outFile).use { out -> doc.writeTo(out) }
        } finally {
            doc.close()
        }
    }

    private fun loadSvg(svgText: String): SVG = try {
        SVG.getFromString(svgText)
    } catch (e: SVGParseException) {
        throw IllegalArgumentException("SVG 解析失败：${e.message ?: "文件内容不是有效的 SVG"}")
    }

    private fun svgDimensions(svg: SVG): Pair<Float, Float> {
        var w = svg.documentWidth
        var h = svg.documentHeight
        if (w <= 0f || h <= 0f || w.isNaN() || h.isNaN()) {
            val vb = svg.documentViewBox
            if (vb != null && vb.width() > 0f && vb.height() > 0f) {
                w = vb.width()
                h = vb.height()
            } else {
                w = 512f
                h = 512f
            }
        }
        return w to h
    }

    private fun readAll(input: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        input.copyTo(out, 16 * 1024)
        return out.toByteArray()
    }
}
