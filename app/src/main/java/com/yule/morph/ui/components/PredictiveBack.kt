package com.yule.morph.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.theme.appBackgroundColor
import java.util.concurrent.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Holds predictive-back progress state so parent AnimatedContent can skip duplicate slide-out on commit. */
class PredictiveBackState internal constructor(
    internal val progress: Animatable<Float, AnimationVector1D>
) {
    private val isActiveState = mutableStateOf(false)
    private val edgeSignState = mutableFloatStateOf(1f)
    private var suppressNext = false

    val activeForRender: Boolean get() = isActiveState.value
    val directionSign: Float get() = edgeSignState.floatValue

    internal fun updateRender(active: Boolean, sign: Float) {
        isActiveState.value = active
        edgeSignState.floatValue = sign
    }

    internal fun markSuppressNext() {
        suppressNext = true
    }

    internal fun resetAll() {
        isActiveState.value = false
    }

    fun consumeSuppressNextTransition(): Boolean {
        val v = suppressNext
        suppressNext = false
        return v
    }
}

@Composable
fun rememberPredictiveBackState(): PredictiveBackState =
    remember { PredictiveBackState(Animatable(0f)) }

/**
 * Predictive-back wrapper for custom state routes:
 * - Finger drag: current page follows finger (translate + scale + rounded corners), real previous screen
 *   is composed underneath with parallax scale/slide; only draw layer invalidates per frame.
 * - Cancel: springs current page back to identity before removing preview.
 * - Commit: animates remaining slide-out to edge quickly, calls onBack(), and marks suppressNext so the
 *   surrounding AnimatedContent skips its duplicate slide transition via consumeSuppressNextTransition().
 */
@Composable
fun PredictiveBackContainer(
    enabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    state: PredictiveBackState = rememberPredictiveBackState(),
    backgroundContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    PredictiveBackHandler(enabled = enabled) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                val sign = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                state.updateRender(active = event.progress > 0f || state.activeForRender, sign = sign)
                state.progress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            // Gesture committed: finish remaining slide and pop cleanly.
            state.updateRender(active = true, sign = state.directionSign)
            state.progress.animateTo(1f, animationSpec = tween(90, easing = FastOutLinearInEasing))
            state.markSuppressNext()
            state.resetAll()
            onBack()
        } catch (ce: CancellationException) {
            // Gesture cancelled: spring back to identity in NonCancellable scope.
            withContext(NonCancellable) {
                try {
                    state.progress.animateTo(
                        0f,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                    )
                } finally {
                    state.resetAll()
                }
            }
            throw ce
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(appBackgroundColor())
    ) {
        if (state.activeForRender && backgroundContent != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val spec = PredictiveBackMath.compute(state.progress.value, state.directionSign, size.width)
                        scaleX = spec.backgroundScale
                        scaleY = spec.backgroundScale
                        alpha = spec.backgroundAlpha
                        translationX = spec.backgroundTranslationX
                    }
            ) {
                backgroundContent()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = if (state.activeForRender) state.progress.value else 0f
                    val spec = PredictiveBackMath.compute(p, state.directionSign, size.width)
                    scaleX = spec.foregroundScale
                    scaleY = spec.foregroundScale
                    translationX = spec.foregroundTranslationX
                    shape = RoundedCornerShape(spec.cornerRadiusDp.dp)
                    clip = p > 0.001f
                    shadowElevation = if (p > 0.001f) (6.dp * p).toPx() else 0f
                }
        ) {
            content()
        }
    }
}
