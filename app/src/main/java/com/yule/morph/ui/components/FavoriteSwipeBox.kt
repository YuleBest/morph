package com.yule.morph.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yule.morph.ui.LocalUiMode
import com.yule.morph.ui.UiMode
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * Horizontal right-swipe reveal for favoriting (or un-favoriting when [isFavorite]).
 * Consumes horizontal drag position changes so the parent tab pager does not hijack row swipes.
 * Swiping to the elastic end and releasing triggers [onToggleFavorite], then springs back to origin.
 */
@Composable
fun FavoriteSwipeBox(
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    rowBackground: Color,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    content: @Composable () -> Unit
) {
    val isMaterial = LocalUiMode.current == UiMode.Material
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnToggle by rememberUpdatedState(onToggleFavorite)
    val currentIsFavorite by rememberUpdatedState(isFavorite)

    val offset = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }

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
            softBg = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.error.copy(alpha = 0.22f)
            softFg = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.error
            fullBg = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.error
            fullFg = Color.White
        } else {
            softBg = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.primary.copy(alpha = 0.22f)
            softFg = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.primary
            fullBg = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.primary
            fullFg = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onPrimary
        }
        icon = MiuixIcons.Symbol.Favorites.toImageVector()
    }

    val maxOffsetPx = minOf(widthPx * 0.62f, 320f)
    val confirmThresholdPx = maxOffsetPx * 0.72f
    val pastThreshold = offset.value >= confirmThresholdPx
    val shownBg = if (pastThreshold) fullBg else softBg
    val shownFg = if (pastThreshold) fullFg else softFg

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .clip(RoundedCornerShape(cornerRadius))
            .pointerInput(maxOffsetPx, confirmThresholdPx) {
                detectHorizontalDragGestures(
                    onDragStart = { },
                    onDragCancel = {
                        scope.launch { offset.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
                    },
                    onDragEnd = {
                        scope.launch {
                            val trigger = offset.value >= confirmThresholdPx
                            if (trigger) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnToggle()
                            }
                            offset.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val next = offset.value + dragAmount
                        val resisted = when {
                            next <= 0f -> 0f
                            next <= maxOffsetPx -> next
                            else -> maxOffsetPx + (next - maxOffsetPx) * 0.2f
                        }.coerceAtMost(maxOffsetPx * 1.25f)
                        scope.launch { offset.snapTo(resisted) }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(shownBg)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val scale = if (pastThreshold) 1.2f else 1f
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
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    top.yukonga.miuix.kmp.basic.Text(
                        text = if (isFavorite) "取消收藏" else "收藏",
                        color = shownFg,
                        style = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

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
