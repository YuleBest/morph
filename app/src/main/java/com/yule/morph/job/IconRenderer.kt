package com.yule.morph.job

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import com.yule.morph.conversion.IcoCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt

object IconRenderer {
    val DEFAULT_ICO_SIZES: List<Int> = listOf(16, 24, 32, 48, 64, 128, 256)

    suspend fun renderIco(sourceFile: File, outputFile: File): Unit = withContext(Dispatchers.Default) {
        val oriented = loadOrientedBitmap(sourceFile)
            ?: throw IOException("无法解码该图片以生成 ICO 图标（格式不受系统解码器支持）")
        try {
            val side = min(oriented.width, oriented.height)
            if (side <= 0) throw IOException("图片尺寸无效")
            val square = Bitmap.createBitmap(
                oriented,
                (oriented.width - side) / 2,
                (oriented.height - side) / 2,
                side,
                side
            )
            try {
                val pngBlobs = DEFAULT_ICO_SIZES.map { size ->
                    val scaled = Bitmap.createScaledBitmap(square, size, size, true)
                    try {
                        val baos = ByteArrayOutputStream(size * size)
                        if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, baos)) {
                            throw IOException("生成 ICO 内嵌 PNG 失败")
                        }
                        baos.toByteArray()
                    } finally {
                        scaled.recycle()
                    }
                }
                val icoBytes = IcoCodec.pack(pngBlobs, DEFAULT_ICO_SIZES)
                outputFile.writeBytes(icoBytes)
            } finally {
                if (square !== oriented) square.recycle()
            }
        } finally {
            oriented.recycle()
        }
    }

    suspend fun renderIcns(sourceFile: File, outputFile: File): Unit = withContext(Dispatchers.Default) {
        val oriented = loadOrientedBitmap(sourceFile)
            ?: throw IOException("无法解码该图片以生成 ICNS 图标")
        try {
            val sizes = com.yule.morph.conversion.IcnsCodec.ICON_SIZES
            val pngBlobs = encodeSquarePngs(oriented, sizes)
            outputFile.writeBytes(com.yule.morph.conversion.IcnsCodec.pack(pngBlobs, sizes))
        } finally {
            oriented.recycle()
        }
    }

    private fun encodeSquarePngs(oriented: Bitmap, sizes: List<Int>): List<ByteArray> {
        val side = min(oriented.width, oriented.height)
        val square = Bitmap.createBitmap(
            oriented,
            (oriented.width - side) / 2,
            (oriented.height - side) / 2,
            side,
            side
        )
        try {
            return sizes.map { size ->
                val scaled = Bitmap.createScaledBitmap(square, size, size, true)
                try {
                    val baos = ByteArrayOutputStream(size * size)
                    if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, baos)) {
                        throw IOException("生成图标内嵌 PNG 失败")
                    }
                    baos.toByteArray()
                } finally {
                    scaled.recycle()
                }
            }
        } finally {
            if (square !== oriented) square.recycle()
        }
    }

    private fun loadOrientedBitmap(file: File): Bitmap? {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeSoftwareBitmap(file)
        } else {
            BitmapFactory.decodeFile(file.absolutePath)
        } ?: return null

        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        if (orientation == ExifInterface.ORIENTATION_NORMAL) return raw

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return raw
        }

        val srcRect = RectF(0f, 0f, raw.width.toFloat(), raw.height.toFloat())
        matrix.mapRect(srcRect)
        val outW = srcRect.width().roundToInt().coerceAtLeast(1)
        val outH = srcRect.height().roundToInt().coerceAtLeast(1)
        matrix.postTranslate(-srcRect.left, -srcRect.top)

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(result).drawBitmap(raw, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        raw.recycle()
        return result
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeSoftwareBitmap(file: File): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()
}
