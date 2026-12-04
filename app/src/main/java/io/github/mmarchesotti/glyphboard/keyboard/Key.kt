package io.github.mmarchesotti.glyphboard.keyboard

enum class KeyType {
    CHAR,       // types [Key.output]
    SHIFT,
    DELETE,
    ENTER,
    SPACE,
    SYMBOLS,    // "?123": open the symbol panel
    LETTERS,    // "Back": return to letters
    NUMPAD,     // "12 34": open the number pad
    EMOJI_COMMA,// tap types ",", long-press/swipe up opens emoji
    SPACER,     // invisible gap, ignores touches
}

/** Marks an empty cell in a popup row. */
const val EMPTY_CELL = "␣"

/**
 * One key. [popupRows] are listed top to bottom; the bottom row is placed right above the key,
 * with [popupDefault] (the pre-selected cell) aligned over the key when space allows.
 */
data class Key(
    val type: KeyType,
    val label: String = "",
    val output: String = label,
    val hint: String? = null,
    val popupRows: List<List<String>> = emptyList(),
    val popupDefault: String? = null,
    val width: Float = 1f,
    val repeatable: Boolean = false,
) {
    val hasPopup: Boolean get() = popupRows.isNotEmpty()
    val isLetter: Boolean
        get() = type == KeyType.CHAR && output.length == 1 && output[0].isLetter()
}

class KeyboardLayout(val rows: List<List<Key>>) {
    val maxRowWidth: Float = rows.maxOf { row -> row.sumOf { it.width.toDouble() }.toFloat() }
}

/** "ã å æ" -> listOf("ã","å","æ"). Space-separated so multi-char cells such as "!!" work. */
fun cells(spec: String): List<String> = spec.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

fun popup(vararg rows: String): List<List<String>> = rows.map { cells(it) }
