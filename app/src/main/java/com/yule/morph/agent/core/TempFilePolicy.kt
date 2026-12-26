package com.yule.morph.agent.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A candidate tracked for temporary-file management (session attachment ref or task output file). */
data class TempCandidate(
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val fileId: String? = null,
    val taskId: String? = null
)

data class DeliveredProtection(
    val uris: Set<String>,
    val taskIds: Set<String>,
    val fileIds: Set<String>
)

/** Pure JVM selection logic for manual & N-turn idle auto cleanup of Agent session temp files. */
object TempFilePolicy {
    const val MIN_IDLE_TURNS = 3
    const val MAX_IDLE_TURNS = 50
    const val DEFAULT_IDLE_TURNS = 10

    private val json = Json { ignoreUnknownKeys = true }

    fun clampIdleTurns(v: Int): Int = v.coerceIn(MIN_IDLE_TURNS, MAX_IDLE_TURNS)

    /** Extracts all files/task outputs/session fileIds ever successfully marked via deliver_files. */
    fun computeDeliveredProtection(messages: List<ChatMessage>): DeliveredProtection {
        val uris = mutableSetOf<String>()
        val taskIds = mutableSetOf<String>()
        val fileIds = mutableSetOf<String>()
        for (m in messages) {
            for (part in m.toolParts) {
                if (part.toolName != "deliver_files" || !part.isSettled) continue
                val raw = part.outputJson ?: continue
                val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: continue
                if (root["ok"]?.jsonPrimitive?.booleanOrNull != true) continue
                val arr = root["deliveries"] as? JsonArray ?: continue
                for (el in arr) {
                    val obj = el as? JsonObject ?: continue
                    obj["uri"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { uris.add(it) }
                    obj["taskId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { taskIds.add(it) }
                    obj["fileId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { fileIds.add(it) }
                }
            }
        }
        return DeliveredProtection(uris, taskIds, fileIds)
    }

    fun isProtected(candidate: TempCandidate, protection: DeliveredProtection): Boolean =
        candidate.uri in protection.uris ||
            (candidate.taskId != null && candidate.taskId in protection.taskIds) ||
            (candidate.fileId != null && candidate.fileId in protection.fileIds)

    fun userTurnCount(messages: List<ChatMessage>): Int =
        messages.count { it.role == MessageRole.USER && !it.isInternal }

    /** Manual clean: all non-delivered candidates. */
    fun selectManualCleanup(candidates: List<TempCandidate>, protection: DeliveredProtection): List<TempCandidate> =
        candidates.filter { !isProtected(it, protection) }

    /**
     * Auto clean: non-delivered candidates whose last reference turn is at least N user turns ago.
     * A file counts as referenced in a turn if attached to that user message, mentioned as a fileId in tool args,
     * or its taskId / uri appears in that turn's tool calls. N is clamped to 3..50.
     */
    fun selectAutoCleanup(
        candidates: List<TempCandidate>,
        messages: List<ChatMessage>,
        maxIdleTurns: Int
    ): List<TempCandidate> {
        val n = clampIdleTurns(maxIdleTurns)
        val currentTurn = userTurnCount(messages)
        if (currentTurn <= 0 || candidates.isEmpty()) return emptyList()
        val protection = computeDeliveredProtection(messages)

        val turnOfMessage = IntArray(messages.size)
        var t = 0
        messages.forEachIndexed { idx, m ->
            if (m.role == MessageRole.USER && !m.isInternal) t++
            turnOfMessage[idx] = t
        }

        return candidates.filter { c ->
            if (isProtected(c, protection)) return@filter false
            val fidToken = c.fileId?.let { "\"$it\"" }
            val tidToken = c.taskId?.let { "\"$it\"" }
            var lastUsedTurn = 0
            messages.forEachIndexed { idx, m ->
                val turn = turnOfMessage[idx]
                if (turn <= 0) return@forEachIndexed
                val referenced = when {
                    m.role == MessageRole.USER && c.fileId != null && m.attachedFileIds.contains(c.fileId) -> true
                    m.toolParts.isNotEmpty() -> m.toolParts.any { tp ->
                        (fidToken != null && tp.argumentsJson.contains(fidToken)) ||
                            (tidToken != null && (tp.argumentsJson.contains(tidToken) || tp.taskIds.contains(c.taskId))) ||
                            (c.uri.isNotBlank() && tp.argumentsJson.contains(c.uri)) ||
                            (c.taskId != null && tp.taskIds.contains(c.taskId))
                    }
                    else -> false
                }
                if (referenced && turn > lastUsedTurn) lastUsedTurn = turn
            }
            currentTurn - lastUsedTurn >= n
        }
    }
}
