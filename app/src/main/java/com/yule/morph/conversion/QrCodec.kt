package com.yule.morph.conversion

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter

object QrCodec {
    /** Generates a crisp square QR PNG (pure JVM, unit-testable). */
    fun generateQrPng(text: String, sizePx: Int = 768): ByteArray {
        require(text.isNotBlank()) { "二维码内容不能为空" }
        val size = sizePx.coerceIn(128, 2048)
        val hints = mapOf<EncodeHintType, Any>(EncodeHintType.CHARACTER_SET to "UTF-8")
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val w = matrix.width
        val h = matrix.height
        val argb = IntArray(w * h)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                argb[rowOff + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        return PngCodec.encodeRgba(w, h, argb)
    }

    /** Decodes a barcode/QR code from ARGB pixels; returns null when nothing is found. */
    fun decodeFromArgb(width: Int, height: Int, argb: IntArray): String? {
        if (width <= 0 || height <= 0 || argb.size < width * height) return null
        val source = RGBLuminanceSource(width, height, argb)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val hints = mapOf<DecodeHintType, Any>(
            DecodeHintType.CHARACTER_SET to "UTF-8",
            DecodeHintType.TRY_HARDER to true
        )
        return runCatching { MultiFormatReader().decode(bitmap, hints)?.text }.getOrNull()
            ?: runCatching {
                val inverted = BinaryBitmap(HybridBinarizer(source.invert()))
                MultiFormatReader().decode(inverted, hints)?.text
            }.getOrNull()
    }
}
