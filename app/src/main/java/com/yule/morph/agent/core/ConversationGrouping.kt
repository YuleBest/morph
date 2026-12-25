package com.yule.morph.agent.core

/** Group one user prompt and all assistant/tool messages belonging to its turn for clean rendering. */
sealed interface ConversationGroup {
    val groupKey: String

    data class User(val message: ChatMessage) : ConversationGroup {
        override val groupKey: String get() = "user_${message.id}"
    }

    data class AgentTurn(
        val id: String,
        val messages: List<ChatMessage>,
        val isActiveTurn: Boolean = false
    ) : ConversationGroup {
        override val groupKey: String get() = "agent_turn_$id"
    }
}

fun groupAgentConversation(
    nonInternalMessages: List<ChatMessage>,
    isRunning: Boolean
): List<ConversationGroup> {
    val groups = mutableListOf<ConversationGroup>()
    var assistantBuffer = mutableListOf<ChatMessage>()

    fun flushAssistant() {
        if (assistantBuffer.isNotEmpty()) {
            groups.add(ConversationGroup.AgentTurn(id = assistantBuffer.first().id, messages = assistantBuffer))
            assistantBuffer = mutableListOf()
        }
    }

    nonInternalMessages.forEach { msg ->
        if (msg.isInternal) return@forEach
        if (msg.role == MessageRole.USER) {
            flushAssistant()
            groups.add(ConversationGroup.User(msg))
        } else {
            assistantBuffer.add(msg)
        }
    }
    flushAssistant()

    if (groups.isNotEmpty() && isRunning) {
        val lastIdx = groups.lastIndex
        val last = groups[lastIdx]
        if (last is ConversationGroup.AgentTurn) {
            groups[lastIdx] = last.copy(isActiveTurn = true)
        } else if (last is ConversationGroup.User) {
            // User just sent message and assistant hasn't emitted its first chunk yet: show an empty active turn group
            groups.add(ConversationGroup.AgentTurn(id = "pending_${last.message.id}", messages = emptyList(), isActiveTurn = true))
        }
    }
    return groups
}

fun ChatPart.Tool.isPendingUserAction(): Boolean =
    !isSettled && (
        approvalState == ApprovalState.PENDING ||
            (toolName == "ask_user" && approvalState != ApprovalState.ANSWERED && approvalState != ApprovalState.DENIED)
        )
