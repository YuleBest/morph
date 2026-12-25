package com.yule.morph.agent.core

import java.util.concurrent.CancellationException
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean

class AgentCancelledException : CancellationException("已停止")

/**
 * Cooperative cancellation controller for one Agent run. Any cancellable resource (OkHttp Call,
 * task-flow subscription, retry timer) can register a close callback so Stop terminates everything promptly.
 */
class AgentRunController {
    private val cancelled = AtomicBoolean(false)
    private val resources = CopyOnWriteArraySet<() -> Unit>()

    val isCancelled: Boolean get() = cancelled.get()

    fun cancel() {
        if (cancelled.compareAndSet(false, true)) {
            resources.forEach { cb -> runCatching { cb() } }
            resources.clear()
        }
    }

    /** Registers a cancellation callback and returns a function to unregister it. */
    fun registerResource(onCancel: () -> Unit): () -> Unit {
        val cb: () -> Unit = { runCatching { onCancel() } }
        if (isCancelled) {
            cb()
            return {}
        }
        resources.add(cb)
        if (isCancelled) {
            if (resources.remove(cb)) cb()
        }
        return { resources.remove(cb) }
    }

    fun throwIfCancelled() {
        if (isCancelled) throw AgentCancelledException()
    }
}
