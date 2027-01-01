package com.eli.thekeyboard

import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class KeyboardThemeOption(val displayName: String) {
    AUTO("System Auto"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED_BLACK("AMOLED Black")
}

enum class KeyShapeOption(val displayName: String, val cornerDp: Int) {
    ROUNDED("Classic (8dp)", 8),
    MODERN_SOFT("Modern (12dp)", 12),
    PILL("Expressive Pill", 26),
    FLAT_BORDERLESS("Borderless", 8)
}

enum class OneHandedMode(val displayName: String) {
    OFF("Full Width"),
    LEFT("Left Docked"),
    RIGHT("Right Docked")
}

enum class LanguageMode(val code: String, val shortBadge: String, val displayName: String, val spacebarLabel: String) {
    EN_US("en_US", "EN", "English (US)", "English"),
    ZH_CN("zh_CN", "中", "中文 (简体拼音)", "简体拼音"),
    KO_KR("ko_KR", "한", "한국어 (두벌식)", "한국어")
}

enum class KeyboardColorTheme(val displayName: String, val lightColor: Long, val darkColor: Long) {
    DEFAULT("Indigo", 0xFF5B4FCF, 0xFFC8BFFF),
    BLUE("Ocean Blue", 0xFF1976D2, 0xFF90CAF9),
    GREEN("Forest", 0xFF2E7D32, 0xFFA5D6A7),
    RED("Crimson", 0xFFD32F2F, 0xFFEF9A9A),
    ORANGE("Sunset", 0xFFEF6C00, 0xFFFFCC80),
    PINK("Sakura", 0xFFC2185B, 0xFFF48FB1),
    TEAL("Jade Teal", 0xFF00796B, 0xFF80CBC4),
    CYAN("Glacier", 0xFF0097A7, 0xFF80DEEA),
    AMBER("Gold", 0xFFF9A825, 0xFFFFE082),
    DEEP_PURPLE("Violet", 0xFF512DA8, 0xFFB39DDB),
    BROWN("Espresso", 0xFF5D4037, 0xFFBCAAA4),
    SLATE("Slate", 0xFF455A64, 0xFFB0BEC5)
}

class KeyboardSettings(context: Context) {
    // Use Device Protected Storage so the keyboard works on the lockscreen during Direct Boot
    private val storageContext: Context = run {
        val dpContext = context.createDeviceProtectedStorageContext()
        val um = context.getSystemService(Context.USER_SERVICE) as? UserManager
        if (um?.isUserUnlocked == true) {
            dpContext.moveSharedPreferencesFrom(context, "keyboard_settings")
        }
        dpContext
    }

    private val prefs: SharedPreferences =
        storageContext.getSharedPreferences("keyboard_settings", Context.MODE_PRIVATE)

    // Appearance & Shape
    private val _themeOption = MutableStateFlow(getSavedTheme())
    val themeOption: StateFlow<KeyboardThemeOption> = _themeOption

    private val _dynamicColor = MutableStateFlow(prefs.getBoolean("dynamic_color", true))
    val dynamicColor: StateFlow<Boolean> = _dynamicColor

    private val _colorTheme = MutableStateFlow(getSavedColorTheme())
    val colorTheme: StateFlow<KeyboardColorTheme> = _colorTheme

    private val _keyShape = MutableStateFlow(getSavedKeyShape())
    val keyShape: StateFlow<KeyShapeOption> = _keyShape

    private val _showKeyBorders = MutableStateFlow(prefs.getBoolean("show_key_borders", true))
    val showKeyBorders: StateFlow<Boolean> = _showKeyBorders

    private val _showKeyShadows = MutableStateFlow(prefs.getBoolean("show_key_shadows", true))
    val showKeyShadows: StateFlow<Boolean> = _showKeyShadows

    private val _keyboardHeightScale = MutableStateFlow(prefs.getFloat("keyboard_height_scale", 1.0f))
    val keyboardHeightScale: StateFlow<Float> = _keyboardHeightScale

    private val _keyboardLeftInsetDp = MutableStateFlow(prefs.getInt("keyboard_left_inset_dp", 0))
    val keyboardLeftInsetDp: StateFlow<Int> = _keyboardLeftInsetDp

    private val _keyboardRightInsetDp = MutableStateFlow(prefs.getInt("keyboard_right_inset_dp", 0))
    val keyboardRightInsetDp: StateFlow<Int> = _keyboardRightInsetDp

    private val _keyFontSizeScale = MutableStateFlow(prefs.getFloat("key_font_size_scale", 1.0f))
    val keyFontSizeScale: StateFlow<Float> = _keyFontSizeScale

    private val _bottomPaddingDp = MutableStateFlow(prefs.getInt("bottom_padding_dp", 4))
    val bottomPaddingDp: StateFlow<Int> = _bottomPaddingDp

    private val _oneHandedMode = MutableStateFlow(getSavedOneHandedMode())
    val oneHandedMode: StateFlow<OneHandedMode> = _oneHandedMode

    // Languages & Layout
    private val _activeLanguage = MutableStateFlow(getSavedLanguage())
    val activeLanguage: StateFlow<LanguageMode> = _activeLanguage

    private val _enabledLanguages = MutableStateFlow(getSavedEnabledLanguages())
    val enabledLanguages: StateFlow<Set<LanguageMode>> = _enabledLanguages

    private val _showNumberRow = MutableStateFlow(prefs.getBoolean("show_number_row", true))
    val showNumberRow: StateFlow<Boolean> = _showNumberRow

    private val _showSecondaryKeyHints = MutableStateFlow(prefs.getBoolean("show_secondary_key_hints", true))
    val showSecondaryKeyHints: StateFlow<Boolean> = _showSecondaryKeyHints

    // Intelligence, Autocorrect & Glide
    private val _autoCapitalize = MutableStateFlow(prefs.getBoolean("auto_capitalize", true))
    val autoCapitalize: StateFlow<Boolean> = _autoCapitalize

    private val _autoCorrect = MutableStateFlow(prefs.getBoolean("auto_correct", true))
    val autoCorrect: StateFlow<Boolean> = _autoCorrect

    private val _showSuggestions = MutableStateFlow(prefs.getBoolean("show_suggestions", true))
    val showSuggestions: StateFlow<Boolean> = _showSuggestions

    private val _doubleSpacePeriod = MutableStateFlow(prefs.getBoolean("double_space_period", true))
    val doubleSpacePeriod: StateFlow<Boolean> = _doubleSpacePeriod

    private val _autoSpaceAfterPunctuation = MutableStateFlow(prefs.getBoolean("auto_space_after_punctuation", false))
    val autoSpaceAfterPunctuation: StateFlow<Boolean> = _autoSpaceAfterPunctuation

    private val _glideTyping = MutableStateFlow(prefs.getBoolean("glide_typing", true))
    val glideTyping: StateFlow<Boolean> = _glideTyping

    private val _showGlideTrail = MutableStateFlow(prefs.getBoolean("show_glide_trail", true))
    val showGlideTrail: StateFlow<Boolean> = _showGlideTrail

    private val _undoAutocorrectOnBackspace = MutableStateFlow(prefs.getBoolean("undo_autocorrect_backspace", true))
    val undoAutocorrectOnBackspace: StateFlow<Boolean> = _undoAutocorrectOnBackspace

    private val _fuzzyPinyin = MutableStateFlow(prefs.getBoolean("fuzzy_pinyin", true))
    val fuzzyPinyin: StateFlow<Boolean> = _fuzzyPinyin

    private val _chineseFullWidthPunctuation = MutableStateFlow(prefs.getBoolean("chinese_full_width_punct", true))
    val chineseFullWidthPunctuation: StateFlow<Boolean> = _chineseFullWidthPunctuation

    private val _koreanDoubleTapTwin = MutableStateFlow(prefs.getBoolean("korean_double_tap_twin", false))
    val koreanDoubleTapTwin: StateFlow<Boolean> = _koreanDoubleTapTwin

    // Feedback & Gestures
    private val _vibrationMs = MutableStateFlow(prefs.getInt("vibration_ms", 18))
    val vibrationMs: StateFlow<Int> = _vibrationMs

    private val _keypressSounds = MutableStateFlow(prefs.getBoolean("keypress_sounds", false))
    val keypressSounds: StateFlow<Boolean> = _keypressSounds

    private val _keyPopups = MutableStateFlow(prefs.getBoolean("key_popups", true))
    val keyPopups: StateFlow<Boolean> = _keyPopups

    private val _longPressMs = MutableStateFlow(prefs.getInt("long_press_ms", 250))
    val longPressMs: StateFlow<Int> = _longPressMs

    private val _swipeToDelete = MutableStateFlow(prefs.getBoolean("swipe_to_delete", true))
    val swipeToDelete: StateFlow<Boolean> = _swipeToDelete

    private val _spacebarCursorControl = MutableStateFlow(prefs.getBoolean("spacebar_cursor_control", true))
    val spacebarCursorControl: StateFlow<Boolean> = _spacebarCursorControl

    // User Data
    private val _personalDictionary = MutableStateFlow(getSavedDictionary())
    val personalDictionary: StateFlow<Set<String>> = _personalDictionary

    private val _learnedWords = MutableStateFlow(getSavedStringSet("learned_words"))
    val learnedWords: StateFlow<Set<String>> = _learnedWords

    private val _blockedSuggestions = MutableStateFlow(getSavedStringSet("blocked_suggestions"))
    val blockedSuggestions: StateFlow<Set<String>> = _blockedSuggestions

    private val _textShortcuts = MutableStateFlow(getSavedShortcuts())
    val textShortcuts: StateFlow<Map<String, String>> = _textShortcuts

    private val _recentEmojis = MutableStateFlow(getSavedList("recent_emojis"))
    val recentEmojis: StateFlow<List<String>> = _recentEmojis

    private val _pinnedClips = MutableStateFlow(getSavedList("pinned_clips"))
    val pinnedClips: StateFlow<List<String>> = _pinnedClips

    private val _clipboardHistory = MutableStateFlow(getSavedList("clipboard_history"))
    val clipboardHistory: StateFlow<List<String>> = _clipboardHistory

    private val preferenceChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        when (key) {
            "theme_option" -> _themeOption.value = getSavedTheme()
            "dynamic_color" -> _dynamicColor.value = sp.getBoolean("dynamic_color", true)
            "color_theme" -> _colorTheme.value = getSavedColorTheme()
            "key_shape" -> _keyShape.value = getSavedKeyShape()
            "show_key_borders" -> _showKeyBorders.value = sp.getBoolean("show_key_borders", true)
            "show_key_shadows" -> _showKeyShadows.value = sp.getBoolean("show_key_shadows", true)
            "keyboard_height_scale" -> _keyboardHeightScale.value = sp.getFloat("keyboard_height_scale", 1.0f)
            "keyboard_left_inset_dp" -> _keyboardLeftInsetDp.value = sp.getInt("keyboard_left_inset_dp", 0)
            "keyboard_right_inset_dp" -> _keyboardRightInsetDp.value = sp.getInt("keyboard_right_inset_dp", 0)
            "key_font_size_scale" -> _keyFontSizeScale.value = sp.getFloat("key_font_size_scale", 1.0f)
            "bottom_padding_dp" -> _bottomPaddingDp.value = sp.getInt("bottom_padding_dp", 4)
            "one_handed_mode" -> _oneHandedMode.value = getSavedOneHandedMode()
            "active_language" -> _activeLanguage.value = getSavedLanguage()
            "enabled_languages" -> _enabledLanguages.value = getSavedEnabledLanguages()
            "show_number_row" -> _showNumberRow.value = sp.getBoolean("show_number_row", true)
            "show_secondary_key_hints" -> _showSecondaryKeyHints.value = sp.getBoolean("show_secondary_key_hints", true)
            "auto_capitalize" -> _autoCapitalize.value = sp.getBoolean("auto_capitalize", true)
            "auto_correct" -> _autoCorrect.value = sp.getBoolean("auto_correct", true)
            "show_suggestions" -> _showSuggestions.value = sp.getBoolean("show_suggestions", true)
            "double_space_period" -> _doubleSpacePeriod.value = sp.getBoolean("double_space_period", true)
            "auto_space_after_punctuation" -> _autoSpaceAfterPunctuation.value = sp.getBoolean("auto_space_after_punctuation", false)
            "glide_typing" -> _glideTyping.value = sp.getBoolean("glide_typing", true)
            "show_glide_trail" -> _showGlideTrail.value = sp.getBoolean("show_glide_trail", true)
            "undo_autocorrect_backspace" -> _undoAutocorrectOnBackspace.value = sp.getBoolean("undo_autocorrect_backspace", true)
            "fuzzy_pinyin" -> _fuzzyPinyin.value = sp.getBoolean("fuzzy_pinyin", true)
            "chinese_full_width_punct" -> _chineseFullWidthPunctuation.value = sp.getBoolean("chinese_full_width_punct", true)
            "korean_double_tap_twin" -> _koreanDoubleTapTwin.value = sp.getBoolean("korean_double_tap_twin", false)
            "vibration_ms" -> _vibrationMs.value = sp.getInt("vibration_ms", 18)
            "keypress_sounds" -> _keypressSounds.value = sp.getBoolean("keypress_sounds", false)
            "key_popups" -> _keyPopups.value = sp.getBoolean("key_popups", true)
            "long_press_ms" -> _longPressMs.value = sp.getInt("long_press_ms", 250)
            "swipe_to_delete" -> _swipeToDelete.value = sp.getBoolean("swipe_to_delete", true)
            "spacebar_cursor_control" -> _spacebarCursorControl.value = sp.getBoolean("spacebar_cursor_control", true)
            "personal_dictionary" -> _personalDictionary.value = getSavedDictionary()
            "learned_words" -> _learnedWords.value = getSavedStringSet("learned_words")
            "blocked_suggestions" -> _blockedSuggestions.value = getSavedStringSet("blocked_suggestions")
            "text_shortcuts" -> _textShortcuts.value = getSavedShortcuts()
            "recent_emojis" -> _recentEmojis.value = getSavedList("recent_emojis")
            "pinned_clips" -> _pinnedClips.value = getSavedList("pinned_clips")
            "clipboard_history" -> _clipboardHistory.value = getSavedList("clipboard_history")
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(preferenceChangeListener)
    }

    private fun getSavedTheme(): KeyboardThemeOption =
        runCatching { KeyboardThemeOption.valueOf(prefs.getString("theme_option", KeyboardThemeOption.AUTO.name)!!) }
            .getOrDefault(KeyboardThemeOption.AUTO)

    private fun getSavedColorTheme(): KeyboardColorTheme =
        runCatching { KeyboardColorTheme.valueOf(prefs.getString("color_theme", KeyboardColorTheme.DEFAULT.name)!!) }
            .getOrDefault(KeyboardColorTheme.DEFAULT)

    private fun getSavedKeyShape(): KeyShapeOption =
        runCatching { KeyShapeOption.valueOf(prefs.getString("key_shape", KeyShapeOption.MODERN_SOFT.name)!!) }
            .getOrDefault(KeyShapeOption.MODERN_SOFT)

    private fun getSavedOneHandedMode(): OneHandedMode =
        runCatching { OneHandedMode.valueOf(prefs.getString("one_handed_mode", OneHandedMode.OFF.name)!!) }
            .getOrDefault(OneHandedMode.OFF)

    private fun getSavedLanguage(): LanguageMode =
        runCatching { LanguageMode.valueOf(prefs.getString("active_language", LanguageMode.EN_US.name)!!) }
            .getOrDefault(LanguageMode.EN_US)

    private fun getSavedEnabledLanguages(): Set<LanguageMode> {
        val saved = prefs.getStringSet("enabled_languages", null)
        if (saved.isNullOrEmpty()) return LanguageMode.entries.toSet()
        val parsed = saved.mapNotNull { name -> runCatching { LanguageMode.valueOf(name) }.getOrNull() }.toSet()
        return parsed.ifEmpty { LanguageMode.entries.toSet() }
    }

    private fun getSavedDictionary(): Set<String> =
        prefs.getStringSet("personal_dictionary", emptySet())?.toSet() ?: emptySet()

    private fun getSavedStringSet(key: String): Set<String> =
        prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()

    private fun getSavedShortcuts(): Map<String, String> {
        val raw = prefs.getString(
            "text_shortcuts",
            "omw\tOn my way!\nty\tThank you!\nnp\tNo problem!\nshrug\t¯\\_(ツ)_/¯\nbrb\tBe right back"
        ) ?: return emptyMap()
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val parsed = runCatching {
                val obj = JSONObject(trimmed)
                val map = LinkedHashMap<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next().trim().lowercase()
                    val value = obj.optString(key, "").trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) {
                        map[key] = value
                    }
                }
                map
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return raw.lines()
            .mapNotNull { line ->
                val parts = line.split('\t', limit = 2)
                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    parts[0].trim().lowercase() to parts[1].trim()
                } else null
            }
            .toMap()
    }

    private fun saveShortcuts(shortcuts: Map<String, String>) {
        val obj = JSONObject()
        shortcuts.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("text_shortcuts", obj.toString()).apply()
    }

    private fun getSavedList(key: String): List<String> {
        val raw = prefs.getString(key, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            val parsed = runCatching {
                val arr = JSONArray(trimmed)
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i, "")
                        if (item.isNotEmpty()) add(item)
                    }
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return raw.split("\u001F").filter { it.isNotEmpty() }
    }

    private fun saveList(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    fun setTheme(option: KeyboardThemeOption) {
        prefs.edit().putString("theme_option", option.name).apply()
        _themeOption.value = option
    }

    fun setDynamicColor(value: Boolean) {
        prefs.edit().putBoolean("dynamic_color", value).apply()
        _dynamicColor.value = value
    }

    fun setColorTheme(theme: KeyboardColorTheme) {
        prefs.edit().putString("color_theme", theme.name).apply()
        _colorTheme.value = theme
    }

    fun setKeyShape(shape: KeyShapeOption) {
        prefs.edit().putString("key_shape", shape.name).apply()
        _keyShape.value = shape
        if (shape == KeyShapeOption.FLAT_BORDERLESS) {
            setShowKeyBorders(false)
        }
    }

    fun setShowKeyBorders(show: Boolean) {
        prefs.edit().putBoolean("show_key_borders", show).apply()
        _showKeyBorders.value = show
    }

    fun setShowKeyShadows(show: Boolean) {
        prefs.edit().putBoolean("show_key_shadows", show).apply()
        _showKeyShadows.value = show
    }

    fun setKeyboardHeightScale(scale: Float) {
        val clamped = scale.coerceIn(0.75f, 1.40f)
        prefs.edit().putFloat("keyboard_height_scale", clamped).apply()
        _keyboardHeightScale.value = clamped
    }

    fun setKeyboardLeftInsetDp(dp: Int) {
        val clamped = dp.coerceIn(0, 110)
        prefs.edit().putInt("keyboard_left_inset_dp", clamped).apply()
        _keyboardLeftInsetDp.value = clamped
    }

    fun setKeyboardRightInsetDp(dp: Int) {
        val clamped = dp.coerceIn(0, 110)
        prefs.edit().putInt("keyboard_right_inset_dp", clamped).apply()
        _keyboardRightInsetDp.value = clamped
    }

    fun setKeyFontSizeScale(scale: Float) {
        val clamped = scale.coerceIn(0.80f, 1.35f)
        prefs.edit().putFloat("key_font_size_scale", clamped).apply()
        _keyFontSizeScale.value = clamped
    }

    fun setBottomPaddingDp(dp: Int) {
        val clamped = dp.coerceIn(0, 96)
        prefs.edit().putInt("bottom_padding_dp", clamped).apply()
        _bottomPaddingDp.value = clamped
    }

    fun resetKeyboardSize() {
        prefs.edit()
            .putFloat("keyboard_height_scale", 1.0f)
            .putInt("keyboard_left_inset_dp", 0)
            .putInt("keyboard_right_inset_dp", 0)
            .putInt("bottom_padding_dp", 4)
            .putFloat("key_font_size_scale", 1.0f)
            .apply()
        _keyboardHeightScale.value = 1.0f
        _keyboardLeftInsetDp.value = 0
        _keyboardRightInsetDp.value = 0
        _bottomPaddingDp.value = 4
        _keyFontSizeScale.value = 1.0f
    }

    fun setOneHandedMode(mode: OneHandedMode) {
        prefs.edit().putString("one_handed_mode", mode.name).apply()
        _oneHandedMode.value = mode
    }

    fun setActiveLanguage(lang: LanguageMode) {
        prefs.edit().putString("active_language", lang.name).apply()
        _activeLanguage.value = lang
    }

    fun cycleNextLanguage(): LanguageMode {
        val ordered = LanguageMode.entries.filter { it in _enabledLanguages.value }.ifEmpty { LanguageMode.entries }
        val currentIdx = ordered.indexOf(_activeLanguage.value)
        val next = ordered[(currentIdx + 1) % ordered.size]
        setActiveLanguage(next)
        return next
    }

    fun toggleLanguageEnabled(lang: LanguageMode, enabled: Boolean) {
        val current = _enabledLanguages.value.toMutableSet()
        if (enabled) current.add(lang) else if (current.size > 1) current.remove(lang)
        prefs.edit().putStringSet("enabled_languages", current.map { it.name }.toSet()).apply()
        _enabledLanguages.value = current
        if (_activeLanguage.value !in current) {
            setActiveLanguage(current.first())
        }
    }

    fun setShowNumberRow(value: Boolean) {
        prefs.edit().putBoolean("show_number_row", value).apply()
        _showNumberRow.value = value
    }

    fun setShowSecondaryKeyHints(value: Boolean) {
        prefs.edit().putBoolean("show_secondary_key_hints", value).apply()
        _showSecondaryKeyHints.value = value
    }

    fun setAutoCapitalize(value: Boolean) {
        prefs.edit().putBoolean("auto_capitalize", value).apply()
        _autoCapitalize.value = value
    }

    fun setAutoCorrect(value: Boolean) {
        prefs.edit().putBoolean("auto_correct", value).apply()
        _autoCorrect.value = value
    }

    fun setShowSuggestions(value: Boolean) {
        prefs.edit().putBoolean("show_suggestions", value).apply()
        _showSuggestions.value = value
    }

    fun setDoubleSpacePeriod(value: Boolean) {
        prefs.edit().putBoolean("double_space_period", value).apply()
        _doubleSpacePeriod.value = value
    }

    fun setAutoSpaceAfterPunctuation(value: Boolean) {
        prefs.edit().putBoolean("auto_space_after_punctuation", value).apply()
        _autoSpaceAfterPunctuation.value = value
    }

    fun setGlideTyping(value: Boolean) {
        prefs.edit().putBoolean("glide_typing", value).apply()
        _glideTyping.value = value
    }

    fun setShowGlideTrail(value: Boolean) {
        prefs.edit().putBoolean("show_glide_trail", value).apply()
        _showGlideTrail.value = value
    }

    fun setUndoAutocorrectOnBackspace(value: Boolean) {
        prefs.edit().putBoolean("undo_autocorrect_backspace", value).apply()
        _undoAutocorrectOnBackspace.value = value
    }

    fun setFuzzyPinyin(value: Boolean) {
        prefs.edit().putBoolean("fuzzy_pinyin", value).apply()
        _fuzzyPinyin.value = value
    }

    fun setChineseFullWidthPunctuation(value: Boolean) {
        prefs.edit().putBoolean("chinese_full_width_punct", value).apply()
        _chineseFullWidthPunctuation.value = value
    }

    fun setKoreanDoubleTapTwin(value: Boolean) {
        prefs.edit().putBoolean("korean_double_tap_twin", value).apply()
        _koreanDoubleTapTwin.value = value
    }

    fun setVibration(ms: Int) {
        prefs.edit().putInt("vibration_ms", ms).apply()
        _vibrationMs.value = ms
    }

    fun setKeypressSounds(value: Boolean) {
        prefs.edit().putBoolean("keypress_sounds", value).apply()
        _keypressSounds.value = value
    }

    fun setKeyPopups(value: Boolean) {
        prefs.edit().putBoolean("key_popups", value).apply()
        _keyPopups.value = value
    }

    fun setLongPressMs(value: Int) {
        prefs.edit().putInt("long_press_ms", value).apply()
        _longPressMs.value = value
    }

    fun setSwipeToDelete(value: Boolean) {
        prefs.edit().putBoolean("swipe_to_delete", value).apply()
        _swipeToDelete.value = value
    }

    fun setSpacebarCursorControl(value: Boolean) {
        prefs.edit().putBoolean("spacebar_cursor_control", value).apply()
        _spacebarCursorControl.value = value
    }

    fun addWordToDictionary(word: String) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        val newSet = getSavedDictionary().toMutableSet()
        newSet.add(clean)
        prefs.edit().putStringSet("personal_dictionary", newSet).apply()
        _personalDictionary.value = newSet
    }

    fun removeWordFromDictionary(word: String) {
        val newSet = getSavedDictionary().toMutableSet()
        newSet.remove(word)
        prefs.edit().putStringSet("personal_dictionary", newSet).apply()
        _personalDictionary.value = newSet
    }

    fun recordLearnedWord(word: String) {
        val clean = word.trim()
        if (clean.length < 2) return
        val newSet = getSavedStringSet("learned_words").toMutableSet()
        if (newSet.add(clean)) {
            prefs.edit().putStringSet("learned_words", newSet).apply()
            _learnedWords.value = newSet
        }
    }

    fun removeLearnedWord(word: String) {
        val clean = word.trim()
        val newLearned = getSavedStringSet("learned_words").toMutableSet()
        newLearned.removeIf { it.equals(clean, ignoreCase = true) }
        prefs.edit().putStringSet("learned_words", newLearned).apply()
        _learnedWords.value = newLearned
        removeWordFromDictionary(clean)
    }

    fun clearAllLearnedWords() {
        prefs.edit().putStringSet("learned_words", emptySet()).apply()
        _learnedWords.value = emptySet()
    }

    fun blockSuggestion(word: String) {
        val clean = word.trim().lowercase()
        if (clean.isEmpty()) return
        val newSet = getSavedStringSet("blocked_suggestions").toMutableSet()
        newSet.add(clean)
        prefs.edit().putStringSet("blocked_suggestions", newSet).apply()
        _blockedSuggestions.value = newSet
        removeLearnedWord(word)
    }

    fun unblockSuggestion(word: String) {
        val clean = word.trim().lowercase()
        val newSet = getSavedStringSet("blocked_suggestions").toMutableSet()
        newSet.remove(clean)
        prefs.edit().putStringSet("blocked_suggestions", newSet).apply()
        _blockedSuggestions.value = newSet
    }

    fun clearBlockedSuggestions() {
        prefs.edit().putStringSet("blocked_suggestions", emptySet()).apply()
        _blockedSuggestions.value = emptySet()
    }

    fun setShortcut(trigger: String, expansion: String) {
        val cleanTrigger = trigger.trim().lowercase()
        val cleanExpansion = expansion.trim()
        if (cleanTrigger.isEmpty() || cleanExpansion.isEmpty()) return
        val updated = _textShortcuts.value.toMutableMap()
        updated[cleanTrigger] = cleanExpansion
        saveShortcuts(updated)
        _textShortcuts.value = updated
    }

    fun removeShortcut(trigger: String) {
        val updated = _textShortcuts.value.toMutableMap()
        updated.remove(trigger.trim().lowercase())
        saveShortcuts(updated)
        _textShortcuts.value = updated
    }

    fun recordRecentEmoji(emoji: String) {
        val current = _recentEmojis.value.toMutableList()
        current.remove(emoji)
        current.add(0, emoji)
        val trimmed = current.take(36)
        saveList("recent_emojis", trimmed)
        _recentEmojis.value = trimmed
    }

    fun addClipItem(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val current = _clipboardHistory.value.toMutableList()
        current.remove(clean)
        current.add(0, clean)
        val trimmed = current.take(25)
        saveList("clipboard_history", trimmed)
        _clipboardHistory.value = trimmed
    }

    fun removeClipItem(text: String) {
        val current = _clipboardHistory.value.toMutableList()
        current.remove(text)
        saveList("clipboard_history", current)
        _clipboardHistory.value = current
    }

    fun togglePinClip(text: String) {
        val pins = _pinnedClips.value.toMutableList()
        if (text in pins) {
            pins.remove(text)
        } else {
            pins.add(0, text)
        }
        saveList("pinned_clips", pins)
        _pinnedClips.value = pins
    }

    fun clearUnpinnedClips() {
        val pins = _pinnedClips.value.toSet()
        val kept = _clipboardHistory.value.filter { it in pins }
        saveList("clipboard_history", kept)
        _clipboardHistory.value = kept
    }
}
