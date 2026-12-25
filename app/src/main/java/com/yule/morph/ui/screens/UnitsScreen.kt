package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yule.morph.agent.data.AiSettingsRepository
import com.yule.morph.conversion.UnitConverter
import androidx.compose.runtime.collectAsState
import com.yule.morph.ui.components.AppOptionSheet
import com.yule.morph.ui.components.M3ChoiceBlock
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.M3SegmentedItem
import com.yule.morph.ui.components.MaterialPageScaffold
import com.yule.morph.ui.components.OptionPickerRequest
import com.yule.morph.ui.components.PredictiveBackContainer
import com.yule.morph.ui.components.rememberPredictiveBackState
import com.yule.morph.ui.theme.LocalMonoFontFamily
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset

private data class UnitHubEntry(
    val id: String,
    val tabLabel: String,
    val badge: String,
    val summary: String
)

private val UNIT_TABS = listOf(
    UnitHubEntry("length", "长度", "m", "毫米 / 厘米 / 米 / 千米 / 英寸 / 英尺 / 英里 / 海里 / 市尺"),
    UnitHubEntry("area", "面积", "m²", "平方米 / 公顷 / 平方公里 / 市亩 / 英亩 / 平方英尺"),
    UnitHubEntry("volume", "体积", "L", "升 / 毫升 / 立方米 / 美制与英制加仑 / 液量盎司"),
    UnitHubEntry("weight", "重量", "kg", "克 / 千克 / 吨 / 磅 / 盎司 / 市斤 / 市两 / 克拉"),
    UnitHubEntry("temperature", "温度", "°C", "摄氏度 / 华氏度 / 开尔文"),
    UnitHubEntry("speed", "速度", "m/s", "米每秒 / 千米每时 / 英里每时 / 节 / 马赫"),
    UnitHubEntry("pressure", "压强", "Pa", "帕 / 千帕 / bar / 标准大气压 / mmHg / psi"),
    UnitHubEntry("power", "功率", "W", "瓦 / 千瓦 / 公制马力 / 英制马力 / 空调 BTU/h"),
    UnitHubEntry("base", "进制换算", "16", "2 / 8 / 10 / 16 进制同屏结果，支持 2–36 进制与超大整数"),
    UnitHubEntry("ts", "时间戳与时间", "s", "Unix 秒/毫秒时间戳与日期时间互转，支持本地时区与 UTC")
)

private val UNIT_HUB_GROUPS = listOf(
    "物理量换算" to listOf("length", "area", "volume", "weight", "temperature", "speed", "pressure", "power"),
    "进制、时间与坐标" to listOf("base", "ts", "coord"),
    "在线服务（需联网）" to listOf("fx", "geocode"),
    "编号与色彩" to listOf("avbv", "color")
)

private val COORD_HUB_ENTRY = UnitHubEntry(
    "coord", "经纬度坐标系", "°", "WGS84 / CGCS2000 / GCJ-02（火星）/ BD-09（百度）互转，纯本地离线"
)
private val AVBV_HUB_ENTRY = UnitHubEntry(
    "avbv", "AV / BV 互转", "BV", "B站 AV 号与 BV 号互转，支持直接粘贴视频链接（本地离线）"
)
private val COLOR_HUB_ENTRY = UnitHubEntry(
    "color", "色码互转", "#", "HEX / RGB / HSL / HSV / CMYK 互转，内置 144 色板点选"
)
private val GEOCODE_HUB_ENTRY = UnitHubEntry(
    "geocode", "地址经纬度", "⌖", "OpenStreetMap 地址与经纬度互查 · 每秒限 1 次（需联网）"
)

private val FX_HUB_ENTRY = UnitHubEntry(
    "fx", "汇率", "FX", "最新 / 历史 / 时间序列参考汇率 · 支持央行来源与全部币种查询（需联网）"
)

