package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yule.morph.conversion.AudioOutputFormat
import com.yule.morph.conversion.DetectionResult
import com.yule.morph.conversion.ImageOutputFormat
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.conversion.TargetPreset
import com.yule.morph.job.ArchiveParams
import com.yule.morph.job.AudioParams
import com.yule.morph.job.AudioToolParams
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
import com.yule.morph.ui.components.AppOptionSheet
import com.yule.morph.ui.components.OptionPickerRequest
import com.yule.morph.ui.inputListSaver
import com.yule.morph.ui.rememberLegacyStoragePermissionGate
import com.yule.morph.ui.stringMapSaver
import kotlinx.coroutines.launch

internal data class SetupFileRow(
    val uri: String,
    val displayName: String,
    val sizeText: String,
    val sourceLabel: String,
    val sourceBadge: String,
    val sourceUnknown: Boolean,
    val targetLabel: String,
    val hasCustomTarget: Boolean
)

internal sealed interface SetupParamItem {
    data class Choice(
        val title: String,
        val options: List<String>,
        val selectedIndex: Int,
        val onSelect: (Int) -> Unit,
        val requestPick: () -> Unit
    ) : SetupParamItem

    data class Toggle(
        val title: String,
        val summary: String? = null,
        val checked: Boolean,
        val onCheckedChange: (Boolean) -> Unit
    ) : SetupParamItem

    data class Input(
        val title: String,
        val value: String,
        val onValueChange: (String) -> Unit,
        val note: String? = null
    ) : SetupParamItem
}

internal data class SetupParamSection(
    val title: String,
    val items: List<SetupParamItem>
)

internal data class SetupUiState(
    val title: String,
    val subtitle: String,
    val inputsCount: Int,
    val combineInputs: Boolean,
    val files: List<SetupFileRow>,
    val batchPresetId: String,
    val batchTargetLabel: String,
    val batchTargetDescription: String,
    val batchRecommended: List<TargetPreset>,
    val hasOverrides: Boolean,
    val canSort: Boolean,
    val paramSections: List<SetupParamSection>,
    val anyFileMismatch: Boolean,
    val submitLabel: String,
    val canSubmit: Boolean
)

internal class SetupActions(
    val onBack: () -> Unit,
    val onAddFiles: () -> Unit,
    val onRemoveFile: (String) -> Unit,
    val onMoveFile: (Int, Int) -> Unit,
    val onSortByName: () -> Unit,
    val onPickSource: (String) -> Unit,
    val onPickFileTarget: (String) -> Unit,
    val onPickBatchTarget: () -> Unit,
    val onSelectBatchPreset: (String) -> Unit,
    val onResetOverrides: () -> Unit,
    val onSubmit: () -> Unit
)

