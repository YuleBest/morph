package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yule.morph.conversion.ImageOutputFormat
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.FileActions
import com.yule.morph.job.GifParams
import com.yule.morph.job.ImageParams
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.TaskQueueRepository
import com.yule.morph.ui.components.MorphDropdown
import com.yule.morph.ui.components.MorphPageScaffold
import com.yule.morph.ui.inputListSaver
import com.yule.morph.ui.rememberLegacyStoragePermissionGate
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val QUALITY_VALUES = listOf(95, 90, 85, 75, 60, 50)
private val IMAGE_DIM_VALUES = listOf<Int?>(null, 4096, 2048, 1080, 720, 480)
private val GIF_FPS_VALUES = listOf(5, 10, 12, 15, 24)
private val GIF_DIM_VALUES = listOf<Int?>(720, 1080, 480, null)

@Composable
fun ImageConfigScreen(
    initialMode: ConversionMode,
    initialFormat: ImageOutputFormat?,
    initialInputs: List<InputFileInfo>,
    ambientBackground: Boolean,
    onBack: () -> Unit,
    onStarted: (Int) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val mode = initialMode
    var inputs by rememberSaveable(stateSaver = inputListSaver) { mutableStateOf(initialInputs) }
    var imageFormat by rememberSaveable {
        mutableStateOf(
            initialFormat ?: if (mode == ConversionMode.GIF_TO_WEBP) ImageOutputFormat.WEBP else ImageOutputFormat.JPG
        )
    }
    var quality by rememberSaveable { mutableStateOf(90) }
    var maxDimension by rememberSaveable {
        mutableStateOf<Int?>(if (mode == ConversionMode.GIF_TO_WEBP) 720 else null)
    }
    var fps by rememberSaveable { mutableStateOf(12) }
    var loopForever by rememberSaveable { mutableStateOf(true) }
    var exportJpeg by rememberSaveable { mutableStateOf(false) }

    val storageGate = rememberLegacyStoragePermissionGate {
        onShowMessage("未授予存储权限。可在「设置 → 输出目录」选择自定义保存目录后重试")
    }

    val pickerMimeTypes = if (mode == ConversionMode.GIF_TO_WEBP || mode == ConversionMode.GIF_TO_FRAMES) {
        arrayOf("image/gif")
    } else {
        arrayOf("image/*")
    }
    val addMoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            val added = uris.map { FileActions.fromUri(context, it) }
            inputs = (inputs + added).distinctBy { it.uri }
        }
    }

    val screenTitle = when (mode) {
        ConversionMode.IMAGE -> if (imageFormat == ImageOutputFormat.ICO) "生成 ICO 图标" else "图片转换"
        ConversionMode.GIF_TO_WEBP -> "GIF → 动态 WebP"
        ConversionMode.GIF_TO_FRAMES -> "GIF → 逐帧图片"
        ConversionMode.IMAGES_TO_GIF -> "图片序列 → GIF"
        ConversionMode.AUDIO -> "图片转换"
        else -> "图片转换"
    }

    val sizeLabel: (Int?) -> String = { dim ->
        if (dim == null) "保持原尺寸" else "最长边不超过 $dim px"
    }

    MorphPageScaffold(
        title = screenTitle,
        subtitle = "${inputs.size} 个文件",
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
            GlassIconButton(onClick = { addMoreLauncher.launch(pickerMimeTypes) }) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                    contentDescription = "添加文件",
                    modifier = Modifier.size(26.dp),
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        item(key = "files-title") {
            SmallTitle(text = if (mode == ConversionMode.IMAGES_TO_GIF) "图片顺序（合成按从上到下）" else "文件列表（${inputs.size}）")
        }
        item(key = "files") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                if (inputs.isEmpty()) {
                    Text(
                        text = "列表为空，点击右上角 + 添加文件",
                        modifier = Modifier.padding(16.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                } else {
                    inputs.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 2
                                )
                                Text(
                                    text = FileActions.formatBytes(item.sizeBytes),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            if (mode == ConversionMode.IMAGES_TO_GIF) {
                                Text(
                                    text = "上移",
                                    modifier = Modifier
                                        .clickable(enabled = index > 0) {
                                            val list = inputs.toMutableList()
                                            val tmp = list[index - 1]
                                            list[index - 1] = list[index]
                                            list[index] = tmp
                                            inputs = list
                                        }
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    color = if (index > 0) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f),
                                    style = MiuixTheme.textStyles.footnote1
                                )
                                Text(
                                    text = "下移",
                                    modifier = Modifier
                                        .clickable(enabled = index < inputs.lastIndex) {
                                            val list = inputs.toMutableList()
                                            val tmp = list[index + 1]
                                            list[index + 1] = list[index]
                                            list[index] = tmp
                                            inputs = list
                                        }
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    color = if (index < inputs.lastIndex) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f),
                                    style = MiuixTheme.textStyles.footnote1
                                )
                            }
                            IconButton(onClick = { inputs = inputs.filterIndexed { i, _ -> i != index } }) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                                    contentDescription = "移除",
                                    modifier = Modifier.size(19.dp),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                }
                if (mode == ConversionMode.IMAGES_TO_GIF && inputs.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Button(
                            onClick = { inputs = inputs.sortedBy { it.displayName.lowercase() } },
                            modifier = Modifier.fillMaxWidth(),
                            minWidth = 0.dp
                        ) {
                            Text("按文件名排序")
                        }
                    }
                }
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
                when (mode) {
                    ConversionMode.IMAGE -> {
                        val formats = ImageOutputFormat.entries
                        MorphDropdown(
                            title = "目标格式",
                            items = formats.map { it.label },
                            selectedIndex = formats.indexOf(imageFormat).coerceAtLeast(0),
                            onSelectedIndexChange = { index ->
                                imageFormat = formats.getOrElse(index) { ImageOutputFormat.JPG }
                            }
                        )
                        if (imageFormat.supportsQuality) {
                            MorphDropdown(
                                title = "输出质量",
                                summary = "质量越低体积越小",
                                items = listOf("95（高画质）", "90（推荐）", "85", "75", "60（更小体积）", "50"),
                                selectedIndex = QUALITY_VALUES.indexOf(quality).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> quality = QUALITY_VALUES.getOrElse(i) { 90 } }
                            )
                        }
                        if (imageFormat == ImageOutputFormat.ICO) {
                            Text(
                                text = "将自动居中裁成正方形，并打包 16 / 24 / 32 / 48 / 64 / 128 / 256 像素 7 档尺寸到单个 ICO 文件中。",
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        } else {
                            MorphDropdown(
                                title = "尺寸限制",
                                summary = "仅在原图更大时缩小，不会放大原图",
                                items = IMAGE_DIM_VALUES.map(sizeLabel),
                                selectedIndex = IMAGE_DIM_VALUES.indexOf(maxDimension).coerceAtLeast(0),
                                onSelectedIndexChange = { i -> maxDimension = IMAGE_DIM_VALUES.getOrNull(i) }
                            )
                        }
                    }
                    ConversionMode.GIF_TO_WEBP -> {
                        MorphDropdown(
                            title = "WebP 质量",
                            items = listOf("95", "90（推荐）", "85", "75", "60"),
                            selectedIndex = listOf(95, 90, 85, 75, 60).indexOf(quality).coerceAtLeast(1),
                            onSelectedIndexChange = { i -> quality = listOf(95, 90, 85, 75, 60).getOrElse(i) { 90 } }
                        )
                        MorphDropdown(
                            title = "尺寸限制",
                            items = IMAGE_DIM_VALUES.map(sizeLabel),
                            selectedIndex = IMAGE_DIM_VALUES.indexOf(maxDimension).coerceAtLeast(0),
                            onSelectedIndexChange = { i -> maxDimension = IMAGE_DIM_VALUES.getOrNull(i) }
                        )
                    }
                    ConversionMode.GIF_TO_FRAMES -> {
                        MorphDropdown(
                            title = "帧图片格式",
                            summary = "所有帧最终打包为一个 ZIP 文件，存入 Download/Morph",
                            items = listOf("PNG（无损，推荐）", "JPG（体积更小）"),
                            selectedIndex = if (exportJpeg) 1 else 0,
                            onSelectedIndexChange = { i -> exportJpeg = i == 1 }
                        )
                        if (exportJpeg) {
                            MorphDropdown(
                                title = "JPG 质量",
                                items = listOf("95", "90（推荐）", "85", "75", "60"),
                                selectedIndex = listOf(95, 90, 85, 75, 60).indexOf(quality).coerceAtLeast(1),
                                onSelectedIndexChange = { i -> quality = listOf(95, 90, 85, 75, 60).getOrElse(i) { 90 } }
                            )
                        }
                    }
                    ConversionMode.IMAGES_TO_GIF -> {
                        MorphDropdown(
                            title = "帧率",
                            items = listOf("5 fps（慢速省体积）", "10 fps", "12 fps（推荐）", "15 fps", "24 fps"),
                            selectedIndex = GIF_FPS_VALUES.indexOf(fps).coerceAtLeast(2),
                            onSelectedIndexChange = { i -> fps = GIF_FPS_VALUES.getOrElse(i) { 12 } }
                        )
                        MorphDropdown(
                            title = "尺寸限制",
                            items = listOf("最长边 720 px（推荐）", "最长边 1080 px", "最长边 480 px", "保持原尺寸"),
                            selectedIndex = GIF_DIM_VALUES.indexOf(maxDimension).coerceAtLeast(0),
                            onSelectedIndexChange = { i -> maxDimension = GIF_DIM_VALUES.getOrNull(i) }
                        )
                        SwitchPreference(
                            title = "无限循环播放",
                            checked = loopForever,
                            onCheckedChange = { loopForever = it }
                        )
                    }
                    ConversionMode.AUDIO -> Unit
                    else -> Unit
                }
            }
        }

        item(key = "submit") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp)
            ) {
                val summaryText = when (mode) {
                    ConversionMode.IMAGES_TO_GIF ->
                        "将按上方顺序把 ${inputs.size} 张图片合成为 1 个 GIF 动图，保存到相册 Pictures/Morph。"
                    ConversionMode.IMAGE -> if (imageFormat == ImageOutputFormat.ICO) {
                        "每个输入图片生成一个多尺寸 ICO，保存到 Download/Morph（自定义目录开启时存入自定义目录）。"
                    } else {
                        "TIFF 保存到 Download/Morph，其余常见图片格式保存到相册 Pictures/Morph。"
                    }
                    ConversionMode.GIF_TO_WEBP -> "动态 WebP 保存到相册 Pictures/Morph，支持现代浏览器与聊天工具播放。"
                    ConversionMode.GIF_TO_FRAMES -> "提取全部帧后打包为 ZIP，保存到 Download/Morph。"
                    ConversionMode.AUDIO -> ""
                    else -> ""
                }
                Text(
                    text = summaryText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        when (mode) {
                            ConversionMode.IMAGES_TO_GIF -> {
                                if (inputs.size < 2) {
                                    onShowMessage("合成 GIF 至少需要选择 2 张图片（当前 ${inputs.size} 张）")
                                    return@Button
                                }
                                val task = ConversionTask(
                                    mode = ConversionMode.IMAGES_TO_GIF,
                                    inputs = inputs,
                                    outputBaseName = "${inputs.first().baseName}_合成",
                                    gifParams = GifParams(
                                        maxDimension = maxDimension,
                                        fps = fps,
                                        loopForever = loopForever
                                    )
                                )
                                storageGate {
                                    TaskQueueRepository.enqueue(listOf(task))
                                    onStarted(1)
                                }
                            }
                            ConversionMode.GIF_TO_WEBP -> {
                                val tasks = inputs.map { info ->
                                    ConversionTask(
                                        mode = ConversionMode.GIF_TO_WEBP,
                                        inputs = listOf(info),
                                        outputBaseName = info.baseName,
                                        imageParams = ImageParams(
                                            format = ImageOutputFormat.WEBP,
                                            quality = quality,
                                            maxDimension = maxDimension
                                        )
                                    )
                                }
                                storageGate {
                                    TaskQueueRepository.enqueue(tasks)
                                    onStarted(tasks.size)
                                }
                            }
                            ConversionMode.GIF_TO_FRAMES -> {
                                val tasks = inputs.map { info ->
                                    ConversionTask(
                                        mode = ConversionMode.GIF_TO_FRAMES,
                                        inputs = listOf(info),
                                        outputBaseName = info.baseName,
                                        gifParams = GifParams(
                                            exportJpeg = exportJpeg,
                                            frameQuality = quality
                                        )
                                    )
                                }
                                storageGate {
                                    TaskQueueRepository.enqueue(tasks)
                                    onStarted(tasks.size)
                                }
                            }
                            ConversionMode.IMAGE -> {
                                val tasks = inputs.map { info ->
                                    ConversionTask(
                                        mode = ConversionMode.IMAGE,
                                        inputs = listOf(info),
                                        outputBaseName = info.baseName,
                                        imageParams = ImageParams(
                                            format = imageFormat,
                                            quality = quality,
                                            maxDimension = if (imageFormat == ImageOutputFormat.ICO) null else maxDimension
                                        )
                                    )
                                }
                                storageGate {
                                    TaskQueueRepository.enqueue(tasks)
                                    onStarted(tasks.size)
                                }
                            }
                            ConversionMode.AUDIO -> Unit
                            else -> Unit
                        }
                    },
                    enabled = inputs.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) {
                    Text(
                        text = when (mode) {
                            ConversionMode.IMAGES_TO_GIF -> "合成 GIF 动图"
                            else -> "开始转换（${inputs.size} 项）"
                        }
                    )
                }
            }
        }
    }
}
