package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.yule.morph.BuildConfig
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.ChatRow
import com.yule.morph.agent.core.ChatRowsBuilder
import com.yule.morph.agent.core.ConversationGroup
import com.yule.morph.agent.core.MessageRole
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
import com.yule.morph.ui.components.MarkdownText
import com.yule.morph.ui.components.MaterialPageScaffold
import com.yule.morph.ui.inputListSaver
import com.yule.morph.ui.rememberLegacyStoragePermissionGate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private val chatJson = Json { ignoreUnknownKeys = true }

private fun parseArgsObject(raw: String): JsonObject =
    runCatching { chatJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())

@Composable
fun AgentChatScreen(
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenTasks: () -> Unit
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
    val processDefaultExpanded by AiSettingsRepository.processDefaultExpanded.collectAsState()
    val configured = hasKey && baseUrlFlow.isNotBlank()

    var composerText by rememberSaveable { mutableStateOf("") }
    var composerFiles by rememberSaveable(stateSaver = inputListSaver) { mutableStateOf<List<InputFileInfo>>(emptyList()) }
    var historySheetOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }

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
                composerFiles = composerFiles + infos
            }
        }
    }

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

    MaterialPageScaffold(
        title = "AI 助手",
        subtitle = if (modelName.isBlank()) "BYOK 未配置模型" else modelName,
        onBack = onBack,
        listState = lazyListState,
        actions = {
            TextButton(onClick = { historySheetOpen = true }) { Text("历史") }
            TextButton(onClick = {
                manager.newSession()
                composerFiles = emptyList()
            }) { Text("新建") }
            TextButton(onClick = onOpenAiSettings) { Text("设置") }
            Box {
                IconButton(onClick = { overflowOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多选项")
                }
                DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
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
        floatingActionButton = {
            if (canScrollForward) {
                val hasDeliveryRow = rows.any { it is ChatRow.Delivery }
                FloatingActionButton(
                    onClick = {
                        scope.launch {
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
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    Text(
                        text = if (hasDeliveryRow) "交付文件 ↓" else "回到底部 ↓",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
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
                    FilledTonalButton(
                        onClick = { fileLauncher.launch(arrayOf("*/*")) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Text("附件")
                    }
                    OutlinedTextField(
                        value = composerText,
                        onValueChange = { composerText = it },
                        placeholder = { Text(if (configured) "让 Morph Agent 帮你" else "请先点右上角「设置」配置 API Key…") },
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val sentText = composerText
                            val sentFiles = composerFiles
                            val err = manager.sendUserMessage(sentText, sentFiles)
                            if (err != null) toast(err)
                            else {
                                composerText = ""
                                composerFiles = emptyList()
                                // Explicit new user turn trigger (never triggered by approvals or re-entry)
                                anchor.requestAnchorOnNextUserMessage(rows)
                            }
                        },
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Text("发送")
                    }
                }
            }
        }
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
                    liveDraftParts = if (row.isActiveTurn) uiState.draftParts else emptyList(),
                    sessionFiles = sessionFiles,
                    storageGate = storageGate,
                    onOpenTasks = onOpenTasks,
                    modifier = bottomSpacerMod
                )
                is ChatRow.DraftText -> {
                    Box(
                        modifier = Modifier
                            .then(bottomSpacerMod)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                    ) {
                        SmoothTypewriterText(text = liveDraftText, rowKey = row.key)
                    }
                }
                is ChatRow.FinalAnswer -> {
                    Column(
                        modifier = Modifier
                            .then(bottomSpacerMod)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                    ) {
                        // Bubble-less markdown answer directly on page background
                        MarkdownText(text = row.text, textColor = MaterialTheme.colorScheme.onSurface)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(row.text))
                                    toast("已复制回复")
                                },
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                            ) {
                                Text("复制回复", style = MaterialTheme.typography.labelSmall)
                            }
                            row.usage?.let { u ->
                                if (u.promptTokens > 0 || u.completionTokens > 0) {
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "tokens 输入 ${u.promptTokens} · 输出 ${u.completionTokens}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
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
            text = "AI 助手通过你自己的 API Key 联网调用大模型来理解需求、编排转换工具；不使用 AI 时 Morph 依然完全离线可用。",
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
private fun SmoothTypewriterText(text: String, rowKey: String) {
    var shown by remember(rowKey) { mutableStateOf("") }
    val targetState = rememberUpdatedState(text)
    LaunchedEffect(rowKey) {
        while (isActive) {
            val full = targetState.value
            if (full.isEmpty()) {
                if (shown.isNotEmpty()) shown = ""
                delay(45)
            } else if (!full.startsWith(shown) || shown.length < full.length) {
                val startLen = if (full.startsWith(shown)) shown.length else 0
                val remaining = full.length - startLen
                val step = (remaining / 6).coerceAtLeast(1)
                var end = (startLen + step).coerceAtMost(full.length)
                if (end < full.length && full[end - 1].isHighSurrogate()) end = (end - 1).coerceAtLeast(startLen)
                shown = full.substring(0, end)
                delay(22)
            } else {
                delay(40)
            }
        }
    }
    Text(shown, style = MaterialTheme.typography.bodyLarge)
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
    liveDraftParts: List<ChatPart>,
    sessionFiles: List<com.yule.morph.agent.core.SessionFileEntry>,
    storageGate: (() -> Unit) -> Unit,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val group = row.group
    val isRunningNow = row.isActiveTurn
    val allTools = remember(group.messages) { group.messages.flatMap { it.toolParts } }
    val reasoningTexts = remember(group.messages) { group.messages.map { it.reasoningContent }.filter { it.isNotBlank() } }
    val liveDraftReasoning = liveDraftParts.filterIsInstance<ChatPart.Reasoning>().joinToString("\n") { it.text }.trim()

    val finalText = remember(group.messages, isRunningNow) {
        val cleanIdx = group.messages.indexOfLast { it.toolParts.isEmpty() && it.textContent.isNotBlank() }
        val idx = when {
            cleanIdx >= 0 -> cleanIdx
            !isRunningNow -> group.messages.indexOfLast { it.textContent.isNotBlank() }
            else -> -1
        }
        idx
    }
    val intermediateTexts = remember(group.messages, finalText) {
        group.messages.mapIndexedNotNull { idx, m ->
            if (idx == finalText) null
            else m.parts.filterIsInstance<ChatPart.Text>().map { it.text }.filter { it.isNotBlank() }.joinToString("\n").ifBlank { null }
        }
    }

    val hasPending = allTools.any { it.isPendingUserAction() }

    var userToggled by remember(group.id) { mutableStateOf(false) }
    var expanded by remember(group.id, defaultExpandedPref) { mutableStateOf(defaultExpandedPref) }
    LaunchedEffect(defaultExpandedPref) {
        if (!userToggled) expanded = defaultExpandedPref
    }
    // Pending approval/ask_user cards stay visible so action buttons are never hidden.
    val effectivelyExpanded = expanded || hasPending
    val isActivePhase = isRunningNow || hasPending

    Box(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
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
                            .clickable(enabled = !hasPending) {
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
                        if (!hasPending) {
                            Text("  收起", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    val allReasoning = if (liveDraftReasoning.isNotBlank()) reasoningTexts + liveDraftReasoning else reasoningTexts
                    if (allReasoning.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(12.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    text = allReasoning.joinToString("\n\n"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    intermediateTexts.forEach { t ->
                        Text(t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    allTools.forEach { part ->
                        ToolPartCard(
                            tool = part,
                            sessionFiles = sessionFiles,
                            onOpenTasks = onOpenTasks,
                            onApprove = { approved, reason ->
                                if (approved) storageGate { managerApproveFromGroup(group.messages, part.toolCallId, true, reason) }
                                else managerApproveFromGroup(group.messages, part.toolCallId, false, reason)
                            },
                            onAnswer = { answer -> managerAnswerFromGroup(group.messages, part.toolCallId, answer) }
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
                        text = if (isRunningNow) "思考与工具进行中（已 ${allTools.size} 次调用 · 点击展开）" else "思考与工具过程（${allTools.size} 次调用${if (reasoningTexts.isNotEmpty()) " · 已思考" else ""}）",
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
}

private fun managerApproveFromGroup(messages: List<ChatMessage>, toolCallId: String, approved: Boolean, reason: String) {
    val mid = messages.firstOrNull { m -> m.toolParts.any { it.toolCallId == toolCallId } }?.id ?: return
    AgentSessionManager.get().approveTool(mid, toolCallId, approved, reason)
}

private fun managerAnswerFromGroup(messages: List<ChatMessage>, toolCallId: String, answer: String) {
    val mid = messages.firstOrNull { m -> m.toolParts.any { it.toolCallId == toolCallId } }?.id ?: return
    AgentSessionManager.get().answerTool(mid, toolCallId, answer)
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
