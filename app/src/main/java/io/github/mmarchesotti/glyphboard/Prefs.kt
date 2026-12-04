package io.github.mmarchesotti.glyphboard

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

/** Typed access to the settings screen values. Keys match res/xml/preferences.xml. */
class Prefs(context: Context) {
    val sp: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    val theme: String get() = sp.getString("theme", "dark") ?: "dark"
    val keyHeightPercent: Int get() = sp.getInt("key_height", 100)
    val numberRow: Boolean get() = sp.getBoolean("number_row", false)
    val showHints: Boolean get() = sp.getBoolean("show_hints", true)
    val keyPreview: Boolean get() = sp.getBoolean("key_preview", true)
    val swipeUpForHint: Boolean get() = sp.getBoolean("swipe_up_hint", true)
    val longPressDelay: Long get() = sp.getInt("long_press_delay", 300).toLong()
    val vibrate: Boolean get() = sp.getBoolean("vibrate", true)
    val vibrationMs: Int get() = sp.getInt("vibration_ms", 15)
    val sound: Boolean get() = sp.getBoolean("sound", false)
    val soundVolume: Int get() = sp.getInt("sound_volume", 30)
    val autoCapitalize: Boolean get() = sp.getBoolean("auto_capitalize", true)
    val doubleSpacePeriod: Boolean get() = sp.getBoolean("double_space_period", true)
    val suggestions: Boolean get() = sp.getBoolean("suggestions", true)
    val learnWords: Boolean get() = sp.getBoolean("learn_words", true)
    val languages: Set<String> get() = sp.getStringSet("languages", setOf("en", "pt")) ?: setOf("en")
    val spaceLabel: String get() = sp.getString("space_label", "English") ?: ""
    val clipboardHistory: Boolean get() = sp.getBoolean("clipboard_history", true)

    var recentSymbols: List<String>
        get() = sp.getString("recent_symbols", null)?.split('\u0001')?.filter { it.isNotEmpty() } ?: emptyList()
        set(v) = sp.edit().putString("recent_symbols", v.joinToString("\u0001")).apply()

    var recentEmoji: List<String>
        get() = sp.getString("recent_emoji", null)?.split('\u0001')?.filter { it.isNotEmpty() } ?: emptyList()
        set(v) = sp.edit().putString("recent_emoji", v.joinToString("\u0001")).apply()

    var symbolCategory: String
        get() = sp.getString("symbol_category", "common") ?: "common"
        set(v) = sp.edit().putString("symbol_category", v).apply()
}
