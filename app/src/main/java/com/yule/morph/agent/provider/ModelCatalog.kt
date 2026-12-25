package com.yule.morph.agent.provider

import com.yule.morph.agent.core.AgentRunController
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Unified model metadata from /models or public catalogs. Zero values / blank lists mean unknown. */
data class FetchedModel(
    val id: String,
    val displayName: String = "",
    val contextWindow: Int = 0,
    val maxOutputTokens: Int = 0,
    val reasoning: Boolean = false,
    val reasoningEfforts: List<String> = emptyList()
)

data class ModelFetchResult(
    val ok: Boolean,
    val models: List<FetchedModel> = emptyList(),
    val error: String? = null,
    val metadataEnriched: Boolean = false
)

/** Pure JSON parsing for OpenAI-compatible /models, models.dev and OpenRouter catalog payloads. */
object ModelCatalogParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val defaultEfforts = listOf("none", "low", "medium", "high")

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.intAny(vararg keys: String): Int {
        for (k in keys) {
            val p = this[k] as? JsonPrimitive ?: continue
            val v = p.intOrNull ?: p.contentOrNull?.toDoubleOrNull()?.toInt()
            if (v != null && v > 0) return v
        }
        return 0
    }

    private fun parseEffortList(element: JsonElement?): List<String> {
        val arr = element as? JsonArray ?: return emptyList()
        val out = mutableListOf<String>()
        for (item in arr) {
            val v = when (item) {
                is JsonPrimitive -> item.contentOrNull
                is JsonObject -> item.str("effort") ?: item.str("value")
                else -> null
            }?.trim()?.lowercase()
            if (!v.isNullOrBlank() && v != "default" && v != "null" && v !in out) out.add(v)
        }
        return out
    }

    fun parseModelsList(body: String): List<FetchedModel> {
        val root = json.parseToJsonElement(body)
        val arr: JsonArray? = when (root) {
            is JsonObject -> root["data"] as? JsonArray
            is JsonArray -> root
            else -> null
        }
        val list = arr ?: throw IllegalArgumentException("接口返回格式不是标准模型列表（缺少 data 数组）")
        val result = mutableListOf<FetchedModel>()
        val seen = mutableSetOf<String>()
        for (el in list) {
            val o = el as? JsonObject ?: continue
            val id = o.str("id") ?: continue
            if (!seen.add(id)) continue
            val topProvider = o["top_provider"] as? JsonObject
            val supportedParams = (o["supported_parameters"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .orEmpty()
            var efforts = parseEffortList(o["reasoning_levels"]).ifEmpty {
                parseEffortList(o["supported_reasoning_levels"])
            }
            val reasoningFlag = (o["reasoning"] as? JsonPrimitive)?.booleanOrNull == true ||
                efforts.isNotEmpty() ||
                "reasoning" in supportedParams ||
                "reasoning_effort" in supportedParams
            if (efforts.isEmpty() && reasoningFlag) efforts = defaultEfforts
            val ctx = o.intAny("context_length", "context_window", "max_context_tokens")
            val maxOut = o.intAny("max_output_tokens", "max_completion_tokens").takeIf { it > 0 }
                ?: topProvider?.intAny("max_completion_tokens", "max_output_tokens")
                ?: 0
            result.add(
                FetchedModel(
                    id = id,
                    displayName = o.str("display_name") ?: o.str("name").orEmpty(),
                    contextWindow = ctx,
                    maxOutputTokens = maxOut,
                    reasoning = reasoningFlag,
                    reasoningEfforts = efforts
                )
            )
        }
        return result
    }

    /** Parses https://models.dev/api.json into lookup map keyed by model id (and bare suffix). */
    fun parseModelsDevCatalog(body: String, preferredProviderKeys: List<String> = emptyList()): Map<String, FetchedModel> {
        val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyMap()
        val orderedKeys = preferredProviderKeys + (root.keys - preferredProviderKeys.toSet())
        val byExact = LinkedHashMap<String, FetchedModel>()
        val byBare = LinkedHashMap<String, FetchedModel>()
        for (pKey in orderedKeys) {
            val providerObj = root[pKey] as? JsonObject ?: continue
            val modelsObj = providerObj["models"] as? JsonObject ?: continue
            for ((entryKey, value) in modelsObj) {
                val m = value as? JsonObject ?: continue
                val id = m.str("id")?.takeIf { it.isNotBlank() } ?: entryKey
                val limit = m["limit"] as? JsonObject
                val ctx = limit?.intAny("context") ?: 0
                val maxOut = limit?.intAny("output") ?: 0
                val reasoningFlag = (m["reasoning"] as? JsonPrimitive)?.booleanOrNull == true
                var efforts = mutableListOf<String>()
                (m["reasoning_options"] as? JsonArray)?.forEach { opt ->
                    val oo = opt as? JsonObject ?: return@forEach
                    if (oo.str("type") == "effort") {
                        for (e in parseEffortList(oo["values"])) if (e !in efforts) efforts.add(e)
                    }
                }
                if (efforts.isEmpty() && reasoningFlag) efforts = defaultEfforts.toMutableList()
                val fm = FetchedModel(id, m.str("name").orEmpty(), ctx, maxOut, reasoningFlag, efforts)
                byExact.putIfAbsent(id, fm)
                byExact.putIfAbsent(entryKey, fm)
                val bare = id.substringAfterLast('/')
                if (!byBare.containsKey(bare)) byBare[bare] = fm
            }
        }
        return buildMap {
            putAll(byBare)
            putAll(byExact)
        }
    }

    fun parseOpenRouterCatalog(body: String): Map<String, FetchedModel> {
        val list = runCatching { parseModelsList(body) }.getOrDefault(emptyList())
        val map = LinkedHashMap<String, FetchedModel>()
        for (m in list) {
            map.putIfAbsent(m.id, m)
            val bare = m.id.substringAfterLast('/')
            map.putIfAbsent(bare, m)
        }
        return map
    }

    fun metadataFor(modelId: String, catalog: Map<String, FetchedModel>): FetchedModel? {
        catalog[modelId]?.let { return it }
        val bare = modelId.substringAfterLast('/')
        return catalog[bare]
    }

    fun enrich(model: FetchedModel, extra: FetchedModel?): FetchedModel {
        if (extra == null) return model
        return model.copy(
            displayName = model.displayName.ifBlank { extra.displayName },
            contextWindow = if (model.contextWindow > 0) model.contextWindow else extra.contextWindow,
            maxOutputTokens = if (model.maxOutputTokens > 0) model.maxOutputTokens else extra.maxOutputTokens,
            reasoning = model.reasoning || extra.reasoning,
            reasoningEfforts = model.reasoningEfforts.ifEmpty { extra.reasoningEfforts }
        )
    }
}

/** Performs user-initiated /models fetch and optional anonymous public-catalog metadata enrichment. */
class ModelCatalogFetcher(private val transport: HttpTransport) {
    suspend fun fetchProviderModels(baseUrl: String, apiKey: String, runController: AgentRunController): ModelFetchResult {
        val url = ProviderUrls.normalizeModelsUrl(baseUrl)
        val errUrl = ProviderUrls.validateByokUrl(baseUrl)
        if (errUrl != null) return ModelFetchResult(ok = false, error = errUrl)
        val headers = buildMap {
            put("Accept", "application/json")
            if (apiKey.isNotBlank()) put("Authorization", "Bearer ${apiKey.trim()}")
        }
        val body = runCatching { readGet(url, headers, runController, maxChars = 8_000_000) }.getOrElse { e ->
            if (e is CancellationException) throw e
            return ModelFetchResult(ok = false, error = (e as? ProviderException)?.message ?: e.message ?: "拉取失败")
        }
        return try {
            val list = withContext(Dispatchers.Default) { ModelCatalogParser.parseModelsList(body) }
            if (list.isEmpty()) ModelFetchResult(ok = false, models = emptyList(), error = "该接口返回的模型列表为空；你仍可手动填写模型 ID 正常使用")
            else ModelFetchResult(ok = true, models = list)
        } catch (e: Throwable) {
            ModelFetchResult(ok = false, error = "解析 /models 响应失败：${e.message ?: "格式不兼容"}；你仍可手动填写模型 ID")
        }
    }

    /** Best-effort anonymous metadata lookup (never sends Authorization header to third-party catalogs). */
    suspend fun enrichWithPublicCatalog(
        models: List<FetchedModel>,
        presetId: String,
        runController: AgentRunController
    ): Pair<List<FetchedModel>, Boolean> {
        if (models.isEmpty()) return models to false
        // Already complete for all models -> skip extra downloads.
        val allComplete = models.all { it.contextWindow > 0 && it.maxOutputTokens > 0 && (!it.reasoning || it.reasoningEfforts.isNotEmpty()) }
        if (allComplete) return models to false

        val preferred = when (presetId) {
            "deepseek" -> listOf("deepseek")
            "moonshot" -> listOf("moonshotai-cn", "moonshotai")
            "qwen" -> listOf("alibaba-cn", "alibaba")
            "zhipu" -> listOf("zai", "zhipuai")
            "openai" -> listOf("openai")
            "openrouter" -> listOf("openrouter")
            "siliconflow" -> listOf("siliconflow-cn", "siliconflow")
            else -> emptyList()
        }

        var catalog: Map<String, FetchedModel> = runCatching {
            val parsed = fetchCached(CATALOG_MODELS_DEV_URL, runController, maxChars = 25_000_000)?.let { body ->
                withContext(Dispatchers.Default) { ModelCatalogParser.parseModelsDevCatalog(body, preferred) }
            }.orEmpty()
            parsed
        }.getOrDefault(emptyMap())

        if (catalog.isEmpty()) {
            catalog = runCatching {
                fetchCached(OPENROUTER_MODELS_URL, runController, maxChars = 8_000_000)?.let {
                    withContext(Dispatchers.Default) { ModelCatalogParser.parseOpenRouterCatalog(it) }
                }.orEmpty()
            }.getOrDefault(emptyMap())
        }
        if (catalog.isEmpty()) return models to false
        return models.map { m -> ModelCatalogParser.enrich(m, ModelCatalogParser.metadataFor(m.id, catalog)) } to true
    }

    suspend fun lookupSingleModelMetadata(modelId: String, presetId: String, runController: AgentRunController): FetchedModel? {
        val clean = modelId.trim()
        if (clean.isEmpty()) return null
        val pair = enrichWithPublicCatalog(listOf(FetchedModel(clean)), presetId, runController)
        return pair.first.firstOrNull()?.takeIf { it.contextWindow > 0 || it.maxOutputTokens > 0 || it.reasoning }
    }

    private suspend fun fetchCached(url: String, runController: AgentRunController, maxChars: Int): String? {
        val now = System.currentTimeMillis()
        synchronized(cacheLock) {
            val entry = cache[url]
            if (entry != null && now - entry.first < CACHE_TTL_MS) return entry.second
        }
        val text = runCatching { readGet(url, mapOf("Accept" to "application/json"), runController, maxChars) }.getOrNull()
        if (text != null) {
            synchronized(cacheLock) { cache[url] = now to text }
        }
        return text
    }

    private suspend fun readGet(
        url: String,
        headers: Map<String, String>,
        runController: AgentRunController,
        maxChars: Int
    ): String {
        val stream = transport.openGet(url, headers, runController, connectTimeoutMs = 15_000, readTimeoutMs = 30_000)
        val sb = StringBuilder()
        try {
            while (sb.length < maxChars) {
                val chunk = stream.readChunk() ?: break
                sb.append(chunk)
            }
        } finally {
            stream.close()
        }
        return sb.toString()
    }

    companion object {
        const val CATALOG_MODELS_DEV_URL = "https://models.dev/api.json"
        const val OPENROUTER_MODELS_URL = "https://openrouter.ai/api/v1/models"
        private const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L
        private val cacheLock = Any()
        private val cache = mutableMapOf<String, Pair<Long, String>>()

        /** Effort values suitable for quick picker when model advertises reasoning but omits explicit list. */
        val fallbackReasoningEfforts = listOf("none", "low", "medium", "high")
    }
}
