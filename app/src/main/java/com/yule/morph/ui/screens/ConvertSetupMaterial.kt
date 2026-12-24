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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.components.M3ChoiceBlock
import com.yule.morph.ui.theme.LocalMonoFontFamily
import com.yule.morph.ui.components.M3ExpressiveSwitch
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.MaterialPageScaffold

@Composable
internal fun ConvertSetupMaterial(
    state: SetupUiState,
    actions: SetupActions
) {
    MaterialPageScaffold(
        title = state.title,
        subtitle = state.subtitle,
        onBack = actions.onBack,
        actions = {
            IconButton(onClick = actions.onAddFiles) {
                Icon(imageVector = Icons.Rounded.Add, contentDescription = "添加文件")
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                if (state.anyFileMismatch) {
                    Text(
                        text = "部分源格式与目标不匹配，可点文件行的「目标」单独调整",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 6.dp, start = 4.dp)
                    )
                }
                Button(
                    onClick = actions.onSubmit,
                    enabled = state.canSubmit,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(27.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text(text = state.submitLabel, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    ) {
        // 批量统一目标主卡
        item(key = "batch_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.combineInputs) "合成输出格式" else "批量统一目标",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = state.batchTargetLabel,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    FilledTonalButton(
                        onClick = actions.onPickBatchTarget,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text("更改")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.batchRecommended.forEach { option ->
                        FilterChip(
                            selected = option.id == state.batchPresetId,
                            onClick = { actions.onSelectBatchPreset(option.id) },
                            label = { Text(option.shortName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = LocalMonoFontFamily.current) }
                        )
                    }
                }
                if (state.hasOverrides) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "部分文件已单独设定",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = actions.onResetOverrides) { Text("全部统一") }
                    }
                }
            }
        }

        item(key = "files_header") {
            M3SectionHeader(title = "文件（${state.inputsCount}）")
        }

        items(state.files.size, key = { idx -> "${state.files[idx].uri}#$idx" }) { index ->
            val f = state.files[index]
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = f.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = f.sizeText,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = LocalMonoFontFamily.current),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { actions.onRemoveFile(f.uri) }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "移除",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { actions.onPickSource(f.uri) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "源：${f.sourceLabel} · ${f.sourceBadge}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (f.sourceUnknown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "改源格式",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (!state.combineInputs) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { actions.onPickFileTarget(f.uri) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "→ ${f.targetLabel}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = if (f.hasCustomTarget) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (f.hasCustomTarget) {
                            Text(
                                text = "单独设定",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "改目标",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (state.combineInputs) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { actions.onMoveFile(index, -1) }, enabled = index > 0) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("上移")
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { actions.onMoveFile(index, 1) }, enabled = index < state.inputsCount - 1) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("下移")
                        }
                    }
                }
            }
        }

        if (state.canSort) {
            item(key = "sort_row") {
                TextButton(
                    onClick = actions.onSortByName,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text("按文件名排序")
                }
            }
        }

        state.paramSections.forEach { section ->
            item(key = "param_header_${section.title}") {
                M3SectionHeader(section.title)
            }
            item(key = "param_body_${section.title}") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceBright)
                        .padding(vertical = 4.dp)
                ) {
                    section.items.forEach { param ->
                        when (param) {
                            is SetupParamItem.Choice -> M3ChoiceBlock(
                                title = param.title,
                                options = param.options,
                                selectedIndex = param.selectedIndex,
                                onSelect = param.onSelect
                            )
                            is SetupParamItem.Toggle -> Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { param.onCheckedChange(!param.checked) }
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = param.title, style = MaterialTheme.typography.titleMedium)
                                    if (!param.summary.isNullOrBlank()) {
                                        Text(
                                            text = param.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                M3ExpressiveSwitch(checked = param.checked, onCheckedChange = param.onCheckedChange)
                            }
                            is SetupParamItem.Input -> Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                OutlinedTextField(
                                    value = param.value,
                                    onValueChange = param.onValueChange,
                                    label = { Text(param.title) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (!param.note.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = param.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
