package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yule.morph.conversion.UnitConverter
import com.yule.morph.ui.components.AppOptionSheet
import com.yule.morph.ui.components.M3ChoiceBlock
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.M3SegmentedItem
import com.yule.morph.ui.components.MaterialPageScaffold
import com.yule.morph.ui.components.OptionPickerRequest
import com.yule.morph.ui.theme.LocalMonoFontFamily
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset

private val UNIT_TABS = listOf(
    "length" to "长度",
    "area" to "面积",
    "volume" to "体积",
    "weight" to "重量",
    "temperature" to "温度",
    "speed" to "速度",
    "pressure" to "压强",
    "power" to "功率",
    "base" to "进制",
    "ts" to "时间戳"
)

@Composable
fun UnitsScreen() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedCatId by rememberSaveable { mutableStateOf("length") }
    var inputText by rememberSaveable { mutableStateOf("1") }

    // Base state
    var baseInput by rememberSaveable { mutableStateOf("255") }
    var baseFromIdx by rememberSaveable { mutableIntStateOf(2) } // 0->2,1->8,2->10,3->16
    var customRadixText by rememberSaveable { mutableStateOf("16") }

    // Timestamp state
    var tsInput by rememberSaveable { mutableStateOf(UnitConverter.formatEpochSeconds(Instant.now())) }
    var tsModeIdx by rememberSaveable { mutableIntStateOf(0) }
    var tsZoneUtc by rememberSaveable { mutableStateOf(false) }

    // Per-category unit pair memory
    val unitPairs = remember { mutableStateOf(mapOf<String, Pair<String, String>>()) }
    var pickerRequest by remember { mutableStateOf<OptionPickerRequest?>(null) }

    val copyText: (String, String) -> Unit = { value, label ->
        if (value.isNotBlank()) {
            clipboard.setText(AnnotatedString(value))
            Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
        }
    }

    MaterialPageScaffold(title = "换算") {
        item(key = "cat_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UNIT_TABS.forEach { (id, label) ->
                    FilterChip(
                        selected = selectedCatId == id,
                        onClick = { selectedCatId = id },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
        }

        when (selectedCatId) {
            "base" -> m3BasePanel(
                input = baseInput,
                onInputChange = { baseInput = it },
                fromIdx = baseFromIdx,
                onFromIdxChange = { baseFromIdx = it },
                customRadixText = customRadixText,
                onCustomRadixChange = { customRadixText = it },
                onCopy = copyText
            )
            "ts" -> m3TimestampPanel(
                input = tsInput,
                onInputChange = { tsInput = it },
                modeIdx = tsModeIdx,
                onModeIdxChange = { tsModeIdx = it },
                utc = tsZoneUtc,
                onZoneChange = { tsZoneUtc = it },
                onCopy = copyText
            )
            else -> m3StandardUnitPanel(
                categoryId = selectedCatId,
                inputText = inputText,
                onInputChange = { inputText = it },
                pairs = unitPairs.value,
                onPairChange = { pair -> unitPairs.value = unitPairs.value + (selectedCatId to pair) },
                onOpenPicker = { pickerRequest = it },
                onCopy = copyText
            )
        }
    }

    AppOptionSheet(request = pickerRequest, onDismiss = { pickerRequest = null })
}

