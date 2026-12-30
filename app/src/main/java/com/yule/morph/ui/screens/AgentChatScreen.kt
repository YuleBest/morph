package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.tools.DeliveryUiItem
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import com.yule.morph.BuildConfig
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.AnswerTraceKind
import com.yule.morph.agent.core.AnswerTraceStage
import com.yule.morph.agent.core.ChatRow
import com.yule.morph.agent.core.ChatRowsBuilder
import com.yule.morph.agent.core.ConversationGroup
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.ProcessItem
import com.yule.morph.agent.core.NETWORK_TOOL_NAMES
import com.yule.morph.agent.core.TokenUsage
import com.yule.morph.agent.core.ToolExecState
import com.yule.morph.agent.core.isPendingUserAction
import com.yule.morph.agent.data.AiSettingsRepository
import com.yule.morph.agent.session.AgentSessionManager
import com.yule.morph.agent.session.ConversationLogExporter
import com.yule.morph.agent.tools.AgentPlanValidator
import com.yule.morph.agent.tools.AndroidAgentToolEnv
import com.yule.morph.agent.tools.findLatestDelivery
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
import com.yule.morph.job.formatFilterTag
import com.yule.morph.ui.components.StreamingMarkdownAnswer
import com.yule.morph.ui.theme.appBackgroundColor
import com.yule.morph.ui.components.MarkdownText
import com.yule.morph.ui.components.PredictiveBackContainer
import com.yule.morph.ui.components.rememberPredictiveBackState
import com.yule.morph.ui.inputListSaver
import com.yule.morph.ui.rememberLegacyStoragePermissionGate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private val chatJson = Json { ignoreUnknownKeys = true }

