package com.yule.morph.agent.core

import com.yule.morph.agent.tools.SessionDeliveryState

/** Flat LazyColumn rows so each bubble/process block composes and measures independently. */
sealed interface ChatRow {
    val key: String

    data object NotConfiguredBanner : ChatRow {
        override val key: String get() = "row_not_configured"
    }

    data object WelcomeCard : ChatRow {
        override val key: String get() = "row_welcome"
    }

    data class Suggestion(val index: Int) : ChatRow {
        override val key: String get() = "row_suggestion_$index"
    }

    data class UserMsg(val message: ChatMessage) : ChatRow {
        override val key: String get() = "user_${message.id}"
    }

    data class Process(val turnKey: String, val group: ConversationGroup.AgentTurn, val isActiveTurn: Boolean) : ChatRow {
        override val key: String get() = "process_$turnKey"
    }

    data class Answer(
        val turnKey: String,
        val finalText: String,
        val isLive: Boolean,
        val usage: TokenUsage?
    ) : ChatRow {
        override val key: String get() = "answer_$turnKey"
    }

    data class Delivery(val state: SessionDeliveryState) : ChatRow {
        override val key: String get() = "delivery_${state.sourceMessageId}"
    }
}

object ChatRowsBuilder {
    val suggestionsData: List<Triple<String, String, String>> = listOf(
        Triple("图片批量转 JPG", "把这批图片统一转成 JPG，质量 85", "先点底部「附件」选图片"),
        Triple("视频提取 MP3 音频", "把视频里的声音提取出来存成 MP3", "先点底部「附件」选视频"),
        Triple("PDF 提取指定页", "把这份 PDF 的第 1–3 页单独提取出来", "先点底部「附件」选 PDF"),
        Triple("单位与进制快算", "72 华氏度是多少摄氏度？顺便把 255 转成十六进制", "无需附件，直接点发送即可")
    )

    fun build(
        nonInternalMessages: List<ChatMessage>,
        isRunning: Boolean,
        awaitingUser: Boolean,
        draftParts: List<ChatPart>,
        delivery: SessionDeliveryState?,
        showNotConfigured: Boolean
    ): List<ChatRow> {
        val rows = mutableListOf<ChatRow>()
        if (showNotConfigured) rows.add(ChatRow.NotConfiguredBanner)
        val groups = groupAgentConversation(nonInternalMessages, isRunning)
        if (groups.isEmpty() && draftParts.isEmpty()) {
            rows.add(ChatRow.WelcomeCard)
            suggestionsData.indices.forEach { rows.add(ChatRow.Suggestion(it)) }
        }

        var lastUserMsgId = "start"
        groups.forEachIndexed { index, group ->
            when (group) {
                is ConversationGroup.User -> {
                    lastUserMsgId = group.message.id
                    rows.add(ChatRow.UserMsg(group.message))
                }
                is ConversationGroup.AgentTurn -> {
                    val turnKey = "turn_$lastUserMsgId"
                    val isActiveTurn = isRunning && index == groups.lastIndex
                    val allTools = group.messages.flatMap { it.toolParts }
                    val hasPending = allTools.any { it.isPendingUserAction() }
                    val reasoning = group.messages.map { it.reasoningContent }.filter { it.isNotBlank() }
                    val liveDraftReasoning = draftParts.filterIsInstance<ChatPart.Reasoning>().joinToString("\n") { it.text }
                    val liveDraftText = draftParts.filterIsInstance<ChatPart.Text>().joinToString("\n") { it.text }

                    val cleanFinalIdx = group.messages.indexOfLast { it.toolParts.isEmpty() && it.textContent.isNotBlank() }
                    val finalIdx = when {
                        cleanFinalIdx >= 0 -> cleanFinalIdx
                        !isActiveTurn -> group.messages.indexOfLast { it.textContent.isNotBlank() }
                        else -> -1
                    }
                    val finalText = if (finalIdx >= 0) group.messages[finalIdx].textContent else ""
                    val hasProcess = reasoning.isNotEmpty() || allTools.isNotEmpty() ||
                        group.messages.indices.any { it != finalIdx && group.messages[it].textContent.isNotBlank() } ||
                        (isActiveTurn && (liveDraftReasoning.isNotBlank() || liveDraftText.isBlank())) ||
                        hasPending

                    if (hasProcess) rows.add(ChatRow.Process(turnKey, group, isActiveTurn))
                    val liveText = liveDraftText
                    val isLiveAnswer = isActiveTurn && liveText.isNotBlank()
                    if (finalText.isNotBlank() || isLiveAnswer) {
                        val usage = if (!isActiveTurn) group.messages.lastOrNull { it.usage != null }?.usage else null
                        rows.add(ChatRow.Answer(turnKey = turnKey, finalText = finalText, isLive = isLiveAnswer, usage = usage))
                    }
                }
            }
        }

        if (!isRunning && !awaitingUser && delivery != null && delivery.items.isNotEmpty()) {
            rows.add(ChatRow.Delivery(delivery))
        }
        return rows
    }
}