private fun LazyListScope.m3StandardUnitPanel(
    categoryId: String,
    inputText: String,
    onInputChange: (String) -> Unit,
    pairs: Map<String, Pair<String, String>>,
    onPairChange: (Pair<String, String>) -> Unit,
    onOpenPicker: (OptionPickerRequest) -> Unit,
    onCopy: (String, String) -> Unit
) {
    val category = UnitConverter.categoryById(categoryId) ?: return
    val items = category.items
    val pair = pairs[categoryId] ?: Pair(items[0].id, items.getOrElse(1) { items[0] }.id)
    val fromUnit = items.firstOrNull { it.id == pair.first } ?: items[0]
    val toUnit = items.firstOrNull { it.id == pair.second } ?: items.getOrElse(1) { items[0] }

    val parsed: BigDecimal? = inputText.trim().takeIf { it.isNotBlank() }?.toBigDecimalOrNull()
    val converted: BigDecimal? = parsed?.let {
        runCatching { UnitConverter.convertBig(categoryId, it, fromUnit.id, toUnit.id) }.getOrNull()
    }
    val resultText = converted?.let { UnitConverter.formatDecimal(it, maxScale = 8) } ?: if (inputText.isBlank()) "" else "—"

    item(key = "unit_from_card_${categoryId}") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp)
        ) {
            Text(
                text = "${category.label} · 输入数值",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = inputText,
                onValueChange = { new -> onInputChange(new.filter { it.isDigit() || it in ".-+eE" }) },
                textStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "单位：${fromUnit.fullName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = {
                        onOpenPicker(
                            OptionPickerRequest(
                                title = "选择输入单位",
                                options = items.map { "${it.shortLabel} · ${it.fullName}" },
                                selectedIndex = items.indexOf(fromUnit).coerceAtLeast(0),
                                onSelect = { idx -> items.getOrNull(idx)?.let { onPairChange(it.id to toUnit.id) } }
                            )
                        )
                    },
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(fromUnit.shortLabel, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    item(key = "unit_swap_row") {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            FilledTonalButton(
                onClick = { onPairChange(pair = toUnit.id to fromUnit.id) },
                shape = RoundedCornerShape(22.dp)
            ) {
                Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("交换单位")
            }
        }
    }

    item(key = "unit_to_card_${categoryId}") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "结果 · ${toUnit.fullName}（${toUnit.shortLabel}）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (inputText.isBlank()) "—" else resultText,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = LocalMonoFontFamily.current,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (parsed != null && converted != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${inputText.trim()} ${fromUnit.shortLabel} = $resultText ${toUnit.shortLabel}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = LocalMonoFontFamily.current),
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    } else if (inputText.isNotBlank() && parsed == null) {
                        Text("请输入有效数字", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                if (resultText.isNotBlank() && resultText != "—") {
                    IconButton(onClick = { onCopy(resultText, "结果") }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制结果",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "目标单位",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Spacer(Modifier.width(12.dp))
                FilledTonalButton(
                    onClick = {
                        onOpenPicker(
                            OptionPickerRequest(
                                title = "选择目标单位",
                                options = items.map { "${it.shortLabel} · ${it.fullName}" },
                                selectedIndex = items.indexOf(toUnit).coerceAtLeast(0),
                                onSelect = { idx -> items.getOrNull(idx)?.let { onPairChange(fromUnit.id to it.id) } }
                            )
                        )
                    },
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(toUnit.shortLabel)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    item(key = "unit_all_header") {
        M3SectionHeader(title = "全部单位对照（点行设为目标单位）")
    }
    val otherUnits = items.filter { it.id != fromUnit.id }
    itemsIndexed(otherUnits, key = { _, u -> "unit_ref_${categoryId}_${u.id}" }) { index, u ->
        val refVal = parsed?.let {
            runCatching { UnitConverter.formatDecimal(UnitConverter.convertBig(categoryId, it, fromUnit.id, u.id), 8) }.getOrNull()
        } ?: "—"
        Column {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                M3SegmentedItem(
                    index = index,
                    count = otherUnits.size,
                    title = u.fullName,
                    summary = u.shortLabel,
                    onClick = { onPairChange(fromUnit.id to u.id) },
                    trailing = {
                        Text(
                            text = refVal,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = LocalMonoFontFamily.current,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                )
            }
            if (index < otherUnits.lastIndex) {
                Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
            }
        }
    }
}

private fun LazyListScope.m3BasePanel(
    input: String,
    onInputChange: (String) -> Unit,
    fromIdx: Int,
    onFromIdxChange: (Int) -> Unit,
    customRadixText: String,
    onCustomRadixChange: (String) -> Unit,
    onCopy: (String, String) -> Unit
) {
    val radices = listOf(2, 8, 10, 16)
    val fromRadix = radices.getOrElse(fromIdx) { 10 }
    val allValues = runCatching { UnitConverter.convertBaseToAll(input, fromRadix) }.getOrNull()
    val errorMsg = if (allValues == null) "请输入合法的 ${fromRadix} 进制整数（支持负数和超大整数）" else null

    item(key = "base_input_card") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(bottom = 14.dp)
        ) {
            M3ChoiceBlock(
                title = "源进制",
                options = listOf("2 进制", "8 进制", "10 进制", "16 进制"),
                selectedIndex = fromIdx,
                onSelect = onFromIdxChange
            )
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                label = { Text("输入整数") },
                singleLine = true,
                textStyle = TextStyle(fontFamily = LocalMonoFontFamily.current, fontSize = 20.sp),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp)
            )
            if (errorMsg != null) {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
        }
    }

    if (allValues != null) {
        item(key = "base_out_header") { M3SectionHeader(title = "实时进制结果（点行复制）") }
        item(key = "base_results_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
            ) {
                allValues.entries.forEachIndexed { index, entry ->
                    val label = when (entry.key) {
                        2 -> "二进制 (BIN)"
                        8 -> "八进制 (OCT)"
                        10 -> "十进制 (DEC)"
                        else -> "十六进制 (HEX)"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(92.dp))
                        SelectionContainer(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.value,
                                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = LocalMonoFontFamily.current)
                            )
                        }
                        IconButton(onClick = { onCopy(entry.value, label) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "复制", modifier = Modifier.size(18.dp))
                        }
                    }
                    if (index < allValues.size - 1) {
                        androidx.compose.material3.HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 18.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                    }
                }
            }
        }
    }

    item(key = "base_custom_card") {
        val radix = customRadixText.toIntOrNull()
        val customResult = if (radix != null && radix in 2..36) runCatching { UnitConverter.convertBase(input, fromRadix, radix) }.getOrNull() else null
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp)
        ) {
            Text("自定义进制（2–36）", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = customRadixText,
                onValueChange = { s -> onCustomRadixChange(s.filter { it.isDigit() }.take(2)) },
                label = { Text("目标进制基数") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            if (customResult != null) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(
                            text = customResult,
                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = LocalMonoFontFamily.current)
                        )
                    }
                    IconButton(onClick = { onCopy(customResult, "进制结果") }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "复制")
                    }
                }
            }
        }
    }
}