@Composable
fun UnitsScreen(isActivePage: Boolean = true) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val networkToolsVisible by AiSettingsRepository.networkToolsVisible.collectAsState()
    val visibleUnitTabs = remember(networkToolsVisible) {
        if (networkToolsVisible) UNIT_TABS + COORD_HUB_ENTRY + FX_HUB_ENTRY + GEOCODE_HUB_ENTRY + AVBV_HUB_ENTRY + COLOR_HUB_ENTRY
        else UNIT_TABS + COORD_HUB_ENTRY + AVBV_HUB_ENTRY + COLOR_HUB_ENTRY
    }
    var selectedCatId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(networkToolsVisible) {
        if (!networkToolsVisible && (selectedCatId == "fx" || selectedCatId == "geocode")) selectedCatId = null
    }
    var inputText by rememberSaveable { mutableStateOf("1") }

    val unitsBackState = rememberPredictiveBackState()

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

    PredictiveBackContainer(
        enabled = isActivePage && selectedCatId != null,
        onBack = { selectedCatId = null },
        state = unitsBackState,
        backgroundContent = {
            UnitsHubContent(visibleUnitTabs = visibleUnitTabs, networkToolsVisible = networkToolsVisible, onSelectCat = { selectedCatId = it })
        }
    ) {
        AnimatedContent(
            targetState = selectedCatId,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                if (unitsBackState.consumeSuppressNextTransition()) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else when {
                    initialState == null && targetState != null -> {
                        (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(200)))
                    }
                    initialState != null && targetState == null -> {
                        (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(200)))
                    }
                    else -> fadeIn(tween(180)) togetherWith fadeOut(tween(150))
                }
            },
            label = "unitsPageTransition"
        ) { currentCatId ->
            if (currentCatId == null) {
                UnitsHubContent(visibleUnitTabs = visibleUnitTabs, networkToolsVisible = networkToolsVisible, onSelectCat = { selectedCatId = it })
            } else {
                val chipScrollState = rememberScrollState()
                val selectedChipIndex = visibleUnitTabs.indexOfFirst { it.id == currentCatId }.coerceAtLeast(0)
                val targetScrollPx = with(LocalDensity.current) {
                    ((selectedChipIndex - 1).coerceAtLeast(0) * 96).dp.toPx()
                }
                LaunchedEffect(currentCatId, chipScrollState.maxValue) {
                    if (chipScrollState.maxValue > 0) {
                        chipScrollState.scrollTo(targetScrollPx.toInt().coerceAtMost(chipScrollState.maxValue))
                    }
                }
                val currentTitle = visibleUnitTabs.firstOrNull { it.id == currentCatId }?.tabLabel ?: "换算"

                MaterialPageScaffold(
                    title = currentTitle,
                    onBack = { selectedCatId = null },
                    actions = {
                        TextButton(onClick = { selectedCatId = null }) {
                            Text("全部")
                        }
                    }
                ) {
                    item(key = "cat_chips") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(chipScrollState)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            visibleUnitTabs.forEach { entry ->
                                FilterChip(
                                    selected = currentCatId == entry.id,
                                    onClick = { selectedCatId = entry.id },
                                    label = { Text(entry.tabLabel, maxLines = 1) }
                                )
                            }
                        }
                    }

                    when (currentCatId) {
                        "base" -> m3BasePanel(
                            input = baseInput,
                            onInputChange = { baseInput = it },
                            fromIdx = baseFromIdx,
                            onFromIdxChange = { baseFromIdx = it },
                            customRadixText = customRadixText,
                            onCustomRadixChange = { customRadixText = it },
                            onCopy = copyText
                        )
                        "fx" -> item(key = "fx_exchange_panel") { FxExchangePanel() }
                        "coord" -> item(key = "geo_coord_panel") { GeoCoordPanel() }
                    "avbv" -> item(key = "avbv_panel") { AvBvPanel() }
                    "color" -> item(key = "color_panel") { ColorConvertPanel() }
                        "geocode" -> item(key = "geo_address_panel") { GeoAddressPanel() }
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
                            categoryId = currentCatId,
                            inputText = inputText,
                            onInputChange = { inputText = it },
                            pairs = unitPairs.value,
                            onPairChange = { pair -> unitPairs.value = unitPairs.value + (currentCatId to pair) },
                            onOpenPicker = { pickerRequest = it },
                            onCopy = copyText
                        )
                    }
                }
            }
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
                onClick = { onPairChange(toUnit.id to fromUnit.id) },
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


@Composable
private fun UnitsHubContent(
    visibleUnitTabs: List<UnitHubEntry>,
    networkToolsVisible: Boolean,
    onSelectCat: (String) -> Unit
) {
    MaterialPageScaffold(title = "换算", subtitle = if (networkToolsVisible) "单位换算 · 坐标 · 汇率 · 地址" else "单位换算 · 坐标 · 进制 · 时间戳") {
        UNIT_HUB_GROUPS.forEach { (groupTitle, ids) ->
            val entries = ids.mapNotNull { id -> visibleUnitTabs.firstOrNull { it.id == id } }
            if (entries.isEmpty()) return@forEach
            item(key = "hub_header_$groupTitle") { M3SectionHeader(title = groupTitle) }
            items(
                items = entries,
                key = { "hub_item_${it.id}" }
            ) { entry ->
                val index = entries.indexOf(entry)
                Column {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        M3SegmentedItem(
                            index = index,
                            count = entries.size,
                            title = entry.tabLabel,
                            summary = entry.summary,
                            onClick = { onSelectCat(entry.id) },
                            leading = {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 4.dp)
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = entry.badge,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = LocalMonoFontFamily.current,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1
                                    )
                                }
                            },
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
                    if (index < entries.lastIndex) {
                        Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                    }
                }
            }
        }
    }
}
