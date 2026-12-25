package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.core.ApprovalState
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.session.AgentSessionManager
import com.yule.morph.agent.tools.AgentPlanValidator
import com.yule.morph.agent.tools.findLatestDelivery
import com.yule.morph.ui.components.MarkdownText
import com.yule.morph.agent.tools.AndroidAgentToolEnv
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
import com.yule.morph.job.formatFilterTag
import com.yule.morph.ui.components.MaterialPageScaffold
import com.yule.morph.ui.inputListSaver
import com.yule.morph.ui.rememberLegacyStoragePermissionGate
import kotlinx.coroutines.Dispatchers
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
    val sessionSummaries by manager.sessionSummaries.collectAsState()

    var composerText by rememberSaveable { mutableStateOf("") }
    var composerFiles by rememberSaveable(stateSaver = inputListSaver) { mutableStateOf<List<InputFileInfo>>(emptyList()) }
    var historySheetOpen by remember { mutableStateOf(false) }

    val toast: (String) -> Unit = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
    val storageGate = rememberLegacyStoragePermissionGate(onPermissionDenied = {
        toast("未获得存储权限，暂未提交转换；你也可以在系统设置中授权后再试")
    })

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            scope.launch {
                val infos = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                uri,
                                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        FileActions.fromUri(context, uri)
                    }
                }
                composerFiles = composerFiles + infos
            }
        }
    }

    val sessionFiles: List<SessionFileEntry> = remember(uiState.data.files) {
        uiState.data.files.map { SessionFileEntry(it.fileId, it.input) }
    }
    val fileById = remember(sessionFiles) { sessionFiles.associateBy { it.fileId } }

    val hasKey by com.yule.morph.agent.data.AiSettingsRepository.hasApiKey.collectAsState()
    val baseUrlFlow by com.yule.morph.agent.data.AiSettingsRepository.baseUrl.collectAsState()
    val modelName by com.yule.morph.agent.data.AiSettingsRepository.model.collectAsState()
    val configured = hasKey && baseUrlFlow.isNotBlank()
    val visibleMessages = uiState.data.messages.filter { !it.isInternal }
    val deliveryState = remember(uiState.data.messages) { findLatestDelivery(uiState.data.messages) }

    MaterialPageScaffold(
        title = "AI 助手",
        subtitle = if (modelName.isBlank()) "BYOK 未配置模型" else modelName,
        onBack = onBack,
        actions = {
            TextButton(onClick = { historySheetOpen = true }) { Text("历史") }
            TextButton(onClick = {
                manager.newSession()
                composerFiles = emptyList()
            }) { Text("新建") }
            TextButton(onClick = onOpenAiSettings) { Text("设置") }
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
                            androidx.compose.material3.AssistChip(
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
                        placeholder = { Text(if (configured) "描述你想完成的转换或换算…" else "请先点右上角「设置」配置 API Key…") },
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val err = manager.sendUserMessage(composerText, composerFiles)
                            if (err != null) toast(err)
                            else {
                                composerText = ""
                                composerFiles = emptyList()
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
        if (!configured) {
            item(key = "not_configured_banner") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                        .padding(18.dp)
                ) {
                    Text("先配置你的 BYOK 模型接口", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "AI 助手通过你自己的 API Key 联网调用大模型来理解需求、编排转换工具；不使用 AI 时 Morph 依然完全离线可用。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onOpenAiSettings) { Text("去配置接口与密钥") }
                }
            }
        }

        if (visibleMessages.isEmpty() && uiState.draftParts.isEmpty()) {
            item(key = "welcome_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(20.dp)
                ) {
                    Text("用一句话交代任务，我来编排执行", style = MaterialTheme.typography.titleLargeEmphasized, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "我会先识别文件真实格式、挑选合适的转换预设与参数，经你确认后放进后台队列执行，完成后把文件交给你。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
            }

            val suggestions = listOf(
                Triple("图片批量转 JPG", "把这批图片统一转成 JPG，质量 85", "先点底部「附件」选图片"),
                Triple("视频提取 MP3 音频", "把视频里的声音提取出来存成 MP3", "先点底部「附件」选视频"),
                Triple("PDF 提取指定页", "把这份 PDF 的第 1–3 页单独提取出来", "先点底部「附件」选 PDF"),
                Triple("单位与进制快算", "72 华氏度是多少摄氏度？顺便把 255 转成十六进制", "无需附件，直接点发送即可")
            )
            items(suggestions, key = { it.first }) { (title, prompt, tip) ->
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    androidx.compose.material3.Card(
                        onClick = {
                            composerText = prompt
                            toast(tip)
                        },
                        shape = RoundedCornerShape(20.dp),
                        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
                        modifier = Modifier.fillMaxWidth()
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
            }
        }

        items(visibleMessages, key = { it.id }) { msg ->
            MessageBubble(
                message = msg,
                fileById = fileById,
                sessionFiles = sessionFiles,
                storageGate = storageGate,
                onOpenTasks = onOpenTasks
            )
        }

        if (!uiState.isRunning && deliveryState != null) {
            item(key = "delivery_shelf_${deliveryState.sourceMessageId}_${deliveryState.items.size}") {
                DeliveryShelf(state = deliveryState)
            }
        }

        if (uiState.draftParts.isNotEmpty()) {
            item(key = "streaming_draft") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    uiState.draftParts.forEach { part ->
                        when (part) {
                            is ChatPart.Text -> if (part.text.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(MaterialTheme.colorScheme.surfaceBright)
                                        .padding(16.dp)
                                ) {
                                    SelectionContainer { Text(part.text, style = MaterialTheme.typography.bodyLarge) }
                                }
                            }
                            is ChatPart.Reasoning -> if (part.text.isNotBlank()) {
                                Text(
                                    "思考中：" + part.text.take(160) + if (part.text.length > 160) "…" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                            is ChatPart.Tool -> Unit
                        }
                    }
                }
            }
        }
    }

    if (historySheetOpen) {
        ModalBottomSheet(onDismissRequest = { historySheetOpen = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
                Text("历史会话", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                sessionSummaries.forEach { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (s.id == uiState.data.id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceBright)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${s.messageCount} 条消息", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = {
                            manager.switchSession(s.id)
                            composerFiles = emptyList()
                            historySheetOpen = false
                        }) { Text("打开") }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    fileById: Map<String, SessionFileEntry>,
    sessionFiles: List<SessionFileEntry>,
    storageGate: (() -> Unit) -> Unit,
    onOpenTasks: () -> Unit
) {
    val manager = AgentSessionManager.get()
    val context = LocalContext.current
    if (message.role == MessageRole.USER) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    SelectionContainer { Text(message.textContent, style = MaterialTheme.typography.bodyLarge) }
                }
            }
            if (message.attachedFileIds.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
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
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        message.parts.forEach { part ->
            when (part) {
                is ChatPart.Text -> if (part.text.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceBright)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        MarkdownText(text = part.text, textColor = MaterialTheme.colorScheme.onSurface)
                    }
                }
                is ChatPart.Reasoning -> if (part.text.isNotBlank()) {
                    var expanded by remember(message.id, part.text.hashCode()) { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        TextButton(
                            onClick = { expanded = !expanded },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text(if (expanded) "收起思考过程" else "展开思考过程", style = MaterialTheme.typography.labelMedium)
                        }
                        if (expanded) {
                            SelectionContainer { Text(part.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                is ChatPart.Tool -> ToolPartCard(
                    messageId = message.id,
                    tool = part,
                    sessionFiles = sessionFiles,
                    onOpenTasks = onOpenTasks,
                    onApprove = { approved, reason ->
                        if (approved) storageGate { manager.approveTool(message.id, part.toolCallId, true, reason) }
                        else manager.approveTool(message.id, part.toolCallId, false, reason)
                    },
                    onAnswer = { answer -> manager.answerTool(message.id, part.toolCallId, answer) }
                )
            }
        }
        if (message.textContent.isNotBlank()) {
            val clipboard = LocalClipboardManager.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 4.dp)
            ) {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(message.textContent))
                        Toast.makeText(context, "已复制回复", Toast.LENGTH_SHORT).show()
                    },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) {
                    Text("复制回复", style = MaterialTheme.typography.labelSmall)
                }
                message.usage?.let { u ->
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
}

@Composable
private fun ToolPartCard(
    messageId: String,
    tool: ChatPart.Tool,
    sessionFiles: List<SessionFileEntry>,
    onOpenTasks: () -> Unit,
    onApprove: (Boolean, String) -> Unit,
    onAnswer: (String) -> Unit
) {
    val context = LocalContext.current
    val title = when (tool.toolName) {
        "inspect_files" -> "识别文件格式"
        "get_preset_schema" -> "查询预设参数"
        "search_presets" -> "搜索转换功能"
        "unit_convert" -> "单位换算"
        "convert_base" -> "进制换算"
        "convert_timestamp" -> "时间戳换算"
        "validate_plan" -> "转换方案预检"
        "submit_conversion_jobs" -> "提交转换任务"
        "await_tasks" -> "等待转换结果"
        "ask_user" -> "向你确认"
        else -> tool.toolName
    }
    val isPending = !tool.isSettled && (tool.approvalState == ApprovalState.PENDING || (tool.toolName == "ask_user" && tool.approvalState != ApprovalState.ANSWERED && tool.approvalState != ApprovalState.DENIED))
    val statusLabel = when {
        tool.isSettled -> when {
            tool.state == com.yule.morph.agent.core.ToolExecState.ERROR -> "未执行/出错"
            tool.outputJson?.contains("\"USER_DENIED\"") == true -> "已拒绝"
            else -> "已完成"
        }
        isPending -> "待你处理"
        tool.state == com.yule.morph.agent.core.ToolExecState.RUNNING -> "执行中"
        else -> "待执行"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
            .padding(14.dp),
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

        if (tool.taskIds.isNotEmpty()) {
            AgentTaskProgressList(taskIds = tool.taskIds, onOpenTasks = onOpenTasks)
        }
    }
}

@Composable
private fun ConversionApprovalContent(
    argumentsJson: String,
    sessionFiles: List<SessionFileEntry>,
    onApprove: () -> Unit,
    onDenyReason: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
        if (!summaryText.isNullOrBlank()) {
            Text(summaryText.orEmpty(), style = MaterialTheme.typography.bodyMedium)
        }
        if (errors.isNotEmpty()) {
            Text("预检发现问题：\n" + errors.take(5).joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            enabled = !validating && errors.isEmpty(),
            onClick = { onApprove() }
        ) { Text("确认并执行") }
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
                            onClick = {
                                selectedMulti = selectedMulti + (q.id to if (checked) cur - opt else cur + opt)
                            },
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
        Spacer(Modifier.height(6.dp))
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
    val tasks = remember(allTasks, taskIds) {
        taskIds.mapNotNull { id -> allTasks.firstOrNull { it.id == id } }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceBright)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            if (!FileActions.openOutput(context, task)) {
                                Toast.makeText(context, "未找到能打开该文件的 App", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("打开") }
                        FilledTonalButton(onClick = {
                            if (!FileActions.shareOutput(context, task)) {
                                Toast.makeText(context, "分享失败", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("分享") }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        }
        TextButton(onClick = onOpenTasks) {
            Text("去「任务」页查看全部")
        }
    }
}
