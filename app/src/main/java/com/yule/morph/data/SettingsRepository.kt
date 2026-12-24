package com.yule.morph.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

object SettingsRepository {
    private const val PREFS_NAME = "morph_settings"
    private const val KEY_DARK_MODE = "dark_mode_override"
    private const val KEY_MONET = "monet_enabled"
    private const val KEY_PALETTE = "theme_palette_style"
    private const val KEY_COLOR_SPEC = "theme_color_spec"
    private const val KEY_BLUR = "background_blur_enabled"
    private const val KEY_AMBIENT = "ambient_background_enabled"
    private const val KEY_SQUIRCLE = "squircle_enabled"
    private const val KEY_CONCURRENCY = "task_concurrency"
    private const val KEY_OUTPUT_TREE_URI = "output_tree_uri"

    private lateinit var prefs: SharedPreferences

    private val _darkModeOverride = MutableStateFlow(-1)
    val darkModeOverride: StateFlow<Int> = _darkModeOverride.asStateFlow()

    private val _monetEnabled = MutableStateFlow(true)
    val monetEnabled: StateFlow<Boolean> = _monetEnabled.asStateFlow()

    private val _paletteStyle = MutableStateFlow(ThemePaletteStyle.TonalSpot)
    val paletteStyle: StateFlow<ThemePaletteStyle> = _paletteStyle.asStateFlow()

    private val _colorSpec = MutableStateFlow(ThemeColorSpec.Spec2021)
    val colorSpec: StateFlow<ThemeColorSpec> = _colorSpec.asStateFlow()

    private val _backgroundBlurEnabled = MutableStateFlow(true)
    val backgroundBlurEnabled: StateFlow<Boolean> = _backgroundBlurEnabled.asStateFlow()

    private val _ambientBackgroundEnabled = MutableStateFlow(false)
    val ambientBackgroundEnabled: StateFlow<Boolean> = _ambientBackgroundEnabled.asStateFlow()

    private val _squircleEnabled = MutableStateFlow(true)
    val squircleEnabled: StateFlow<Boolean> = _squircleEnabled.asStateFlow()

    private val _taskConcurrency = MutableStateFlow(2)
    val taskConcurrency: StateFlow<Int> = _taskConcurrency.asStateFlow()

    private val _outputTreeUri = MutableStateFlow<String?>(null)
    val outputTreeUri: StateFlow<String?> = _outputTreeUri.asStateFlow()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _darkModeOverride.value = prefs.getInt(KEY_DARK_MODE, -1).coerceIn(-1, 1)
        _monetEnabled.value = prefs.getBoolean(KEY_MONET, true)
        _paletteStyle.value = enumPref(KEY_PALETTE, ThemePaletteStyle.TonalSpot)
        _colorSpec.value = enumPref(KEY_COLOR_SPEC, ThemeColorSpec.Spec2021)
        _backgroundBlurEnabled.value = prefs.getBoolean(KEY_BLUR, true)
        _ambientBackgroundEnabled.value = prefs.getBoolean(KEY_AMBIENT, false)
        _squircleEnabled.value = prefs.getBoolean(KEY_SQUIRCLE, true)
        _taskConcurrency.value = prefs.getInt(KEY_CONCURRENCY, 2).coerceIn(1, 4)
        _outputTreeUri.value = prefs.getString(KEY_OUTPUT_TREE_URI, null)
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

    fun setMonetEnabled(value: Boolean) {
        _monetEnabled.value = value
        prefs.edit().putBoolean(KEY_MONET, value).apply()
    }

    fun setPaletteStyle(value: ThemePaletteStyle) {
        _paletteStyle.value = value
        prefs.edit().putString(KEY_PALETTE, value.name).apply()
    }

    fun setColorSpec(value: ThemeColorSpec) {
        _colorSpec.value = value
        prefs.edit().putString(KEY_COLOR_SPEC, value.name).apply()
    }

    fun setBackgroundBlurEnabled(value: Boolean) {
        _backgroundBlurEnabled.value = value
        prefs.edit().putBoolean(KEY_BLUR, value).apply()
    }

    fun setAmbientBackgroundEnabled(value: Boolean) {
        _ambientBackgroundEnabled.value = value
        prefs.edit().putBoolean(KEY_AMBIENT, value).apply()
    }

    fun setSquircleEnabled(value: Boolean) {
        _squircleEnabled.value = value
        prefs.edit().putBoolean(KEY_SQUIRCLE, value).apply()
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
