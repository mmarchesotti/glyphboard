package io.github.mmarchesotti.glyphboard.keyboard

/**
 * Letter layout, number pad and the shared bottom rows.
 * Hints and long-press popups follow the reference keyboard: the hint character is the
 * pre-selected popup cell, the uppercase letter sits next to it, accents fill the other rows.
 */
object Layouts {

    private data class LetterSpec(val hint: String, val rows: List<List<String>>)

    private fun spec(hint: String, vararg rows: String) = LetterSpec(hint, popup(*rows))

    private val letters: Map<Char, LetterSpec> = mapOf(
        // Top row: hint = digit
        'q' to spec("1", "1 Q"),
        'w' to spec("2", "ŵ 2 W"),
        'e' to spec("3", "ě ē é è", "ê 3 E ë"),
        'r' to spec("4", "ř ŕ 4 R"),
        't' to spec("5", "ţ ť þ 5 T"),
        'y' to spec("6", "ÿ ý 6 Y"),
        'u' to spec("7", "ǔ ū ú ù", "û 7 U ü"),
        'i' to spec("8", "ǐ ī í ì", "î 8 I ï"),
        'o' to spec("9", "$EMPTY_CELL œ õ ø", "ò ǒ ō ó", "ö ô 9 O"),
        'p' to spec("0", "0 P"),
        // Middle row
        'a' to spec("@", "ã å æ", "ā á ǎ à", "@ A â ä"),
        's' to spec("*", "ś š ş", "ß * S"),
        'd' to spec("+", "ð ď đ + D"),
        'f' to spec("-", "ƒ - F"),
        'g' to spec("=", "ğ ĝ ǧ = G"),
        'h' to spec("/", "ĥ / H"),
        'j' to spec("#", "ĵ # J"),
        'k' to spec("(", "ǩ ( K"),
        'l' to spec(")", "ł ľ ĺ ) L"),
        // Bottom row
        'z' to spec("'", "ž ź ż ' Z"),
        'x' to spec(":", "× : X"),
        'c' to spec("\"", "ć č", "ç \" C"),
        'v' to spec("?", "ǚ ǖ ǘ ǜ", "¿ ? V ü"),
        'b' to spec("!", "¡ ! B"),
        'n' to spec("~", "ń ň", "ñ ~ N"),
        'm' to spec("…", "µ … M"),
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

    private val periodPopup = popup("; : ' \" - /", "… ! ? ,")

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
            Key(KeyType.CHAR, label = ".", popupRows = periodPopup, popupDefault = ","),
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

    fun numpad(): KeyboardLayout {
        fun d(s: String) = symbolKey(s).copy(width = 2f)
        return KeyboardLayout(
            listOf(
                listOf(d("%"), d("1"), d("2"), d("3"), Key(KeyType.DELETE, width = 2f, repeatable = true)),
                listOf(d("+"), d("4"), d("5"), d("6"), d(",")),
                listOf(d("-"), d("7"), d("8"), d("9"), Key(KeyType.SPACE, width = 2f)),
                listOf(
                    Key(KeyType.LETTERS, label = "Back", width = 2f),
                    symbolKey("*"), symbolKey("/"),
                    d("0"), d("."),
                    Key(KeyType.ENTER, width = 2f),
                ),
            ),
        )
    }

    /** A key that types a symbol, with extra variants on long-press where they exist. */
    fun symbolKey(s: String): Key {
        val variants = SymbolPopups.forSymbol(s)
        return Key(
            type = KeyType.CHAR,
            label = s,
            popupRows = if (variants.isEmpty()) emptyList() else listOf(listOf(s) + variants),
            popupDefault = if (variants.isEmpty()) null else s,
        )
    }
}

object SymbolPopups {
    private val map: Map<String, List<String>> = mapOf(
        "1" to "¹ ₁ ½ ⅓ ¼ ①",
        "2" to "² ₂ ⅔ ②",
        "3" to "³ ₃ ¾ ③",
        "4" to "⁴ ₄ ④",
        "5" to "⁵ ₅ ⑤",
        "6" to "⁶ ₆ ⑥",
        "7" to "⁷ ₇ ⑦",
        "8" to "⁸ ₈ ⑧ ∞",
        "9" to "⁹ ₉ ⑨",
        "0" to "⁰ ₀ ° ∅ ⓪",
        "(" to "[ { < ⟨ （",
        ")" to "] } > ⟩ ）",
        "[" to "【 〔 ［",
        "]" to "】 〕 ］",
        "{" to "｛ ⦃",
        "}" to "｝ ⦄",
        "<" to "≤ « ‹ ⟨",
        ">" to "≥ » › ⟩",
        "-" to "– — _ − ·",
        "_" to "‾ ‗",
        "+" to "± ∓ ⁺",
        "=" to "≠ ≈ ≡ ≅",
        "*" to "× † ‡ ★ •",
        "/" to "÷ \\ ⁄",
        "%" to "‰ ‱ ℅",
        "$" to "€ £ ¥ ¢ ₹ ₩ ₽ ₿ ₺",
        "&" to "§ ¶",
        "#" to "№ ♯",
        "@" to "© ®",
        "!" to "¡ ‼ ‽",
        "?" to "¿ ⁇ ‽",
        "'" to "‘ ’ ‚ ‹ › ′",
        "\"" to "“ ” „ « » ″",
        "." to "… · •",
        "," to "、 ‚ ;",
        "~" to "≈ ∼ ˜",
        "^" to "ˆ ↑ ∧",
        "`" to "´ ˋ",
        "|" to "¦ ‖",
        ":" to "∶ ÷",
        ";" to "⁏",
    ).mapValues { cells(it.value) }

    fun forSymbol(s: String): List<String> = map[s].orEmpty()
}
