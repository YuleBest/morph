package com.yule.morph.agent.data

import android.content.Context
import android.content.SharedPreferences
import com.yule.morph.agent.core.ToolPermissionMode
import com.yule.morph.agent.provider.FetchedModel
import com.yule.morph.agent.provider.ModelCatalogParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

data class ProviderPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val modelSuggestions: List<String>
)

object AiSettingsRepository {
    private const val PREFS_NAME = "morph_ai_settings"
    private const val KEY_PROVIDER_ID = "provider_id"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_MODEL = "model"
    private const val KEY_AUTO_EXECUTE = "auto_execute_jobs"
    private const val KEY_NETWORK_DISABLED = "network_disabled"
    private const val KEY_MAX_STEPS = "max_steps"
    private const val KEY_PROCESS_DEFAULT_EXPANDED = "process_default_expanded"

    private const val KEY_PROFILES = "provider_profiles_v2"
    private const val KEY_ACTIVE_PROFILE = "active_profile_id"
    private const val KEY_DEFAULT_PROFILE = "default_profile_id"
    private const val KEY_CUSTOM_PROMPT = "custom_system_prompt"
    private const val KEY_TOOL_PERM_OVERRIDES = "tool_permission_overrides_v1"
    private const val KEY_IMMERSIVE_ENABLED = "immersive_scroll_enabled"
    private const val KEY_IMMERSIVE_TOP_BAR = "immersive_hide_top_bar"
    private const val KEY_IMMERSIVE_INPUT = "immersive_hide_input"
    private const val KEY_IMMERSIVE_BOTTOM_BAR = "immersive_hide_bottom_bar"
    private const val KEY_NETWORK_TOOLS_VISIBLE = "network_tools_visible"
    private const val KEY_REASONING_DEFAULT_EXPANDED = "reasoning_default_expanded"
    private const val KEY_AGENT_BOTTOM_TAB = "agent_bottom_tab_enabled"
    private const val KEY_SHOW_BACK_TO_BOTTOM = "agent_show_back_to_bottom"
    private const val KEY_TEMP_AUTO_CLEANUP = "agent_temp_auto_cleanup_enabled"
    private const val KEY_TEMP_AUTO_TURNS = "agent_temp_auto_cleanup_turns"

