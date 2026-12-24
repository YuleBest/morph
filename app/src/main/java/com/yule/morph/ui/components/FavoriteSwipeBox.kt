package com.yule.morph.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yule.morph.ui.LocalUiMode
import com.yule.morph.ui.UiMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Horizontal right-swipe reveal for favoriting / un-favoriting.
 * - Preserves the exact [shape] of the underlying row (keeps segmented inner corners intact).
 * - Uses a fixed-width action label revealed like a curtain from left to right, so the label is
 *   completely uncovered once the drag passes the threshold and never gets half-covered by the row.
 */
@Composable
fun FavoriteSwipeBox(
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    rowBackground: Color,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    content: @Composable () -> Unit
) {
    val isMaterial = LocalUiMode.current == UiMode.Material
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnToggle by rememberUpdatedState(onToggleFavorite)

    val offset = remember { Animatable(0f) }

    val actionWidthDp = 152.dp
    val actionWidthPx = with(density) { actionWidthDp.toPx() }
    // 88% of panel width (~134dp) is well past the full label width (~102dp) -> label 100% visible at confirm point.
    val confirmThresholdPx = actionWidthPx * 0.88f
    val maxOffsetPx = actionWidthPx * 1.22f

    val softBg: Color
    val softFg: Color
    val fullBg: Color
    val fullFg: Color
    val icon: ImageVector
    if (isMaterial) {
        if (isFavorite) {
            softBg = MaterialTheme.colorScheme.errorContainer
            softFg = MaterialTheme.colorScheme.onErrorContainer
            fullBg = MaterialTheme.colorScheme.error
            fullFg = MaterialTheme.colorScheme.onError
        } else {
            softBg = MaterialTheme.colorScheme.primaryContainer
            softFg = MaterialTheme.colorScheme.onPrimaryContainer
            fullBg = MaterialTheme.colorScheme.primary
            fullFg = MaterialTheme.colorScheme.onPrimary
        }
        icon = if (isFavorite) Icons.Rounded.StarBorder else Icons.Rounded.Star
    } else {
        if (isFavorite) {
            softBg = MiuixTheme.colorScheme.error.copy(alpha = 0.24f)
            softFg = MiuixTheme.colorScheme.error
            fullBg = MiuixTheme.colorScheme.error
            fullFg = Color.White
        } else {
            softBg = MiuixTheme.colorScheme.primary.copy(alpha = 0.24f)
            softFg = MiuixTheme.colorScheme.primary
            fullBg = MiuixTheme.colorScheme.primary
            fullFg = MiuixTheme.colorScheme.onPrimary
        }
        icon = MiuixIcons.Symbol.Favorites.toImageVector()
    }

    val pastThreshold = offset.value >= confirmThresholdPx
    val shownBg = if (pastThreshold) fullBg else softBg
    val shownFg = if (pastThreshold) fullFg else softFg

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(shownBg)
            .pointerInput(maxOffsetPx, confirmThresholdPx) {
                detectHorizontalDragGestures(
                    onDragCancel = {
                        scope.launch {
                            offset.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                        }
                    },
                    onDragEnd = {
                        scope.launch {
                            val trigger = offset.value >= confirmThresholdPx
                            if (trigger) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                // Snap label fully into view briefly so user sees the completed action, then close.
                                offset.animateTo(actionWidthPx, spring(stiffness = Spring.StiffnessMediumLow))
                                currentOnToggle()
                                delay(140L)
                            }
                            offset.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val next = offset.value + dragAmount
                        val resisted = when {
                            next <= 0f -> 0f
                            // Linear up to full action panel ("滑到底"), gentle rubber-band only past it.
                            next <= actionWidthPx -> next
                            else -> actionWidthPx + (next - actionWidthPx) * 0.22f
                        }.coerceAtMost(maxOffsetPx)
                        scope.launch { offset.snapTo(resisted) }
                    }
                )
            }
    ) {
        // Curtain-reveal label container: width follows drag without triggering recomposition.
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .layout { measurable, constraints ->
                    val visibleW = offset.value.coerceIn(0f, actionWidthPx).toInt()
                    val childW = actionWidthPx.toInt()
                    val placeable = measurable.measure(
                        Constraints(minWidth = childW, maxWidth = childW, minHeight = 0, maxHeight = constraints.maxHeight)
                    )
                    layout(visibleW, placeable.height) {
                        placeable.placeRelative(0, 0)
                    }
                }
                .clipToBounds(),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier
                    .width(actionWidthDp)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val scale = if (pastThreshold) 1.12f else 1f
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = shownFg,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                )
                Spacer(Modifier.width(8.dp))
                if (isMaterial) {
                    androidx.compose.material3.Text(
                        text = if (isFavorite) "取消收藏" else "收藏",
                        color = shownFg,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                } else {
                    top.yukonga.miuix.kmp.basic.Text(
                        text = if (isFavorite) "取消收藏" else "收藏",
                        color = shownFg,
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Sliding foreground row; opaque card background covers the action layer cleanly.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offset.value }
                .background(rowBackground)
        ) {
            content()
        }
    }
}
