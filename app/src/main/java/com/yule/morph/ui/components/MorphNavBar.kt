package com.yule.morph.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow

enum class MorphTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CONVERT("转换", Icons.Rounded.Transform, Icons.Outlined.Transform),
    UNIT("换算", Icons.Rounded.Calculate, Icons.Outlined.Calculate),
    AGENT("Agent", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    TASKS("任务", Icons.Rounded.TaskAlt, Icons.Outlined.TaskAlt),
    SETTINGS("设置", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun MorphBottomBar(
    selectedTab: MorphTab,
    onSelectTab: (MorphTab) -> Unit,
    modifier: Modifier = Modifier,
    showAgentTab: Boolean = true
) {
    val tabs = if (showAgentTab) MorphTab.entries else MorphTab.entries.filterNot { it == MorphTab.AGENT }
    ShortNavigationBar(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        windowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(
            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
        )
    ) {
        tabs.forEach { tab ->
            val selected = selectedTab == tab
            ShortNavigationBarItem(
                selected = selected,
                onClick = { if (!selected) onSelectTab(tab) },
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label
                    )
                },
                label = {
                    Text(text = tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            )
        }
    }
}
