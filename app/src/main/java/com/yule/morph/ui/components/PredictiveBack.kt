package com.yule.morph.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.yule.morph.data.SettingsRepository
import com.yule.morph.ui.theme.appBackgroundColor
import java.util.concurrent.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Holds predictive-back progress state. `suppressTransitionForRender` is a persistent snapshot state
 * (idempotent pure read inside AnimatedContent.transitionSpec, safe across lookahead evaluations).
 */
class PredictiveBackState internal constructor(
    internal val progress: Animatable<Float, AnimationVector1D>
) {
    private val isActiveState = mutableStateOf(false)
    private val edgeSignState = mutableFloatStateOf(1f)
    private val suppressTransitionState = mutableStateOf(false)

    val activeForRender: Boolean get() = isActiveState.value
    val directionSign: Float get() = edgeSignState.floatValue
    val suppressTransitionForRender: Boolean get() = suppressTransitionState.value

    internal fun updateRender(active: Boolean) {
        isActiveState.value = active
    }

    internal fun markSuppressTransition() {
        suppressTransitionState.value = true
    }

    internal fun clearSuppressTransition() {
        suppressTransitionState.value = false
    }

    internal fun resetRender() {
        isActiveState.value = false
    }
}

@Composable
fun rememberPredictiveBackState(): PredictiveBackState =
    remember { PredictiveBackState(Animatable(0f)) }

@Composable
fun PredictiveBackContainer(
    enabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    state: PredictiveBackState = rememberPredictiveBackState(),
    backgroundContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val predictiveEnabled by SettingsRepository.predictiveBackEnabled.collectAsState()
    // Keep PredictiveBackHandler enabled throughout an in-flight gesture commit so disabling it after
    // route pop cannot cancel its own coroutine mid-commit.
    var gestureInFlight by remember { mutableStateOf(false) }

    LaunchedEffect(predictiveEnabled) {
        if (!predictiveEnabled) {
            state.progress.snapTo(0f)
            state.resetRender()
            state.clearSuppressTransition()
        }
    }

    // Auto-clear one-time transition suppression after AnimatedContent has applied the target state
    // with no transition (two frames is sufficient; targetState does not change when cleared).
    LaunchedEffect(state.suppressTransitionForRender) {
        if (state.suppressTransitionForRender) {
            withFrameNanos {}
            withFrameNanos {}
            withFrameNanos {}
            state.clearSuppressTransition()
        }
    }

    // Switch OFF: plain BackHandler + ordinary AnimatedContent transitions.
    BackHandler(enabled = enabled && !predictiveEnabled, onBack = onBack)

    PredictiveBackHandler(enabled = predictiveEnabled && (enabled || gestureInFlight)) { progressFlow: Flow<BackEventCompat> ->
        gestureInFlight = true
        try {
            progressFlow.collect { event ->
                state.updateRender(active = true)
                state.progress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            // Gesture committed: push current page fully off left edge (non-suspend state writes after this point).
            state.updateRender(active = true)
            state.progress.animateTo(1f, animationSpec = tween(80, easing = FastOutLinearInEasing))
            // Atomic snapshot changes BEFORE any suspension point -> next frame draws parent page directly at rest.
            state.markSuppressTransition()
            state.resetRender()
            onBack()
            state.progress.snapTo(0f)
        } catch (ce: CancellationException) {
            // Only reached for genuine user gesture cancellation (handler stays enabled while gestureInFlight).
            withContext(NonCancellable) {
                try {
                    state.progress.animateTo(
                        0f,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                    )
                } finally {
                    state.resetRender()
                }
            }
            throw ce
        } finally {
            gestureInFlight = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(appBackgroundColor())
    ) {
        if (predictiveEnabled && state.activeForRender && backgroundContent != null) {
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
                    val p = if (predictiveEnabled && state.activeForRender) state.progress.value else 0f
                    val spec = PredictiveBackMath.compute(p, state.directionSign, size.width)
                    scaleX = spec.foregroundScale
                    scaleY = spec.foregroundScale
                    alpha = 1f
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
