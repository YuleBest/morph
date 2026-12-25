package com.yule.morph.data

import android.content.Context
import android.content.SharedPreferences
import com.yule.morph.ui.FontOption
import com.yule.morph.ui.HomeBlock
import com.yule.morph.ui.moveHomeBlock
import com.yule.morph.ui.normalizeHomeBlockOrder
import com.yule.morph.ui.removeHomeBlock
import com.yule.morph.ui.restoreHomeBlock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PaletteStyle(val label: String) {
    TonalSpot("柔和色调"),
    Neutral("中性简约"),
    Vibrant("鲜明活泼"),
    Expressive("表现力")
}

object SettingsRepository {
    private const val PREFS_NAME = "morph_settings_v2"
    private const val KEY_DARK_MODE = "dark_mode_override"
    private const val KEY_PURE_BLACK_BG = "pure_black_background"
    private const val KEY_PREDICTIVE_BACK = "predictive_back_enabled"
    private const val KEY_UI_SCALE_PERCENT = "ui_scale_percent"
    private const val KEY_MONET = "monet_enabled"
    private const val KEY_SEED_COLOR = "material_seed_color"
    private const val KEY_PALETTE = "theme_palette_style"
    private const val KEY_CONCURRENCY = "task_concurrency"
    private const val KEY_LIVE_UPDATE = "live_update_enabled"
    private const val KEY_BATTERY_PROMPT = "battery_prompt_shown"
    private const val KEY_FAVORITE_TOOLS = "favorite_tool_titles"
    private const val KEY_FONT_OPTION = "font_option"
    private const val KEY_CUSTOM_FONT_PATH = "custom_font_path"
    private const val KEY_CUSTOM_FONT_NAME = "custom_font_name"
    private const val KEY_MONO_ENABLED = "mono_font_enabled"
    private const val KEY_MONO_CUSTOM = "mono_font_custom"
    private const val KEY_MONO_FONT_PATH = "mono_font_path"
    private const val KEY_MONO_FONT_NAME = "mono_font_name"
    private const val KEY_OUTPUT_TREE_URI = "output_tree_uri"
    private const val KEY_HOME_BLOCKS = "home_layout_blocks"
    private const val KEY_AGENT_HOME_MIGRATED = "agent_home_block_migrated"

    const val DEFAULT_SEED: Int = 0xFF6750A4.toInt()

    const val MIN_CONCURRENCY = 1
    const val MAX_CONCURRENCY = 8
    const val MIN_UI_SCALE = 85
    const val MAX_UI_SCALE = 115

    fun clampTaskConcurrency(value: Int): Int = value.coerceIn(MIN_CONCURRENCY, MAX_CONCURRENCY)
    fun clampUiScalePercent(value: Int): Int = value.coerceIn(MIN_UI_SCALE, MAX_UI_SCALE)

    private lateinit var prefs: SharedPreferences

    private val _darkModeOverride = MutableStateFlow(-1)
    val darkModeOverride: StateFlow<Int> = _darkModeOverride.asStateFlow()

    private val _pureBlackBackground = MutableStateFlow(false)
    val pureBlackBackground: StateFlow<Boolean> = _pureBlackBackground.asStateFlow()

    private val _predictiveBackEnabled = MutableStateFlow(true)
    val predictiveBackEnabled: StateFlow<Boolean> = _predictiveBackEnabled.asStateFlow()

    private val _uiScalePercent = MutableStateFlow(100)
    val uiScalePercent: StateFlow<Int> = _uiScalePercent.asStateFlow()

    private val _monetEnabled = MutableStateFlow(true)
    val monetEnabled: StateFlow<Boolean> = _monetEnabled.asStateFlow()

    private val _seedColor = MutableStateFlow(DEFAULT_SEED)
    val seedColor: StateFlow<Int> = _seedColor.asStateFlow()

    private val _paletteStyle = MutableStateFlow(PaletteStyle.TonalSpot)
    val paletteStyle: StateFlow<PaletteStyle> = _paletteStyle.asStateFlow()

    private val _taskConcurrency = MutableStateFlow(2)
    val taskConcurrency: StateFlow<Int> = _taskConcurrency.asStateFlow()

    private val _liveUpdateEnabled = MutableStateFlow(true)
    val liveUpdateEnabled: StateFlow<Boolean> = _liveUpdateEnabled.asStateFlow()

    private val _batteryPromptShown = MutableStateFlow(false)
    val batteryPromptShown: StateFlow<Boolean> = _batteryPromptShown.asStateFlow()

    private val _favoriteToolTitles = MutableStateFlow<List<String>>(emptyList())
    val favoriteToolTitles: StateFlow<List<String>> = _favoriteToolTitles.asStateFlow()

    private val _fontOption = MutableStateFlow(FontOption.GOOGLE_SANS_FLEX)
    val fontOption: StateFlow<FontOption> = _fontOption.asStateFlow()