@Composable
fun ConvertSetupScreen(
    targetPresetId: String,
    initialInputs: List<InputFileInfo>,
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
    var detectedMap by remember { mutableStateOf(emptyMap<String, DetectionResult>()) }

    var pickerRequest by remember { mutableStateOf<OptionPickerRequest?>(null) }
    val openPicker: (OptionPickerRequest) -> Unit = { pickerRequest = it }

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
    var audioToolSpeed by rememberSaveable { mutableStateOf(1.5f) }
    var audioTrimStart by rememberSaveable { mutableStateOf("") }
    var audioTrimEnd by rememberSaveable { mutableStateOf("") }
    var pdfRotateDeg by rememberSaveable { mutableStateOf(90) }
    var pdfSplitPages by rememberSaveable { mutableStateOf(1) }
    var subtitleFps by rememberSaveable { mutableStateOf(25.0) }
    var audioGainDb by rememberSaveable { mutableStateOf(3f) }
    var fadeInSec by rememberSaveable { mutableStateOf(2f) }
    var fadeOutSec by rememberSaveable { mutableStateOf(3f) }
    var qrText by rememberSaveable { mutableStateOf("") }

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

    fun choice(
        title: String,
        options: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit
    ): SetupParamItem.Choice {
        val safeIdx = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
        return SetupParamItem.Choice(
            title = title,
            options = options,
            selectedIndex = safeIdx,
            onSelect = onSelect,
            requestPick = {
                openPicker(
                    OptionPickerRequest(
                        title = title,
                        options = options,
                        selectedIndex = safeIdx,
                        onSelect = onSelect
                    )
                )
            }
        )
    }

    val bitrateOptions = listOf("96k", "128k", "192k", "256k", "320k")
    val sampleRateValues = listOf<Int?>(null, 44100, 48000, 32000, 22050)
    val channelValues = listOf<Int?>(null, 2, 1)
    val qualityValues = listOf(95, 90, 85, 75, 60, 50)
    val webpQualityValues = listOf(95, 90, 85, 75, 60)
    val imageDimValues = listOf<Int?>(null, 4096, 2048, 1080, 720, 480, 360)
    val dimLabel: (Int?) -> String = { if (it == null) "原尺寸" else "$it" }
    val fpsValues = listOf(5, 10, 12, 15, 24)
    val vidDimValues = listOf<Int?>(240, 360, 480, 720, null)
    val renderWValues = listOf(1080, 1440, 2048, 3000)
    val vectorWValues = listOf(512, 1024, 2048, 4096)
    val extractRates = listOf("1", "2", "0.5", "0.2")
    val gifDimValues = listOf<Int?>(720, 1080, 480, null)

    val paramSections: List<SetupParamSection> = activeModes.map { mode ->
        val items = mutableListOf<SetupParamItem>()
        when (mode) {
            ConversionMode.AUDIO -> {
                items += choice("码率（有损格式）", bitrateOptions, bitrateOptions.indexOf(audioBitrate).coerceAtLeast(2)) { audioBitrate = bitrateOptions.getOrElse(it) { "192k" } }
                items += choice("采样率", listOf("原采样率", "44.1k", "48k", "32k", "22.05k"), sampleRateValues.indexOf(audioSampleRate).coerceAtLeast(0)) { audioSampleRate = sampleRateValues.getOrNull(it) }
                items += choice("声道", listOf("原声道", "立体声", "单声道"), channelValues.indexOf(audioChannels).coerceAtLeast(0)) { audioChannels = channelValues.getOrNull(it) }
            }
            ConversionMode.IMAGE -> {
                items += choice("质量（JPG / WebP）", qualityValues.map { it.toString() }, qualityValues.indexOf(imageQuality).coerceAtLeast(0)) { imageQuality = qualityValues.getOrElse(it) { 90 } }
                items += choice("尺寸上限", imageDimValues.map(dimLabel), imageDimValues.indexOf(imageMaxDim).coerceAtLeast(0)) { imageMaxDim = imageDimValues.getOrNull(it) }
            }
            ConversionMode.GIF_TO_WEBP -> {
                items += choice("WebP 质量", webpQualityValues.map { it.toString() }, webpQualityValues.indexOf(imageQuality).coerceAtLeast(1)) { imageQuality = webpQualityValues.getOrElse(it) { 90 } }
                items += choice("尺寸上限", imageDimValues.map(dimLabel), imageDimValues.indexOf(imageMaxDim).coerceAtLeast(0)) { imageMaxDim = imageDimValues.getOrNull(it) }
            }
            ConversionMode.GIF_TO_FRAMES -> {
                items += choice("帧格式（ZIP 打包）", listOf("PNG 无损", "JPG 更小"), if (gifExportJpeg) 1 else 0) { gifExportJpeg = it == 1 }
                if (gifExportJpeg) {
                    items += choice("JPG 质量", webpQualityValues.map { it.toString() }, webpQualityValues.indexOf(gifFrameQuality).coerceAtLeast(1)) { gifFrameQuality = webpQualityValues.getOrElse(it) { 90 } }
                }
            }
            ConversionMode.IMAGES_TO_GIF, ConversionMode.IMAGES_TO_APNG -> {
                items += choice("帧率 fps", fpsValues.map { it.toString() }, fpsValues.indexOf(gifFps).coerceAtLeast(2)) { gifFps = fpsValues.getOrElse(it) { 12 } }
                items += choice("尺寸上限 px", listOf("720", "1080", "480", "原尺寸"), gifDimValues.indexOf(gifMaxDim).coerceAtLeast(0)) { gifMaxDim = gifDimValues.getOrNull(it) }
                items += SetupParamItem.Toggle("无限循环", checked = gifLoop, onCheckedChange = { gifLoop = it })
            }
            ConversionMode.VIDEO_TO_GIF -> {
                items += choice("帧率 fps", fpsValues.map { it.toString() }, fpsValues.indexOf(vidFps).coerceAtLeast(1)) { vidFps = fpsValues.getOrElse(it) { 10 } }
                items += choice("宽度上限", listOf("240 px", "360 px", "480 px", "720 px", "原尺寸"), vidDimValues.indexOf(vidMaxDim).coerceAtLeast(2)) { vidMaxDim = vidDimValues.getOrNull(it) }
                items += SetupParamItem.Toggle("无限循环", checked = vidLoop, onCheckedChange = { vidLoop = it })
            }
            ConversionMode.VIDEO_TO_FRAMES -> {
                items += choice("抽帧频率", listOf("1 帧/秒", "2 帧/秒", "1 帧/2秒", "1 帧/5秒"), extractRates.indexOf(vidExtractFps).coerceAtLeast(0)) { vidExtractFps = extractRates.getOrElse(it) { "1" } }
                items += choice("帧格式（ZIP）", listOf("PNG", "JPG"), if (vidFrameJpeg) 1 else 0) { vidFrameJpeg = it == 1 }
            }
            ConversionMode.GIF_TO_APNG, ConversionMode.APNG_TO_GIF -> {
                items += choice("尺寸上限", imageDimValues.map(dimLabel), imageDimValues.indexOf(vidMaxDim).coerceAtLeast(0)) { vidMaxDim = imageDimValues.getOrNull(it) }
                items += SetupParamItem.Toggle("无限循环", checked = vidLoop, onCheckedChange = { vidLoop = it })
            }
            ConversionMode.IMAGES_TO_PDF -> {
                items += choice("页面大小", listOf("A4", "原图比例"), if (pdfA4) 0 else 1) { pdfA4 = it == 0 }
                if (pdfA4) {
                    items += choice("边距", listOf("无边距", "窄边距", "宽边距"), pdfMargin.coerceIn(0, 2)) { pdfMargin = it }
                }
            }
            ConversionMode.PDF_TO_IMAGES -> {
                items += choice("图片格式", listOf("PNG", "JPG"), if (preset.targetToken == "jpg") 1 else 0) { i ->
                    selectedTargetId = if (i == 1) "pdf_to_jpg" else "pdf_to_png"
                }
                items += choice("清晰度（页宽）", renderWValues.map { "${it}px" }, renderWValues.indexOf(pdfRenderW).coerceAtLeast(1)) { pdfRenderW = renderWValues.getOrElse(it) { 1440 } }
                items += SetupParamItem.Input(
                    title = "页码范围（留空全部）",
                    value = pdfPageRange,
                    onValueChange = { pdfPageRange = it },
                    note = "例如 1-3,5"
                )
                items += SetupParamItem.Toggle("打包为 ZIP", summary = "关闭则逐张存入相册", checked = pdfSaveAsZip, onCheckedChange = { pdfSaveAsZip = it })
            }
            ConversionMode.PDF_EXTRACT -> {
                items += SetupParamItem.Input(
                    title = "要保留的页码",
                    value = pdfPageRange,
                    onValueChange = { pdfPageRange = it },
                    note = "例如 1-3,5，支持跨页段"
                )
            }
            ConversionMode.SUBTITLE -> {
                if (preset.targetToken == "sub" || effectiveSources.any { it == SourceFormat.MICRODVD }) {
                    val fpsValues = listOf(23.976, 24.0, 25.0, 29.97, 30.0)
                    items += choice("字幕帧率 fps", listOf("23.976", "24", "25（常用）", "29.97", "30"), fpsValues.indexOf(subtitleFps).coerceAtLeast(2)) { subtitleFps = fpsValues.getOrElse(it) { 25.0 } }
                }
                items += SetupParamItem.Toggle("清理样式特效标签", checked = subtitleStrip, onCheckedChange = { subtitleStrip = it })
            }
            ConversionMode.VECTOR -> {
                if (preset.targetToken == "png" || preset.targetToken == "pdf") {
                    items += choice("渲染宽度 px", vectorWValues.map { it.toString() }, vectorWValues.indexOf(vectorWidth).coerceAtLeast(1)) { vectorWidth = vectorWValues.getOrElse(it) { 1024 } }
                }
                if (preset.targetToken == "pdf") {
                    items += SetupParamItem.Toggle("A4 页面", summary = "关闭按 SVG 原尺寸", checked = vectorA4, onCheckedChange = { vectorA4 = it })
                }
            }
            ConversionMode.ARCHIVE_EXTRACT -> {
                items += SetupParamItem.Input(
                    title = "解压密码（如有）",
                    value = archivePassword,
                    onValueChange = { archivePassword = it },
                    note = "支持 ZIP / 7Z / RAR / TAR / GZ；加密 ZIP 暂不支持"
                )
            }
            ConversionMode.AUDIO_TOOL -> when {
                preset.targetToken == "speed_m4a" -> {
                    val speeds = listOf(0.75f, 1.25f, 1.5f, 2.0f)
                    items += choice("变速倍率（不变调）", listOf("0.75x 慢速", "1.25x", "1.5x", "2.0x 快速"), speeds.indexOf(audioToolSpeed).coerceAtLeast(2)) { audioToolSpeed = speeds.getOrElse(it) { 1.5f } }
                }
                preset.targetToken == "trim_m4a" -> {
                    items += SetupParamItem.Input("开始时间（秒或 分:秒）", audioTrimStart, onValueChange = { audioTrimStart = it }, note = "例如 0 或 01:30")
                    items += SetupParamItem.Input("结束时间（留空截取到末尾）", audioTrimEnd, onValueChange = { audioTrimEnd = it }, note = "例如 90 或 02:30")
                }
                preset.targetToken == "gain_m4a" -> {
                    val dbs = listOf(-6f, -3f, 3f, 6f)
                    items += choice("音量增益", listOf("-6 dB 减小", "-3 dB", "+3 dB 增大", "+6 dB 增大"), dbs.indexOf(audioGainDb).coerceAtLeast(2)) { audioGainDb = dbs.getOrElse(it) { 3f } }
                }
                preset.targetToken == "fade_m4a" -> {
                    val inSecs = listOf(0f, 1f, 2f, 3f, 5f)
                    val outSecs = listOf(0f, 1f, 3f, 5f, 10f)
                    items += choice("开头淡入时长", listOf("关闭", "1 秒", "2 秒", "3 秒", "5 秒"), inSecs.indexOf(fadeInSec).coerceAtLeast(2)) { fadeInSec = inSecs.getOrElse(it) { 2f } }
                    items += choice("结尾淡出时长", listOf("关闭", "1 秒", "3 秒", "5 秒", "10 秒"), outSecs.indexOf(fadeOutSec).coerceAtLeast(2)) { fadeOutSec = outSecs.getOrElse(it) { 3f } }
                }
                else -> Unit
            }
            ConversionMode.QR -> {
                if (preset.targetToken == "qr_png") {
                    items += SetupParamItem.Input("二维码文字内容", qrText, onValueChange = { qrText = it }, note = "直接填文字/链接则优先生成它，留空则使用所选文本文件内容")
                }
            }
            ConversionMode.PDF_ROTATE -> {
                val angles = listOf(90, 180, 270)
                items += choice("旋转方向", listOf("顺时针 90°", "旋转 180°", "逆时针 90°"), angles.indexOf(pdfRotateDeg).coerceAtLeast(0)) { pdfRotateDeg = angles.getOrElse(it) { 90 } }
                items += SetupParamItem.Input("旋转页码（留空全部页）", pdfPageRange, onValueChange = { pdfPageRange = it }, note = "例如 1-3,5")
            }
            ConversionMode.PDF_SPLIT -> {
                val counts = listOf(1, 2, 5, 10)
                items += choice("每份页数", listOf("每 1 页一份", "每 2 页一份", "每 5 页一份", "每 10 页一份"), counts.indexOf(pdfSplitPages).coerceAtLeast(0)) { pdfSplitPages = counts.getOrElse(it) { 1 } }
            }
            else -> Unit
        }
        SetupParamSection(
            title = if (activeModes.size > 1) mode.label else "参数",
            items = items
        )
    }.filter { it.items.isNotEmpty() }

    val filesUi = inputs.map { item ->
        val auto = detectedMap[item.uri]
        val currentSource = effectiveSource(item.uri)
        val isManual = manualOverrides.containsKey(item.uri)
        val badge = when {
            isManual -> "手动指定"
            currentSource == SourceFormat.UNKNOWN -> "未识别"
            auto?.byContent == true -> "自动识别"
            else -> "按后缀"
        }
        val fileTarget = presetForFile(item.uri)
        SetupFileRow(
            uri = item.uri,
            displayName = item.displayName,
            sizeText = FileActions.formatBytes(item.sizeBytes),
            sourceLabel = currentSource.label,
            sourceBadge = badge,
            sourceUnknown = currentSource == SourceFormat.UNKNOWN,
            targetLabel = fileTarget.label,
            hasCustomTarget = !preset.combineInputs && fileTargetOverrides.containsKey(item.uri)
        )
    }

    val anyFileMismatch = inputs.indices.any { idx ->
        val src = effectiveSources[idx]
        val target = presetForFile(inputs[idx].uri)
        src != SourceFormat.UNKNOWN && !TargetCatalog.isCompatible(target, src)
    }

    val state = SetupUiState(
        title = preset.label,
        subtitle = if (preset.combineInputs) "${inputs.size} 个文件 · 合并为 1 个" else "${inputs.size} 个文件",
        inputsCount = inputs.size,
        combineInputs = preset.combineInputs,
        files = filesUi,
        batchPresetId = preset.id,
        batchTargetLabel = preset.label,
        batchTargetDescription = preset.description,
        batchRecommended = batchRecommended,
        hasOverrides = !preset.combineInputs && fileTargetOverrides.isNotEmpty(),
        canSort = preset.combineInputs && inputs.size > 1,
        paramSections = paramSections,
        anyFileMismatch = anyFileMismatch,
        submitLabel = if (preset.combineInputs) "开始（合并为 1 个）" else "开始转换（${inputs.size} 项）",
        canSubmit = inputs.isNotEmpty()
    )

    val actions = remember(
        context, inputs, selectedTargetId, manualOverrides, fileTargetOverrides,
        preset.id, allBatchTargets, batchRecommended, effectiveSources, detectedMap,
        audioBitrate, audioSampleRate, audioChannels, imageQuality, imageMaxDim,
        gifFps, gifMaxDim, gifLoop, gifExportJpeg, gifFrameQuality,
        vidFps, vidMaxDim, vidLoop, vidExtractFps, vidFrameJpeg, vidFrameQuality,
        pdfPageRange, pdfRenderW, pdfSaveAsZip, pdfA4, pdfMargin,
        subtitleStrip, vectorWidth, vectorA4, archivePassword,
        audioToolSpeed, audioTrimStart, audioTrimEnd, pdfRotateDeg, pdfSplitPages,
        subtitleFps, audioGainDb, fadeInSec, fadeOutSec, qrText
    ) {
        SetupActions(
            onBack = onBack,
            onAddFiles = { addMoreLauncher.launch(arrayOf("*/*")) },
            onRemoveFile = { uri -> inputs = inputs.filter { it.uri != uri } },
            onMoveFile = { index, delta ->
                val to = index + delta
                if (to in inputs.indices) {
                    val m = inputs.toMutableList()
                    val tmp = m[to]
                    m[to] = m[index]
                    m[index] = tmp
                    inputs = m
                }
            },
            onSortByName = { inputs = inputs.sortedBy { it.displayName.lowercase() } },
            onPickSource = { uri ->
                val options = listOf("恢复自动识别") + SourceFormat.entries.map { it.label }
                val formats = listOf<SourceFormat?>(null) + SourceFormat.entries
                val isManual = manualOverrides.containsKey(uri)
                val currentSrc = effectiveSource(uri)
                openPicker(
                    OptionPickerRequest(
                        title = "修改源格式",
                        summary = "默认按文件魔数自动识别，识别不准时可手动指定",
                        options = options,
                        selectedIndex = if (isManual) SourceFormat.entries.indexOf(currentSrc) + 1 else 0,
                        onSelect = { optionIdx ->
                            val chosen = formats.getOrElse(optionIdx) { null }
                            manualOverrides = if (chosen == null) manualOverrides - uri else manualOverrides + (uri to chosen.name)
                            val nextSources = inputs.map { other ->
                                if (other.uri == uri) (chosen ?: effectiveSource(other.uri)) else effectiveSource(other.uri)
                            }
                            if (preset.combineInputs || fileTargetOverrides.isEmpty()) {
                                TargetCatalog.recommendedTargets(nextSources).firstOrNull()?.let { selectedTargetId = it.id }
                            } else {
                                TargetCatalog.recommendedTargets(listOf(chosen ?: currentSrc))
                                    .filter { !it.combineInputs }.firstOrNull()
                                    ?.let { fileTargetOverrides = fileTargetOverrides + (uri to it.id) }
                            }
                        }
                    )
                )
            },
            onPickFileTarget = { uri ->
                val src = effectiveSource(uri)
                val currentTarget = presetForFile(uri)
                val recIds = TargetCatalog.recommendedTargets(listOf(src))
                    .filter { !it.combineInputs }
                    .map { it.id }
                    .toSet()
                val compatible = TargetCatalog.all
                    .filter { !it.combineInputs && (it.id == currentTarget.id || TargetCatalog.isCompatible(it, src)) }
                val sorted = compatible.sortedByDescending { it.id in recIds || it.id == currentTarget.id }
                val dedup = sorted.distinctBy { it.id }
                openPicker(
                    OptionPickerRequest(
                        title = "当前文件目标格式",
                        summary = "只修改「${inputs.firstOrNull { it.uri == uri }?.displayName ?: "当前文件"}」",
                        options = dedup.map { it.label },
                        selectedIndex = dedup.indexOfFirst { it.id == currentTarget.id }.coerceAtLeast(0),
                        onSelect = { idx -> dedup.getOrNull(idx)?.let { fileTargetOverrides = fileTargetOverrides + (uri to it.id) } }
                    )
                )
            },
            onPickBatchTarget = {
                openPicker(
                    OptionPickerRequest(
                        title = if (preset.combineInputs) "合成输出格式" else "批量统一目标",
                        summary = preset.description,
                        options = allBatchTargets.map { it.label },
                        selectedIndex = allBatchTargets.indexOfFirst { it.id == preset.id }.coerceAtLeast(0),
                        onSelect = { idx ->
                            allBatchTargets.getOrNull(idx)?.let {
                                selectedTargetId = it.id
                                fileTargetOverrides = emptyMap()
                            }
                        }
                    )
                )
            },
            onSelectBatchPreset = { id ->
                selectedTargetId = id
                fileTargetOverrides = emptyMap()
            },
            onResetOverrides = { fileTargetOverrides = emptyMap() },
            onSubmit = {
                if (inputs.isEmpty()) {
                    onShowMessage("请先选择文件")
                    return@SetupActions
                }
                if (preset.id == "img_gif" && inputs.size < 2) {
                    onShowMessage("合成 GIF 至少需要 2 张图片")
                    return@SetupActions
                }
                val baseAudio = AudioParams(
                    format = AudioOutputFormat.MP3, bitrate = audioBitrate, sampleRate = audioSampleRate, channels = audioChannels
                )
                val baseImage = ImageParams(ImageOutputFormat.JPG, imageQuality, imageMaxDim)
                val baseGif = GifParams(gifMaxDim, gifFps, gifLoop, gifFrameQuality, gifExportJpeg)
                val baseVideo = VideoMediaParams(vidFps, vidMaxDim, vidLoop, vidExtractFps, vidFrameJpeg, vidFrameQuality)
                val basePdf = PdfParams(
                    pageRange = pdfPageRange, renderWidthPx = pdfRenderW, jpgOutput = preset.targetToken == "jpg",
                    saveAsZip = pdfSaveAsZip, a4Page = pdfA4, marginPreset = pdfMargin,
                    rotationDegrees = pdfRotateDeg, splitPages = pdfSplitPages
                )
                val subP = SubtitleParams(subtitleStrip, subtitleFps)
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
                        audioToolParams = AudioToolParams(
                            speed = audioToolSpeed, startTime = audioTrimStart, endTime = audioTrimEnd,
                            gainDb = audioGainDb, fadeInSec = fadeInSec, fadeOutSec = fadeOutSec
                        ),
                        qrText = qrText,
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
            }
        )
    }

    ConvertSetupMaterial(state = state, actions = actions)

    AppOptionSheet(request = pickerRequest, onDismiss = { pickerRequest = null })
}
