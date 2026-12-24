package com.yule.morph.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Lightweight HyperOS-style pill segmented control with a spring-animated primary pill indicator.
 */
@Composable
fun MiuixSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val index = selectedIndex.coerceIn(0, options.lastIndex)
    val trackShape = RoundedCornerShape(12.dp)
    val indicatorShape = RoundedCornerShape(9.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .padding(3.dp)
    ) {
        val slotWidth = maxWidth / options.size
        val animX by animateDpAsState(
            targetValue = slotWidth * index,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
            label = "miuixSegmentIndicator"
        )
        Box(
            modifier = Modifier
                .offset(x = animX)
                .width(slotWidth)
                .height(38.dp)
                .clip(indicatorShape)
                .background(MiuixTheme.colorScheme.primary)
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(indicatorShape)
                        .clickable { onSelect(i) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = if (i == index) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (i == index) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