@Composable
private fun AnswerActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun AnswerMetric(
    icon: ImageVector,
    contentDescription: String,
    value: String,
    onClick: (() -> Unit)? = null
) {
    val tint = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val base = Modifier
        .clip(RoundedCornerShape(6.dp))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(vertical = 2.dp)
    Row(modifier = base, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun AnswerTraceSheet(answer: ChatRow.Answer) {
    val trace = answer.trace
    val total = answer.elapsedMs.coerceAtLeast(0L)
    val modelMs = trace.filter { it.kind == AnswerTraceKind.MODEL }.sumOf { it.durationMs }
    val toolMs = trace.filter { it.kind == AnswerTraceKind.TOOL && it.durationKnown }.sumOf { it.durationMs }
    val hasUnknownTool = trace.any { it.kind == AnswerTraceKind.TOOL && !it.durationKnown }
    val modelColor = MaterialTheme.colorScheme.primary
    val toolColor = MaterialTheme.colorScheme.tertiary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp)
    ) {
        Text("本轮耗时", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            text = formatElapsedDuration(total),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(14.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = trackColor, cornerRadius = radius)
            if (total > 0L) {
                trace.forEach { stage ->
                    if (!stage.durationKnown) return@forEach
                    val startX = size.width * stage.startMs.toFloat() / total.toFloat()
                    val rawWidth = size.width * stage.durationMs.toFloat() / total.toFloat()
                    val width = rawWidth.coerceAtLeast(2f).coerceAtMost((size.width - startX).coerceAtLeast(0f))
                    if (width > 0f) {
                        drawRoundRect(
                            color = if (stage.kind == AnswerTraceKind.MODEL) modelColor else toolColor,
                            topLeft = Offset(startX, 0f),
                            size = Size(width, size.height),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TraceLegendDot(color = modelColor, text = "模型 ${formatElapsedDuration(modelMs)}")
            TraceLegendDot(
                color = toolColor,
                text = if (hasUnknownTool && toolMs == 0L) "工具 未记录" else "工具 ${formatElapsedDuration(toolMs)}"
            )
        }
        Spacer(Modifier.height(18.dp))
        if (trace.isEmpty()) {
            Text(
                text = "暂无阶段耗时记录（旧会话或未记录到阶段数据）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                trace.forEach { stage ->
                    TraceStageRow(stage = stage, total = total)
                }
            }
        }
        answer.usage?.let { u ->
            Spacer(Modifier.height(18.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    TraceUsageCell(label = "输入", value = u.promptTokens.toString())
                    TraceUsageCell(label = "输出", value = u.completionTokens.toString())
                    val totalTokens = if (u.totalTokens > 0) u.totalTokens else u.promptTokens + u.completionTokens
                    TraceUsageCell(label = "合计", value = totalTokens.toString())
                }
            }
        }
    }
}

@Composable
private fun TraceLegendDot(color: androidx.compose.ui.graphics.Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TraceStageRow(stage: AnswerTraceStage, total: Long) {
    val isModel = stage.kind == AnswerTraceKind.MODEL
    val accent = if (isModel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    val container = if (isModel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer
    val onContainer = if (isModel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Row(verticalAlignment = Alignment.Top) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = container,
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isModel) Icons.Rounded.AutoAwesome else Icons.Rounded.Build,
                    contentDescription = null,
                    tint = onContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stage.title,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (stage.durationKnown) formatElapsedDuration(stage.durationMs) else "未记录",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (stage.detail.isNotBlank()) {
                Text(
                    text = stage.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Canvas(modifier = Modifier.fillMaxWidth().height(4.dp)) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = trackColor, cornerRadius = radius)
                if (total > 0L && stage.durationKnown) {
                    val startX = size.width * stage.startMs.toFloat() / total.toFloat()
                    val rawWidth = size.width * stage.durationMs.toFloat() / total.toFloat()
                    val width = rawWidth.coerceAtLeast(2f).coerceAtMost((size.width - startX).coerceAtLeast(0f))
                    if (width > 0f) {
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(startX, 0f),
                            size = Size(width, size.height),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TraceUsageCell(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatElapsedDuration(ms: Long): String {
    if (ms < 1000L) return "${ms}ms"
    val totalSec = ms / 1000.0
    if (totalSec < 60.0) return String.format(Locale.US, "%.1fs", totalSec)
    val minutes = ms / 60_000L
    val seconds = (ms / 1000L) % 60L
    return "${minutes}m${seconds}s"
}

private fun parseArgsObject(raw: String): JsonObject =
    runCatching { chatJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())

@Composable
fun AgentChatScreen(
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenTasks: () -> Unit,
    isTabMode: Boolean = false,
    onBottomBarHiddenChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) { AgentSessionManager.init(context) }
    val uiState by manager.activeUiState.collectAsState()
    val activeSessionId by manager.activeSessionId.collectAsState()
    val sessionSummaries by manager.sessionSummaries.collectAsState()

    val hasKey by AiSettingsRepository.hasApiKey.collectAsState()
    val baseUrlFlow by AiSettingsRepository.baseUrl.collectAsState()
    val modelName by AiSettingsRepository.model.collectAsState()
    val activeProfiles by AiSettingsRepository.profiles.collectAsState()
    val activeProfileId by AiSettingsRepository.activeProfileId.collectAsState()
    val immersiveEnabled by AiSettingsRepository.immersiveScrollEnabled.collectAsState()
    val immersiveTopBar by AiSettingsRepository.immersiveHideTopBar.collectAsState()
    val immersiveInput by AiSettingsRepository.immersiveHideInput.collectAsState()
    val immersiveBottomBar by AiSettingsRepository.immersiveHideBottomBar.collectAsState()
    val showBackToBottomButton by AiSettingsRepository.showBackToBottomButton.collectAsState()
    val processDefaultExpanded by AiSettingsRepository.processDefaultExpanded.collectAsState()
    val reasoningDefaultExpanded by AiSettingsRepository.reasoningDefaultExpanded.collectAsState()
    val configured = hasKey && baseUrlFlow.isNotBlank()

    var composerText by rememberSaveable { mutableStateOf("") }
    var composerFiles by rememberSaveable(stateSaver = inputListSaver) { mutableStateOf<List<InputFileInfo>>(emptyList()) }
    var historySheetOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var tempFilesManagerOpen by rememberSaveable { mutableStateOf(false) }
    var traceSheetAnswer by remember { mutableStateOf<ChatRow.Answer?>(null) }
    val tempFilesBackState = rememberPredictiveBackState()

    val lazyListState = rememberLazyListState()
    val canScrollForward by remember { derivedStateOf { lazyListState.canScrollForward } }

    val clipboard = LocalClipboardManager.current
    val toast: (String) -> Unit = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
    val storageGate = rememberLegacyStoragePermissionGate(onPermissionDenied = {
        toast("未获得存储权限，暂未提交转换；你也可以在系统设置中授权后再试")
    })

    // Diagnostic log export
    var pendingSaveContent by remember { mutableStateOf("") }
    fun writeLogToUri(uri: android.net.Uri, content: String) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val os = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
                    os.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                    true
                }.getOrDefault(false)
            }
            toast(if (ok) "诊断日志已保存，可直接发给我排查" else "保存日志失败，请重试")
        }
    }
    val mdSaveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) writeLogToUri(uri, pendingSaveContent)
    }
    val jsonSaveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) writeLogToUri(uri, pendingSaveContent)
    }

    val buildMarkdownLog: () -> String = {
        val data = uiState.data
        val mentionedIds = data.messages.flatMap { it.toolParts }.flatMap { it.taskIds }.toSet()
        val allCurrentTasks = TaskQueueRepository.tasks.value
        val related = allCurrentTasks.filter { it.id in mentionedIds }
        ConversationLogExporter.buildMarkdown(
            session = data,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            model = modelName,
            baseUrl = baseUrlFlow,
            sdkInt = android.os.Build.VERSION.SDK_INT,
            relatedTasks = related
        )
    }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            scope.launch {
                val infos = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        FileActions.fromUri(context, uri)
                    }
                }
                composerFiles = (composerFiles + infos).distinctBy { it.uri }
            }
        }
    }

    fun appendUrisToComposer(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val infos = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    runCatching { FileActions.fromUri(context, uri) }.getOrNull()
                }.filterNotNull()
            }
            composerFiles = (composerFiles + infos).distinctBy { it.uri }
        }
    }

    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)) { uris ->
        if (!uris.isNullOrEmpty()) appendUrisToComposer(uris)
    }
    var pendingCameraUriStr by rememberSaveable { mutableStateOf("") }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pendingCameraUriStr
        if (ok && u.isNotBlank()) appendUrisToComposer(listOf(android.net.Uri.parse(u)))
        pendingCameraUriStr = ""
    }

    var attachmentSheetOpen by remember { mutableStateOf(false) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var effortMenuOpen by remember { mutableStateOf(false) }

    val sessionFiles = remember(uiState.data.files) {
        uiState.data.files.map { com.yule.morph.agent.core.SessionFileEntry(it.fileId, it.input) }
    }
    val fileById = remember(sessionFiles) { sessionFiles.associateBy { it.fileId } }

    val nonInternalMessages = remember(uiState.data.messages) { uiState.data.messages.filter { !it.isInternal } }
    val deliveryState = remember(uiState.data.messages) { findLatestDelivery(uiState.data.messages) }
    val rows: List<ChatRow> = remember(nonInternalMessages, uiState.isRunning, uiState.awaitingUser, uiState.draftParts, deliveryState, configured) {
        ChatRowsBuilder.build(
            nonInternalMessages = nonInternalMessages,
            isRunning = uiState.isRunning,
            awaitingUser = uiState.awaitingUser,
            draftParts = uiState.draftParts,
            delivery = deliveryState,
            showNotConfigured = !configured
        )
    }

    val latestTurnKey = remember(nonInternalMessages) {
        nonInternalMessages.lastOrNull { it.role == MessageRole.USER }?.let { "turn_${it.id}" }
    }

    val anchor = remember { AgentScrollAnchorState() }
    val minHeightState = rememberAnchorBottomMinHeight(lazyListState, rows, anchor)
    val latestRows by rememberUpdatedState(rows)

    // Re-entering a conversation (or switching sessions): land at the bottom of the latest answer.
    LaunchedEffect(activeSessionId) {
        anchor.resetAnchor()
        withFrameNanos {}
        withFrameNanos {}
        val r = latestRows
        if (r.isNotEmpty() && !anchor.scrollPending) {
            anchor.selfScrolling = true
            try {
                lazyListState.scrollToItem(r.lastIndex, scrollOffset = 500_000)
            } finally {
                anchor.selfScrolling = false
            }
        }
    }

    val liveDraftText = remember(uiState.draftParts) {
        uiState.draftParts.filterIsInstance<ChatPart.Text>().joinToString("\n") { it.text }
    }

    val activeProfile = activeProfiles.firstOrNull { it.id == activeProfileId } ?: activeProfiles.firstOrNull()
    val density = LocalDensity.current
    var barsVisible by remember { mutableStateOf(true) }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    val isImeVisible = WindowInsets.isImeVisible

    LaunchedEffect(activeSessionId) { barsVisible = true }
    LaunchedEffect(lazyListState, immersiveEnabled) {
        snapshotFlow { lazyListState.canScrollForward }.collect { canForward ->
            if (!canForward) barsVisible = true
        }
    }

    val scrollHideConnection = remember(immersiveEnabled, immersiveTopBar, immersiveInput, immersiveEnabled) {
        object : NestedScrollConnection {
            private var accum = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!immersiveEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                // Swiping finger UP (available.y < 0) browses further down content -> hide bars.
                // Swiping finger DOWN (available.y > 0) browses back up -> restore bars.
                val dy = available.y
                if (dy < 0f) {
                    if (accum > 0f) accum = 0f
                    accum += dy
                    if (accum < -160f && lazyListState.canScrollForward) barsVisible = false
                } else if (dy > 0f) {
                    if (accum < 0f) accum = 0f
                    accum += dy
                    if (accum > 160f) barsVisible = true
                }
                return Offset.Zero
            }
        }
    }

    val hideTopTarget = immersiveEnabled && immersiveTopBar && !barsVisible
    val hideInputTarget = immersiveEnabled && immersiveInput && !barsVisible && !isImeVisible
    val hideBottomBarTarget = hideInputTarget && immersiveBottomBar
    LaunchedEffect(hideBottomBarTarget) { onBottomBarHiddenChange(hideBottomBarTarget) }
    DisposableEffect(Unit) { onDispose { onBottomBarHiddenChange(false) } }
    val topBarOffsetPx by animateFloatAsState(
        targetValue = if (hideTopTarget) -(topBarHeightPx.takeIf { it > 0 } ?: 360).toFloat() else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "topBarSlide"
    )
    val bottomBarOffsetPx by animateFloatAsState(
        targetValue = if (hideInputTarget) (bottomBarHeightPx.takeIf { it > 0 } ?: 360).toFloat() else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "bottomBarSlide"
    )

    val chatContent: @Composable () -> Unit = {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = appBackgroundColor(),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(appBackgroundColor())
        ) {
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollHideConnection),
            contentPadding = PaddingValues(
                top = with(density) { topBarHeightPx.toDp() },
                bottom = with(density) { bottomBarHeightPx.toDp() } + 20.dp
            )
        ) {
            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                val bottomSpacerMod = if (index == rows.lastIndex) Modifier.agentBottomMinHeight(minHeightState) else Modifier
                when (row) {
                    ChatRow.NotConfiguredBanner -> NotConfiguredCard(onOpenAiSettings, Modifier.then(bottomSpacerMod))
                    ChatRow.WelcomeCard -> WelcomeHeaderCard(Modifier.then(bottomSpacerMod))
                    is ChatRow.Suggestion -> {
                        val (title, prompt, tip) = ChatRowsBuilder.suggestionsData[row.index]
                        SuggestionCard(
                            title = title, prompt = prompt, tip = tip,
                            onClick = { composerText = prompt; toast(tip) },
                            modifier = Modifier.then(bottomSpacerMod)
                        )
                    }
                    is ChatRow.UserMsg -> {
                        Box(
                            modifier = Modifier
                                .then(bottomSpacerMod)
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            UserTurnBubble(
                                message = row.message,
                                fileById = fileById,
                                onBubbleHeight = { h -> if (anchor.anchorKey == row.key) anchor.anchorItemHeightPx = h }
                            )
                        }
                    }
                    is ChatRow.Process -> ProcessRow(
                        row = row,
                        defaultExpandedPref = processDefaultExpanded,
                        reasoningDefaultExpanded = reasoningDefaultExpanded,
                        sessionFiles = sessionFiles,
                        storageGate = storageGate,
                        onOpenTasks = onOpenTasks,
                        modifier = bottomSpacerMod
                    )
                    is ChatRow.SegmentText -> {
                        Box(
                            modifier = Modifier
                                .then(bottomSpacerMod)
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                        ) {
                            MarkdownText(
                                text = row.text,
                                textColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    is ChatRow.ProcessSummary -> {
                        Box(
                            modifier = Modifier
                                .then(bottomSpacerMod)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 2.dp)
                        ) {
                            val parts = buildList {
                                if (row.thinkingCount > 0) add("共思考 ${row.thinkingCount} 次")
                                if (row.toolCount > 0) add("调用工具 ${row.toolCount} 次")
                            }
                            Text(
                                text = parts.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is ChatRow.Answer -> {
                        Column(
                            modifier = Modifier
                                .then(bottomSpacerMod)
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                        ) {
                            StreamingMarkdownAnswer(
                                turnKey = row.turnKey,
                                finalText = row.finalText,
                                liveTargetText = if (row.isLive) liveDraftText else row.finalText,
                                isLive = row.isLive,
                                textColor = MaterialTheme.colorScheme.onSurface
                            )
                            if (!row.isLive && row.finalText.isNotBlank()) {
                                val showTurnActions = row.turnKey == latestTurnKey && !uiState.isRunning && !uiState.awaitingUser
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        AnswerActionButton(
                                            icon = Icons.Rounded.ContentCopy,
                                            contentDescription = "复制回复",
                                            onClick = {
                                                clipboard.setText(AnnotatedString(row.finalText))
                                                toast("已复制回复")
                                            }
                                        )
                                        if (showTurnActions) {
                                            AnswerActionButton(
                                                icon = Icons.Rounded.Refresh,
                                                contentDescription = "重新回答",
                                                onClick = {
                                                    if (manager.regenerateLastAnswer()) {
                                                        barsVisible = true
                                                    }
                                                }
                                            )
                                            AnswerActionButton(
                                                icon = Icons.AutoMirrored.Rounded.Undo,
                                                contentDescription = "撤回",
                                                onClick = {
                                                    val recalled = manager.undoLastTurn()
                                                    if (recalled != null) {
                                                        composerText = recalled.text
                                                        composerFiles = recalled.attachments
                                                        barsVisible = true
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        row.usage?.let { u ->
                                            if (u.promptTokens > 0 || u.completionTokens > 0) {
                                                AnswerMetric(
                                                    icon = Icons.Rounded.ArrowUpward,
                                                    contentDescription = "输入 tokens",
                                                    value = u.promptTokens.toString()
                                                )
                                                AnswerMetric(
                                                    icon = Icons.Rounded.ArrowDownward,
                                                    contentDescription = "输出 tokens",
                                                    value = u.completionTokens.toString()
                                                )
                                            }
                                        }
                                        if (row.elapsedMs > 0) {
                                            AnswerMetric(
                                                icon = Icons.Rounded.Timer,
                                                contentDescription = "回答耗时",
                                                value = formatElapsedDuration(row.elapsedMs),
                                                onClick = if (row.trace.isNotEmpty()) ({ traceSheetAnswer = row }) else null
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is ChatRow.Delivery -> Box(modifier = bottomSpacerMod) { DeliveryShelf(state = row.state) }
                }
            }
            item(key = CHAT_BOTTOM_MARKER_KEY) {
                Spacer(Modifier.height(4.dp))
            }
        }

        // Floating top bar: overlays conversation without Scaffold slot gaps; slides smoothly away.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { topBarHeightPx = it.height }
                .graphicsLayer { translationY = topBarOffsetPx }
                .background(appBackgroundColor())
        ) {
            TopAppBar(
                title = {
                    Column {
                        Text("Morph Agent", color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { modelMenuOpen = true }
                                ) {
                                    Text(
                                        text = if (modelName.isBlank()) "BYOK 未配置模型" else modelName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (activeProfile == null || (activeProfile.reasoningEfforts.isEmpty() && activeProfile.reasoningEffort.isBlank())) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "切换模型或供应商",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                DropdownMenu(expanded = modelMenuOpen, onDismissRequest = { modelMenuOpen = false }) {
                                    Text(
                                        text = "当前供应商：${activeProfile?.name ?: "未配置"} · 选择模型",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                    val cands = activeProfile?.candidates.orEmpty()
                                    if (cands.isEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text(if (modelName.isBlank()) "去设置选择模型" else modelName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            onClick = {
                                                modelMenuOpen = false
                                                if (modelName.isBlank()) onOpenAiSettings() else { AiSettingsRepository.setModel(modelName) }
                                            }
                                        )
                                    } else {
                                        cands.forEach { c ->
                                            DropdownMenuItem(
                                                text = {
                                                    Column {
                                                        Text(c.id, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        if (c.label.isNotBlank() && c.label != c.id) {
                                                            Text(c.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                },
                                                trailingIcon = { if (modelName == c.id) Icon(Icons.Rounded.Check, contentDescription = null) },
                                                onClick = {
                                                    AiSettingsRepository.setModel(c.id)
                                                    modelMenuOpen = false
                                                }
                                            )
                                        }
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Text(
                                        text = "切换启用的供应商",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                    )
                                    activeProfiles.forEach { p ->
                                        DropdownMenuItem(
                                            text = { Text(p.name, style = MaterialTheme.typography.bodyMedium) },
                                            trailingIcon = { if (p.id == activeProfileId) Icon(Icons.Rounded.Check, contentDescription = null) },
                                            onClick = {
                                                AiSettingsRepository.setActiveProfile(p.id)
                                                modelMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                            if (activeProfile != null && (activeProfile.reasoningEfforts.isNotEmpty() || activeProfile.reasoningEffort.isNotBlank())) {
                                Box(modifier = Modifier.padding(start = 4.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { effortMenuOpen = true }
                                    ) {
                                        Text(
                                            text = "· " + if (activeProfile.reasoningEffort.isBlank()) "默认" else effortShortLabel(activeProfile.reasoningEffort),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "设置思考程度",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    DropdownMenu(expanded = effortMenuOpen, onDismissRequest = { effortMenuOpen = false }) {
                                        DropdownMenuItem(
                                            text = { Text("默认（由模型决定）") },
                                            onClick = {
                                                AiSettingsRepository.setReasoningEffort("")
                                                effortMenuOpen = false
                                            }
                                        )
                                        activeProfile.reasoningEfforts.ifEmpty { listOf("none", "low", "medium", "high") }.forEach { e ->
                                            DropdownMenuItem(
                                                text = { Text("${effortShortLabel(e)}（$e）") },
                                                trailingIcon = { if (activeProfile.reasoningEffort == e) Icon(Icons.Rounded.Check, contentDescription = null) },
                                                onClick = {
                                                    AiSettingsRepository.setReasoningEffort(e)
                                                    effortMenuOpen = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    if (!isTabMode) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { historySheetOpen = true }) {
                        Icon(Icons.Rounded.History, contentDescription = "历史会话")
                    }
                    IconButton(onClick = {
                        manager.newSession()
                        composerFiles = emptyList()
                    }) {
                        Icon(Icons.Rounded.AddComment, contentDescription = "新建对话")
                    }
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多选项")
                        }
                        DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("AI 设置") },
                                onClick = {
                                    overflowOpen = false
                                    onOpenAiSettings()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("临时文件管理") },
                                onClick = {
                                    overflowOpen = false
                                    tempFilesManagerOpen = true
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("复制 Markdown 日志到剪贴板") },
                                onClick = {
                                    overflowOpen = false
                                    clipboard.setText(AnnotatedString(buildMarkdownLog()))
                                    toast("已复制诊断日志，可直接粘贴发给我排查")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("保存 Markdown 日志 (.md)") },
                                onClick = {
                                    overflowOpen = false
                                    pendingSaveContent = buildMarkdownLog()
                                    mdSaveLauncher.launch(defaultLogFileName("md"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("保存原始 JSON 日志 (.json)") },
                                onClick = {
                                    overflowOpen = false
                                    pendingSaveContent = ConversationLogExporter.buildJson(uiState.data)
                                    jsonSaveLauncher.launch(defaultLogFileName("json"))
                                }
                            )
                        }
                    }
                },
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = appBackgroundColor(),
                    scrolledContainerColor = appBackgroundColor(),
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }

        // Floating bottom input area: same visual style, overlaid and smoothly hideable.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { bottomBarHeightPx = it.height }
                .graphicsLayer { translationY = bottomBarOffsetPx }
                .background(appBackgroundColor())
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(appBackgroundColor())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (uiState.isRunning || !uiState.statusText.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (uiState.isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = uiState.statusText ?: "正在处理…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (uiState.isRunning) {
                            TextButton(onClick = { manager.stopCurrentRun() }) { Text("停止") }
                        }
                    }
                }
                if (uiState.awaitingUser && !uiState.isRunning) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "等待上方卡片确认或回答后继续",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { manager.denyAllPending() }) { Text("全部拒绝") }
                    }
                }

                if (composerFiles.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        composerFiles.forEach { info ->
                            AssistChip(
                                onClick = { composerFiles = composerFiles.filterNot { it.uri == info.uri } },
                                label = { Text(info.displayName.take(18), maxLines = 1) },
                                trailingIcon = {
                                    Icon(Icons.Rounded.Close, contentDescription = "移除附件", modifier = Modifier.size(14.dp))
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = { attachmentSheetOpen = true },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.AttachFile, contentDescription = "附件", modifier = Modifier.size(22.dp))
                    }
                    OutlinedTextField(
                        value = composerText,
                        onValueChange = {
                            composerText = it
                            if (!barsVisible) barsVisible = true
                        },
                        placeholder = { Text(if (configured) "让 Morph Agent 帮你" else "请先点右上角齿轮配置 API Key…") },
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f)
                    )
                    FilledIconButton(
                        onClick = {
                            val sentText = composerText
                            val sentFiles = composerFiles
                            val err = manager.sendUserMessage(sentText, sentFiles)
                            if (err != null) toast(err)
                            else {
                                composerText = ""
                                composerFiles = emptyList()
                                barsVisible = true
                                anchor.requestAnchorOnNextUserMessage(rows)
                            }
                        },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送", modifier = Modifier.size(22.dp))
                    }
                }
            }
        }

        if (showBackToBottomButton && canScrollForward) {
            val hasDeliveryRow = rows.any { it is ChatRow.Delivery }
            val visibleBottomBarPx = (bottomBarHeightPx.toFloat() - bottomBarOffsetPx).coerceIn(0f, bottomBarHeightPx.toFloat())
            FloatingActionButton(
                onClick = {
                    scope.launch {
                        barsVisible = true
                        anchor.pinned = false
                        anchor.selfScrolling = true
                        try {
                            lazyListState.animateScrollToItem(rows.lastIndex.coerceAtLeast(0), scrollOffset = 500_000)
                        } finally {
                            anchor.selfScrolling = false
                        }
                    }
                },
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp)
                    .padding(bottom = with(density) { visibleBottomBarPx.toDp() } + 8.dp)
            ) {
                Text(
                    text = if (hasDeliveryRow) "交付文件 ↓" else "回到底部 ↓",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
        }
    }

    }

    PredictiveBackContainer(
        enabled = tempFilesManagerOpen,
        onBack = { tempFilesManagerOpen = false },
        state = tempFilesBackState,
        backgroundContent = chatContent
    ) {
        AnimatedContent(
            targetState = tempFilesManagerOpen,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                if (tempFilesBackState.suppressTransitionForRender) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val forward = !initialState && targetState
                    val enterOffset: (Int) -> Int = { fullWidth -> if (forward) fullWidth else -fullWidth }
                    val exitOffset: (Int) -> Int = { fullWidth -> if (forward) -fullWidth else fullWidth }
                    (
                        slideInHorizontally(tween(280, easing = FastOutSlowInEasing), initialOffsetX = enterOffset) +
                            fadeIn(tween(220))
                        ) togetherWith (
                        slideOutHorizontally(tween(280, easing = FastOutSlowInEasing), targetOffsetX = exitOffset) +
                            fadeOut(tween(200))
                        )
                }
            },
            label = "tempFilesPageTransition"
        ) { managerOpen ->
            if (managerOpen) {
                TempFilesManagerPage(
                    currentSessionId = uiState.data.id,
                    onBack = { tempFilesManagerOpen = false }
                )
            } else {
                chatContent()
            }
        }
    }

    traceSheetAnswer?.let { answer ->
        ModalBottomSheet(onDismissRequest = { traceSheetAnswer = null }) {
            AnswerTraceSheet(answer = answer)
        }
    }

    if (historySheetOpen) {
        ModalBottomSheet(onDismissRequest = { historySheetOpen = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
                Text("历史会话", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.size(12.dp))
                sessionSummaries.forEach { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (s.id == uiState.data.id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceBright)
                            .clickable {
                                manager.switchSession(s.id)
                                composerFiles = emptyList()
                                historySheetOpen = false
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${s.messageCount} 条消息", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (attachmentSheetOpen) {
        val deliveredItems = remember(uiState.data.messages) { collectSessionDeliveries(uiState.data.messages) }
        ModalBottomSheet(onDismissRequest = { attachmentSheetOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                Text("添加附件", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))

                AttachmentSourceRow(
                    icon = { Icon(Icons.Rounded.PhotoCamera, contentDescription = null) },
                    title = "拍照",
                    subtitle = "调用系统相机拍一张照片作为附件",
                    onClick = {
                        val dir = java.io.File(context.filesDir, "agent_camera").apply { mkdirs() }
                        val f = java.io.File(dir, "IMG_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg")
                        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                        pendingCameraUriStr = uri.toString()
                        attachmentSheetOpen = false
                        cameraLauncher.launch(uri)
                    }
                )
                AttachmentSourceRow(
                    icon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                    title = "选图片",
                    subtitle = "从系统相册选择一张或多张图片",
                    onClick = {
                        attachmentSheetOpen = false
                        imageLauncher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                )
                AttachmentSourceRow(
                    icon = { Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, contentDescription = null) },
                    title = "选文件",
                    subtitle = "从设备或网盘选择任意格式文件",
                    onClick = {
                        attachmentSheetOpen = false
                        fileLauncher.launch(arrayOf("*/*"))
                    }
                )

                if (uiState.data.files.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("本会话已上传的文件（点击加入/移出本次输入）", style = MaterialTheme.typography.titleSmall)
                    uiState.data.files.asReversed().forEach { sf ->
                        val added = composerFiles.any { it.uri == sf.input.uri }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    composerFiles = if (added) composerFiles.filterNot { it.uri == sf.input.uri }
                                    else (composerFiles + sf.input).distinctBy { it.uri }
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sf.input.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${sf.fileId} · ${FileActions.formatBytes(sf.input.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (added) Icon(Icons.Rounded.Check, contentDescription = "已加入", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                if (deliveredItems.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("模型的交付文件（点击加入/移出本次输入）", style = MaterialTheme.typography.titleSmall)
                    deliveredItems.asReversed().forEach { item ->
                        val added = composerFiles.any { it.uri == item.uri }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (added) {
                                        composerFiles = composerFiles.filterNot { it.uri == item.uri }
                                    } else {
                                        scope.launch {
                                            val info = withContext(Dispatchers.IO) {
                                                runCatching { FileActions.fromUri(context, android.net.Uri.parse(item.uri)) }.getOrNull()
                                            } ?: InputFileInfo(uri = item.uri, displayName = item.name, sizeBytes = item.sizeBytes)
                                            composerFiles = (composerFiles + info).distinctBy { it.uri }
                                        }
                                    }
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name.ifBlank { item.format }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("交付产物 · ${FileActions.formatBytes(item.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (added) Icon(Icons.Rounded.Check, contentDescription = "已加入", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { attachmentSheetOpen = false },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    Text("完成（已选 ${composerFiles.size} 个附件）")
                }
            }
        }
    }
}

@Composable
private fun AttachmentSourceRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceBright)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun effortShortLabel(e: String): String = when (e) {
    "none" -> "关闭"
    "minimal" -> "极简"
    "low" -> "低"
    "medium" -> "中"
    "high" -> "高"
    "xhigh" -> "超高"
    "max" -> "最高"
    else -> e
}

private fun collectSessionDeliveries(messages: List<ChatMessage>): List<DeliveryUiItem> {
    val map = LinkedHashMap<String, DeliveryUiItem>()
    for (m in messages) {
        for (part in m.toolParts) {
            if (part.toolName != "deliver_files" || !part.isSettled) continue
            val root = runCatching { chatJson.parseToJsonElement(part.outputJson ?: "") as? JsonObject }.getOrNull() ?: continue
            val arr = root["deliveries"] as? JsonArray ?: continue
            for (el in arr) {
                val o = el as? JsonObject ?: continue
                val uri = o["uri"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (uri.isBlank()) continue
                map[uri] = DeliveryUiItem(
                    kind = o["kind"]?.jsonPrimitive?.contentOrNull ?: "task",
                    refId = o["taskId"]?.jsonPrimitive?.contentOrNull ?: o["fileId"]?.jsonPrimitive?.contentOrNull ?: "",
                    name = o["name"]?.jsonPrimitive?.contentOrNull ?: "文件",
                    format = o["format"]?.jsonPrimitive?.contentOrNull ?: "",
                    path = o["path"]?.jsonPrimitive?.contentOrNull ?: "",
                    sizeBytes = runCatching { o["sizeBytes"]?.jsonPrimitive?.content?.toLong() }.getOrNull() ?: -1L,
                    uri = uri
                )
            }
        }
    }
    return map.values.toList()
}

private fun defaultLogFileName(ext: String): String {
    val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    return "morph-agent-log-$ts.$ext"
}

@Composable
private fun NotConfiguredCard(onOpenAiSettings: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(18.dp)
    ) {
        Text("先配置你的 BYOK 模型接口", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
        Text(
            text = "Morph Agent 通过你自己的 API Key 联网调用大模型来理解需求、编排转换工具；不使用 AI 时 Morph 依然完全离线可用。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(top = 6.dp)
        )
        Button(onClick = onOpenAiSettings, modifier = Modifier.padding(top = 10.dp)) { Text("去配置接口与密钥") }
    }
}

@Composable
private fun WelcomeHeaderCard(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(20.dp)
    ) {
        Text("用一句话交代任务，我来编排执行", style = MaterialTheme.typography.titleLargeEmphasized, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(
            text = "我是 Morph Agent。我会先识别文件真实格式、挑选合适的转换预设与参数，经你确认后放进后台队列执行，完成后把文件交给你。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun SuggestionCard(title: String, prompt: String, tip: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun UserTurnBubble(message: ChatMessage, fileById: Map<String, com.yule.morph.agent.core.SessionFileEntry>, onBubbleHeight: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .onSizeChanged { onBubbleHeight(it.height) }
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                SelectionContainer { Text(message.textContent, style = MaterialTheme.typography.bodyLarge) }
            }
        }
        if (message.attachedFileIds.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                message.attachedFileIds.forEach { fid ->
                    val entry = fileById[fid]
                    Text(
                        text = "$fid · ${entry?.input?.displayName ?: "附件"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ProcessRow(
    row: ChatRow.Process,
    defaultExpandedPref: Boolean,
    reasoningDefaultExpanded: Boolean,
    sessionFiles: List<com.yule.morph.agent.core.SessionFileEntry>,
    storageGate: (() -> Unit) -> Unit,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allTools = row.tools
    val pendingTools = remember(row.items) { allTools.filter { it.isPendingUserAction() } }
    // Ordered inline items: keeps original Reasoning -> Tool -> Reasoning interleaving (pending approvals live outside).
    val inlineItems = remember(row.items) {
        row.items.filter { it !is ProcessItem.ToolCall || !it.tool.isPendingUserAction() }
    }
    val isActivePhase = row.isActiveSegment && row.isRunningNow

    var userToggled by remember(row.key) { mutableStateOf(false) }
    var expanded by remember(row.key, defaultExpandedPref) { mutableStateOf(defaultExpandedPref) }
    LaunchedEffect(defaultExpandedPref) {
        if (!userToggled) expanded = defaultExpandedPref
    }
    val effectivelyExpanded = expanded

    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            AnimatedContent(
                targetState = effectivelyExpanded,
                transitionSpec = {
                    (fadeIn(tween(200)) + expandVertically(tween(260, easing = FastOutSlowInEasing))) togetherWith
                        (fadeOut(tween(140)) + shrinkVertically(tween(220, easing = FastOutSlowInEasing)))
                },
                label = "processCardExpand"
            ) { isExpanded ->
                if (isExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceBright)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    userToggled = true
                                    expanded = false
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("思考与工具过程", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(
                                text = if (isActivePhase) "进行中" else "${allTools.size} 次工具调用",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text("  收起", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }

                        var thinkingNo = 0
                        inlineItems.forEachIndexed { idx, item ->
                            when (item) {
                                is ProcessItem.Reasoning -> {
                                    thinkingNo++
                                    ReasoningBlockCard(
                                        indexLabel = "思考 $thinkingNo",
                                        text = item.text,
                                        defaultExpanded = reasoningDefaultExpanded,
                                        stateKey = "${row.key}_r$idx"
                                    )
                                }
                                is ProcessItem.ToolCall -> {
                                    ToolPartCard(
                                        tool = item.tool,
                                        sessionFiles = sessionFiles,
                                        onOpenTasks = onOpenTasks,
                                        onApprove = { approved, reason ->
                                            if (approved) storageGate { managerApproveByCallId(item.tool.toolCallId, true, reason) }
                                            else managerApproveByCallId(item.tool.toolCallId, false, reason)
                                        },
                                        onAnswer = { answer -> managerAnswerByCallId(item.tool.toolCallId, answer) }
                                    )
                                }
                            }
                        }

                        if (inlineItems.isEmpty() && pendingTools.isNotEmpty()) {
                            Text(
                                text = "待确认项已单独列在下方；处理完成后结果会归入此处。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceBright)
                            .clickable {
                                userToggled = true
                                expanded = true
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text("过程", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isActivePhase) "思考与工具进行中（已 ${allTools.size} 次调用 · 点击展开）" else "思考与工具过程（${allTools.size} 次调用${if (row.reasoning.isNotEmpty()) " · 已思考" else ""}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text("展开", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        if (pendingTools.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "待你处理（${pendingTools.size}）",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
                pendingTools.forEach { part ->
                    ToolPartCard(
                        tool = part,
                        sessionFiles = sessionFiles,
                        onOpenTasks = onOpenTasks,
                        onApprove = { approved, reason ->
                            if (approved) storageGate { managerApproveByCallId(part.toolCallId, true, reason) }
                            else managerApproveByCallId(part.toolCallId, false, reason)
                        },
                        onAnswer = { answer -> managerAnswerByCallId(part.toolCallId, answer) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReasoningBlockCard(
    indexLabel: String,
    text: String,
    defaultExpanded: Boolean,
    stateKey: String
) {
    var userToggled by remember(stateKey) { mutableStateOf(false) }
    var expanded by remember(stateKey, defaultExpanded) { mutableStateOf(defaultExpanded) }
    LaunchedEffect(defaultExpanded) {
        if (!userToggled) expanded = defaultExpanded
    }
    val preview = text.replace('\n', ' ').trim().take(42) + if (text.replace('\n', ' ').trim().length > 42) "…" else ""

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    userToggled = true
                    expanded = !expanded
                }
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(indexLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (!expanded && preview.isNotBlank()) {
                    Text(
                        preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                if (expanded) "收起" else "展开",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            SelectionContainer {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun managerApproveByCallId(toolCallId: String, approved: Boolean, reason: String) {
    val mgr = AgentSessionManager.get()
    val mid = mgr.activeUiState.value.data.messages.firstOrNull { m -> m.toolParts.any { it.toolCallId == toolCallId } }?.id ?: return
    mgr.approveTool(mid, toolCallId, approved, reason)
}

private fun managerAnswerByCallId(toolCallId: String, answer: String) {
    val mgr = AgentSessionManager.get()
    val mid = mgr.activeUiState.value.data.messages.firstOrNull { m -> m.toolParts.any { it.toolCallId == toolCallId } }?.id ?: return
    mgr.answerTool(mid, toolCallId, answer)
}

@Composable
private fun ToolPartCard(
    tool: ChatPart.Tool,
    sessionFiles: List<com.yule.morph.agent.core.SessionFileEntry>,
    onOpenTasks: () -> Unit,
    onApprove: (Boolean, String) -> Unit,
    onAnswer: (String) -> Unit
) {
    val title = when (tool.toolName) {
        "inspect_files" -> "识别文件格式"
        "get_preset_schema" -> "查询预设参数"
        "search_presets" -> "搜索转换功能"
        "unit_convert" -> "单位换算"
        "calculate" -> "算术验算"
        "deliver_files" -> "交付文件标记"
        "rename_delivered_file" -> "重命名交付文件"
        "get_current_time" -> "获取当前时间"
        "exchange_rate" -> "汇率查询"
        "get_task_status" -> "查询任务状态"
        "cancel_tasks" -> "取消转换任务"
        "convert_base" -> "进制换算"
        "convert_timestamp" -> "时间戳换算"
        "validate_plan" -> "转换方案预检"
        "submit_conversion_jobs" -> "提交转换任务"
        "await_tasks" -> "等待转换结果"
        "ask_user" -> "向你确认"
        else -> tool.toolName
    }
    val isPending = tool.isPendingUserAction()
    val statusLabel = when {
        tool.isSettled -> when {
            tool.state == ToolExecState.ERROR -> "未执行/出错"
            tool.outputJson?.contains("\"USER_DENIED\"") == true -> "已拒绝"
            else -> "已完成"
        }
        isPending -> "待你处理"
        tool.state == ToolExecState.RUNNING -> "执行中"
        else -> "待执行"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (tool.toolName in NETWORK_TOOL_NAMES) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text("需联网", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Spacer(Modifier.width(6.dp))
            }
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                statusLabel,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    statusLabel == "待你处理" || statusLabel == "执行中" -> MaterialTheme.colorScheme.primary
                    statusLabel == "未执行/出错" -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }

        if (tool.summary.isNotBlank() && tool.toolName != "ask_user") {
            Text(tool.summary, style = MaterialTheme.typography.bodyMedium)
        }

        if (isPending && tool.toolName == "ask_user") {
            AskUserContent(argumentsJson = tool.argumentsJson, onSubmit = onAnswer)
        } else if (isPending && tool.toolName == "submit_conversion_jobs") {
            ConversionApprovalContent(
                argumentsJson = tool.argumentsJson,
                sessionFiles = sessionFiles,
                onApprove = { onApprove(true, "") },
                onDenyReason = { reason -> onApprove(false, reason) }
            )
        } else if (isPending) {
            var reason by remember(tool.toolCallId) { mutableStateOf("") }
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text("备注/拒绝理由（可选）") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onApprove(true, "") }) { Text("批准") }
                FilledTonalButton(onClick = { onApprove(false, reason) }) { Text("拒绝") }
            }
        }

        if (tool.taskIds.isNotEmpty() && tool.toolName == "submit_conversion_jobs") {
            AgentTaskProgressList(taskIds = tool.taskIds, onOpenTasks = onOpenTasks)
        }
    }
}

@Composable
private fun ConversionApprovalContent(
    argumentsJson: String,
    sessionFiles: List<com.yule.morph.agent.core.SessionFileEntry>,
    onApprove: () -> Unit,
    onDenyReason: (String) -> Unit
) {
    val context = LocalContext.current
    var summaryText by remember { mutableStateOf<String?>(null) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var validating by remember { mutableStateOf(true) }

    LaunchedEffect(argumentsJson, sessionFiles.size) {
        validating = true
        val env = AndroidAgentToolEnv(context) { sessionFiles }
        val args = parseArgsObject(argumentsJson)
        val result = AgentPlanValidator(env).validate(AgentPlanValidator.extractJobs(args))
        summaryText = result.summaryText
        errors = result.errors
        validating = false
    }

    if (validating) {
        Text("正在本地预检方案…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        if (!summaryText.isNullOrBlank()) Text(summaryText.orEmpty(), style = MaterialTheme.typography.bodyMedium)
        if (errors.isNotEmpty()) {
            Text("预检发现问题：\n" + errors.take(5).joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(enabled = !validating && errors.isEmpty(), onClick = { onApprove() }) { Text("确认并执行") }
        FilledTonalButton(onClick = { onDenyReason("用户取消了这个方案") }) { Text("取消方案") }
    }
    if (errors.isNotEmpty()) {
        TextButton(onClick = { onDenyReason("方案预检未通过：" + errors.joinToString("；")) }) {
            Text("把预检错误发给 AI 自动修正", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun AskUserContent(argumentsJson: String, onSubmit: (String) -> Unit) {
    val root = remember(argumentsJson) { parseArgsObject(argumentsJson) }
    val questions = remember(root) { root["questions"] as? JsonArray ?: JsonArray(emptyList()) }
    var textAnswers by remember(argumentsJson) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selectedSingle by remember(argumentsJson) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selectedMulti by remember(argumentsJson) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }

    data class Q(val id: String, val text: String, val options: List<String>, val type: String)
    val qs = questions.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = o["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "q${o.hashCode()}" }
        val text = o["question"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val opts = (o["options"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
        val st = o["selection_type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank {
            if (opts.isEmpty()) "text" else "single"
        }
        Q(id, text, opts, st)
    }

    qs.forEach { q ->
        Text(q.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        when (q.type) {
            "multi" -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    q.options.forEach { opt ->
                        val cur = selectedMulti[q.id].orEmpty()
                        val checked = opt in cur
                        FilterChip(
                            selected = checked,
                            onClick = { selectedMulti = selectedMulti + (q.id to if (checked) cur - opt else cur + opt) },
                            label = { Text(opt) }
                        )
                    }
                }
            }
            "single" -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    q.options.forEach { opt ->
                        FilterChip(
                            selected = selectedSingle[q.id] == opt,
                            onClick = { selectedSingle = selectedSingle + (q.id to opt) },
                            label = { Text(opt) }
                        )
                    }
                    OutlinedTextField(
                        value = textAnswers[q.id] ?: "",
                        onValueChange = { textAnswers = textAnswers + (q.id to it) },
                        placeholder = { Text("或输入自定义回答") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            else -> {
                OutlinedTextField(
                    value = textAnswers[q.id] ?: "",
                    onValueChange = { textAnswers = textAnswers + (q.id to it) },
                    placeholder = { Text("输入你的回答") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Spacer(Modifier.size(4.dp))
    }

    val combinedAnswers: Map<String, String> = qs.associate { q ->
        val v = when (q.type) {
            "multi" -> selectedMulti[q.id].orEmpty().sorted().joinToString("、")
            "single" -> (textAnswers[q.id]?.takeIf { it.isNotBlank() } ?: selectedSingle[q.id]).orEmpty()
            else -> textAnswers[q.id].orEmpty()
        }
        q.id to v.trim()
    }
    val canSubmit = qs.isNotEmpty() && qs.all { !combinedAnswers[it.id].isNullOrBlank() }

    Button(
        enabled = canSubmit,
        onClick = {
            val out = if (qs.size == 1) combinedAnswers.values.first()
            else qs.joinToString("\n") { "${it.id}: ${combinedAnswers[it.id]}" }
            onSubmit(out)
        }
    ) {
        Text("提交回答")
    }
}

@Composable
private fun AgentTaskProgressList(taskIds: List<String>, onOpenTasks: () -> Unit) {
    val context = LocalContext.current
    val allTasks by TaskQueueRepository.tasks.collectAsState()
    val tasks = remember(allTasks, taskIds) { taskIds.mapNotNull { id -> allTasks.firstOrNull { it.id == id } } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceBright)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tasks.forEach { task ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${task.outputBaseName} · ${task.formatFilterTag()}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(taskStatusLabel(task), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (task.isActive) {
                    if (task.indeterminate) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = task.progress.coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth())
                }
                taskOutputDetail(task)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!task.errorMessage.isNullOrBlank() && task.status == JobStatus.FAILED) {
                    Text(task.errorMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (task.status == JobStatus.SUCCEEDED && task.outputUri != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = {
                            if (!FileActions.openOutput(context, task)) Toast.makeText(context, "未找到能打开该文件的 App", Toast.LENGTH_SHORT).show()
                        }) { Text("打开") }
                        FilledTonalButton(onClick = {
                            if (!FileActions.shareOutput(context, task)) Toast.makeText(context, "分享失败", Toast.LENGTH_SHORT).show()
                        }) { Text("分享") }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        }
        TextButton(onClick = onOpenTasks) { Text("去「任务」页查看全部") }
    }
}
