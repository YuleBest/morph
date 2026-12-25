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
