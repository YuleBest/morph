package com.yule.morph.data

import android.content.Context
import android.content.SharedPreferences
import com.yule.morph.ui.FontOption
import com.yule.morph.ui.UiMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

object SettingsRepository {
    private const val PREFS_NAME = "morph_settings_v2"
    private const val KEY_UI_MODE = "ui_mode"
    private const val KEY_DARK_MODE = "dark_mode_override"
    private const val KEY_MATERIAL_MONET = "material_monet_enabled"
    private const val KEY_MATERIAL_SEED = "material_seed_color"
    private const val KEY_MIUIX_MONET = "miuix_monet_enabled"
    private const val KEY_MIUIX_KEY_COLOR = "miuix_key_color"
    private const val KEY_PALETTE = "theme_palette_style"
    private const val KEY_BLUR = "background_blur_enabled"
    private const val KEY_SQUIRCLE = "squircle_enabled"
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

    const val DEFAULT_MATERIAL_SEED: Int = 0xFF6750A4.toInt()
    const val DEFAULT_MIUIX_KEY: Int = 0xFF3482FF.toInt()

    private lateinit var prefs: SharedPreferences

    private val _uiMode = MutableStateFlow(UiMode.Material)
    val uiMode: StateFlow<UiMode> = _uiMode.asStateFlow()

    private val _darkModeOverride = MutableStateFlow(-1)
    val darkModeOverride: StateFlow<Int> = _darkModeOverride.asStateFlow()

    private val _materialMonetEnabled = MutableStateFlow(true)
    val materialMonetEnabled: StateFlow<Boolean> = _materialMonetEnabled.asStateFlow()

    private val _materialSeedColor = MutableStateFlow(DEFAULT_MATERIAL_SEED)
    val materialSeedColor: StateFlow<Int> = _materialSeedColor.asStateFlow()

    private val _miuixMonetEnabled = MutableStateFlow(false)
    val miuixMonetEnabled: StateFlow<Boolean> = _miuixMonetEnabled.asStateFlow()

    private val _miuixKeyColor = MutableStateFlow(DEFAULT_MIUIX_KEY)
    val miuixKeyColor: StateFlow<Int> = _miuixKeyColor.asStateFlow()

    private val _paletteStyle = MutableStateFlow(ThemePaletteStyle.TonalSpot)
    val paletteStyle: StateFlow<ThemePaletteStyle> = _paletteStyle.asStateFlow()

    private val _backgroundBlurEnabled = MutableStateFlow(true)
    val backgroundBlurEnabled: StateFlow<Boolean> = _backgroundBlurEnabled.asStateFlow()

    private val _squircleEnabled = MutableStateFlow(true)
    val squircleEnabled: StateFlow<Boolean> = _squircleEnabled.asStateFlow()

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

    private val _favoriteToolTitles = MutableStateFlow<List<String>>(emptyList())
    val favoriteToolTitles: StateFlow<List<String>> = _favoriteToolTitles.asStateFlow()

    private val _batteryPromptShown = MutableStateFlow(false)
    val batteryPromptShown: StateFlow<Boolean> = _batteryPromptShown.asStateFlow()

    private val _liveUpdateEnabled = MutableStateFlow(true)
    val liveUpdateEnabled: StateFlow<Boolean> = _liveUpdateEnabled.asStateFlow()

    private val _taskConcurrency = MutableStateFlow(2)
    val taskConcurrency: StateFlow<Int> = _taskConcurrency.asStateFlow()

