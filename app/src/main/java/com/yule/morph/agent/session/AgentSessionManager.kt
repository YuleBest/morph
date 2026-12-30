package com.yule.morph.agent.session

import android.content.Context
import com.yule.morph.agent.core.AgentLoop
import com.yule.morph.agent.core.AgentLoopConfig
import com.yule.morph.agent.core.AgentLoopEvent
import com.yule.morph.agent.core.AgentModelConfig
import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.core.AgentRunStatus
import com.yule.morph.agent.core.AgentSystemPrompt
import com.yule.morph.agent.core.ApprovalState
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.core.ToolExecState
import com.yule.morph.agent.core.isAwaitingUserAction
import com.yule.morph.agent.data.AiSettingsRepository
import com.yule.morph.agent.net.OkHttpHttpTransport
import com.yule.morph.agent.provider.AgentModelRetry
import com.yule.morph.agent.provider.OpenAiCompatibleProvider
import com.yule.morph.agent.provider.ProviderException
import com.yule.morph.agent.provider.ProviderUrls
import com.yule.morph.agent.service.AgentRunForegroundService
import com.yule.morph.agent.tools.AndroidAgentToolEnv
import com.yule.morph.agent.tools.applyDeliveryRenames
import com.yule.morph.agent.tools.createMorphAgentTools
import com.yule.morph.job.InputFileInfo
import java.io.File
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class StoredSessionFile(val fileId: String, val input: InputFileInfo)

@Serializable
data class AgentSessionData(
    val id: String,
    val title: String = "新对话",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val files: List<StoredSessionFile> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val nextFileIndex: Int = 1,
    val promptTokens: Long = 0L,
    val completionTokens: Long = 0L
)

data class SessionSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messageCount: Int
)

data class RecalledTurn(
    val text: String,
    val attachments: List<InputFileInfo>
)

data class SessionUiState(
    val data: AgentSessionData = AgentSessionData(id = "placeholder"),
    val draftParts: List<ChatPart> = emptyList(),
    val isRunning: Boolean = false,
    val statusText: String? = null,
    val awaitingUser: Boolean = false
)

