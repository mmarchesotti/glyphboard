package io.github.mmarchesotti.glyphboard.keyboard

/**
 * Letter layout, number pad and the shared bottom rows.
 * Hints and long-press popups follow the reference keyboard: the hint character is the
 * pre-selected popup cell, the uppercase letter sits next to it, accents fill the other rows.
 */
object Layouts {

    private data class LetterSpec(val hint: String, val rows: List<List<String>>)

    private fun spec(hint: String, vararg rows: String) = LetterSpec(hint, popup(*rows))

    /**
     * Long-press panels. The letters photographed in the reference (a e i o u s c v b n) have their
     * exact panels; every other letter offers only its hint symbol and its uppercase form.
     */
    private val letters: Map<Char, LetterSpec> = mapOf(
        // Top row: hint = digit
        'q' to spec("1", "1 Q"),
        'w' to spec("2", "2 W"),
        'e' to spec("3", "ě ē é è", "ê 3 E ë"),
        'r' to spec("4", "4 R"),
        't' to spec("5", "5 T"),
        'y' to spec("6", "6 Y"),
        'u' to spec("7", "ǔ ū ú ù", "û 7 U ü"),
        'i' to spec("8", "ǐ ī í ì", "î 8 I ï"),
        'o' to spec("9", "$EMPTY_CELL œ õ ø", "ò ǒ ō ó", "ö ô 9 O"),
        'p' to spec("0", "P 0"),
        // Middle row
        'a' to spec("@", "ã å æ", "ā á ǎ à", "@ A â ä"),
        's' to spec("*", "ß * S"),
        'd' to spec("+", "+ D"),
        'f' to spec("-", "- F"),
        'g' to spec("=", "= G"),
        'h' to spec("/", "/ H"),
        'j' to spec("#", "# J"),
        'k' to spec("(", "( K"),
        'l' to spec(")", ") L"),
        // Bottom row
        'z' to spec("'", "' Z"),
        'x' to spec(":", ": X"),
        'c' to spec("\"", "ç \" C"),
        'v' to spec("?", "ǚ ǖ ǘ ǜ", "¿ ? V ü"),
        'b' to spec("!", "¡ ! B"),
        'n' to spec("~", "ñ ~ N"),
        'm' to spec("…", "… M"),
    )

    private fun letter(c: Char): Key {
        val s = letters.getValue(c)
        return Key(
            type = KeyType.CHAR,
            label = c.toString(),
            hint = s.hint,
            popupRows = s.rows,
            popupDefault = s.hint,
        )
    }

    private fun spacer(width: Float) = Key(KeyType.SPACER, width = width)

    fun letters(numberRow: Boolean): KeyboardLayout {
        val rows = mutableListOf<List<Key>>()
        if (numberRow) rows += "1234567890".map { symbolKey(it.toString()) }
        rows += "qwertyuiop".map(::letter)
        rows += listOf(spacer(0.5f)) + "asdfghjkl".map(::letter) + spacer(0.5f)
        rows += listOf(Key(KeyType.SHIFT, width = 1.5f)) +
            "zxcvbnm".map(::letter) +
            Key(KeyType.DELETE, width = 1.5f, repeatable = true)
        rows += listOf(
            Key(KeyType.SYMBOLS, label = "?123", width = 1.5f),
            Key(KeyType.EMOJI_COMMA, label = ",", output = ","),
            Key(KeyType.SPACE, width = 5f),
            Key(KeyType.CHAR, label = "."),
            Key(KeyType.ENTER, width = 1.5f),
        )
        return KeyboardLayout(rows)
    }

    /** Bottom row shared by the symbol panel pages. */
    fun symbolBottomRow(): List<Key> = listOf(
        Key(KeyType.LETTERS, label = "Back", width = 1.5f),
        symbolKey(","),
        Key(KeyType.NUMPAD, label = "12\n34"),
        Key(KeyType.SPACE, width = 4f),
        symbolKey("."),
        Key(KeyType.ENTER, width = 1.5f),
    )

    /** 28 symbols -> 10 / 10 / 8 + backspace, then the bottom row. Short pages are padded. */
    fun symbolPage(symbols: List<String>): KeyboardLayout {
        val padded = symbols + List((28 - symbols.size).coerceAtLeast(0)) { "" }
        fun k(s: String) = if (s.isEmpty()) spacer(1f) else symbolKey(s)
        val r1 = padded.subList(0, 10).map(::k)
        val r2 = padded.subList(10, 20).map(::k)
        val r3 = listOf(spacer(0.5f)) + padded.subList(20, 28).map(::k) +
            Key(KeyType.DELETE, width = 1.5f, repeatable = true)
        return KeyboardLayout(listOf(r1, r2, r3, symbolBottomRow()))
    }

    /**
     * Number pad, laid out like the reference: digits in a phone grid with - / space / delete / enter
     * down the right. In a number field the bottom-left key is a comma; when the pad was opened from
     * another page it is Back instead, so there is a way out.
     */
    fun numpad(numberField: Boolean): KeyboardLayout {
        val first = if (numberField) symbolKey(",") else Key(KeyType.LETTERS, label = "Back")
        return KeyboardLayout(
            listOf(
                listOf(symbolKey("1"), symbolKey("2"), symbolKey("3"), symbolKey("-")),
                listOf(symbolKey("4"), symbolKey("5"), symbolKey("6"), Key(KeyType.SPACE)),
                listOf(symbolKey("7"), symbolKey("8"), symbolKey("9"), Key(KeyType.DELETE, repeatable = true)),
                listOf(first, symbolKey("0"), symbolKey("."), Key(KeyType.ENTER)),
            ),
        )
    }

    /** A key that types a symbol, with extra variants on long-press where they exist. */
    fun symbolKey(s: String): Key {
        val panel = SymbolPopups.forSymbol(s)
        return Key(
            type = KeyType.CHAR,
            label = s,
            popupRows = if (panel == null) emptyList() else listOf(panel.first),
            popupDefault = panel?.second,
        )
    }
}

/** Symbol keys with a long-press panel (only the brackets, as on the reference keyboard). */
object SymbolPopups {
    private val map: Map<String, Pair<List<String>, String>> = mapOf(
        "(" to (cells("[ < {") to "<"),
        ")" to (cells("] > }") to ">"),
    )

    /** Panel cells (left to right) and the pre-selected cell, or null when the key has no panel. */
    fun forSymbol(s: String): Pair<List<String>, String>? = map[s]
}
