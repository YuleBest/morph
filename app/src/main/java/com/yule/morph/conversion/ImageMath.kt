package com.yule.morph.conversion

import kotlin.math.roundToInt

object ImageMath {
    /**
     * Fits source dimensions inside maxDimension on the longest edge while preserving aspect ratio.
     * Never upscales unless [allowUpscale] is true. Result dimensions are at least 1px (or 2px when [even]).
     */
    fun fitWithin(
        srcWidth: Int,
        srcHeight: Int,
        maxDimension: Int?,
        allowUpscale: Boolean = false,
        even: Boolean = false
    ): Pair<Int, Int> {
        require(srcWidth > 0 && srcHeight > 0) { "Source dimensions must be positive: ${srcWidth}x$srcHeight" }
        val scale = if (maxDimension == null || maxDimension <= 0) {
            1.0
        } else {
            val ratio = maxDimension.toDouble() / maxOf(srcWidth, srcHeight).toDouble()
            if (allowUpscale) ratio else minOf(1.0, ratio)
        }
        var w = (srcWidth * scale).roundToInt().coerceAtLeast(1)
        var h = (srcHeight * scale).roundToInt().coerceAtLeast(1)
        if (even) {
            w = evenPositive(w)
            h = evenPositive(h)
        }
        return w to h
    }

    fun evenPositive(value: Int): Int = ((value / 2) * 2).coerceAtLeast(2)

    /** Maps perceptual quality 1..100 to libx/jpeg mjpeg qscale 31..2 (lower is better). */
    fun jpegQualityToQscale(quality: Int): Int {
        val q = quality.coerceIn(1, 100)
        return (31 - ((q - 1) / 99.0 * 29.0).roundToInt()).coerceIn(2, 31)
    }
}
