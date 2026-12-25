package com.yule.morph.agent.data

import com.yule.morph.agent.provider.FetchedModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ModelCandidate(
    val id: String,
    val label: String = "",
    val contextWindow: Int = 0,
    val maxOutputTokens: Int = 0,
    val reasoning: Boolean = false,
    val reasoningEfforts: List<String> = emptyList()
) {
    fun toFetched(): FetchedModel = FetchedModel(id, label, contextWindow, maxOutputTokens, reasoning, reasoningEfforts)
}

@Serializable
data class ProviderProfile(
    val id: String,
    val presetId: String,
    val name: String,
    val baseUrl: String,
    val model: String,
    val defaultModel: String = "",
    val candidates: List<ModelCandidate> = emptyList(),
    val contextWindow: Int = 0,
    val maxOutputTokens: Int = 0,
    val reasoningEffort: String = "",
    val reasoningEfforts: List<String> = emptyList()
)

object AiProfileCodec {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodeProfiles(list: List<ProviderProfile>): String =
        json.encodeToString(kotlinx.serialization.builtins.ListSerializer(ProviderProfile.serializer()), list)

    fun decodeProfiles(raw: String?): List<ProviderProfile>? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(ProviderProfile.serializer()), raw)
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun fromFetched(m: FetchedModel): ModelCandidate = ModelCandidate(
        id = m.id,
        label = m.displayName,
        contextWindow = m.contextWindow,
        maxOutputTokens = m.maxOutputTokens,
        reasoning = m.reasoning,
        reasoningEfforts = m.reasoningEfforts
    )

    /** Picks a sensible initial effort for a newly selected reasoning model. */
    fun suggestedEffort(efforts: List<String>): String {
        if (efforts.isEmpty()) return ""
        for (pref in listOf("medium", "low", "high")) if (pref in efforts) return pref
        return efforts.firstOrNull { it != "none" } ?: efforts.first()
    }

    /** Updates profile when model selection changes, adopting candidate metadata where available. */
    fun withSelectedModel(profile: ProviderProfile, newModel: String): ProviderProfile {
        val clean = newModel.trim()
        val cand = profile.candidates.firstOrNull { it.id == clean }
        val ctx = cand?.contextWindow?.takeIf { it > 0 } ?: profile.contextWindow
        val maxOut = cand?.maxOutputTokens?.takeIf { it > 0 } ?: profile.maxOutputTokens
        val efforts = cand?.reasoningEfforts?.takeIf { it.isNotEmpty() } ?: profile.reasoningEfforts
        val effort = if (profile.reasoningEffort.isNotBlank() && (efforts.isEmpty() || profile.reasoningEffort in efforts)) {
            profile.reasoningEffort
        } else {
            suggestedEffort(efforts)
        }
        return profile.copy(
            model = clean,
            contextWindow = ctx,
            maxOutputTokens = maxOut,
            reasoningEfforts = efforts,
            reasoningEffort = effort
        )
    }
}