private fun LazyListScope.m3TimestampPanel(
    input: String,
    onInputChange: (String) -> Unit,
    modeIdx: Int,
    onModeIdxChange: (Int) -> Unit,
    utc: Boolean,
    onZoneChange: (Boolean) -> Unit,
    onCopy: (String, String) -> Unit
) {
    item(key = "ts_input_card") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(bottom = 14.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                label = { Text("时间戳或日期时间") },
                placeholder = { Text("如 1700000000 或 2023-11-14 22:13:20") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(onClick = {
                    onInputChange(UnitConverter.formatEpochSeconds(Instant.now()))
                }) {
                    Text("填入当前时间（秒）")
                }
                FilledTonalButton(onClick = {
                    onInputChange(UnitConverter.formatEpochMillis(Instant.now()))
                }) {
                    Text("当前毫秒")
                }
            }
            M3ChoiceBlock(
                title = "时间戳单位",
                options = listOf("自动识别", "秒 (s)", "毫秒 (ms)"),
                selectedIndex = modeIdx,
                onSelect = onModeIdxChange
            )
            M3ChoiceBlock(
                title = "显示时区",
                options = listOf("本地时区", "UTC 世界时"),
                selectedIndex = if (utc) 1 else 0,
                onSelect = { onZoneChange(it == 1) }
            )
        }
    }

    val mode = when (modeIdx) {
        1 -> UnitConverter.TimestampUnitMode.SECONDS
        2 -> UnitConverter.TimestampUnitMode.MILLIS
        else -> UnitConverter.TimestampUnitMode.AUTO
    }
    val zone = if (utc) ZoneOffset.UTC else java.time.ZoneId.systemDefault()
    val instant: Instant? = runCatching {
        if (input.trim().matches(Regex("-?\\d+"))) UnitConverter.timestampToInstant(input, mode)
        else UnitConverter.dateTimeToInstant(input, zone)
    }.getOrNull()

    item(key = "ts_result_card") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(20.dp)
        ) {
            Text(
                text = if (utc) "UTC 时间结果" else "本地时间结果",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(8.dp))
            if (instant != null) {
                val rows = listOf(
                    "日期时间" to UnitConverter.formatDateTime(instant, zone),
                    "ISO 8601" to UnitConverter.formatIso(instant, zone),
                    "Unix 秒" to UnitConverter.formatEpochSeconds(instant),
                    "Unix 毫秒" to UnitConverter.formatEpochMillis(instant)
                )
                rows.forEach { (label, value) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                            SelectionContainer {
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = LocalMonoFontFamily.current),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        IconButton(onClick = { onCopy(value, label) }) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "复制$label",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "无法解析输入，请输入数字时间戳或日期时间（如 2026-12-25 10:30:00）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
