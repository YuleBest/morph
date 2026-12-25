package com.yule.morph.ui.components

/** Pure value math for predictive-back follow-finger transforms (left/right edge aware). */
data class PredictiveLayerSpec(
    val foregroundTranslationX: Float,
    val foregroundScale: Float,
    val backgroundScale: Float,
    val backgroundTranslationX: Float,
    val backgroundAlpha: Float,
    val cornerRadiusDp: Float
)

object PredictiveBackMath {
    fun compute(progressRaw: Float, directionSignRaw: Float, widthPx: Float): PredictiveLayerSpec {
        val p = progressRaw.coerceIn(0f, 1f)
        val dir = if (directionSignRaw < 0f) -1f else 1f
        val w = widthPx.coerceAtLeast(1f)
        return PredictiveLayerSpec(
            foregroundTranslationX = dir * p * w * 0.42f,
            foregroundScale = 1f - 0.1f * p,
            backgroundScale = 0.9f + 0.1f * p,
            backgroundTranslationX = -dir * (1f - p) * w * 0.14f,
            backgroundAlpha = (0.35f + 0.65f * p).coerceIn(0f, 1f),
            cornerRadiusDp = 28f * p
        )
    }
}