    private val _customFontPath = MutableStateFlow("")
    val customFontPath: StateFlow<String> = _customFontPath.asStateFlow()

    private val _customFontName = MutableStateFlow("")
    val customFontName: StateFlow<String> = _customFontName.asStateFlow()

    private val _monoFontEnabled = MutableStateFlow(false)
    val monoFontEnabled: StateFlow<Boolean> = _monoFontEnabled.asStateFlow()

    private val _monoFontCustom = MutableStateFlow(false)
    val monoFontCustom: StateFlow<Boolean> = _monoFontCustom.asStateFlow()

    private val _monoFontPath = MutableStateFlow("")
    val monoFontPath: StateFlow<String> = _monoFontPath.asStateFlow()

    private val _monoFontName = MutableStateFlow("")
    val monoFontName: StateFlow<String> = _monoFontName.asStateFlow()

    private val _homeBlocks = MutableStateFlow<List<HomeBlock>>(HomeBlock.defaultOrder())
    val homeBlocks: StateFlow<List<HomeBlock>> = _homeBlocks.asStateFlow()

    private val _outputTreeUri = MutableStateFlow<String?>(null)
    val outputTreeUri: StateFlow<String?> = _outputTreeUri.asStateFlow()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _darkModeOverride.value = prefs.getInt(KEY_DARK_MODE, -1).coerceIn(-1, 1)
        _pureBlackBackground.value = prefs.getBoolean(KEY_PURE_BLACK_BG, false)
        _predictiveBackEnabled.value = prefs.getBoolean(KEY_PREDICTIVE_BACK, true)
        _uiScalePercent.value = clampUiScalePercent(prefs.getInt(KEY_UI_SCALE_PERCENT, 100))
        _monetEnabled.value = prefs.getBoolean(KEY_MONET, true)
        _seedColor.value = prefs.getInt(KEY_SEED_COLOR, DEFAULT_SEED)
        _paletteStyle.value = enumPref(KEY_PALETTE, PaletteStyle.TonalSpot)
        _taskConcurrency.value = clampTaskConcurrency(prefs.getInt(KEY_CONCURRENCY, 2))
        _liveUpdateEnabled.value = prefs.getBoolean(KEY_LIVE_UPDATE, true)
        _batteryPromptShown.value = prefs.getBoolean(KEY_BATTERY_PROMPT, false)
        _favoriteToolTitles.value = parseFavoriteTitles(prefs.getString(KEY_FAVORITE_TOOLS, null))
        _fontOption.value = FontOption.fromValue(prefs.getString(KEY_FONT_OPTION, FontOption.GOOGLE_SANS_FLEX.value))
        _customFontPath.value = prefs.getString(KEY_CUSTOM_FONT_PATH, "") ?: ""
        _customFontName.value = prefs.getString(KEY_CUSTOM_FONT_NAME, "") ?: ""
        _monoFontEnabled.value = prefs.getBoolean(KEY_MONO_ENABLED, false)
        _monoFontCustom.value = prefs.getBoolean(KEY_MONO_CUSTOM, false)
        _monoFontPath.value = prefs.getString(KEY_MONO_FONT_PATH, "") ?: ""
        _monoFontName.value = prefs.getString(KEY_MONO_FONT_NAME, "") ?: ""
        _outputTreeUri.value = prefs.getString(KEY_OUTPUT_TREE_URI, null)
        val savedBlocks = prefs.getString(KEY_HOME_BLOCKS, null)?.split(',')?.filter { it.isNotBlank() }
        val baseBlocks = if (savedBlocks != null) normalizeHomeBlockOrder(savedBlocks) else HomeBlock.defaultOrder()
        val alreadyMigrated = prefs.getBoolean(KEY_AGENT_HOME_MIGRATED, false)
        val (migratedBlocks, migratedFlag) = com.yule.morph.ui.migrateHomeBlocksWithAgent(baseBlocks, alreadyMigrated)
        _homeBlocks.value = migratedBlocks
        if (migratedFlag != alreadyMigrated || (savedBlocks == null && !alreadyMigrated)) {
            prefs.edit()
                .putBoolean(KEY_AGENT_HOME_MIGRATED, migratedFlag)
                .putString(KEY_HOME_BLOCKS, migratedBlocks.joinToString(",") { it.value })
                .apply()
        } else if (!alreadyMigrated) {
            prefs.edit().putBoolean(KEY_AGENT_HOME_MIGRATED, true).apply()
        }
    }

    private inline fun <reified T : Enum<T>> enumPref(key: String, fallback: T): T {
        val raw = prefs.getString(key, fallback.name) ?: fallback.name
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    fun setDarkModeOverride(value: Int) {
        val normalized = value.coerceIn(-1, 1)
        _darkModeOverride.value = normalized
        prefs.edit().putInt(KEY_DARK_MODE, normalized).apply()
    }

    fun setPureBlackBackground(value: Boolean) {
        _pureBlackBackground.value = value
        prefs.edit().putBoolean(KEY_PURE_BLACK_BG, value).apply()
    }

    fun setPredictiveBackEnabled(value: Boolean) {
        _predictiveBackEnabled.value = value
        prefs.edit().putBoolean(KEY_PREDICTIVE_BACK, value).apply()
    }

    fun setUiScalePercent(value: Int) {
        val normalized = clampUiScalePercent(value)
        _uiScalePercent.value = normalized
        prefs.edit().putInt(KEY_UI_SCALE_PERCENT, normalized).apply()
    }

    fun setMonetEnabled(value: Boolean) {
        _monetEnabled.value = value
        prefs.edit().putBoolean(KEY_MONET, value).apply()
    }

    fun setSeedColor(value: Int) {
        _seedColor.value = value
        prefs.edit().putInt(KEY_SEED_COLOR, value).apply()
    }

    fun setPaletteStyle(value: PaletteStyle) {
        _paletteStyle.value = value
        prefs.edit().putString(KEY_PALETTE, value.name).apply()
    }

    fun setTaskConcurrency(value: Int) {
        val normalized = clampTaskConcurrency(value)
        _taskConcurrency.value = normalized
        prefs.edit().putInt(KEY_CONCURRENCY, normalized).apply()
    }

    fun setLiveUpdateEnabled(value: Boolean) {
        _liveUpdateEnabled.value = value
        prefs.edit().putBoolean(KEY_LIVE_UPDATE, value).apply()
    }

    fun setBatteryPromptShown(value: Boolean) {
        _batteryPromptShown.value = value
        prefs.edit().putBoolean(KEY_BATTERY_PROMPT, value).apply()
    }

    fun setFontOption(value: FontOption) {
        _fontOption.value = value
        prefs.edit().putString(KEY_FONT_OPTION, value.value).apply()
    }

    fun setCustomFont(path: String, displayName: String) {
        _customFontPath.value = path
        _customFontName.value = displayName
        prefs.edit().putString(KEY_CUSTOM_FONT_PATH, path).putString(KEY_CUSTOM_FONT_NAME, displayName).apply()
    }

    fun setMonoFontEnabled(value: Boolean) {
        _monoFontEnabled.value = value
        prefs.edit().putBoolean(KEY_MONO_ENABLED, value).apply()
    }

    fun setMonoFontCustom(value: Boolean) {
        _monoFontCustom.value = value
        prefs.edit().putBoolean(KEY_MONO_CUSTOM, value).apply()
    }

    fun setMonoFont(path: String, displayName: String) {
        _monoFontPath.value = path
        _monoFontName.value = displayName
        prefs.edit().putString(KEY_MONO_FONT_PATH, path).putString(KEY_MONO_FONT_NAME, displayName).apply()
    }

    private fun persistHomeBlocks(next: List<HomeBlock>) {
        val normalized = normalizeHomeBlockOrder(next.map { it.value })
        _homeBlocks.value = normalized
        prefs.edit().putString(KEY_HOME_BLOCKS, normalized.joinToString(",") { it.value }).apply()
    }

    fun moveHomeBlockAt(index: Int, delta: Int) = persistHomeBlocks(moveHomeBlock(_homeBlocks.value, index, delta))
    fun hideHomeBlock(block: HomeBlock) = persistHomeBlocks(removeHomeBlock(_homeBlocks.value, block))
    fun restoreHomeBlock(block: HomeBlock) = persistHomeBlocks(restoreHomeBlock(_homeBlocks.value, block))
    fun resetHomeBlocks() = persistHomeBlocks(HomeBlock.defaultOrder())

    fun setOutputTreeUri(uri: String?) {
        _outputTreeUri.value = uri
        prefs.edit().putString(KEY_OUTPUT_TREE_URI, uri).apply()
    }

    fun toggleFavoriteTool(title: String) {
        val next = toggleFavoriteKey(_favoriteToolTitles.value, title)
        _favoriteToolTitles.value = next
        prefs.edit().putString(KEY_FAVORITE_TOOLS, next.joinToString("\n")).apply()
    }
}

internal const val MAX_FAVORITE_TOOLS = 50

internal fun parseFavoriteTitles(raw: String?): List<String> =
    raw?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct()?.take(MAX_FAVORITE_TOOLS)
        ?: emptyList()

internal fun toggleFavoriteKey(current: List<String>, title: String, max: Int = MAX_FAVORITE_TOOLS): List<String> {
    val clean = title.trim()
    if (clean.isEmpty()) return current.take(max)
    return if (current.contains(clean)) {
        current.filterNot { it == clean }
    } else {
        (listOf(clean) + current).take(max)
    }

}
