package com.yule.morph.agent.provider

import com.yule.morph.agent.core.AgentRunController
import java.util.concurrent.CancellationException
import kotlinx.coroutines.delay

class AgentModelRetry(
    val maxRetries: Int = 4,
    private val baseDelayMs: Long = 2000L,
    private val maxDelayMs: Long = 15000L,
    private val sleep: suspend (Long) -> Unit = { ms -> delay(ms) }
) {
    suspend fun execute(
        runController: AgentRunController,
        onRetry: suspend (ProviderEvent.Retrying) -> Unit = {},
        block: suspend () -> LlmAssistantTurn
    ): LlmAssistantTurn {
        var attempt = 0
        while (true) {
            runController.throwIfCancelled()
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                runController.throwIfCancelled()
                val retryable = when (e) {
                    is ProviderException -> e.retryable
                    is java.io.IOException -> true
                    else -> false
                }
                if (!retryable || attempt >= maxRetries) {
                    throw e
                }
                attempt++
                val exponent = (attempt - 1).coerceIn(0, 30)
                val backoff = minOf(baseDelayMs shl exponent, maxDelayMs)
                val delayMs = ((e as? ProviderException)?.retryAfterMs ?: backoff).coerceAtLeast(0L)
                val reason = when (e) {
                    is ProviderException -> e.message.ifBlank { e.code }
                    else -> e.message ?: e.javaClass.simpleName
                }
                onRetry(ProviderEvent.Retrying(attempt, maxRetries, delayMs, reason))
                sleepWithCancellation(runController, delayMs)
            }
        }
    }

    private suspend fun sleepWithCancellation(runController: AgentRunController, totalMs: Long) {
        var remaining = totalMs
        while (remaining > 0L) {
            runController.throwIfCancelled()
            val step = minOf(SEGMENT_MS, remaining)
            sleep(step)
            runController.throwIfCancelled()
            remaining -= step
        }
        runController.throwIfCancelled()
    }

    private companion object {
        const val SEGMENT_MS = 100L
    }
}