    val providerPresets: List<ProviderPreset> = listOf(
        ProviderPreset("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", listOf("deepseek-chat", "deepseek-reasoner")),
        ProviderPreset("moonshot", "Kimi（月之暗面）", "https://api.moonshot.cn/v1", "moonshot-v1-8k", listOf("moonshot-v1-8k", "moonshot-v1-32k", "moonshot-v1-128k")),
        ProviderPreset("qwen", "通义千问（阿里云）", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", listOf("qwen-plus", "qwen-turbo", "qwen-max")),
        ProviderPreset("zhipu", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash", listOf("glm-4-flash", "glm-4-plus", "glm-4-air")),
        ProviderPreset("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", listOf("gpt-4o-mini", "gpt-4o")),
        ProviderPreset("openrouter", "OpenRouter 聚合", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini", listOf("openai/gpt-4o-mini", "anthropic/claude-3.5-sonnet", "google/gemini-2.0-flash-001")),
        ProviderPreset("siliconflow", "硅基流动 SiliconFlow", "https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-7B-Instruct", listOf("Qwen/Qwen2.5-7B-Instruct", "deepseek-ai/DeepSeek-V3")),
        ProviderPreset("custom", "自定义兼容接口", "", "", emptyList())
    )

    /** All 15 tools exposed to the model, with Chinese labels for permission settings. */
    val knownTools: List<Pair<String, String>> = listOf(
        "inspect_files" to "查看附件与产物信息",
        "get_preset_schema" to "查询预设参数说明",
        "search_presets" to "搜索可用转换预设",
        "unit_convert" to "单位换算",
        "convert_base" to "进制转换",
        "convert_timestamp" to "时间戳转换",
        "validate_plan" to "转换方案本地预检",
        "submit_conversion_jobs" to "提交转换任务",
        "await_tasks" to "等待后台任务完成",
        "ask_user" to "向你提问并等待回答",
        "calculate" to "数学计算验算",
        "deliver_files" to "交付文件到托盘",
        "get_task_status" to "查询任务状态",
        "cancel_tasks" to "取消后台任务",
        "rename_delivered_file" to "重命名交付文件",
        "get_current_time" to "获取当前时间",
        "exchange_rate" to "汇率查询（Frankfurter）"
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val mapStringSerializer = MapSerializer(String.serializer(), String.serializer())

    private lateinit var prefs: SharedPreferences
    private lateinit var keyStore: ApiKeyStore

    @Volatile
    private var initialized = false

    private val _providerId = MutableStateFlow("deepseek")
    val providerId: StateFlow<String> = _providerId.asStateFlow()

    private val _baseUrl = MutableStateFlow("https://api.deepseek.com/v1")
    val baseUrl: StateFlow<String> = _baseUrl.asStateFlow()

    private val _model = MutableStateFlow("deepseek-chat")
    val model: StateFlow<String> = _model.asStateFlow()

    private val _autoExecuteJobs = MutableStateFlow(false)
    val autoExecuteJobs: StateFlow<Boolean> = _autoExecuteJobs.asStateFlow()

    private val _networkDisabled = MutableStateFlow(false)
    val networkDisabled: StateFlow<Boolean> = _networkDisabled.asStateFlow()

    private val _maxSteps = MutableStateFlow(20)
    val maxSteps: StateFlow<Int> = _maxSteps.asStateFlow()

    private val _processDefaultExpanded = MutableStateFlow(false)
    val processDefaultExpanded: StateFlow<Boolean> = _processDefaultExpanded.asStateFlow()

    private val _hasApiKey = MutableStateFlow(false)
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    private val _profiles = MutableStateFlow<List<ProviderProfile>>(emptyList())
    val profiles: StateFlow<List<ProviderProfile>> = _profiles.asStateFlow()

    private val _activeProfileId = MutableStateFlow("")
    val activeProfileId: StateFlow<String> = _activeProfileId.asStateFlow()

    private val _defaultProfileId = MutableStateFlow("")
    val defaultProfileId: StateFlow<String> = _defaultProfileId.asStateFlow()

    private val _customSystemPrompt = MutableStateFlow("")
    val customSystemPrompt: StateFlow<String> = _customSystemPrompt.asStateFlow()

    private val _toolPermissionOverrides = MutableStateFlow<Map<String, ToolPermissionMode>>(emptyMap())
    private val _toolPermissions = MutableStateFlow<Map<String, ToolPermissionMode>>(emptyMap())
    val toolPermissions: StateFlow<Map<String, ToolPermissionMode>> = _toolPermissions.asStateFlow()

    private val _immersiveScrollEnabled = MutableStateFlow(false)
    val immersiveScrollEnabled: StateFlow<Boolean> = _immersiveScrollEnabled.asStateFlow()

    private val _immersiveHideTopBar = MutableStateFlow(true)
    val immersiveHideTopBar: StateFlow<Boolean> = _immersiveHideTopBar.asStateFlow()

    private val _immersiveHideInput = MutableStateFlow(true)
    val immersiveHideInput: StateFlow<Boolean> = _immersiveHideInput.asStateFlow()

    private val _immersiveHideBottomBar = MutableStateFlow(true)
    val immersiveHideBottomBar: StateFlow<Boolean> = _immersiveHideBottomBar.asStateFlow()

    private val _networkToolsVisible = MutableStateFlow(true)
    val networkToolsVisible: StateFlow<Boolean> = _networkToolsVisible.asStateFlow()

    private val _reasoningDefaultExpanded = MutableStateFlow(false)
    val reasoningDefaultExpanded: StateFlow<Boolean> = _reasoningDefaultExpanded.asStateFlow()

    private val _agentBottomTabEnabled = MutableStateFlow(true)
    val agentBottomTabEnabled: StateFlow<Boolean> = _agentBottomTabEnabled.asStateFlow()

    private val _showBackToBottomButton = MutableStateFlow(true)
    val showBackToBottomButton: StateFlow<Boolean> = _showBackToBottomButton.asStateFlow()

    private val _tempAutoCleanupEnabled = MutableStateFlow(false)
    val tempAutoCleanupEnabled: StateFlow<Boolean> = _tempAutoCleanupEnabled.asStateFlow()

    private val _tempAutoCleanupTurns = MutableStateFlow(com.yule.morph.agent.core.TempFilePolicy.DEFAULT_IDLE_TURNS)
    val tempAutoCleanupTurns: StateFlow<Int> = _tempAutoCleanupTurns.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        keyStore = ApiKeyStore(app)

        val legacyPresetId = prefs.getString(KEY_PROVIDER_ID, "deepseek") ?: "deepseek"
        val legacyPreset = providerPresets.firstOrNull { it.id == legacyPresetId }
        val legacyBaseUrl = prefs.getString(KEY_BASE_URL, legacyPreset?.baseUrl ?: "https://api.deepseek.com/v1")
            ?: "https://api.deepseek.com/v1"
        val legacyModel = prefs.getString(KEY_MODEL, legacyPreset?.defaultModel ?: "deepseek-chat") ?: "deepseek-chat"

        var profiles = AiProfileCodec.decodeProfiles(prefs.getString(KEY_PROFILES, null))
        if (profiles == null) {
            val initId = "prof_" + legacyPresetId.ifBlank { "custom" }
            val candidates = (legacyPreset?.modelSuggestions.orEmpty() + legacyModel)
                .filter { it.isNotBlank() }.distinct().map { ModelCandidate(it) }
            profiles = listOf(
                ProviderProfile(
                    id = initId,
                    presetId = legacyPresetId,
                    name = legacyPreset?.label ?: "我的接口",
                    baseUrl = legacyBaseUrl,
                    model = legacyModel,
                    defaultModel = legacyModel,
                    candidates = candidates
                )
            )
            keyStore.migrateLegacyKeyToProfile(initId)
            prefs.edit().putString(KEY_PROFILES, AiProfileCodec.encodeProfiles(profiles)).apply()
        }

        _profiles.value = profiles
        val activeId = prefs.getString(KEY_ACTIVE_PROFILE, null)
            ?.takeIf { id -> profiles.any { it.id == id } } ?: profiles.first().id
        _activeProfileId.value = activeId
        val defId = prefs.getString(KEY_DEFAULT_PROFILE, null)
            ?.takeIf { id -> profiles.any { it.id == id } } ?: activeId
        _defaultProfileId.value = defId

        _autoExecuteJobs.value = prefs.getBoolean(KEY_AUTO_EXECUTE, false)
        _networkDisabled.value = prefs.getBoolean(KEY_NETWORK_DISABLED, false)
        _maxSteps.value = prefs.getInt(KEY_MAX_STEPS, 20).coerceIn(5, 60)
        _processDefaultExpanded.value = prefs.getBoolean(KEY_PROCESS_DEFAULT_EXPANDED, false)
        _customSystemPrompt.value = prefs.getString(KEY_CUSTOM_PROMPT, "").orEmpty()
        _immersiveScrollEnabled.value = prefs.getBoolean(KEY_IMMERSIVE_ENABLED, false)
        _immersiveHideTopBar.value = prefs.getBoolean(KEY_IMMERSIVE_TOP_BAR, true)
        _immersiveHideInput.value = prefs.getBoolean(KEY_IMMERSIVE_INPUT, true)
        _immersiveHideBottomBar.value = prefs.getBoolean(KEY_IMMERSIVE_BOTTOM_BAR, true)
        _networkToolsVisible.value = prefs.getBoolean(KEY_NETWORK_TOOLS_VISIBLE, true)
        _reasoningDefaultExpanded.value = prefs.getBoolean(KEY_REASONING_DEFAULT_EXPANDED, false)
        _agentBottomTabEnabled.value = prefs.getBoolean(KEY_AGENT_BOTTOM_TAB, true)
        _showBackToBottomButton.value = prefs.getBoolean(KEY_SHOW_BACK_TO_BOTTOM, true)
        _tempAutoCleanupEnabled.value = prefs.getBoolean(KEY_TEMP_AUTO_CLEANUP, false)
        _tempAutoCleanupTurns.value = com.yule.morph.agent.core.TempFilePolicy.clampIdleTurns(prefs.getInt(KEY_TEMP_AUTO_TURNS, com.yule.morph.agent.core.TempFilePolicy.DEFAULT_IDLE_TURNS))

        val rawOverrides = prefs.getString(KEY_TOOL_PERM_OVERRIDES, null)
        val decodedOverrides = runCatching {
            rawOverrides?.let { json.decodeFromString(mapStringSerializer, it) }.orEmpty()
        }.getOrDefault(emptyMap())
        _toolPermissionOverrides.value = decodedOverrides.mapValues { (_, v) ->
            runCatching { ToolPermissionMode.valueOf(v) }.getOrDefault(ToolPermissionMode.ALLOW)
        }

        refreshToolPermissionsFlow()
        syncActiveLegacyFlows()
        initialized = true
    }

    private fun ensureInit() {
        check(initialized) { "AiSettingsRepository not initialized" }
    }

    private fun activeProfileLocked(): ProviderProfile =
        _profiles.value.firstOrNull { it.id == _activeProfileId.value } ?: _profiles.value.first()

    fun activeProfile(): ProviderProfile = activeProfileLocked()

    fun profileById(id: String): ProviderProfile? = _profiles.value.firstOrNull { it.id == id }

    private fun syncActiveLegacyFlows() {
        val active = activeProfileLocked()
        _providerId.value = active.presetId
        _baseUrl.value = active.baseUrl
        _model.value = active.model
        _hasApiKey.value = keyStore.hasKey(active.id)
    }

    private fun persistProfiles(newProfiles: List<ProviderProfile>) {
        _profiles.value = newProfiles
        prefs.edit().putString(KEY_PROFILES, AiProfileCodec.encodeProfiles(newProfiles)).apply()
        syncActiveLegacyFlows()
    }

    fun isConfigured(): Boolean =
        _baseUrl.value.trim().isNotEmpty() && _model.value.trim().isNotEmpty() && !apiKey().isNullOrBlank()

    fun apiKey(): String? = keyStore.load(_activeProfileId.value)

    fun setApiKey(value: String): Boolean {
        val ok = keyStore.save(_activeProfileId.value, value)
        if (ok) _hasApiKey.value = keyStore.hasKey(_activeProfileId.value)
        return ok
    }

    fun clearApiKey() {
        keyStore.clear(_activeProfileId.value)
        _hasApiKey.value = false
    }

    fun apiKeyFor(profileId: String): String? = keyStore.load(profileId)

    fun setApiKeyFor(profileId: String, value: String): Boolean {
        val ok = keyStore.save(profileId, value)
        if (ok && profileId == _activeProfileId.value) _hasApiKey.value = keyStore.hasKey(profileId)
        return ok
    }

    fun clearApiKeyFor(profileId: String) {
        keyStore.clear(profileId)
        if (profileId == _activeProfileId.value) _hasApiKey.value = false
    }

    fun profileHasApiKey(profileId: String): Boolean = keyStore.hasKey(profileId)

    /** Adds a new provider profile from template and makes it the single active provider. */
    @Synchronized
    fun addProfileFromPreset(preset: ProviderPreset): ProviderProfile {
        ensureInit()
        val baseId = "prof_${preset.id}"
        var suffix = 2
        var id = baseId
        while (_profiles.value.any { it.id == id }) {
            id = "${baseId}_$suffix"
            suffix++
        }
        val existingNames = _profiles.value.map { it.name }.toSet()
        val name = if (preset.label in existingNames) "${preset.label} $suffix" else preset.label
        val candidates = preset.modelSuggestions.map { ModelCandidate(it) }
        val profile = ProviderProfile(
            id = id,
            presetId = preset.id,
            name = name,
            baseUrl = preset.baseUrl,
            model = preset.defaultModel,
            defaultModel = preset.defaultModel,
            candidates = candidates
        )
        persistProfiles(_profiles.value + profile)
        _activeProfileId.value = id
        prefs.edit().putString(KEY_ACTIVE_PROFILE, id).apply()
        syncActiveLegacyFlows()
        return profile
    }

    @Synchronized
    fun deleteProfile(profileId: String) {
        ensureInit()
        val remaining = _profiles.value.filterNot { it.id == profileId }
        val finalList = if (remaining.isEmpty()) {
            val preset = providerPresets.first { it.id == "deepseek" }
            listOf(
                ProviderProfile(
                    id = "prof_deepseek",
                    presetId = preset.id,
                    name = preset.label,
                    baseUrl = preset.baseUrl,
                    model = preset.defaultModel,
                    defaultModel = preset.defaultModel,
                    candidates = preset.modelSuggestions.map { ModelCandidate(it) }
                )
            )
        } else remaining
        keyStore.clear(profileId)
        persistProfiles(finalList)
        if (finalList.none { it.id == _activeProfileId.value }) {
            _activeProfileId.value = finalList.first().id
            prefs.edit().putString(KEY_ACTIVE_PROFILE, finalList.first().id).apply()
        }
        if (finalList.none { it.id == _defaultProfileId.value }) {
            _defaultProfileId.value = finalList.first().id
            prefs.edit().putString(KEY_DEFAULT_PROFILE, finalList.first().id).apply()
        }
        syncActiveLegacyFlows()
    }

    /** Enables exactly one provider profile. */
    @Synchronized
    fun setActiveProfile(profileId: String) {
        ensureInit()
        val p = _profiles.value.firstOrNull { it.id == profileId } ?: return
        _activeProfileId.value = p.id
        prefs.edit().putString(KEY_ACTIVE_PROFILE, p.id).apply()
        syncActiveLegacyFlows()
    }

    @Synchronized
    fun setDefaultProvider(profileId: String) {
        ensureInit()
        val p = _profiles.value.firstOrNull { it.id == profileId } ?: return
        _defaultProfileId.value = p.id
        _activeProfileId.value = p.id
        prefs.edit().putString(KEY_DEFAULT_PROFILE, p.id).putString(KEY_ACTIVE_PROFILE, p.id).apply()
        syncActiveLegacyFlows()
    }

    @Synchronized
    fun updateProfile(profileId: String, transform: (ProviderProfile) -> ProviderProfile) {
        ensureInit()
        val next = _profiles.value.map { if (it.id == profileId) transform(it) else it }
        persistProfiles(next)
    }

    /** Legacy preset selection: activates an existing profile of that template or creates one. */
    fun selectProviderPreset(preset: ProviderPreset) {
        val existing = _profiles.value.firstOrNull { it.presetId == preset.id }
        if (existing != null) setActiveProfile(existing.id) else addProfileFromPreset(preset)
    }

    fun currentPreset(): ProviderPreset? = providerPresets.firstOrNull { it.id == _providerId.value }

    fun setBaseUrl(value: String) {
        updateProfile(_activeProfileId.value) { it.copy(baseUrl = value.trim()) }
    }

    fun setModel(value: String) {
        setModelForProfile(_activeProfileId.value, value)
    }

    @Synchronized
    fun setModelForProfile(profileId: String, value: String) {
        val clean = value.trim()
        updateProfile(profileId) { p ->
            val withCand = if (clean.isNotEmpty() && p.candidates.none { it.id == clean }) {
                p.copy(candidates = p.candidates + ModelCandidate(clean))
            } else p
            AiProfileCodec.withSelectedModel(withCand, clean)
        }
    }

    @Synchronized
    fun setDefaultModelForProfile(profileId: String, modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        updateProfile(profileId) { p ->
            val withCand = if (p.candidates.none { it.id == clean }) {
                p.copy(candidates = p.candidates + ModelCandidate(clean))
            } else p
            AiProfileCodec.withSelectedModel(withCand, clean).copy(defaultModel = clean)
        }
    }

    fun addCandidateModel(profileId: String, modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        updateProfile(profileId) { p ->
            if (p.candidates.any { it.id == clean }) p
            else p.copy(candidates = p.candidates + ModelCandidate(clean))
        }
    }

    fun removeCandidateModel(profileId: String, modelId: String) {
        updateProfile(profileId) { p ->
            p.copy(candidates = p.candidates.filterNot { it.id == modelId })
        }
    }

    /** Replaces candidate list from model picker selection and adopts metadata for active model. */
    @Synchronized
    fun applyFetchedModels(profileId: String, selected: List<FetchedModel>) {
        updateProfile(profileId) { p ->
            val oldMap = p.candidates.associateBy { it.id }
            val mergedCandidates = selected.distinctBy { it.id }.map { fetched ->
                val existing = oldMap[fetched.id]?.toFetched()
                val meta = if (existing != null) ModelCatalogParser.enrich(fetched, existing) else fetched
                AiProfileCodec.fromFetched(meta)
            }
            val nextModel = when {
                mergedCandidates.any { it.id == p.model } -> p.model
                p.model.isNotBlank() && selected.none { it.id == p.model } && mergedCandidates.isEmpty() -> p.model
                mergedCandidates.isNotEmpty() -> mergedCandidates.first().id
                else -> p.model
            }
            val next = AiProfileCodec.withSelectedModel(p, nextModel)
            next.copy(
                candidates = mergedCandidates + if (next.model.isNotBlank() && mergedCandidates.none { it.id == next.model }) listOf(ModelCandidate(next.model)) else emptyList()
            )
        }
    }

    fun updateActiveModelParameters(contextWindow: Int, maxOutputTokens: Int, reasoningEffort: String) {
        val cleanEffort = reasoningEffort.trim()
        updateProfile(_activeProfileId.value) { p ->
            val updatedCandidates = p.candidates.map { c ->
                if (c.id == p.model) c.copy(contextWindow = contextWindow.coerceIn(0, 10_000_000), maxOutputTokens = maxOutputTokens.coerceIn(0, 2_000_000)) else c
            }
            p.copy(
                contextWindow = contextWindow.coerceIn(0, 10_000_000),
                maxOutputTokens = maxOutputTokens.coerceIn(0, 2_000_000),
                reasoningEffort = cleanEffort,
                candidates = updatedCandidates
            )
        }
    }

    fun setReasoningEffort(effort: String) {
        val clean = effort.trim()
        updateProfile(_activeProfileId.value) { it.copy(reasoningEffort = clean) }
    }

    fun setContextWindow(tokens: Int) {
        val v = tokens.coerceIn(0, 10_000_000)
        updateProfile(_activeProfileId.value) { p ->
            p.copy(
                contextWindow = v,
                candidates = p.candidates.map { if (it.id == p.model) it.copy(contextWindow = v) else it }
            )
        }
    }

    fun setMaxOutputTokens(tokens: Int) {
        val v = tokens.coerceIn(0, 2_000_000)
        updateProfile(_activeProfileId.value) { p ->
            p.copy(
                maxOutputTokens = v,
                candidates = p.candidates.map { if (it.id == p.model) it.copy(maxOutputTokens = v) else it }
            )
        }
    }

    fun setCustomSystemPrompt(value: String) {
        _customSystemPrompt.value = value
        prefs.edit().putString(KEY_CUSTOM_PROMPT, value).apply()
    }

    fun defaultToolPermission(toolName: String): ToolPermissionMode = when (toolName) {
        "submit_conversion_jobs" -> if (_autoExecuteJobs.value) ToolPermissionMode.ALLOW else ToolPermissionMode.ASK
        else -> ToolPermissionMode.ALLOW
    }

    fun permissionFor(toolName: String): ToolPermissionMode =
        _toolPermissionOverrides.value[toolName] ?: defaultToolPermission(toolName)

    fun setToolPermission(toolName: String, mode: ToolPermissionMode?) {
        val next = _toolPermissionOverrides.value.toMutableMap()
        if (mode == null) next.remove(toolName) else next[toolName] = mode
        _toolPermissionOverrides.value = next
        persistToolOverrides(next)
        refreshToolPermissionsFlow()
    }

    fun resetToolPermissions() {
        _toolPermissionOverrides.value = emptyMap()
        persistToolOverrides(emptyMap())
        refreshToolPermissionsFlow()
    }

    private fun persistToolOverrides(map: Map<String, ToolPermissionMode>) {
        val encoded = json.encodeToString(mapStringSerializer, map.mapValues { it.value.name })
        prefs.edit().putString(KEY_TOOL_PERM_OVERRIDES, encoded).apply()
    }

    private fun refreshToolPermissionsFlow() {
        _toolPermissions.value = knownTools.associate { it.first to permissionFor(it.first) }
    }

    fun setAutoExecuteJobs(value: Boolean) {
        _autoExecuteJobs.value = value
        prefs.edit().putBoolean(KEY_AUTO_EXECUTE, value).apply()
        refreshToolPermissionsFlow()
    }

    fun setNetworkDisabled(value: Boolean) {
        _networkDisabled.value = value
        prefs.edit().putBoolean(KEY_NETWORK_DISABLED, value).apply()
    }

    fun setProcessDefaultExpanded(value: Boolean) {
        _processDefaultExpanded.value = value
        prefs.edit().putBoolean(KEY_PROCESS_DEFAULT_EXPANDED, value).apply()
    }

    fun setImmersiveScrollEnabled(value: Boolean) {
        _immersiveScrollEnabled.value = value
        prefs.edit().putBoolean(KEY_IMMERSIVE_ENABLED, value).apply()
    }

    fun setImmersiveHideTopBar(value: Boolean) {
        _immersiveHideTopBar.value = value
        prefs.edit().putBoolean(KEY_IMMERSIVE_TOP_BAR, value).apply()
    }

    fun setImmersiveHideInput(value: Boolean) {
        _immersiveHideInput.value = value
        prefs.edit().putBoolean(KEY_IMMERSIVE_INPUT, value).apply()
    }

    fun setImmersiveHideBottomBar(value: Boolean) {
        _immersiveHideBottomBar.value = value
        prefs.edit().putBoolean(KEY_IMMERSIVE_BOTTOM_BAR, value).apply()
    }

    fun setNetworkToolsVisible(value: Boolean) {
        _networkToolsVisible.value = value
        prefs.edit().putBoolean(KEY_NETWORK_TOOLS_VISIBLE, value).apply()
    }

    fun setReasoningDefaultExpanded(value: Boolean) {
        _reasoningDefaultExpanded.value = value
        prefs.edit().putBoolean(KEY_REASONING_DEFAULT_EXPANDED, value).apply()
    }

    fun setAgentBottomTabEnabled(value: Boolean) {
        _agentBottomTabEnabled.value = value
        prefs.edit().putBoolean(KEY_AGENT_BOTTOM_TAB, value).apply()
    }

    fun setShowBackToBottomButton(value: Boolean) {
        _showBackToBottomButton.value = value
        prefs.edit().putBoolean(KEY_SHOW_BACK_TO_BOTTOM, value).apply()
    }

    fun setTempAutoCleanupEnabled(value: Boolean) {
        _tempAutoCleanupEnabled.value = value
        prefs.edit().putBoolean(KEY_TEMP_AUTO_CLEANUP, value).apply()
    }

    fun setTempAutoCleanupTurns(value: Int) {
        val v = com.yule.morph.agent.core.TempFilePolicy.clampIdleTurns(value)
        _tempAutoCleanupTurns.value = v
        prefs.edit().putInt(KEY_TEMP_AUTO_TURNS, v).apply()
    }

    fun setMaxSteps(value: Int) {
        val v = value.coerceIn(5, 60)
        _maxSteps.value = v
        prefs.edit().putInt(KEY_MAX_STEPS, v).apply()
    }
}
