package com.yule.morph.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.HomeBlock
import com.yule.morph.ui.components.LongPressToolMenuRow
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.M3SegmentedItem
import com.yule.morph.ui.components.MaterialPageScaffold
import com.yule.morph.ui.theme.LocalMonoFontFamily

@Composable
internal fun HomeMaterial(
    state: HomeUiState,
    actions: HomeActions
) {
    MaterialPageScaffold(title = "Morph") {
        if (state.query.isNotBlank()) {
            // While searching, keep search input + results together so results are immediately reachable.
            m3SearchBlock(state = state, actions = actions)
            return@MaterialPageScaffold
        }

        for (block in state.blocks) {
            when (block) {
                HomeBlock.SEARCH -> m3SearchBlock(state = state, actions = actions)
                HomeBlock.FAVORITES -> m3FavoritesOrTip(state = state, actions = actions)
                HomeBlock.QUICK -> m3QuickActionsBlock(actions = actions)
                HomeBlock.POPULAR -> m3PopularBlock(state = state, actions = actions)
                HomeBlock.FEATURES -> m3FeaturesBlock(state = state, actions = actions)
            }
        }
    }
}

private fun LazyListScope.m3SearchBlock(
    state: HomeUiState,
    actions: HomeActions
) {
    item(key = "search_bar") {
        OutlinedTextField(
            value = state.query,
            onValueChange = actions.onQueryChange,
            placeholder = { Text("搜索格式或功能") },
            leadingIcon = {
                Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
            },
            trailingIcon = if (state.query.isNotEmpty()) {
                {
                    IconButton(onClick = { actions.onQueryChange("") }) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = "清空")
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }

    if (state.query.isNotBlank()) {
        item(key = "search_header") {
            M3SectionHeader(title = "搜索结果（${state.searchResults.size}）")
        }
        if (state.searchResults.isEmpty()) {
            item(key = "search_empty") {
                Text(
                    text = "未找到相关工具",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp)
                )
            }
        } else {
            itemsIndexed(state.searchResults, key = { _, p -> "search_res_${p.id}" }) { index, preset ->
                Column {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        M3SegmentedItem(
                            index = index,
                            count = state.searchResults.size,
                            title = preset.label,
                            summary = preset.shortName,
                            onClick = { actions.onOpenPreset(preset.id) },
                            trailing = {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        )
                    }
                    if (index < state.searchResults.lastIndex) {
                        Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                    }
                }
            }
        }
    }
}

private fun LazyListScope.m3FavoritesOrTip(
    state: HomeUiState,
    actions: HomeActions
) {
    if (state.favoriteEntries.isNotEmpty()) {
        item(key = "fav_header") {
            M3SectionHeader(title = "收藏（${state.favoriteEntries.size}）")
        }
        itemsIndexed(state.favoriteEntries, key = { _, e -> "fav_${e.title}" }) { index, entry ->
            Column {
                LongPressToolMenuRow(
                    index = index,
                    count = state.favoriteEntries.size,
                    title = entry.title,
                    summary = entry.summary.ifBlank { null },
                    isFavorite = true,
                    onOpen = { actions.onOpenPreset(entry.presetId) },
                    onToggleFavorite = { actions.onToggleFavorite(entry.title) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                if (index < state.favoriteEntries.lastIndex) {
                    Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                }
            }
        }
        item(key = "fav_after_gap") { Spacer(Modifier.height(8.dp)) }
    } else {
        item(key = "favorite_tip") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .padding(horizontal = 18.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "长按下方功能条目可收藏，收藏后在这里置顶",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun LazyListScope.m3QuickActionsBlock(actions: HomeActions) {
    item(key = "quick_hero") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(onClick = actions.onPickFiles)
                    .padding(22.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "把文件转换成需要的格式",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "自动识别源格式 · 纯本地离线处理",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = actions.onPickFiles,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(25.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("选择文件")
                }
                FilledTonalButton(
                    onClick = actions.onPickPhotos,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(25.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("相册选图")
                }
            }
        }
    }
}

private fun LazyListScope.m3PopularBlock(
    state: HomeUiState,
    actions: HomeActions
) {
    item(key = "popular_header") { M3SectionHeader(title = "常用") }
    item(key = "popular_chips") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.popularPresets.forEach { preset ->
                FilterChip(
                    selected = false,
                    onClick = { actions.onOpenPreset(preset.id) },
                    label = { Text(preset.shortName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = LocalMonoFontFamily.current) }
                )
            }
        }
    }
}

private fun LazyListScope.m3FeaturesBlock(
    state: HomeUiState,
    actions: HomeActions
) {
    item(key = "ai_agent_features_card") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .clickable(onClick = actions.onOpenAgent)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "AI",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("AI 助手 · 一句话完成转换与换算", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "BYOK 自备密钥 · 自动识别格式、挑预设填参数、后台执行并交付文件",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
    state.groups.forEach { group ->
        item(key = "group_header_${group.title}") { M3SectionHeader(title = group.title) }
        itemsIndexed(group.items, key = { _, entry -> "grp_${group.title}_${entry.title}" }) { index, entry ->
            Column {
                LongPressToolMenuRow(
                    index = index,
                    count = group.items.size,
                    title = entry.title,
                    summary = entry.summary.ifBlank { null },
                    isFavorite = entry.title in state.favorites,
                    onOpen = { actions.onOpenPreset(entry.presetId) },
                    onToggleFavorite = { actions.onToggleFavorite(entry.title) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                if (index < group.items.lastIndex) {
                    Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                }
            }
        }
    }
}
