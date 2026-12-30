package com.yule.morph.agent.core

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: String // JSON Schema object string
)

@Serializable
data class AgentToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

enum class StopReason {
    END_TURN,
    TOOL_USE,
    MAX_TOKENS,
    CONTENT_FILTER,
    OTHER
}

@Serializable
enum class MessageRole { USER, ASSISTANT }

@Serializable
enum class ApprovalState { AUTO, PENDING, APPROVED, DENIED, ANSWERED }

@Serializable
enum class ToolExecState { READY, AWAITING_APPROVAL, RUNNING, FINISHED, ERROR }

@Serializable
data class TokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0
)

@Serializable
sealed interface ChatPart {
    @Serializable
    @SerialName("text")
    data class Text(val text: String) : ChatPart

    @Serializable
    @SerialName("reasoning")
    data class Reasoning(val text: String) : ChatPart

    /**
     * Self-contained tool invocation + lifecycle + result.
     * When outputJson != null the call is settled and safe to project as a paired OpenAI tool message.
     */
    @Serializable
    @SerialName("tool")
    data class Tool(
        val toolCallId: String,
        val toolName: String,
        val argumentsJson: String,
        val approvalState: ApprovalState = ApprovalState.AUTO,
        val state: ToolExecState = ToolExecState.READY,
        val outputJson: String? = null,
        val summary: String = "",
        val taskIds: List<String> = emptyList(),
        val elapsedMs: Long = -1L // -1 = not recorded (e.g. denied or legacy session)
    ) : ChatPart {
        val isSettled: Boolean get() = outputJson != null
    }
}

@Serializable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val parts: List<ChatPart>,
    val attachedFileIds: List<String> = emptyList(),
    val isInternal: Boolean = false, // internal reminders shown to model, hidden in chat UI
    val createdAt: Long = System.currentTimeMillis(),
    val usage: TokenUsage? = null,
    val elapsedMs: Long = 0L, // wall-clock time spent waiting for the model round(s)
    val stopReasonLabel: String = "",
    val contextNote: String? = null // model-only context (e.g. time-gap hint), never shown in user bubble
) {
    val textContent: String
        get() = parts.filterIsInstance<ChatPart.Text>().joinToString("\n") { it.text }.trim()

    val reasoningContent: String
        get() = parts.filterIsInstance<ChatPart.Reasoning>().joinToString("\n") { it.text }.trim()

    val toolParts: List<ChatPart.Tool>
        get() = parts.filterIsInstance<ChatPart.Tool>()

    fun withToolPartUpdated(updated: ChatPart.Tool): ChatMessage = copy(
        parts = parts.map { if (it is ChatPart.Tool && it.toolCallId == updated.toolCallId) updated else it }
    )
}

fun newToolCallId(): String = "call_morph_" + UUID.randomUUID().toString().replace("-", "").take(16)

fun ChatMessage.isAwaitingUserAction(): Boolean =
    toolParts.any { part ->
        !part.isSettled && (
            part.approvalState == ApprovalState.PENDING ||
                (part.toolName == "ask_user" &&
                    part.approvalState != ApprovalState.ANSWERED &&
                    part.approvalState != ApprovalState.DENIED)
            )
    }

fun ChatMessage.isToolBatchSettled(): Boolean = toolParts.all { it.isSettled }
