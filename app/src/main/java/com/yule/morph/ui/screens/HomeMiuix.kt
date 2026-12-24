package com.yule.morph.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.components.FavoriteSwipeBox
import com.yule.morph.ui.components.MiuixPageScaffold
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HomeMiuix(
    state: HomeUiState,
    actions: HomeActions
) {
    MiuixPageScaffold(title = "Morph") {
        item(key = "search") {
            TextField(
                value = state.query,
                onValueChange = actions.onQueryChange,
                label = "搜索格式或功能",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        if (state.query.isBlank()) {
            if (state.favoriteEntries.isNotEmpty()) {
                item(key = "fav_title") { SmallTitle(text = "收藏（${state.favoriteEntries.size}）") }
                item(key = "fav_group") {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(0.dp)
                    ) {
                        state.favoriteEntries.forEach { entry ->
                            FavoriteSwipeBox(
                                isFavorite = true,
                                onToggleFavorite = { actions.onToggleFavorite(entry.title) },
                                rowBackground = MiuixTheme.colorScheme.surfaceContainer,
                                shape = androidx.compose.ui.graphics.RectangleShape
                            ) {
                                ArrowPreference(
                                    title = entry.title,
                                    summary = entry.summary.ifBlank { null },
                                    onClick = { actions.onOpenPreset(entry.presetId) }
                                )
                            }
                        }
                    }
                }
            } else {
                item(key = "favorite_tip") {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            top.yukonga.miuix.kmp.basic.Icon(
                                imageVector = MiuixIcons.Symbol.Favorites.toImageVector(),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = "右滑下方功能条目可收藏，收藏后在这里置顶",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }
        }

        if (state.query.isNotBlank()) {
            item(key = "search_title") { SmallTitle(text = "结果（${state.searchResults.size}）") }
            item(key = "search_results") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    insideMargin = PaddingValues(0.dp)
                ) {
                    if (state.searchResults.isEmpty()) {
                        Box(Modifier.padding(20.dp)) {
                            Text(
                                text = "未找到相关工具",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    } else {
                        state.searchResults.forEach { preset ->
                            ArrowPreference(
                                title = preset.label,
                                summary = preset.shortName,
                                onClick = { actions.onOpenPreset(preset.id) }
                            )
                        }
                    }
                }
            }
            return@MiuixPageScaffold
        }

        item(key = "quick_actions") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                Text(
                    text = "自动识别格式并推荐目标，全部本地处理",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = actions.onPickFiles,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColorsPrimary()
                    ) {
                        Text("选择文件")
                    }
                    Button(
                        onClick = actions.onPickPhotos,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors()
                    ) {
                        Text("相册选图")
                    }
                }
            }
        }

        item(key = "popular_title") { SmallTitle(text = "常用") }
        item(key = "popular_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.popularPresets.forEach { preset ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainer)
                            .clickable { actions.onOpenPreset(preset.id) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = preset.shortName,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        state.groups.forEach { group ->
            miuixHomeToolGroup(group, state.favorites, actions.onToggleFavorite, actions.onOpenPreset)
        }
    }
}

private fun LazyListScope.miuixHomeToolGroup(
    group: HomeToolGroup,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onOpenPreset: (String) -> Unit
) {
    item(key = "title_${group.title}") { SmallTitle(text = group.title) }
    item(key = "group_${group.title}") {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            insideMargin = PaddingValues(0.dp)
        ) {
            group.items.forEach { entry ->
                FavoriteSwipeBox(
                    isFavorite = entry.title in favorites,
                    onToggleFavorite = { onToggleFavorite(entry.title) },
                    rowBackground = MiuixTheme.colorScheme.surfaceContainer,
                    shape = androidx.compose.ui.graphics.RectangleShape
                ) {
                    ArrowPreference(
                        title = entry.title,
                        summary = entry.summary.ifBlank { null },
                        onClick = { onOpenPreset(entry.presetId) }
                    )
                }
            }
        }
    }
}
