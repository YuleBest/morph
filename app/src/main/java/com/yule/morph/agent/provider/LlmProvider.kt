package com.yule.morph.agent.provider

import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.core.AgentToolCall
import com.yule.morph.agent.core.StopReason
import com.yule.morph.agent.core.TokenUsage
import com.yule.morph.agent.core.ToolSpec

class ProviderException(
    val code: String,
    override val message: String,
    val httpCode: Int? = null,
    val retryable: Boolean = false,
    val retryAfterMs: Long? = null,
    cause: Throwable? = null
) : Exception(message, cause)

data class LlmChatRequest(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val systemPrompt: String,
    val messagesJson: String, // JSON array of OpenAI message objects (without system prompt)
    val tools: List<ToolSpec>,
    val maxTokens: Int? = null,
    val reasoningEffort: String? = null
)

sealed interface ProviderEvent {
    data object RequestStarted : ProviderEvent
    data class TextDelta(val text: String) : ProviderEvent
    data class ReasoningDelta(val text: String) : ProviderEvent
    data class Usage(val usage: TokenUsage) : ProviderEvent
    data class Retrying(val attempt: Int, val maxRetries: Int, val delayMs: Long, val reason: String) : ProviderEvent
}

data class LlmAssistantTurn(
    val text: String,
    val reasoning: String,
    val toolCalls: List<AgentToolCall>,
    val stopReason: StopReason,
    val usage: TokenUsage? = null
)

interface LlmProvider {
    suspend fun completeStream(
        request: LlmChatRequest,
        runController: AgentRunController,
        onEvent: suspend (ProviderEvent) -> Unit
    ): LlmAssistantTurn
}

data class ConnectionTestResult(
    val ok: Boolean,
    val message: String,
    val latencyMs: Long = 0L
)