class AgentSessionManager private constructor(private val appContext: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sessionsDir: File by lazy { File(appContext.filesDir, "agent_sessions").apply { mkdirs() } }
    private val prefs = appContext.getSharedPreferences("morph_agent_sessions", Context.MODE_PRIVATE)

    private val runtimes = LinkedHashMap<String, Runtime>()
    private val lock = Any()
    private val tempCleanupMutex = kotlinx.coroutines.sync.Mutex()

    private val _activeSessionId = MutableStateFlow("")
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    private val _activeUiState = MutableStateFlow(SessionUiState())
    val activeUiState: StateFlow<SessionUiState> = _activeUiState.asStateFlow()

    private val _sessionSummaries = MutableStateFlow<List<SessionSummary>>(emptyList())
    val sessionSummaries: StateFlow<List<SessionSummary>> = _sessionSummaries.asStateFlow()

    private class Runtime(val initial: AgentSessionData) {
        @Volatile
        var data: AgentSessionData = initial
        val state = MutableStateFlow(SessionUiState(data = initial))
        val ioMutex = Mutex()
        val inbox = ArrayDeque<String>()
        var controller: AgentRunController? = null
        var job: Job? = null
        val usageSeenIds = mutableSetOf<String>()
    }

    init {
        val files = sessionsDir.listFiles { f -> f.isFile && f.extension == "json" }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        var loadedAny = false
        files.forEach { f ->
            val parsed = runCatching { json.decodeFromString(AgentSessionData.serializer(), f.readText(Charsets.UTF_8)) }.getOrNull()
            if (parsed != null) {
                val (recovered, changed) = AgentLoop.recoverInterruptedToolParts(parsed.messages)
                val clean = parsed.copy(messages = recovered)
                runtimes[clean.id] = Runtime(clean)
                if (changed) writeFileSync(clean)
                loadedAny = true
            }
        }
        if (!loadedAny) {
            val fresh = AgentSessionData(id = newId())
            runtimes[fresh.id] = Runtime(fresh)
        }
        val lastId = prefs.getString("active_session_id", null)
        _activeSessionId.value = if (lastId != null && runtimes.containsKey(lastId)) lastId else runtimes.values.first().data.id
        refreshActiveFlows()
        refreshSummaries()
        val initialRt = currentRuntime()
        scope.launch { runAutoTempCleanupIfNeeded(initialRt) }
    }

    private fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "").take(20)

    private fun currentRuntime(): Runtime = synchronized(lock) {
        runtimes[_activeSessionId.value] ?: runtimes.values.first()
    }

    private fun refreshActiveFlows() {
        val rt = currentRuntime()
        _activeSessionId.value = rt.data.id
        _activeUiState.value = rt.state.value
    }

    private fun refreshSummaries() {
        val list = synchronized(lock) {
            runtimes.values.map { rt ->
                SessionSummary(
                    id = rt.data.id,
                    title = rt.data.title,
                    updatedAt = rt.data.updatedAt,
                    messageCount = rt.data.messages.count { !it.isInternal }
                )
            }.sortedByDescending { it.updatedAt }
        }
        _sessionSummaries.value = list
    }

    private fun fileFor(id: String): File = File(sessionsDir, "$id.json")

    private fun writeFileSync(data: AgentSessionData) {
        runCatching {
            val target = fileFor(data.id)
            val tmp = File(sessionsDir, "${data.id}.tmp")
            tmp.writeText(json.encodeToString(AgentSessionData.serializer(), data), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private suspend fun persist(rt: Runtime) {
        rt.ioMutex.withLock {
            val snapshotToWrite = withContext(Dispatchers.IO) {
                var snapshot = rt.data.copy(updatedAt = System.currentTimeMillis())
                if (snapshot.title == "新对话") {
                    val firstUser = snapshot.messages.firstOrNull { it.role == MessageRole.USER && !it.isInternal }
                    val t = firstUser?.textContent?.trim()?.replace('\n', ' ')?.take(18).orEmpty()
                    if (t.isNotBlank()) snapshot = snapshot.copy(title = t)
                }
                snapshot
            }
            rt.data = snapshotToWrite
            rt.state.update { it.copy(data = snapshotToWrite, awaitingUser = snapshotToWrite.messages.lastOrNull()?.isAwaitingUserAction() == true && !it.isRunning) }
            withContext(Dispatchers.IO) { writeFileSync(snapshotToWrite) }
            if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
            refreshSummaries()
        }
    }

    /** Sends a user turn, or queues steering text into inbox if the agent is currently running. */
    fun sendUserMessage(rawText: String, attachments: List<InputFileInfo>): String? {
        val text = rawText.trim()
        if (text.isEmpty() && attachments.isEmpty()) return "请先输入需求或选择附件文件"
        if (!AiSettingsRepository.isConfigured()) {
            return "请先配置 API Key、模型名称和接口地址后再使用 Morph Agent"
        }
        ProviderUrls.validateByokUrl(AiSettingsRepository.baseUrl.value)?.let { return it }

        val rt = currentRuntime()
        synchronized(rt.inbox) {
            if (rt.job?.isActive == true || rt.state.value.isRunning) {
                val addedFiles = registerFiles(rt, attachments)
                val extraLines = if (addedFiles.isNotEmpty()) {
                    "\n[用户补充附件]\n" + addedFiles.joinToString("\n") { "- ${it.fileId}：${it.input.displayName}" }
                } else ""
                rt.inbox.addLast((text.ifBlank { "请结合我刚补充的附件继续处理" }) + extraLines)
                rt.state.update { it.copy(statusText = "已收到补充消息，当前步骤结束后发给 AI") }
                if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
                refreshSummaries()
                scope.launch { persist(rt) }
                return null
            }
        }

        if (rt.data.messages.lastOrNull()?.isAwaitingUserAction() == true) {
            return "请先处理上方待确认或待回答的卡片（也可以点击「全部拒绝」跳过）"
        }

        val addedFiles = registerFiles(rt, attachments)
        val lastTurnCreatedAt = rt.data.messages.lastOrNull { !it.isInternal }?.createdAt
        val gapNote = com.yule.morph.agent.core.ContextTimeNote.computeGapNote(
            previousCreatedAtMs = lastTurnCreatedAt,
            nowMs = System.currentTimeMillis()
        )
        val userMsg = ChatMessage(
            role = MessageRole.USER,
            parts = listOf(ChatPart.Text(text.ifBlank { "请处理我附加的这些文件" })),
            attachedFileIds = addedFiles.map { it.fileId },
            contextNote = gapNote
        )
        rt.data = rt.data.copy(messages = rt.data.messages + userMsg)
        rt.state.update { it.copy(data = rt.data) }
        refreshActiveFlows()
        refreshSummaries()
        scope.launch { persist(rt) }
        launchRun(rt)
        return null
    }

    /** Removes the trailing assistant turn after the latest user message and asks the model to answer again. */
    fun regenerateLastAnswer(): Boolean {
        val rt = currentRuntime()
        if (rt.job?.isActive == true || rt.state.value.isRunning) return false
        val messages = rt.data.messages
        val lastUserIdx = messages.indexOfLast { it.role == MessageRole.USER && !it.isInternal }
        if (lastUserIdx < 0) return false
        if (lastUserIdx == messages.lastIndex) return false
        if (messages[lastUserIdx].isAwaitingUserAction()) return false
        val kept = messages.subList(0, lastUserIdx + 1).toList()
        rt.data = rt.data.copy(messages = kept)
        rt.state.update { it.copy(data = rt.data, draftParts = emptyList(), statusText = null, awaitingUser = false) }
        if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
        refreshSummaries()
        scope.launch { persist(rt) }
        launchRun(rt)
        return true
    }

    /** Removes the latest user turn (and any answer after it) and returns its input for restoring to the composer. */
    fun undoLastTurn(): RecalledTurn? {
        val rt = currentRuntime()
        if (rt.job?.isActive == true || rt.state.value.isRunning) return null
        val messages = rt.data.messages
        val lastUserIdx = messages.indexOfLast { it.role == MessageRole.USER && !it.isInternal }
        if (lastUserIdx < 0) return null
        val userMsg = messages[lastUserIdx]
        val kept = messages.subList(0, lastUserIdx).toList()
        val attachments = userMsg.attachedFileIds.mapNotNull { id ->
            rt.data.files.firstOrNull { it.fileId == id }?.input
        }
        val text = userMsg.textContent.let { t ->
            if (t == "请处理我附加的这些文件" && attachments.isNotEmpty()) "" else t
        }
        rt.data = rt.data.copy(messages = kept)
        rt.state.update { it.copy(data = rt.data, draftParts = emptyList(), statusText = null, awaitingUser = false) }
        if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
        refreshSummaries()
        scope.launch { persist(rt) }
        return RecalledTurn(text, attachments)
    }

    private fun registerFiles(rt: Runtime, attachments: List<InputFileInfo>): List<StoredSessionFile> {
        if (attachments.isEmpty()) return emptyList()
        var idx = rt.data.nextFileIndex
        val newEntries = mutableListOf<StoredSessionFile>()
        val result = attachments.distinctBy { it.uri }.map { input ->
            val existing = rt.data.files.firstOrNull { it.input.uri == input.uri }
            if (existing != null) existing else {
                val entry = StoredSessionFile("f${idx++}", input)
                newEntries.add(entry)
                entry
            }
        }
        if (newEntries.isNotEmpty()) {
            rt.data = rt.data.copy(files = rt.data.files + newEntries, nextFileIndex = idx)
        }
        return result
    }

    private fun updateMessagePart(rt: Runtime, messageId: String, updated: ChatPart.Tool) {
        val newMessages = rt.data.messages.map { m ->
            if (m.id == messageId) m.withToolPartUpdated(updated) else m
        }
        rt.data = rt.data.copy(messages = newMessages)
        rt.state.update { it.copy(data = rt.data) }
        if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
    }

    fun approveTool(messageId: String, toolCallId: String, approved: Boolean, reason: String = "") {
        val rt = currentRuntime()
        val msg = rt.data.messages.firstOrNull { it.id == messageId } ?: return
        val part = msg.toolParts.firstOrNull { it.toolCallId == toolCallId } ?: return
        if (part.isSettled || part.approvalState != ApprovalState.PENDING) return
        val updated = part.copy(
            approvalState = if (approved) ApprovalState.APPROVED else ApprovalState.DENIED,
            summary = if (!approved) reason.trim().ifBlank { "用户取消了该操作" } else part.summary
        )
        updateMessagePart(rt, messageId, updated)
        scope.launch { persist(rt) }
        val latestMsg = rt.data.messages.first { it.id == messageId }
        if (!latestMsg.isAwaitingUserAction()) launchRun(rt)
    }

    fun answerTool(messageId: String, toolCallId: String, answer: String) {
        if (answer.isBlank()) return
        val rt = currentRuntime()
        val msg = rt.data.messages.firstOrNull { it.id == messageId } ?: return
        val part = msg.toolParts.firstOrNull { it.toolCallId == toolCallId } ?: return
        if (part.isSettled || part.approvalState == ApprovalState.ANSWERED) return
        val updated = part.copy(approvalState = ApprovalState.ANSWERED, summary = answer.trim())
        updateMessagePart(rt, messageId, updated)
        scope.launch { persist(rt) }
        val latestMsg = rt.data.messages.first { it.id == messageId }
        if (!latestMsg.isAwaitingUserAction()) launchRun(rt)
    }

    fun denyAllPending(reason: String = "用户取消了当前待确认的操作") {
        val rt = currentRuntime()
        val newMessages = rt.data.messages.map { msg ->
            if (msg.toolParts.none { !it.isSettled && it.approvalState == ApprovalState.PENDING }) msg
            else msg.copy(
                parts = msg.parts.map { p ->
                    if (p is ChatPart.Tool && !p.isSettled && p.approvalState == ApprovalState.PENDING) {
                        p.copy(approvalState = ApprovalState.DENIED, summary = reason)
                    } else p
                }
            )
        }
        rt.data = rt.data.copy(messages = newMessages)
        rt.state.update { it.copy(data = rt.data) }
        refreshActiveFlows()
        scope.launch { persist(rt) }
        val last = rt.data.messages.lastOrNull()
        if (last != null && !last.isAwaitingUserAction()) launchRun(rt)
    }

    fun stopCurrentRun() {
        val rt = currentRuntime()
        rt.controller?.cancel()
        rt.job?.cancel()
        rt.state.update {
            it.copy(isRunning = false, statusText = null, draftParts = emptyList(), awaitingUser = rt.data.messages.lastOrNull()?.isAwaitingUserAction() == true)
        }
        refreshActiveFlows()
    }

    private fun launchRun(rt: Runtime) {
        if (rt.job?.isActive == true) return
        val apiKey = AiSettingsRepository.apiKey()
        if (apiKey.isNullOrBlank()) {
            rt.state.update { it.copy(statusText = "请先在 AI 设置中填写 API Key") }
            refreshActiveFlows()
            return
        }

        val controller = AgentRunController()
        rt.controller = controller
        rt.state.update { it.copy(isRunning = true, statusText = "正在思考…", awaitingUser = false, draftParts = emptyList()) }
        refreshActiveFlows()
        AgentRunForegroundService.acquire(appContext)

        rt.job = scope.launch {
            val profile = AiSettingsRepository.activeProfile()
            val toolList = createMorphAgentTools(autoApproveProvider = { AiSettingsRepository.autoExecuteJobs.value })
            val outputBudget = profile.maxOutputTokens.takeIf { it > 0 }
            val contextTokens = profile.contextWindow
            val maxHistoryChars = if (contextTokens > 0) {
                val inputBudgetTokens = (contextTokens - (outputBudget ?: 0)).coerceAtLeast(4096)
                (inputBudgetTokens.toLong() * 2L).coerceIn(40_000L, 2_000_000L).toInt()
            } else {
                160_000
            }
            val loop = AgentLoop(
                provider = OpenAiCompatibleProvider(OkHttpHttpTransport()),
                tools = toolList,
                env = AndroidAgentToolEnv(appContext) {
                    rt.data.files.map { SessionFileEntry(it.fileId, it.input) }
                },
                modelConfig = AgentModelConfig(
                    baseUrl = profile.baseUrl.trim(),
                    apiKey = apiKey,
                    model = profile.model.trim(),
                    maxTokens = outputBudget,
                    reasoningEffort = profile.reasoningEffort.trim().takeIf { it.isNotEmpty() && it != "default" }
                ),
                config = AgentLoopConfig(maxSteps = AiSettingsRepository.maxSteps.value, maxHistoryChars = maxHistoryChars),
                retry = AgentModelRetry(),
                systemPromptProvider = { tools -> AgentSystemPrompt.build(tools, AiSettingsRepository.customSystemPrompt.value) },
                toolPermissionProvider = { name -> AiSettingsRepository.permissionFor(name) },
                hiddenToolsProvider = { if (AiSettingsRepository.networkToolsVisible.value) emptySet() else com.yule.morph.agent.core.NETWORK_TOOL_NAMES },
                networkToolDisabledProvider = { AiSettingsRepository.networkDisabled.value },
                fileLineResolver = { fileId ->
                    rt.data.files.firstOrNull { it.fileId == fileId }?.let {
                        "- $fileId：${it.input.displayName}（${it.input.extension.uppercase()}）"
                    } ?: "- $fileId（未知文件）"
                },
                pendingInbox = {
                    synchronized(rt.inbox) {
                        val items = rt.inbox.toList()
                        rt.inbox.clear()
                        items
                    }
                }
            )

            try {
                val outcome = loop.run(
                    initialMessages = rt.data.messages,
                    runController = controller,
                    onMessagesCheckpoint = { rawMsgs ->
                        val msgs = applyDeliveryRenames(rawMsgs)
                        rt.data = rt.data.copy(messages = msgs)
                        rt.state.update { it.copy(data = rt.data) }
                        if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
                        persist(rt)
                    },
                    onEvent = { ev ->
                        when (ev) {
                            is AgentLoopEvent.DraftUpdated -> {
                                rt.state.update { it.copy(draftParts = ev.parts) }
                                if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
                            }
                            AgentLoopEvent.DraftCleared -> {
                                rt.state.update { it.copy(draftParts = emptyList()) }
                                if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
                            }
                            is AgentLoopEvent.StatusChanged -> {
                                rt.state.update { it.copy(statusText = ev.statusText) }
                                if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
                            }
                            is AgentLoopEvent.AssistantCommitted -> {
                                val u = ev.message.usage
                                if (u != null && rt.usageSeenIds.add(ev.message.id)) {
                                    rt.data = rt.data.copy(
                                        promptTokens = rt.data.promptTokens + u.promptTokens,
                                        completionTokens = rt.data.completionTokens + u.completionTokens
                                    )
                                }
                            }
                            is AgentLoopEvent.ToolUpdated -> {
                                // Checkpoints also carry these updates; state flow refreshed from checkpoint.
                            }
                        }
                    }
                )
                withContext(NonCancellable) {
                    rt.data = rt.data.copy(messages = applyDeliveryRenames(outcome.messages))
                    when (outcome.status) {
                        AgentRunStatus.FAILED -> {
                            val err = outcome.errorMessage ?: "模型调用失败，请稍后重试"
                            rt.data = rt.data.copy(
                                messages = rt.data.messages + ChatMessage(
                                    role = MessageRole.ASSISTANT,
                                    parts = listOf(ChatPart.Text("⚠️ $err"))
                                )
                            )
                        }
                        else -> Unit
                    }
                    rt.state.update {
                        it.copy(
                            data = rt.data,
                            draftParts = emptyList(),
                            isRunning = false,
                            statusText = null,
                            awaitingUser = outcome.status == AgentRunStatus.AWAITING_USER
                        )
                    }
                    persist(rt)
                    refreshActiveFlows()
                    refreshSummaries()
                }
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    val (recoveredMessages, _) = markUnsettledInterrupted(rt.data.messages)
                    rt.data = rt.data.copy(messages = recoveredMessages)
                    rt.state.update { it.copy(data = rt.data, isRunning = false, draftParts = emptyList(), statusText = null) }
                    persist(rt)
                    refreshActiveFlows()
                    refreshSummaries()
                }
            } catch (e: Throwable) {
                withContext(NonCancellable) {
                    val (cleanMessages, _) = markUnsettledInterrupted(rt.data.messages)
                    val msg = when (e) {
                        is ProviderException -> e.message
                        else -> "AI 运行中断：${e.message ?: e.javaClass.simpleName}"
                    }
                    rt.data = rt.data.copy(
                        messages = cleanMessages + ChatMessage(
                            role = MessageRole.ASSISTANT,
                            parts = listOf(ChatPart.Text("⚠️ $msg"))
                        )
                    )
                    rt.state.update { it.copy(data = rt.data, isRunning = false, draftParts = emptyList(), statusText = null) }
                    persist(rt)
                    refreshActiveFlows()
                    refreshSummaries()
                }
            } finally {
                withContext(NonCancellable) {
                    rt.state.update { it.copy(isRunning = false, draftParts = emptyList()) }
                    if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
                    rt.controller = null
                    AgentRunForegroundService.release(appContext)
                }
            }
            scope.launch { runAutoTempCleanupIfNeeded(rt) }
        }
    }

    // ---------------------------------------------------------------------
    // Temporary file management (session refs vs physical App-owned files)
    // ---------------------------------------------------------------------

    private data class CandidatePair(
        val candidate: com.yule.morph.agent.core.TempCandidate,
        val taskIds: Set<String>,
        val isTaskOutput: Boolean,
        val canPhysicalDelete: Boolean
    )

    private suspend fun updateSessionDataLocked(rt: Runtime, transform: (AgentSessionData) -> AgentSessionData) {
        rt.ioMutex.withLock {
            val next = transform(rt.data)
            rt.data = next.copy(updatedAt = System.currentTimeMillis())
            rt.state.update { it.copy(data = rt.data, awaitingUser = next.messages.lastOrNull()?.isAwaitingUserAction() == true && !it.isRunning) }
            writeFileSync(rt.data)
            if (rt.data.id == _activeSessionId.value) _activeUiState.value = rt.state.value
        }
        refreshSummaries()
    }

    private fun isAppPrivateFileUri(uriStr: String): Boolean {
        val u = runCatching { android.net.Uri.parse(uriStr) }.getOrNull() ?: return false
        if (u.scheme != "file") return false
        val path = u.path ?: return false
        return path.startsWith(appContext.filesDir.absolutePath) || path.startsWith(appContext.cacheDir.absolutePath)
    }

    private suspend fun queryTempFileSize(uriStr: String, fallback: Long): Long = withContext(Dispatchers.IO) {
        val u = runCatching { android.net.Uri.parse(uriStr) }.getOrNull() ?: return@withContext fallback.coerceAtLeast(0L)
        when (u.scheme) {
            "content" -> {
                runCatching {
                    appContext.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
                    }
                }.getOrNull()?.takeIf { it >= 0 } ?: fallback.coerceAtLeast(0L)
            }
            "file" -> runCatching { java.io.File(u.path ?: "").length() }.getOrDefault(fallback.coerceAtLeast(0L)).coerceAtLeast(0L)
            else -> fallback.coerceAtLeast(0L)
        }
    }

    /** Deletes physical file only if it belongs to App/private cache or MediaStore/task outputs. Returns freed bytes (0 if failed). */
    private suspend fun deletePhysicalFileSafe(uriStr: String): Long = withContext(Dispatchers.IO) {
        val u = runCatching { android.net.Uri.parse(uriStr) }.getOrNull() ?: return@withContext 0L
        try {
            when (u.scheme) {
                "file" -> {
                    val f = java.io.File(u.path ?: return@withContext 0L)
                    if (!f.isFile) return@withContext 0L
                    val len = f.length()
                    if (f.delete()) len else 0L
                }
                "content" -> {
                    val sizeBefore = queryTempFileSize(uriStr, -1L)
                    val deleted = runCatching {
                        if (android.provider.DocumentsContract.isDocumentUri(appContext, u)) {
                            android.provider.DocumentsContract.deleteDocument(appContext.contentResolver, u)
                        } else {
                            appContext.contentResolver.delete(u, null, null) > 0
                        }
                    }.getOrDefault(false)
                    if (deleted) sizeBefore.coerceAtLeast(0L) else 0L
                }
                else -> 0L
            }
        } catch (e: Exception) {
            0L
        }
    }

    private suspend fun collectSessionCandidates(rt: Runtime): List<CandidatePair> {
        val sessionMap = linkedMapOf<String, CandidatePair>()
        for (sf in rt.data.files) {
            val sz = queryTempFileSize(sf.input.uri, sf.input.sizeBytes)
            val physical = isAppPrivateFileUri(sf.input.uri)
            sessionMap[sf.input.uri] = CandidatePair(
                com.yule.morph.agent.core.TempCandidate(sf.input.uri, sf.input.displayName, sz, fileId = sf.fileId),
                emptySet(),
                isTaskOutput = false,
                canPhysicalDelete = physical
            )
        }

        // Find all tasks referenced anywhere in this session's tool messages (or deliver_files args).
        val referencedTaskIds = mutableSetOf<String>()
        val allTasks = com.yule.morph.job.TaskQueueRepository.tasks.value
        for (m in rt.data.messages) {
            for (tp in m.toolParts) {
                if (tp.taskIds.isNotEmpty()) referencedTaskIds.addAll(tp.taskIds)
                val args = tp.argumentsJson
                val out = tp.outputJson.orEmpty()
                for (t in allTasks) {
                    if (t.id in referencedTaskIds) continue
                    if (t.id.isNotEmpty() && (args.contains(t.id) || out.contains(t.id))) referencedTaskIds.add(t.id)
                }
            }
        }

        val outputMap = linkedMapOf<String, CandidatePair>()
        for (task in allTasks) {
            if (task.id !in referencedTaskIds || task.isActive) continue
            val entries = runCatching { com.yule.morph.job.OutputFileHelper.taskOutputEntries(task) }.getOrDefault(emptyList())
            for (e in entries) {
                val sz = queryTempFileSize(e.uri, e.sizeBytes)
                val existing = outputMap[e.uri]
                val mergedTasks = (existing?.taskIds ?: emptySet()) + task.id
                outputMap[e.uri] = CandidatePair(
                    com.yule.morph.agent.core.TempCandidate(e.uri, e.name, sz, fileId = null, taskId = task.id),
                    mergedTasks,
                    isTaskOutput = true,
                    canPhysicalDelete = true
                )
            }
        }

        // Merge by uri: prefer carrying session fileId so session ref cleanup also removes it, and union taskIds.
        val merged = linkedMapOf<String, CandidatePair>()
        for (p in sessionMap.values + outputMap.values) {
            val key = p.candidate.uri
            val prev = merged[key]
            if (prev == null) {
                merged[key] = p
            } else {
                merged[key] = prev.copy(
                    candidate = prev.candidate.copy(
                        sizeBytes = maxOf(prev.candidate.sizeBytes, p.candidate.sizeBytes),
                        fileId = prev.candidate.fileId ?: p.candidate.fileId,
                        taskId = prev.candidate.taskId ?: p.candidate.taskId
                    ),
                    taskIds = prev.taskIds + p.taskIds,
                    canPhysicalDelete = prev.canPhysicalDelete || p.canPhysicalDelete
                )
            }
        }
        return merged.values.toList()
    }

    private fun expandedProtectedUris(rt: Runtime, candidates: List<CandidatePair>, prot: com.yule.morph.agent.core.DeliveredProtection): Set<String> {
        val out = prot.uris.toMutableSet()
        for (c in candidates) {
            val taskProtected = c.taskIds.any { it in prot.taskIds } || (c.candidate.taskId != null && c.candidate.taskId in prot.taskIds)
            val fileProtected = c.candidate.fileId != null && c.candidate.fileId in prot.fileIds
            if (taskProtected || fileProtected) out.add(c.candidate.uri)
        }
        return out
    }

    private suspend fun buildProtectedUriUniverse(targetRts: List<Runtime>, allRts: List<Runtime>, keepNonTargetSessionUris: Boolean): Set<String> {
        val set = mutableSetOf<String>()
        val targetIds = targetRts.map { it.data.id }.toSet()
        for (rt in allRts) {
            val cands = collectSessionCandidates(rt)
            val prot = com.yule.morph.agent.core.TempFilePolicy.computeDeliveredProtection(rt.data.messages)
            set.addAll(expandedProtectedUris(rt, cands, prot))
            if (keepNonTargetSessionUris && rt.data.id !in targetIds) {
                rt.data.files.forEach { set.add(it.input.uri) }
            }
        }
        return set
    }

    suspend fun inspectTempFiles(allSessions: Boolean): TempFilesOverview = withContext(Dispatchers.IO) {
        val allRts = synchronized(lock) { runtimes.values.toList() }
        val targetRts = if (allSessions) allRts else allRts.filter { it.data.id == _activeSessionId.value }.ifEmpty { listOf(currentRuntime()) }
        val keepPhysicalUris = buildProtectedUriUniverse(targetRts, allRts, keepNonTargetSessionUris = true)

        val allItems = mutableListOf<TempFileItemView>()
        var totalBytes = 0L
        var cleanableBytes = 0L
        var cleanableCount = 0
        var protectedCount = 0
        var protectedBytes = 0L
        val physicalUrisToCount = linkedSetOf<String>()
        var physicalCleanableBytes = 0L

        for (rt in targetRts) {
            val cands = collectSessionCandidates(rt)
            val prot = com.yule.morph.agent.core.TempFilePolicy.computeDeliveredProtection(rt.data.messages)
            val protUris = expandedProtectedUris(rt, cands, prot)
            for (cp in cands) {
                val c = cp.candidate
                val isProtected = c.uri in protUris
                val canPhys = cp.canPhysicalDelete && c.uri !in keepPhysicalUris
                val tag = when {
                    isProtected -> "已交付保护"
                    canPhys -> "未交付产物/临时文件（物理删除）"
                    else -> "仅解除会话引用（保留原件）"
                }
                totalBytes += c.sizeBytes.coerceAtLeast(0L)
                if (isProtected) {
                    protectedCount++
                    protectedBytes += c.sizeBytes.coerceAtLeast(0L)
                } else {
                    cleanableCount++
                    cleanableBytes += c.sizeBytes.coerceAtLeast(0L)
                    if (canPhys) physicalUrisToCount.add(c.uri)
                }
                allItems.add(
                    TempFileItemView(
                        uri = c.uri,
                        name = c.displayName.ifBlank { "文件" },
                        sizeBytes = c.sizeBytes,
                        cleanable = !isProtected,
                        protectedFile = isProtected,
                        physicalDelete = canPhys,
                        tagLabel = tag
                    )
                )
            }
        }
        for (u in physicalUrisToCount) {
            // Sum size once per physical uri (find matching view size)
            val size = allItems.firstOrNull { it.uri == u }?.sizeBytes ?: 0L
            physicalCleanableBytes += size.coerceAtLeast(0L)
        }
        val sortedItems = allItems.sortedWith(compareByDescending<TempFileItemView> { it.cleanable }.thenByDescending { it.sizeBytes })
        TempFilesOverview(
            totalBytes = totalBytes,
            totalCount = allItems.size,
            cleanableBytes = cleanableBytes,
            cleanableCount = cleanableCount,
            protectedCount = protectedCount,
            protectedBytes = protectedBytes,
            physicalCleanableBytes = physicalCleanableBytes,
            items = sortedItems
        )
    }

    suspend fun cleanTempFilesManual(allSessions: Boolean): TempCleanupResult = withContext(Dispatchers.IO) {
        tempCleanupMutex.withLock {
            val allRts = synchronized(lock) { runtimes.values.toList() }
            val targetRts = if (allSessions) allRts else allRts.filter { it.data.id == _activeSessionId.value }.ifEmpty { listOf(currentRuntime()) }
            val keepPhysicalUris = buildProtectedUriUniverse(targetRts, allRts, keepNonTargetSessionUris = true)

            var removedRefs = 0
            val physicalUrisToDelete = linkedSetOf<String>()

            for (rt in targetRts) {
                val cands = collectSessionCandidates(rt)
                val prot = com.yule.morph.agent.core.TempFilePolicy.computeDeliveredProtection(rt.data.messages)
                val protUris = expandedProtectedUris(rt, cands, prot)
                for (cp in cands) {
                    val c = cp.candidate
                    if (c.uri in protUris) continue
                    if (cp.canPhysicalDelete && c.uri !in keepPhysicalUris) physicalUrisToDelete.add(c.uri)
                }
                val removeFileIds = cands.filter { cp -> !cp.isTaskOutput && cp.candidate.uri !in protUris }
                    .mapNotNull { it.candidate.fileId }.toSet()
                if (removeFileIds.isNotEmpty()) {
                    removedRefs += rt.data.files.count { it.fileId in removeFileIds }
                    updateSessionDataLocked(rt) { data ->
                        data.copy(
                            files = data.files.filterNot { it.fileId in removeFileIds },
                            messages = data.messages.map { m ->
                                if (m.attachedFileIds.any { it in removeFileIds }) m.copy(attachedFileIds = m.attachedFileIds.filterNot { it in removeFileIds }) else m
                            }
                        )
                    }
                }
            }

            var deletedPhysical = 0
            var freedBytes = 0L
            for (uri in physicalUrisToDelete) {
                val freed = deletePhysicalFileSafe(uri)
                if (freed > 0L) {
                    deletedPhysical++
                    freedBytes += freed
                }
            }
            refreshActiveFlows()
            refreshSummaries()
            TempCleanupResult(removedSessionRefs = removedRefs, deletedPhysicalFiles = deletedPhysical, freedBytes = freedBytes)
        }
    }

    private suspend fun runAutoTempCleanupIfNeeded(rt: Runtime) {
        if (!AiSettingsRepository.tempAutoCleanupEnabled.value) return
        if (rt.state.value.isRunning) return
        val turns = com.yule.morph.agent.core.TempFilePolicy.clampIdleTurns(AiSettingsRepository.tempAutoCleanupTurns.value)
        tempCleanupMutex.withLock {
            if (rt.state.value.isRunning) return@withLock
            val allRts = synchronized(lock) { runtimes.values.toList() }
            val keepPhysicalUris = buildProtectedUriUniverse(listOf(rt), allRts, keepNonTargetSessionUris = true)
            val cands = collectSessionCandidates(rt)
            val protection = com.yule.morph.agent.core.TempFilePolicy.computeDeliveredProtection(rt.data.messages)
            val cleanCandidates = com.yule.morph.agent.core.TempFilePolicy.selectAutoCleanup(
                cands.map { it.candidate },
                rt.data.messages,
                turns
            )
            if (cleanCandidates.isEmpty()) return@withLock

            val protUris = expandedProtectedUris(rt, cands, protection)
            val cleanFileIds = cleanCandidates.mapNotNull { c ->
                c.fileId?.takeIf { rt.data.files.any { f -> f.fileId == c.fileId } && c.uri !in protUris }
            }.toSet()

            if (cleanFileIds.isNotEmpty()) {
                updateSessionDataLocked(rt) { data ->
                    data.copy(
                        files = data.files.filterNot { it.fileId in cleanFileIds },
                        messages = data.messages.map { m ->
                            if (m.attachedFileIds.any { it in cleanFileIds }) m.copy(attachedFileIds = m.attachedFileIds.filterNot { it in cleanFileIds }) else m
                        }
                    )
                }
            }
            val physicalUris = cleanCandidates.filter { c ->
                val pair = cands.firstOrNull { it.candidate.uri == c.uri }
                pair != null && pair.canPhysicalDelete && c.uri !in keepPhysicalUris
            }.map { it.uri }.distinct()
            for (uri in physicalUris) {
                deletePhysicalFileSafe(uri)
            }
        }
    }

    private fun markUnsettledInterrupted(messages: List<ChatMessage>): Pair<List<ChatMessage>, Boolean> {
        var changed = false
        val updated = messages.map { msg ->
            if (msg.toolParts.none { !it.isSettled }) msg
            else {
                changed = true
                msg.copy(
                    parts = msg.parts.map { p ->
                        if (p is ChatPart.Tool && !p.isSettled) {
                            p.copy(
                                outputJson = com.yule.morph.agent.core.OpenAiMessageProjector.toolInterruptedJson(),
                                state = ToolExecState.ERROR,
                                summary = "已停止或中断"
                            )
                        } else p
                    }
                )
            }
        }
        return updated to changed
    }

    fun newSession() {
        val fresh = AgentSessionData(id = newId())
        synchronized(lock) { runtimes[fresh.id] = Runtime(fresh) }
        scope.launch { persist(runtimeFor(fresh.id)) }
        _activeSessionId.value = fresh.id
        prefs.edit().putString("active_session_id", fresh.id).apply()
        refreshActiveFlows()
        refreshSummaries()
    }

    fun switchSession(id: String) {
        if (id == _activeSessionId.value) return
        synchronized(lock) { if (!runtimes.containsKey(id)) return }
        _activeSessionId.value = id
        prefs.edit().putString("active_session_id", id).apply()
        refreshActiveFlows()
    }

    private fun runtimeFor(id: String): Runtime = synchronized(lock) { runtimes.getValue(id) }

    companion object {
        @Volatile
        private var instance: AgentSessionManager? = null

        fun init(context: Context): AgentSessionManager {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: AgentSessionManager(context.applicationContext).also { instance = it }
            }
        }

        fun get(): AgentSessionManager = checkNotNull(instance) { "AgentSessionManager not initialized" }
    }
}
