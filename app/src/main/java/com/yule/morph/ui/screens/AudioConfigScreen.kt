package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yule.morph.conversion.AudioOutputFormat
import com.yule.morph.job.AudioParams
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.TaskQueueRepository
import com.yule.morph.ui.components.MorphDropdown
import com.yule.morph.ui.components.MorphPageScaffold
import com.yule.morph.ui.rememberLegacyStoragePermissionGate
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val BITRATE_OPTIONS = listOf("96k", "128k", "192k", "256k", "320k")
private val INPUT_LIST_JSON = Json { ignoreUnknownKeys = true }
private val inputListSaver = Saver<List<InputFileInfo>, String>(
    save = { INPUT_LIST_JSON.encodeToString(ListSerializer(InputFileInfo.serializer()), it) },
    restore = { text ->
        runCatching {
            INPUT_LIST_JSON.decodeFromString(ListSerializer(InputFileInfo.serializer()), text)
        }.getOrDefault(emptyList())
    }
)

@Composable
fun AudioConfigScreen(
    initialInputs: List<InputFileInfo>,
    ambientBackground: Boolean,
    onBack: () -> Unit,
    onStarted: (Int) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var inputs by rememberSaveable(stateSaver = inputListSaver) { mutableStateOf(initialInputs) }
    var format by rememberSaveable { mutableStateOf(AudioOutputFormat.MP3) }
    var bitrate by rememberSaveable { mutableStateOf("192k") }
    var sampleRate by rememberSaveable { mutableStateOf<Int?>(null) }
    var channels by rememberSaveable { mutableStateOf<Int?>(null) }

    val storageGate = rememberLegacyStoragePermissionGate {
        onShowMessage("未授予存储权限。可在「设置 → 输出目录」选择自定义保存目录后重试")
    }

    val addMoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            val added = uris.map { FileActions.fromUri(context, it) }
            inputs = (inputs + added).distinctBy { it.uri }
        }
    }

    val formatOptions = AudioOutputFormat.entries
    val sampleRateValues = listOf<Int?>(null, 44100, 48000, 32000, 22050)
    val channelValues = listOf<Int?>(null, 2, 1)
    val sampleRateSelected = sampleRateValues.indexOf(sampleRate).coerceAtLeast(0)

    MorphPageScaffold(
        title = "音频转换",
        subtitle = "${inputs.size} 个待转换文件",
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
            GlassIconButton(onClick = { addMoreLauncher.launch(arrayOf("audio/*")) }) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                    contentDescription = "继续添加音频",
                    modifier = Modifier.size(26.dp),
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        item(key = "files-title") { SmallTitle(text = "文件列表（${inputs.size}）") }
        item(key = "files") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                if (inputs.isEmpty()) {
                    Text(
                        text = "列表为空，点击右上角 + 添加音频文件",
                        modifier = Modifier.padding(16.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                } else {
                    inputs.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 2
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = FileActions.formatBytes(item.sizeBytes),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            IconButton(onClick = { inputs = inputs.filterIndexed { i, _ -> i != index } }) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                                    contentDescription = "移除该文件",
                                    modifier = Modifier.size(20.dp),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "params-title") { SmallTitle(text = "输出参数") }
        item(key = "params") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                MorphDropdown(
                    title = "目标格式",
                    items = formatOptions.map { it.label },
                    selectedIndex = formatOptions.indexOf(format).coerceAtLeast(0),
                    onSelectedIndexChange = { index ->
                        val next = formatOptions.getOrElse(index) { AudioOutputFormat.MP3 }
                        format = next
                        bitrate = next.defaultBitrate ?: "192k"
                    }
                )
                if (format.supportsBitrate) {
                    val currentBitrate = if (bitrate in BITRATE_OPTIONS) bitrate else (format.defaultBitrate ?: "192k")
                    MorphDropdown(
                        title = "码率",
                        items = BITRATE_OPTIONS,
                        selectedIndex = BITRATE_OPTIONS.indexOf(currentBitrate).coerceAtLeast(0),
                        onSelectedIndexChange = { index -> bitrate = BITRATE_OPTIONS.getOrElse(index) { "192k" } }
                    )
                }
                MorphDropdown(
                    title = "采样率",
                    items = listOf("保持原采样率", "44100 Hz（CD 音质）", "48000 Hz（影音标准）", "32000 Hz", "22050 Hz"),
                    selectedIndex = sampleRateSelected,
                    onSelectedIndexChange = { index -> sampleRate = sampleRateValues.getOrNull(index) }
                )
                MorphDropdown(
                    title = "声道",
                    items = listOf("保持原声道", "立体声（2 声道）", "单声道（1 声道）"),
                    selectedIndex = channelValues.indexOf(channels).coerceAtLeast(0),
                    onSelectedIndexChange = { index -> channels = channelValues.getOrNull(index) }
                )
            }
        }

        item(key = "submit") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp)
            ) {
                Text(
                    text = "音频默认保存到系统音乐库 Music/Morph（设置中可改为自选目录）。全程本地离线处理，不会上传任何文件。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        val audioParams = AudioParams(
                            format = format,
                            bitrate = bitrate,
                            sampleRate = sampleRate,
                            channels = channels
                        )
                        val tasks = inputs.map { info ->
                            ConversionTask(
                                mode = ConversionMode.AUDIO,
                                inputs = listOf(info),
                                outputBaseName = info.baseName,
                                audioParams = audioParams
                            )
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
                    Text("开始转换（${inputs.size} 项）")
                }
            }
        }
    }
}
