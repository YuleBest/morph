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
        val w = widthPx.coerceAtLeast(1f)
        return PredictiveLayerSpec(
            // Predictive back exits toward LEFT edge (consistent single direction, full width at p=1).
            foregroundTranslationX = -p * w,
            foregroundScale = 1f - 0.04f * p,
            backgroundScale = 0.93f + 0.07f * p,
            backgroundTranslationX = 0f,
            // Opaque underneath layer so two pages' text/cards never bleed through each other.
            backgroundAlpha = 1f,
            cornerRadiusDp = 24f * p
        )
    }
}
