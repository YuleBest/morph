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
import com.yule.morph.job.ArchiveParams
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
    var fileTargetOverrides by rememberSaveable(stateSaver = stringMapSaver) { mutableStateOf(emptyMap<String, String>()) }
    var editingSourceUri by rememberSaveable { mutableStateOf<String?>(null) }
    var editingTargetUri by rememberSaveable { mutableStateOf<String?>(null) }
    var detectedMap by remember { mutableStateOf(emptyMap<String, DetectionResult>()) }

    // Audio
    var audioBitrate by rememberSaveable { mutableStateOf("192k") }
    var audioSampleRate by rememberSaveable { mutableStateOf<Int?>(null) }
    var audioChannels by rememberSaveable { mutableStateOf<Int?>(null) }
    // Image
    var imageQuality by rememberSaveable { mutableStateOf(90) }
    var imageMaxDim by rememberSaveable { mutableStateOf<Int?>(null) }
    // GIF
    var gifFps by rememberSaveable { mutableStateOf(12) }
    var gifMaxDim by rememberSaveable { mutableStateOf<Int?>(720) }
    var gifLoop by rememberSaveable { mutableStateOf(true) }
    var gifExportJpeg by rememberSaveable { mutableStateOf(false) }
    var gifFrameQuality by rememberSaveable { mutableStateOf(90) }
    // Video / anim
    var vidFps by rememberSaveable { mutableStateOf(10) }
    var vidMaxDim by rememberSaveable { mutableStateOf<Int?>(480) }
    var vidLoop by rememberSaveable { mutableStateOf(true) }
    var vidExtractFps by rememberSaveable { mutableStateOf("1") }
    var vidFrameJpeg by rememberSaveable { mutableStateOf(false) }
    var vidFrameQuality by rememberSaveable { mutableStateOf(90) }
    // PDF
    var pdfPageRange by rememberSaveable { mutableStateOf("") }
    var pdfRenderW by rememberSaveable { mutableStateOf(1440) }
    var pdfSaveAsZip by rememberSaveable { mutableStateOf(true) }
    var pdfA4 by rememberSaveable { mutableStateOf(true) }
    var pdfMargin by rememberSaveable { mutableStateOf(1) }
    // Subtitle / vector / archive
    var subtitleStrip by rememberSaveable { mutableStateOf(true) }
    var vectorWidth by rememberSaveable { mutableStateOf(1024) }
    var vectorA4 by rememberSaveable { mutableStateOf(false) }
    var archivePassword by rememberSaveable { mutableStateOf("") }

    val uriKey = remember(inputs) { inputs.joinToString("|") { it.uri } }
    LaunchedEffect(uriKey) {
        for (input in inputs.filter { detectedMap[it.uri] == null }) {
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

    fun presetForFile(uri: String): TargetPreset {
        if (preset.combineInputs) return preset
        val customId = fileTargetOverrides[uri] ?: return preset
        val found = TargetCatalog.byId(customId) ?: return preset
        return if (found.combineInputs) preset else found
    }

    val effectiveSources = inputs.map { effectiveSource(it.uri) }
    val activeModes = inputs.map { presetForFile(it.uri).mode }.distinct()

    val batchRecommended = remember(effectiveSources, preset.id) {
        val list = TargetCatalog.recommendedTargets(effectiveSources).toMutableList()
        val idx = list.indexOfFirst { it.id == preset.id }
        if (idx >= 0) {
            val item = list.removeAt(idx)
            list.add(0, item)
        } else {
            list.add(0, preset)
        }
        list.distinctBy { it.id }.take(8)
    }

    val allBatchTargets = remember(effectiveSources, preset.id) {
        TargetCatalog.all.filter { candidate ->
            candidate.id == preset.id || effectiveSources.isEmpty() ||
                effectiveSources.any { TargetCatalog.isCompatible(candidate, it) }
        }
    }

    val storageGate = rememberLegacyStoragePermissionGate {
        onShowMessage("未授予存储权限，可在设置中选择自定义目录")
    }

    val addMoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            val added = uris.map { FileActions.fromUri(context, it) }
            inputs = (inputs + added).distinctBy { it.uri }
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
    val dimLabel: (Int?) -> String = { if (it == null) "保持原尺寸" else "最长边 ≤ $it px" }

    MorphPageScaffold(
        title = preset.label,
        subtitle = if (preset.combineInputs) "${inputs.size} 个文件 · 合并为 1 个" else "${inputs.size} 个文件",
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
                    contentDescription = "添加文件",
                    modifier = Modifier.size(26.dp),
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        item(key = "source-title") { SmallTitle(text = "文件与格式") }
        items(count = inputs.size, key = { idx -> inputs[idx].uri + "#$idx" }) { index ->
            val item = inputs[index]
            val auto = detectedMap[item.uri]
            val currentSource = effectiveSource(item.uri)
            val isManual = manualOverrides.containsKey(item.uri)
            val badge = when {
                isManual -> "手动"
                currentSource == SourceFormat.UNKNOWN -> "未识别"
                auto?.byContent == true -> "自动识别"
                else -> "按后缀"
            }
            val fileTarget = presetForFile(item.uri)
            val hasCustomTarget = !preset.combineInputs && fileTargetOverrides.containsKey(item.uri)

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
                        Text(
                            text = FileActions.formatBytes(item.sizeBytes),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    IconButton(onClick = {
                        inputs = inputs.filterIndexed { i, _ -> i != index }
                        if (editingSourceUri == item.uri) editingSourceUri = null
                        if (editingTargetUri == item.uri) editingTargetUri = null
                    }) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                            contentDescription = "移除",
                            modifier = Modifier.size(20.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "源：${currentSource.label}",
                            style = MiuixTheme.textStyles.body2,
                            color = if (currentSource == SourceFormat.UNKNOWN) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                        )
                        Text(text = badge, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                    if (preset.combineInputs) {
                        LinkText("上移", enabled = index > 0) {
                            val m = inputs.toMutableList()
                            val tmp = m[index - 1]
                            m[index - 1] = m[index]
                            m[index] = tmp
                            inputs = m
                        }
                        LinkText("下移", enabled = index < inputs.lastIndex) {
                            val m = inputs.toMutableList()
                            val tmp = m[index + 1]
                            m[index + 1] = m[index]
                            m[index] = tmp
                            inputs = m
                        }
                    }
                    LinkText(if (editingSourceUri == item.uri) "收起" else "改源格式") {
                        editingSourceUri = if (editingSourceUri == item.uri) null else item.uri
                        if (editingSourceUri != null) editingTargetUri = null
                    }
                }

                if (!preset.combineInputs) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "目标：${fileTarget.label}",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = if (hasCustomTarget) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                            )
                            if (hasCustomTarget) {
                                Text("单独设定", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.primary)
                            }
                        }
                        LinkText(if (editingTargetUri == item.uri) "收起" else "改目标") {
                            editingTargetUri = if (editingTargetUri == item.uri) null else item.uri
                            if (editingTargetUri != null) editingSourceUri = null
                        }
                    }

                    if (editingTargetUri == item.uri) {
                        Spacer(Modifier.height(8.dp))
                        val fileRecs = run {
                            val base = TargetCatalog.recommendedTargets(listOf(currentSource)).filter { !it.combineInputs }.toMutableList()
                            if (base.none { it.id == fileTarget.id }) base.add(0, fileTarget)
                            base.distinctBy { it.id }.take(6)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            fileRecs.forEach { opt ->
                                TargetChip(
                                    text = opt.shortName,
                                    selected = opt.id == fileTarget.id,
                                    onClick = { fileTargetOverrides = fileTargetOverrides + (item.uri to opt.id) }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        val fileOptions = remember(currentSource, fileTarget.id) {
                            TargetCatalog.all.filter { !it.combineInputs && (it.id == fileTarget.id || TargetCatalog.isCompatible(it, currentSource)) }
                        }
                        MorphDropdown(
                            title = "全部目标（仅当前文件）",
                            items = fileOptions.map { it.label },
                            selectedIndex = fileOptions.indexOfFirst { it.id == fileTarget.id }.coerceAtLeast(0),
                            onSelectedIndexChange = { idx ->
                                fileOptions.getOrNull(idx)?.let {
                                    fileTargetOverrides = fileTargetOverrides + (item.uri to it.id)
                                }
                                editingTargetUri = null
                            }
                        )
                    }
                }

                if (editingSourceUri == item.uri) {
                    Spacer(Modifier.height(6.dp))
                    MorphDropdown(
                        title = "源格式",
                        items = sourceOptions,
                        selectedIndex = if (isManual) sourceOptionFormats.indexOf(currentSource).coerceAtLeast(0) + 1 else 0,
                        onSelectedIndexChange = { optionIdx ->
                            val chosen = sourceOptionFormats.getOrElse(optionIdx) { null }
                            manualOverrides = if (chosen == null) manualOverrides - item.uri else manualOverrides + (item.uri to chosen.name)
                            val nextSources = inputs.map { other ->
                                if (other.uri == item.uri) (chosen ?: effectiveSource(other.uri)) else effectiveSource(other.uri)
                            }
                            if (preset.combineInputs || fileTargetOverrides.isEmpty()) {
                                TargetCatalog.recommendedTargets(nextSources).firstOrNull()?.let { selectedTargetId = it.id }
                            } else {
                                TargetCatalog.recommendedTargets(listOf(chosen ?: currentSource))
                                    .filter { !it.combineInputs }.firstOrNull()
                                    ?.let { fileTargetOverrides = fileTargetOverrides + (item.uri to it.id) }
                            }
                            editingSourceUri = null
                        }
                    )
                }
            }
        }

        if (preset.combineInputs && inputs.size > 1) {
            item(key = "sort-row") {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Button(onClick = { inputs = inputs.sortedBy { it.displayName.lowercase() } }, modifier = Modifier.fillMaxWidth(), minWidth = 0.dp) {
                        Text("按文件名排序")
                    }
                }
            }
        }

        if (preset.combineInputs) {
            item(key = "merge-target-title") { SmallTitle(text = "合成输出格式") }
        } else {
            item(key = "batch-title") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) { SmallTitle(text = "批量统一目标") }
                    if (fileTargetOverrides.isNotEmpty()) {
                        Text(
                            text = "全部统一（清除单独设定）",
                            modifier = Modifier
                                .clickable { fileTargetOverrides = emptyMap() }
                                .padding(vertical = 8.dp),
                            color = MiuixTheme.colorScheme.primary,
                            style = MiuixTheme.textStyles.footnote1
                        )
                    }
                }
            }
        }

        item(key = "batch-chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                batchRecommended.forEach { option ->
                    TargetChip(
                        text = option.shortName,
                        selected = option.id == preset.id,
                        onClick = {
                            selectedTargetId = option.id
                            fileTargetOverrides = emptyMap()
                        }
                    )
                }
            }
        }

        item(key = "batch-all") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                MorphDropdown(
                    title = if (preset.combineInputs) "合成格式" else "批量设为",
                    summary = preset.description,
                    items = allBatchTargets.map { it.label },
                    selectedIndex = allBatchTargets.indexOfFirst { it.id == preset.id }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        allBatchTargets.getOrNull(idx)?.let {
                            selectedTargetId = it.id
                            fileTargetOverrides = emptyMap()
                        }
                    }
                )
            }
        }

        item(key = "params-title") { SmallTitle(text = "参数") }
        item(key = "params") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                for (mode in activeModes) {
                    if (activeModes.size > 1) {
                        Text(
                            text = mode.label,
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 10.dp)
                        )
                    }
                    when (mode) {
                        ConversionMode.AUDIO -> {
                            MorphDropdown(
                                title = "码率（有损格式）",
                                items = bitrateOptions,
                                selectedIndex = bitrateOptions.indexOf(audioBitrate).coerceAtLeast(2),
                                onSelectedIndexChange = { i -> audioBitrate = bitrateOptions.getOrElse(i) { "192k" } }
                            )
                            MorphDropdown(
                                title = "采样率",
                                items = listOf("保持原采样率", "44100 Hz", "48000 Hz", "32000 Hz", "22050 Hz"),
                                selectedIndex = sampleRateValues.indexOf(audioSampleRate).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> audioSampleRate = sampleRateValues.getOrNull(i) }
                            )
                            MorphDropdown(
                                title = "声道",
                                items = listOf("保持原声道", "立体声", "单声道"),
                                selectedIndex = channelValues.indexOf(audioChannels).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> audioChannels = channelValues.getOrNull(i) }
                            )
                        }
                        ConversionMode.IMAGE -> {
                            MorphDropdown(
                                title = "质量（JPG/WebP）",
                                items = listOf("95", "90（推荐）", "85", "75", "60", "50"),
                                selectedIndex = qualityValues.indexOf(imageQuality).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> imageQuality = qualityValues.getOrElse(i) { 90 } }
                            )
                            MorphDropdown(
                                title = "尺寸上限",
                                items = imageDimValues.map(dimLabel),
                                selectedIndex = imageDimValues.indexOf(imageMaxDim).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> imageMaxDim = imageDimValues.getOrNull(i) }
                            )
                        }
                        ConversionMode.GIF_TO_WEBP -> {
                            MorphDropdown(
                                title = "WebP 质量",
                                items = listOf("95", "90（推荐）", "85", "75", "60"),
                                selectedIndex = listOf(95, 90, 85, 75, 60).indexOf(imageQuality).coerceAtLeast(1),
                                onSelectedIndexChange = { i -> imageQuality = listOf(95, 90, 85, 75, 60).getOrElse(i) { 90 } }
                            )
                            MorphDropdown(
                                title = "尺寸上限",
                                items = imageDimValues.map(dimLabel),
                                selectedIndex = imageDimValues.indexOf(imageMaxDim).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> imageMaxDim = imageDimValues.getOrNull(i) }
                            )
                        }
                        ConversionMode.GIF_TO_FRAMES -> {
                            MorphDropdown(
                                title = "帧格式（ZIP 打包）",
                                items = listOf("PNG（无损）", "JPG（更小）"),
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
                                items = listOf("5 fps", "10 fps", "12 fps", "15 fps", "24 fps"),
                                selectedIndex = listOf(5, 10, 12, 15, 24).indexOf(gifFps).coerceAtLeast(2),
                                onSelectedIndexChange = { i -> gifFps = listOf(5, 10, 12, 15, 24).getOrElse(i) { 12 } }
                            )
                            MorphDropdown(
                                title = "尺寸上限",
                                items = listOf("最长边 720 px", "最长边 1080 px", "最长边 480 px", "保持原尺寸"),
                                selectedIndex = listOf<Int?>(720, 1080, 480, null).indexOf(gifMaxDim).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> gifMaxDim = listOf<Int?>(720, 1080, 480, null).getOrNull(i) }
                            )
                            SwitchPreference(title = "无限循环", checked = gifLoop, onCheckedChange = { gifLoop = it })
                        }
                        ConversionMode.VIDEO_TO_GIF -> {
                            MorphDropdown(
                                title = "帧率",
                                items = listOf("5 fps", "10 fps（推荐）", "12 fps", "15 fps", "24 fps"),
                                selectedIndex = listOf(5, 10, 12, 15, 24).indexOf(vidFps).coerceAtLeast(1),
                                onSelectedIndexChange = { i -> vidFps = listOf(5, 10, 12, 15, 24).getOrElse(i) { 10 } }
                            )
                            MorphDropdown(
                                title = "宽度上限",
                                items = listOf("240 px", "360 px", "480 px（推荐）", "720 px", "原尺寸"),
                                selectedIndex = listOf<Int?>(240, 360, 480, 720, null).indexOf(vidMaxDim).coerceAtLeast(2),
                                onSelectedIndexChange = { i -> vidMaxDim = listOf<Int?>(240, 360, 480, 720, null).getOrNull(i) }
                            )
                            SwitchPreference(title = "无限循环", checked = vidLoop, onCheckedChange = { vidLoop = it })
                        }
                        ConversionMode.VIDEO_TO_FRAMES -> {
                            val rates = listOf("1", "2", "0.5", "0.2")
                            MorphDropdown(
                                title = "抽帧频率",
                                items = listOf("每秒 1 帧", "每秒 2 帧", "每 2 秒 1 帧", "每 5 秒 1 帧"),
                                selectedIndex = rates.indexOf(vidExtractFps).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> vidExtractFps = rates.getOrElse(i) { "1" } }
                            )
                            MorphDropdown(
                                title = "帧格式（ZIP）",
                                items = listOf("PNG", "JPG"),
                                selectedIndex = if (vidFrameJpeg) 1 else 0,
                                onSelectedIndexChange = { i -> vidFrameJpeg = i == 1 }
                            )
                        }
                        ConversionMode.GIF_TO_APNG, ConversionMode.APNG_TO_GIF -> {
                            MorphDropdown(
                                title = "尺寸上限",
                                items = imageDimValues.map(dimLabel),
                                selectedIndex = imageDimValues.indexOf(vidMaxDim).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> vidMaxDim = imageDimValues.getOrNull(i) }
                            )
                            SwitchPreference(title = "无限循环", checked = vidLoop, onCheckedChange = { vidLoop = it })
                        }
                        ConversionMode.IMAGES_TO_PDF -> {
                            MorphDropdown(
                                title = "页面大小",
                                items = listOf("A4 页面", "贴合原图比例"),
                                selectedIndex = if (pdfA4) 0 else 1,
                                onSelectedIndexChange = { i -> pdfA4 = i == 0 }
                            )
                            if (pdfA4) {
                                MorphDropdown(
                                    title = "边距",
                                    items = listOf("无边距", "窄边距", "宽边距"),
                                    selectedIndex = pdfMargin.coerceIn(0, 2),
                                    onSelectedIndexChange = { i -> pdfMargin = i }
                                )
                            }
                        }
                        ConversionMode.PDF_TO_IMAGES -> {
                            MorphDropdown(
                                title = "图片格式",
                                items = listOf("PNG", "JPG"),
                                selectedIndex = if (preset.targetToken == "jpg") 1 else 0,
                                onSelectedIndexChange = { i -> selectedTargetId = if (i == 1) "pdf_to_jpg" else "pdf_to_png" }
                            )
                            MorphDropdown(
                                title = "清晰度（页宽像素）",
                                items = listOf("1080 px", "1440 px（推荐）", "2048 px", "3000 px"),
                                selectedIndex = listOf(1080, 1440, 2048, 3000).indexOf(pdfRenderW).coerceAtLeast(1),
                                onSelectedIndexChange = { i -> pdfRenderW = listOf(1080, 1440, 2048, 3000).getOrElse(i) { 1440 } }
                            )
                            TextField(
                                value = pdfPageRange,
                                onValueChange = { pdfPageRange = it },
                                label = "页码，如 1-3,5（留空全部）",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                            SwitchPreference(
                                title = "打包为 ZIP",
                                summary = "关闭则逐张存入相册",
                                checked = pdfSaveAsZip,
                                onCheckedChange = { pdfSaveAsZip = it }
                            )
                        }
                        ConversionMode.PDF_EXTRACT -> {
                            TextField(
                                value = pdfPageRange,
                                onValueChange = { pdfPageRange = it },
                                label = "要保留的页码，如 1-3,5",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        ConversionMode.SUBTITLE -> {
                            SwitchPreference(title = "清理样式特效标签", checked = subtitleStrip, onCheckedChange = { subtitleStrip = it })
                        }
                        ConversionMode.VECTOR -> {
                            if (preset.targetToken == "png" || preset.targetToken == "pdf") {
                                MorphDropdown(
                                    title = "渲染宽度",
                                    items = listOf("512 px", "1024 px", "2048 px", "4096 px"),
                                    selectedIndex = listOf(512, 1024, 2048, 4096).indexOf(vectorWidth).coerceAtLeast(1),
                                    onSelectedIndexChange = { i -> vectorWidth = listOf(512, 1024, 2048, 4096).getOrElse(i) { 1024 } }
                                )
                            }
                            if (preset.targetToken == "pdf") {
                                SwitchPreference(title = "A4 页面", summary = "关闭按 SVG 尺寸", checked = vectorA4, onCheckedChange = { vectorA4 = it })
                            }
                        }
                        ConversionMode.ARCHIVE_EXTRACT -> {
                            TextField(
                                value = archivePassword,
                                onValueChange = { archivePassword = it },
                                label = "密码（如有）",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                            ShortNote("支持 ZIP / 7Z / RAR / TAR / GZ 解压；加密 ZIP 暂不支持")
                        }
                        else -> Unit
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
                val anyFileMismatch = inputs.indices.any { idx ->
                    val src = effectiveSources[idx]
                    val target = presetForFile(inputs[idx].uri)
                    src != SourceFormat.UNKNOWN && !TargetCatalog.isCompatible(target, src)
                }
                if (anyFileMismatch) {
                    Text(
                        text = "部分源格式与目标不匹配，可点文件卡片调整",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Button(
                    onClick = {
                        if (inputs.isEmpty()) {
                            onShowMessage("请先选择文件")
                            return@Button
                        }
                        if (preset.id == "img_gif" && inputs.size < 2) {
                            onShowMessage("合成 GIF 至少需要 2 张图片")
                            return@Button
                        }
                        val baseAudio = AudioParams(
                            format = AudioOutputFormat.MP3, bitrate = audioBitrate, sampleRate = audioSampleRate, channels = audioChannels
                        )
                        val baseImage = ImageParams(ImageOutputFormat.JPG, imageQuality, imageMaxDim)
                        val baseGif = GifParams(gifMaxDim, gifFps, gifLoop, gifFrameQuality, gifExportJpeg)
                        val baseVideo = VideoMediaParams(vidFps, vidMaxDim, vidLoop, vidExtractFps, vidFrameJpeg, vidFrameQuality)
                        val basePdf = PdfParams(
                            pageRange = pdfPageRange, renderWidthPx = pdfRenderW, jpgOutput = preset.targetToken == "jpg",
                            saveAsZip = pdfSaveAsZip, a4Page = pdfA4, marginPreset = pdfMargin
                        )
                        val subP = SubtitleParams(subtitleStrip)
                        val vecP = VectorParams(vectorWidth, vectorA4)
                        val arcP = ArchiveParams(archivePassword)

                        fun taskFor(info: InputFileInfo, p: TargetPreset, allInputs: List<InputFileInfo>): ConversionTask {
                            val af = runCatching { AudioOutputFormat.valueOf(p.targetToken) }.getOrDefault(AudioOutputFormat.MP3)
                            val imf = if (p.mode == ConversionMode.GIF_TO_WEBP) ImageOutputFormat.WEBP
                            else runCatching { ImageOutputFormat.valueOf(p.targetToken) }.getOrDefault(ImageOutputFormat.JPG)
                            return ConversionTask(
                                mode = p.mode,
                                inputs = allInputs,
                                outputBaseName = if (p.combineInputs) {
                                    if (p.mode == ConversionMode.ARCHIVE_PACK) "${allInputs.first().baseName}_打包" else allInputs.first().baseName
                                } else info.baseName,
                                audioParams = baseAudio.copy(format = af),
                                imageParams = baseImage.copy(format = imf),
                                gifParams = baseGif,
                                videoParams = baseVideo,
                                pdfParams = basePdf.copy(jpgOutput = p.targetToken == "jpg"),
                                subtitleParams = subP,
                                vectorParams = vecP,
                                archiveParams = arcP,
                                targetToken = p.targetToken,
                                forcedSourceFormat = manualOverrides[info.uri]
                            )
                        }

                        val tasks = if (preset.combineInputs) {
                            listOf(taskFor(inputs.first(), preset, inputs))
                        } else {
                            inputs.map { info -> taskFor(info, presetForFile(info.uri), listOf(info)) }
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
                    Text(if (preset.combineInputs) "开始（合并为 1 个）" else "开始转换（${inputs.size} 项）")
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
            .padding(horizontal = 6.dp, vertical = 8.dp),
        color = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f),
        style = MiuixTheme.textStyles.footnote1
    )
}

@Composable
private fun ShortNote(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
private fun TargetChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
        )
    }
}
