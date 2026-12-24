package com.yule.morph.job

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.yule.morph.conversion.PaletteColor
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object PaletteSwatchRenderer {
    fun render(colors: List<PaletteColor>, outFile: File) {
        val list = colors.take(256)
        if (list.isEmpty()) throw IllegalArgumentException("调色板为空，无法生成色卡")
        val cols = when {
            list.size <= 2 -> list.size.coerceAtLeast(1)
            list.size <= 16 -> 4
            else -> 8
        }
        val rows = (list.size + cols - 1) / cols
        val cellW = 180
        val colorH = 96
        val cellH = 146
        val pad = 24
        val width = cols * cellW + pad * 2
        val height = rows * cellH + pad * 2

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(60, 60, 60)
                textSize = 24f
            }
            list.forEachIndexed { index, c ->
                val col = index % cols
                val row = index / cols
                val left = (pad + col * cellW).toFloat()
                val top = (pad + row * cellH).toFloat()
                fillPaint.color = Color.rgb(c.r, c.g, c.b)
                canvas.drawRect(left, top, left + cellW - 8, top + colorH, fillPaint)
                canvas.drawText(c.hex, left + 4, top + colorH + 34, textPaint)
            }
            FileOutputStream(outFile).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IOException("色卡 PNG 编码失败")
                }
            }
        } finally {
            bitmap.recycle()
        }
    }
}
