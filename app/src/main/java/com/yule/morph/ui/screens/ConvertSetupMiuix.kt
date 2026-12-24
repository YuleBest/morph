package com.yule.morph.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.components.MiuixPageScaffold
import com.yule.morph.ui.theme.LocalMonoFontFamily
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConvertSetupMiuix(
    state: SetupUiState,
    actions: SetupActions
) {
    MiuixPageScaffold(
        title = state.title,
        subtitle = state.subtitle,
        navigationIcon = {
            IconButton(onClick = actions.onBack) {
                Icon(
                    imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                    contentDescription = "返回",
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        actions = {
            IconButton(onClick = actions.onAddFiles) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                    contentDescription = "添加文件",
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (state.anyFileMismatch) {
                    Text(
                        text = "部分源格式与目标不匹配，可在文件卡片中调整",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                    )
                }
                Button(
                    onClick = actions.onSubmit,
                    enabled = state.canSubmit,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    Text(state.submitLabel)
                }
            }
        }
    ) {
        item(key = "batch_title") {
            SmallTitle(text = if (state.combineInputs) "合成输出格式" else "批量统一目标")
        }
        item(key = "batch_card") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = state.batchTargetLabel,
                    summary = state.batchTargetDescription,
                    onClick = actions.onPickBatchTarget
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.batchRecommended.forEach { option ->
                        MiuixTargetChip(
                            text = option.shortName,
                            selected = option.id == state.batchPresetId,
                            onClick = { actions.onSelectBatchPreset(option.id) }
                        )
                    }
                }
                if (state.hasOverrides) {
                    ArrowPreference(
                        title = "全部统一",
                        summary = "清除每个文件的单独设定",
                        onClick = actions.onResetOverrides
                    )
                }
            }
        }

        item(key = "files_title") { SmallTitle(text = "文件与格式（${state.inputsCount}）") }
        items(state.files.size, key = { idx -> "${state.files[idx].uri}#$idx" }) { index ->
            val f = state.files[index]
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = f.displayName,
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 2
                        )
                        Text(
                            text = f.sizeText,
                            style = MiuixTheme.textStyles.footnote2.copy(fontFamily = LocalMonoFontFamily.current),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    IconButton(onClick = { actions.onRemoveFile(f.uri) }) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                            contentDescription = "移除",
                            modifier = Modifier.size(20.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }

                ArrowPreference(
                    title = "源格式",
                    summary = "${f.sourceLabel}（${f.sourceBadge}）",
                    onClick = { actions.onPickSource(f.uri) }
                )
                if (!state.combineInputs) {
                    ArrowPreference(
                        title = "目标格式",
                        summary = f.targetLabel + if (f.hasCustomTarget) " · 单独设定" else "",
                        onClick = { actions.onPickFileTarget(f.uri) }
                    )
                }
                if (state.combineInputs) {
                    Row(modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)) {
                        LinkText("上移", enabled = index > 0) { actions.onMoveFile(index, -1) }
                        LinkText("下移", enabled = index < state.inputsCount - 1) { actions.onMoveFile(index, 1) }
                    }
                }
            }
        }

        if (state.canSort) {
            item(key = "sort_row") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    ArrowPreference(title = "按文件名排序", onClick = actions.onSortByName)
                }
            }
        }

        state.paramSections.forEach { section ->
            item(key = "p_title_${section.title}") { SmallTitle(text = section.title) }
            item(key = "p_card_${section.title}") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    insideMargin = PaddingValues(0.dp)
                ) {
                    section.items.forEach { param ->
                        when (param) {
                            is SetupParamItem.Choice -> ArrowPreference(
                                title = param.title,
                                summary = param.options.getOrNull(param.selectedIndex).orEmpty(),
                                onClick = param.requestPick
                            )
                            is SetupParamItem.Toggle -> SwitchPreference(
                                title = param.title,
                                summary = param.summary.orEmpty(),
                                checked = param.checked,
                                onCheckedChange = param.onCheckedChange
                            )
                            is SetupParamItem.Input -> Column {
                                TextField(
                                    value = param.value,
                                    onValueChange = param.onValueChange,
                                    label = param.title,
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                                if (!param.note.isNullOrBlank()) {
                                    Text(
                                        text = param.note,
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkText(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text = text,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        color = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f),
        style = MiuixTheme.textStyles.footnote1
    )
}

@Composable
private fun MiuixTargetChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1.copy(fontFamily = LocalMonoFontFamily.current),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
        )
    }
}
