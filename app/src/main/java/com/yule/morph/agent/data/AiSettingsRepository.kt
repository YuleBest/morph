package com.yule.morph.agent.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        keyStore = ApiKeyStore(app)
        _providerId.value = prefs.getString(KEY_PROVIDER_ID, "deepseek") ?: "deepseek"
        _baseUrl.value = prefs.getString(KEY_BASE_URL, "https://api.deepseek.com/v1") ?: "https://api.deepseek.com/v1"
        _model.value = prefs.getString(KEY_MODEL, "deepseek-chat") ?: "deepseek-chat"
        _autoExecuteJobs.value = prefs.getBoolean(KEY_AUTO_EXECUTE, false)
        _networkDisabled.value = prefs.getBoolean(KEY_NETWORK_DISABLED, false)
        _maxSteps.value = prefs.getInt(KEY_MAX_STEPS, 20).coerceIn(5, 60)
        _processDefaultExpanded.value = prefs.getBoolean(KEY_PROCESS_DEFAULT_EXPANDED, false)
        _hasApiKey.value = keyStore.hasKey()
        initialized = true
    }

    fun isConfigured(): Boolean =
        _baseUrl.value.trim().isNotEmpty() && _model.value.trim().isNotEmpty() && !apiKey().isNullOrBlank()

    fun apiKey(): String? = keyStore.load()

    fun setApiKey(value: String): Boolean {
        val ok = keyStore.save(value)
        if (ok) _hasApiKey.value = keyStore.hasKey()
        return ok
    }

    fun clearApiKey() {
        keyStore.clear()
        _hasApiKey.value = false
    }

    fun selectProviderPreset(preset: ProviderPreset) {
        val oldPreset = currentPreset()
        _providerId.value = preset.id
        prefs.edit().putString(KEY_PROVIDER_ID, preset.id).apply()
        if (preset.baseUrl.isNotEmpty()) setBaseUrl(preset.baseUrl)
        val shouldReplaceModel = preset.defaultModel.isNotEmpty() &&
            (_model.value.isBlank() || oldPreset == null || _model.value in oldPreset.modelSuggestions || _model.value == oldPreset.defaultModel)
        if (shouldReplaceModel) setModel(preset.defaultModel)
    }

    fun currentPreset(): ProviderPreset? = providerPresets.firstOrNull { it.id == _providerId.value }

    fun setBaseUrl(value: String) {
        _baseUrl.value = value.trim()
        prefs.edit().putString(KEY_BASE_URL, _baseUrl.value).apply()
    }

    fun setModel(value: String) {
        _model.value = value.trim()
        prefs.edit().putString(KEY_MODEL, _model.value).apply()
    }

    fun setAutoExecuteJobs(value: Boolean) {
        _autoExecuteJobs.value = value
        prefs.edit().putBoolean(KEY_AUTO_EXECUTE, value).apply()
    }

    fun setNetworkDisabled(value: Boolean) {
        _networkDisabled.value = value
        prefs.edit().putBoolean(KEY_NETWORK_DISABLED, value).apply()
    }

    fun setProcessDefaultExpanded(value: Boolean) {
        _processDefaultExpanded.value = value
        prefs.edit().putBoolean(KEY_PROCESS_DEFAULT_EXPANDED, value).apply()
    }

    fun setMaxSteps(value: Int) {
        val v = value.coerceIn(5, 60)
        _maxSteps.value = v
        prefs.edit().putInt(KEY_MAX_STEPS, v).apply()
    }
}