    private val _outputTreeUri = MutableStateFlow<String?>(null)
    val outputTreeUri: StateFlow<String?> = _outputTreeUri.asStateFlow()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _uiMode.value = UiMode.fromValue(prefs.getString(KEY_UI_MODE, UiMode.DEFAULT_VALUE))
        _darkModeOverride.value = prefs.getInt(KEY_DARK_MODE, -1).coerceIn(-1, 1)
        _materialMonetEnabled.value = prefs.getBoolean(KEY_MATERIAL_MONET, true)
        _materialSeedColor.value = prefs.getInt(KEY_MATERIAL_SEED, DEFAULT_MATERIAL_SEED)
        _miuixMonetEnabled.value = prefs.getBoolean(KEY_MIUIX_MONET, false)
        _miuixKeyColor.value = prefs.getInt(KEY_MIUIX_KEY_COLOR, DEFAULT_MIUIX_KEY)
        _paletteStyle.value = enumPref(KEY_PALETTE, ThemePaletteStyle.TonalSpot)
        _backgroundBlurEnabled.value = prefs.getBoolean(KEY_BLUR, true)
        _squircleEnabled.value = prefs.getBoolean(KEY_SQUIRCLE, true)
        _batteryPromptShown.value = prefs.getBoolean(KEY_BATTERY_PROMPT, false)
        _favoriteToolTitles.value = parseFavoriteTitles(prefs.getString(KEY_FAVORITE_TOOLS, null))
        _fontOption.value = FontOption.fromValue(prefs.getString(KEY_FONT_OPTION, FontOption.GOOGLE_SANS_FLEX.value))
        _customFontPath.value = prefs.getString(KEY_CUSTOM_FONT_PATH, "") ?: ""
        _customFontName.value = prefs.getString(KEY_CUSTOM_FONT_NAME, "") ?: ""
        _monoFontEnabled.value = prefs.getBoolean(KEY_MONO_ENABLED, false)
        _monoFontCustom.value = prefs.getBoolean(KEY_MONO_CUSTOM, false)
        _monoFontPath.value = prefs.getString(KEY_MONO_FONT_PATH, "") ?: ""
        _monoFontName.value = prefs.getString(KEY_MONO_FONT_NAME, "") ?: ""
        _liveUpdateEnabled.value = prefs.getBoolean(KEY_LIVE_UPDATE, true)
        _taskConcurrency.value = prefs.getInt(KEY_CONCURRENCY, 2).coerceIn(1, 4)
        _outputTreeUri.value = prefs.getString(KEY_OUTPUT_TREE_URI, null)
    }

    private inline fun <reified T : Enum<T>> enumPref(key: String, fallback: T): T {
        val raw = prefs.getString(key, fallback.name) ?: fallback.name
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    fun setUiMode(value: UiMode) {
        _uiMode.value = value
        prefs.edit().putString(KEY_UI_MODE, value.value).apply()
    }

    fun setDarkModeOverride(value: Int) {
        val normalized = value.coerceIn(-1, 1)
        _darkModeOverride.value = normalized
        prefs.edit().putInt(KEY_DARK_MODE, normalized).apply()
    }

    fun setMaterialMonetEnabled(value: Boolean) {
        _materialMonetEnabled.value = value
        prefs.edit().putBoolean(KEY_MATERIAL_MONET, value).apply()
    }

    fun setMaterialSeedColor(value: Int) {
        _materialSeedColor.value = value
        prefs.edit().putInt(KEY_MATERIAL_SEED, value).apply()
    }

    fun setMiuixMonetEnabled(value: Boolean) {
        _miuixMonetEnabled.value = value
        prefs.edit().putBoolean(KEY_MIUIX_MONET, value).apply()
    }

    fun setMiuixKeyColor(value: Int) {
        _miuixKeyColor.value = value
        prefs.edit().putInt(KEY_MIUIX_KEY_COLOR, value).apply()
    }

    fun setPaletteStyle(value: ThemePaletteStyle) {
        _paletteStyle.value = value
        prefs.edit().putString(KEY_PALETTE, value.name).apply()
    }

    fun setBackgroundBlurEnabled(value: Boolean) {
        _backgroundBlurEnabled.value = value
        prefs.edit().putBoolean(KEY_BLUR, value).apply()
    }

    fun setSquircleEnabled(value: Boolean) {
        _squircleEnabled.value = value
        prefs.edit().putBoolean(KEY_SQUIRCLE, value).apply()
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

    fun toggleFavoriteTool(title: String) {
        val next = toggleFavoriteKey(_favoriteToolTitles.value, title)
        _favoriteToolTitles.value = next
        prefs.edit().putString(KEY_FAVORITE_TOOLS, next.joinToString("\n")).apply()
    }

    fun setBatteryPromptShown(value: Boolean) {
        _batteryPromptShown.value = value
        prefs.edit().putBoolean(KEY_BATTERY_PROMPT, value).apply()
    }

    fun setLiveUpdateEnabled(value: Boolean) {
        _liveUpdateEnabled.value = value
        prefs.edit().putBoolean(KEY_LIVE_UPDATE, value).apply()
    }

    fun setTaskConcurrency(value: Int) {
        val normalized = value.coerceIn(1, 4)
        _taskConcurrency.value = normalized
        prefs.edit().putInt(KEY_CONCURRENCY, normalized).apply()
    }

    fun setOutputTreeUri(uri: String?) {
        _outputTreeUri.value = uri
        prefs.edit().putString(KEY_OUTPUT_TREE_URI, uri).apply()
    }
}

internal const val MAX_FAVORITE_TOOLS = 50

internal fun parseFavoriteTitles(raw: String?): List<String> =
    raw?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct()?.take(MAX_FAVORITE_TOOLS)
        ?: emptyList()

/** Pure toggle helper: adding inserts at front (pinned order); removing deletes. */
internal fun toggleFavoriteKey(current: List<String>, title: String, max: Int = MAX_FAVORITE_TOOLS): List<String> {
    val clean = title.trim()
    if (clean.isEmpty()) return current.take(max)
    return if (current.contains(clean)) {
        current.filterNot { it == clean }
    } else {
        (listOf(clean) + current).take(max)
    }
}
