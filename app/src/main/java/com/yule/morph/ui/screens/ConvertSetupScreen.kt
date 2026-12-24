package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.conversion.AudioOutputFormat
import com.yule.morph.conversion.DetectionResult
import com.yule.morph.conversion.ImageOutputFormat
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.conversion.TargetPreset
import com.yule.morph.job.AudioParams
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.FileActions
import com.yule.morph.job.GifParams
import com.yule.morph.job.ImageParams
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.InputInspector
import com.yule.morph.job.PdfParams
import com.yule.morph.job.SubtitleParams
import com.yule.morph.job.TaskQueueRepository
import com.yule.morph.job.VectorParams
import com.yule.morph.job.VideoMediaParams
import com.yule.morph.ui.components.MorphDropdown
import com.yule.morph.ui.components.MorphPageScaffold
import com.yule.morph.ui.inputListSaver
import com.yule.morph.ui.rememberLegacyStoragePermissionGate
import com.yule.morph.ui.stringMapSaver
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ConvertSetupScreen(
    targetPresetId: String,
    initialInputs: List<InputFileInfo>,
    ambientBackground: Boolean,
    onBack: () -> Unit,
    onStarted: (Int) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialPreset = remember(targetPresetId) {
        TargetCatalog.byId(targetPresetId) ?: TargetCatalog.recommendedTargets(emptyList()).first()
    }

    var inputs by rememberSaveable(stateSaver = inputListSaver) { mutableStateOf(initialInputs) }
    var selectedTargetId by rememberSaveable { mutableStateOf(initialPreset.id) }
    var manualOverrides by rememberSaveable(stateSaver = stringMapSaver) { mutableStateOf(emptyMap<String, String>()) }
    var editingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var detectedMap by remember { mutableStateOf(emptyMap<String, DetectionResult>()) }

    // Audio params
    var audioBitrate by rememberSaveable { mutableStateOf("192k") }
    var audioSampleRate by rememberSaveable { mutableStateOf<Int?>(null) }
    var audioChannels by rememberSaveable { mutableStateOf<Int?>(null) }
    // Image params
    var imageQuality by rememberSaveable { mutableStateOf(90) }
    var imageMaxDim by rememberSaveable { mutableStateOf<Int?>(null) }
    // GIF params
    var gifFps by rememberSaveable { mutableStateOf(12) }
    var gifMaxDim by rememberSaveable { mutableStateOf<Int?>(720) }
    var gifLoop by rememberSaveable { mutableStateOf(true) }
    var gifExportJpeg by rememberSaveable { mutableStateOf(false) }
    var gifFrameQuality by rememberSaveable { mutableStateOf(90) }
    // Video / anim params
    var vidFps by rememberSaveable { mutableStateOf(10) }
    var vidMaxDim by rememberSaveable { mutableStateOf<Int?>(480) }
    var vidLoop by rememberSaveable { mutableStateOf(true) }
    var vidExtractFps by rememberSaveable { mutableStateOf("1") }
    var vidFrameJpeg by rememberSaveable { mutableStateOf(false) }
    var vidFrameQuality by rememberSaveable { mutableStateOf(90) }
    // PDF params
    var pdfPageRange by rememberSaveable { mutableStateOf("") }
    var pdfRenderW by rememberSaveable { mutableStateOf(1440) }
    var pdfSaveAsZip by rememberSaveable { mutableStateOf(true) }
    var pdfA4 by rememberSaveable { mutableStateOf(true) }
    var pdfMargin by rememberSaveable { mutableStateOf(1) }
    // Subtitle / vector params
    var subtitleStrip by rememberSaveable { mutableStateOf(true) }
    var vectorWidth by rememberSaveable { mutableStateOf(1024) }
    var vectorA4 by rememberSaveable { mutableStateOf(false) }

    val uriKey = remember(inputs) { inputs.joinToString("|") { it.uri } }
    LaunchedEffect(uriKey) {
        val missing = inputs.filter { detectedMap[it.uri] == null }
        for (input in missing) {
            val result = InputInspector.inspectCached(context, input)
            detectedMap = detectedMap + (input.uri to result)
        }
    }

    fun effectiveSource(uri: String): SourceFormat {
        manualOverrides[uri]?.let { raw ->
            runCatching { SourceFormat.valueOf(raw) }.getOrNull()?.let { return it }
        }
        return detectedMap[uri]?.format ?: SourceFormat.UNKNOWN
    }

    val preset = TargetCatalog.byId(selectedTargetId) ?: initialPreset
    val effectiveSources = inputs.map { effectiveSource(it.uri) }

    val recommended = remember(effectiveSources, preset.id) {
        val list = TargetCatalog.recommendedTargets(effectiveSources).toMutableList()
        val existingIndex = list.indexOfFirst { it.id == preset.id }
        if (existingIndex >= 0) {
            val item = list.removeAt(existingIndex)
            list.add(0, item)
        } else {
            list.add(0, preset)
        }
        list.distinctBy { it.id }.take(8)
    }

    val allCompatibleTargets = remember(effectiveSources, preset.id) {
        TargetCatalog.all.filter { candidate ->
            candidate.id == preset.id || effectiveSources.isEmpty() ||
                effectiveSources.any { TargetCatalog.isCompatible(candidate, it) }
        }
    }

    val storageGate = rememberLegacyStoragePermissionGate {
        onShowMessage("未授予存储权限，可在设置中选择自定义保存目录后重试")
    }

    val addMoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            val added = uris.map { FileActions.fromUri(context, it) }
            val merged = (inputs + added).distinctBy { it.uri }
            inputs = merged
            scope.launch {
                for (item in added) {
                    val res = InputInspector.inspectCached(context, item)
                    detectedMap = detectedMap + (item.uri to res)
                }
            }
        }
    }

    val sourceOptions = remember { listOf("恢复自动识别") + SourceFormat.entries.map { it.label } }
    val sourceOptionFormats = remember { listOf<SourceFormat?>(null) + SourceFormat.entries }

    val bitrateOptions = listOf("96k", "128k", "192k", "256k", "320k")
    val sampleRateValues = listOf<Int?>(null, 44100, 48000, 32000, 22050)
    val channelValues = listOf<Int?>(null, 2, 1)
    val qualityValues = listOf(95, 90, 85, 75, 60, 50)
    val imageDimValues = listOf<Int?>(null, 4096, 2048, 1080, 720, 480, 360)
    val dimLabel: (Int?) -> String = { if (it == null) "保持原尺寸" else "最长边不超过 $it px" }

    MorphPageScaffold(
        title = preset.label,
        subtitle = if (preset.combineInputs) "${inputs.size} 个文件 · 合成 1 个输出" else "${inputs.size} 个文件 · 每个独立转换",
        outerPadding = PaddingValues(0.dp),
        ambientBackground = ambientBackground,
        navigationIcon = {
            GlassIconButton(onClick = onBack) {
                Icon(
                    imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                    contentDescription = "返回",
                    modifier = Modifier.size(26.dp),
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        },
        actions = {
            GlassIconButton(onClick = { addMoreLauncher.launch(arrayOf("*/*")) }) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                    contentDescription = "添加更多文件",
                    modifier = Modifier.size(26.dp),
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        item(key = "source-title") { SmallTitle(text = "已选文件与识别格式（点击「修改」可纠正识别）") }
        items(count = inputs.size, key = { idx -> inputs[idx].uri + "#$idx" }) { index ->
            val item = inputs[index]
            val auto = detectedMap[item.uri]
            val currentSource = effectiveSource(item.uri)
            val isManual = manualOverrides.containsKey(item.uri)
            val sourceBadge = when {
                isManual -> "手动修改"
                currentSource == SourceFormat.UNKNOWN -> "待确认"
                auto?.byContent == true -> "内容识别"
                else -> "按后缀推测"
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.displayName,
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = FileActions.formatBytes(item.sizeBytes),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    IconButton(onClick = {
                        inputs = inputs.filterIndexed { i, _ -> i != index }
                        if (editingUri == item.uri) editingUri = null
                    }) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                            contentDescription = "移除文件",
                            modifier = Modifier.size(20.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "源格式：" + currentSource.label,
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.Medium,
                            color = if (currentSource == SourceFormat.UNKNOWN) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = sourceBadge,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    if (preset.combineInputs) {
                        Text(
                            text = "上移",
                            modifier = Modifier
                                .clickable(enabled = index > 0) {
                                    val mutable = inputs.toMutableList()
                                    val t = mutable[index - 1]
                                    mutable[index - 1] = mutable[index]
                                    mutable[index] = t
                                    inputs = mutable
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            color = if (index > 0) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f),
                            style = MiuixTheme.textStyles.footnote2
                        )
                        Text(
                            text = "下移",
                            modifier = Modifier
                                .clickable(enabled = index < inputs.lastIndex) {
                                    val mutable = inputs.toMutableList()
                                    val t = mutable[index + 1]
                                    mutable[index + 1] = mutable[index]
                                    mutable[index] = t
                                    inputs = mutable
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            color = if (index < inputs.lastIndex) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f),
                            style = MiuixTheme.textStyles.footnote2
                        )
                    }
                    Text(
                        text = if (editingUri == item.uri) "收起" else "修改",
                        modifier = Modifier
                            .clickable { editingUri = if (editingUri == item.uri) null else item.uri }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        color = MiuixTheme.colorScheme.primary,
                        style = MiuixTheme.textStyles.body2
                    )
                }

                if (editingUri == item.uri) {
                    Spacer(Modifier.height(6.dp))
                    val selectedSourceIndex = sourceOptionFormats.indexOf(currentSource).coerceAtLeast(0)
                    MorphDropdown(
                        title = "源格式（手动指定）",
                        summary = "纠正扩展名与实际内容不符的情况",
                        items = sourceOptions,
                        selectedIndex = if (isManual) selectedSourceIndex + 1 else 0,
                        onSelectedIndexChange = { optionIdx ->
                            val chosen = sourceOptionFormats.getOrElse(optionIdx) { null }
                            manualOverrides = if (chosen == null) {
                                manualOverrides - item.uri
                            } else {
                                manualOverrides + (item.uri to chosen.name)
                            }
                            val newEffective = inputs.map { other ->
                                if (other.uri == item.uri) (chosen ?: effectiveSource(other.uri))
                                else effectiveSource(other.uri)
                            }
                            TargetCatalog.recommendedTargets(newEffective).firstOrNull()?.let { best ->
                                selectedTargetId = best.id
                            }
                            editingUri = null
                        }
                    )
                }
            }
        }

        if (preset.combineInputs && inputs.size > 1) {
            item(key = "sort-row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { inputs = inputs.sortedBy { it.displayName.lowercase() } },
                        modifier = Modifier.weight(1f),
                        minWidth = 0.dp
                    ) {
                        Text("按文件名排序")
                    }
                }
            }
        }

        item(key = "target-title") { SmallTitle(text = "目标格式（已推荐常用项）") }
        item(key = "target-recommend") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                recommended.forEach { option ->
                    TargetChip(
                        text = option.shortName,
                        selected = option.id == preset.id,
                        onClick = { selectedTargetId = option.id }
                    )
                }
            }
        }
        item(key = "target-all") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                MorphDropdown(
                    title = "全部可用目标格式",
                    summary = preset.description,
                    items = allCompatibleTargets.map { it.label },
                    selectedIndex = allCompatibleTargets.indexOfFirst { it.id == preset.id }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        allCompatibleTargets.getOrNull(idx)?.let { selectedTargetId = it.id }
                    }
                )
            }
        }

        item(key = "params-title") { SmallTitle(text = "参数设置") }
        item(key = "params") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                when (preset.mode) {
                    ConversionMode.AUDIO -> {
                        val fmt = runCatching { AudioOutputFormat.valueOf(preset.targetToken) }.getOrDefault(AudioOutputFormat.MP3)
                        if (fmt.supportsBitrate) {
                            val currentB = if (audioBitrate in bitrateOptions) audioBitrate else (fmt.defaultBitrate ?: "192k")
                            MorphDropdown(
                                title = "码率",
                                items = bitrateOptions,
                                selectedIndex = bitrateOptions.indexOf(currentB).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> audioBitrate = bitrateOptions.getOrElse(i) { "192k" } }
                            )
                        }
                        MorphDropdown(
                            title = "采样率",
                            items = listOf("保持原采样率", "44100 Hz（CD 音质）", "48000 Hz（影音标准）", "32000 Hz", "22050 Hz"),
                            selectedIndex = sampleRateValues.indexOf(audioSampleRate).coerceAtLeast(0),
                            onSelectedIndexChange = { i -> audioSampleRate = sampleRateValues.getOrNull(i) }
                        )
                        MorphDropdown(
                            title = "声道",
                            items = listOf("保持原声道", "立体声（2 声道）", "单声道（1 声道）"),
                            selectedIndex = channelValues.indexOf(audioChannels).coerceAtLeast(0),
                            onSelectedIndexChange = { i -> audioChannels = channelValues.getOrNull(i) }
                        )
                    }
                    ConversionMode.IMAGE -> {
                        val fmt = runCatching { ImageOutputFormat.valueOf(preset.targetToken) }.getOrDefault(ImageOutputFormat.JPG)
                        if (fmt.supportsQuality) {
                            MorphDropdown(
                                title = "输出质量",
                                items = listOf("95（高画质）", "90（推荐）", "85", "75", "60（更小体积）", "50"),
                                selectedIndex = qualityValues.indexOf(imageQuality).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> imageQuality = qualityValues.getOrElse(i) { 90 } }
                            )
                        }
                        if (fmt == ImageOutputFormat.ICO || fmt == ImageOutputFormat.ICNS) {
                            HintText(
                                if (fmt == ImageOutputFormat.ICO) {
                                    "自动居中裁方，生成 16–256 像素 7 档尺寸合一 ICO，保存到 Download/Morph。"
                                } else {
                                    "自动居中裁方，生成 16–1024 像素 7 档尺寸合一 ICNS（macOS 图标），保存到 Download/Morph。"
                                }
                            )
                        } else {
                            MorphDropdown(
                                title = "尺寸限制",
                                summary = "仅在原图更大时缩小，不放大原图",
                                items = imageDimValues.map(dimLabel),
                                selectedIndex = imageDimValues.indexOf(imageMaxDim).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> imageMaxDim = imageDimValues.getOrNull(i) }
                            )
                        }
                    }
                    ConversionMode.GIF_TO_WEBP -> {
                        MorphDropdown(
                            title = "WebP 质量",
                            items = listOf("95", "90（推荐）", "85", "75", "60"),
                            selectedIndex = listOf(95, 90, 85, 75, 60).indexOf(imageQuality).coerceAtLeast(1),
                            onSelectedIndexChange = { i -> imageQuality = listOf(95, 90, 85, 75, 60).getOrElse(i) { 90 } }
                        )
                        MorphDropdown(
                            title = "尺寸限制",
                            items = imageDimValues.map(dimLabel),
                            selectedIndex = imageDimValues.indexOf(imageMaxDim).coerceAtLeast(0),
                            onSelectedIndexChange = { i -> imageMaxDim = imageDimValues.getOrNull(i) }
                        )
                    }
                    ConversionMode.GIF_TO_FRAMES -> {
                        MorphDropdown(
                            title = "帧图片格式",
                            summary = "所有帧打包为一个 ZIP，存到 Download/Morph",
                            items = listOf("PNG（无损，推荐）", "JPG（体积更小）"),
                            selectedIndex = if (gifExportJpeg) 1 else 0,
                            onSelectedIndexChange = { i -> gifExportJpeg = i == 1 }
                        )
                        if (gifExportJpeg) {
                            MorphDropdown(
                                title = "JPG 质量",
                                items = listOf("95", "90（推荐）", "85", "75", "60"),
                                selectedIndex = listOf(95, 90, 85, 75, 60).indexOf(gifFrameQuality).coerceAtLeast(1),
                                onSelectedIndexChange = { i -> gifFrameQuality = listOf(95, 90, 85, 75, 60).getOrElse(i) { 90 } }
                            )
                        }
                    }
                    ConversionMode.IMAGES_TO_GIF, ConversionMode.IMAGES_TO_APNG -> {
                        MorphDropdown(
                            title = "帧率",
                            items = listOf("5 fps", "10 fps", "12 fps（推荐）", "15 fps", "24 fps"),
                            selectedIndex = listOf(5, 10, 12, 15, 24).indexOf(gifFps).coerceAtLeast(2),
                            onSelectedIndexChange = { i -> gifFps = listOf(5, 10, 12, 15, 24).getOrElse(i) { 12 } }
                        )
                        MorphDropdown(
                            title = "尺寸限制",
                            items = listOf("最长边 720 px（推荐）", "最长边 1080 px", "最长边 480 px", "保持原尺寸"),
                            selectedIndex = listOf<Int?>(720, 1080, 480, null).indexOf(gifMaxDim).coerceAtLeast(0),
                            onSelectedIndexChange = { i -> gifMaxDim = listOf<Int?>(720, 1080, 480, null).getOrNull(i) }
                        )
                        SwitchPreference(
                            title = "无限循环播放",
                            checked = gifLoop,
                            onCheckedChange = { gifLoop = it }
                        )
                    }
                    ConversionMode.VIDEO_TO_GIF -> {
                        MorphDropdown(
                            title = "动图帧率",
                            items = listOf("5 fps（小体积）", "10 fps（推荐）", "12 fps", "15 fps", "24 fps（流畅）"),
                            selectedIndex = listOf(5, 10, 12, 15, 24).indexOf(vidFps).coerceAtLeast(1),
                            onSelectedIndexChange = { i -> vidFps = listOf(5, 10, 12, 15, 24).getOrElse(i) { 10 } }
                        )
                        MorphDropdown(
                            title = "动图宽度上限",
                            summary = "超过该宽度会等比缩小（最长边像素），不放大窄视频",
                            items = listOf("240 px（极小）", "360 px", "480 px（推荐）", "720 px", "不限制宽度"),
                            selectedIndex = listOf<Int?>(240, 360, 480, 720, null).indexOf(vidMaxDim).coerceAtLeast(2),
                            onSelectedIndexChange = { i -> vidMaxDim = listOf<Int?>(240, 360, 480, 720, null).getOrNull(i) }
                        )
                        SwitchPreference(
                            title = "无限循环播放",
                            checked = vidLoop,
                            onCheckedChange = { vidLoop = it }
                        )
                    }
                    ConversionMode.VIDEO_TO_FRAMES -> {
                        val rates = listOf("1", "2", "0.5", "0.2")
                        MorphDropdown(
                            title = "抽帧频率",
                            items = listOf("每秒 1 帧（默认）", "每秒 2 帧", "每 2 秒 1 帧", "每 5 秒 1 帧"),
                            selectedIndex = rates.indexOf(vidExtractFps).coerceAtLeast(0),
                            onSelectedIndexChange = { i -> vidExtractFps = rates.getOrElse(i) { "1" } }
                        )
                        MorphDropdown(
                            title = "帧图片格式",
                            summary = "打包 ZIP 保存到 Download/Morph",
                            items = listOf("PNG（无损）", "JPG（更小）"),
                            selectedIndex = if (vidFrameJpeg) 1 else 0,
                            onSelectedIndexChange = { i -> vidFrameJpeg = i == 1 }
                        )
                        if (vidFrameJpeg) {
                            MorphDropdown(
                                title = "JPG 质量",
                                items = listOf("95", "90（推荐）", "85", "75"),
                                selectedIndex = listOf(95, 90, 85, 75).indexOf(vidFrameQuality).coerceAtLeast(1),
                                onSelectedIndexChange = { i -> vidFrameQuality = listOf(95, 90, 85, 75).getOrElse(i) { 90 } }
                            )
                        }
                    }
                    ConversionMode.GIF_TO_APNG, ConversionMode.APNG_TO_GIF -> {
                        MorphDropdown(
                            title = "尺寸限制",
                            items = imageDimValues.map(dimLabel),
                            selectedIndex = imageDimValues.indexOf(vidMaxDim).coerceAtLeast(0),
                            onSelectedIndexChange = { i -> vidMaxDim = imageDimValues.getOrNull(i) }
                        )
                        SwitchPreference(
                            title = "无限循环播放",
                            checked = vidLoop,
                            onCheckedChange = { vidLoop = it }
                        )
                    }
                    ConversionMode.IMAGES_TO_PDF -> {
                        MorphDropdown(
                            title = "PDF 页面尺寸",
                            items = listOf("A4 标准页面（推荐）", "跟随每张图片原始比例尺寸"),
                            selectedIndex = if (pdfA4) 0 else 1,
                            onSelectedIndexChange = { i -> pdfA4 = i == 0 }
                        )
                        if (pdfA4) {
                            MorphDropdown(
                                title = "页边距",
                                items = listOf("无边距（满页）", "窄边距（推荐）", "宽边距（留白多）"),
                                selectedIndex = pdfMargin.coerceIn(0, 2),
                                onSelectedIndexChange = { i -> pdfMargin = i }
                            )
                        }
                        HintText("多张图片按上方顺序合成为一个多页 PDF（白底），保存到 Download/Morph。不支持系统无法解码的特殊图片格式。")
                    }
                    ConversionMode.PDF_TO_IMAGES -> {
                        MorphDropdown(
                            title = "输出图片格式",
                            items = listOf("PNG（无损，推荐）", "JPG（体积小）"),
                            selectedIndex = if (preset.targetToken == "jpg") 1 else 0,
                            onSelectedIndexChange = { i ->
                                selectedTargetId = if (i == 1) "pdf_to_jpg" else "pdf_to_png"
                            }
                        )
                        MorphDropdown(
                            title = "渲染清晰度（页面像素宽度）",
                            items = listOf("1080 px（流畅）", "1440 px（推荐）", "2048 px（清晰）", "3000 px（超清）"),
                            selectedIndex = listOf(1080, 1440, 2048, 3000).indexOf(pdfRenderW).coerceAtLeast(1),
                            onSelectedIndexChange = { i -> pdfRenderW = listOf(1080, 1440, 2048, 3000).getOrElse(i) { 1440 } }
                        )
                        TextField(
                            value = pdfPageRange,
                            onValueChange = { pdfPageRange = it },
                            label = "页码范围，如 1-3,5（留空为全部页）",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        SwitchPreference(
                            title = "打包为 ZIP 文件",
                            summary = "开启保存单个 ZIP 到 Download/Morph；关闭逐张保存到相册 Pictures/Morph",
                            checked = pdfSaveAsZip,
                            onCheckedChange = { pdfSaveAsZip = it }
                        )
                    }
                    ConversionMode.SUBTITLE -> {
                        SwitchPreference(
                            title = "清理样式与特效标签",
                            summary = "去除 ASS 的 {\\...} 控制块与 HTML 标签，只留纯文本字幕内容",
                            checked = subtitleStrip,
                            onCheckedChange = { subtitleStrip = it }
                        )
                        HintText("自动识别源字幕格式（SRT/VTT/ASS/LRC），统一转为 UTF-8 编码。若识别有误，可在上方点「修改」指定源格式。")
                    }
                    ConversionMode.XLSX_TO_CSV -> {
                        HintText("读取 XLSX 单元格文本、共享字符串与公式缓存值，导出 UTF-8 带 BOM 的 CSV（Excel 直接双击不乱码）。单工作表输出 .csv，多工作表自动打包 .zip。")
                    }
                    ConversionMode.CSV_TO_XLSX -> {
                        HintText("自动识别逗号/分号/Tab 分隔符并处理引号转义；所有单元格按文本写入标准 XLSX，避免长编号精度丢失。")
                    }
                    ConversionMode.DOCX_TO_TEXT -> {
                        HintText("提取正文段落、标题层级与表格文字（不含嵌入图片与页眉页脚复杂样式）。TXT 或 Markdown 可在上方目标格式切换。")
                    }
                    ConversionMode.VECTOR -> {
                        if (preset.targetToken == "png" || preset.targetToken == "pdf") {
                            MorphDropdown(
                                title = "渲染宽度（像素）",
                                items = listOf("512 px", "1024 px（推荐）", "2048 px", "4096 px（超清）"),
                                selectedIndex = listOf(512, 1024, 2048, 4096).indexOf(vectorWidth).coerceAtLeast(1),
                                onSelectedIndexChange = { i -> vectorWidth = listOf(512, 1024, 2048, 4096).getOrElse(i) { 1024 } }
                            )
                        }
                        if (preset.targetToken == "pdf") {
                            SwitchPreference(
                                title = "使用 A4 页面",
                                summary = "关闭则按 SVG 比例生成贴合尺寸的矢量 PDF 页面",
                                checked = vectorA4,
                                onCheckedChange = { vectorA4 = it }
                            )
                        }
                    }
                }

            }
        }

        item(key = "submit") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp)
            ) {
                val hasIncompatible = effectiveSources.isNotEmpty() &&
                    effectiveSources.none { it == SourceFormat.UNKNOWN } &&
                    effectiveSources.none { TargetCatalog.isCompatible(preset, it) }
                if (hasIncompatible) {
                    Text(
                        text = "提示：当前识别出的源格式可能不适合该目标，如识别有误请点上方「修改」纠正源格式，或换其他目标。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                Button(
                    onClick = {
                        if (inputs.isEmpty()) {
                            onShowMessage("请先选择文件")
                            return@Button
                        }
                        if (preset.id == "img_gif" && inputs.size < 2) {
                            onShowMessage("合成 GIF 至少需要 2 张图片（当前 ${inputs.size} 张）")
                            return@Button
                        }
                        val audioP = AudioParams(
                            format = runCatching { AudioOutputFormat.valueOf(preset.targetToken) }.getOrDefault(AudioOutputFormat.MP3),
                            bitrate = audioBitrate,
                            sampleRate = audioSampleRate,
                            channels = audioChannels
                        )
                        val imageP = ImageParams(
                            format = if (preset.mode == ConversionMode.GIF_TO_WEBP) ImageOutputFormat.WEBP
                            else runCatching { ImageOutputFormat.valueOf(preset.targetToken) }.getOrDefault(ImageOutputFormat.JPG),
                            quality = imageQuality,
                            maxDimension = imageMaxDim
                        )
                        val gifP = GifParams(
                            maxDimension = gifMaxDim,
                            fps = gifFps,
                            loopForever = gifLoop,
                            frameQuality = gifFrameQuality,
                            exportJpeg = gifExportJpeg
                        )
                        val videoP = VideoMediaParams(
                            fps = vidFps,
                            maxDimension = vidMaxDim,
                            loopForever = vidLoop,
                            extractFps = vidExtractFps,
                            frameJpeg = vidFrameJpeg,
                            frameQuality = vidFrameQuality
                        )
                        val pdfP = PdfParams(
                            pageRange = pdfPageRange,
                            renderWidthPx = pdfRenderW,
                            jpgOutput = preset.targetToken == "jpg",
                            saveAsZip = pdfSaveAsZip,
                            a4Page = pdfA4,
                            marginPreset = pdfMargin
                        )
                        val subP = SubtitleParams(stripTags = subtitleStrip)
                        val vecP = VectorParams(widthPx = vectorWidth, a4Page = vectorA4)

                        val baseName = if (preset.combineInputs) {
                            inputs.first().baseName
                        } else {
                            ""
                        }
                        val tasks = if (preset.combineInputs) {
                            listOf(
                                ConversionTask(
                                    mode = preset.mode,
                                    inputs = inputs,
                                    outputBaseName = baseName,
                                    audioParams = audioP,
                                    imageParams = imageP,
                                    gifParams = gifP,
                                    videoParams = videoP,
                                    pdfParams = pdfP,
                                    subtitleParams = subP,
                                    vectorParams = vecP,
                                    targetToken = preset.targetToken,
                                    forcedSourceFormat = inputs.firstOrNull()?.uri?.let { manualOverrides[it] }
                                )
                            )
                        } else {
                            inputs.map { info ->
                                ConversionTask(
                                    mode = preset.mode,
                                    inputs = listOf(info),
                                    outputBaseName = info.baseName,
                                    audioParams = audioP,
                                    imageParams = imageP,
                                    gifParams = gifP,
                                    videoParams = videoP,
                                    pdfParams = pdfP,
                                    subtitleParams = subP,
                                    vectorParams = vecP,
                                    targetToken = preset.targetToken,
                                    forcedSourceFormat = manualOverrides[info.uri]
                                )
                            }
                        }

                        storageGate {
                            TaskQueueRepository.enqueue(tasks)
                            onStarted(tasks.size)
                        }
                    },
                    enabled = inputs.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    Text(if (preset.combineInputs) "开始处理（合成 1 个文件）" else "开始转换（${inputs.size} 项）")
                }
            }
        }
    }
}

@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

@Composable
private fun TargetChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceContainer
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
        )
    }
}
