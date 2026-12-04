package io.github.mmarchesotti.glyphboard.keyboard

/**
 * Symbol panel categories. The first pages of "1?#" and "( )" follow the reference keyboard
 * screenshots key for key; the other categories are filled with the matching Unicode sets.
 * Every page holds up to 28 symbols (10 / 10 / 8).
 */
data class SymbolCategory(val id: String, val tabLabel: String, val description: String, val symbols: List<String>) {
    val pages: List<List<String>> get() = symbols.chunked(PAGE_SIZE).ifEmpty { listOf(emptyList()) }

    companion object { const val PAGE_SIZE = 28 }
}

object SymbolCategories {
    const val RECENT_ID = "recent"

    private fun s(vararg parts: String): List<String> = parts.flatMap { cells(it) }

    /** Characters from a code point range, e.g. ①..⑳. */
    private fun range(from: Int, to: Int): List<String> = (from..to).map { String(Character.toChars(it)) }

    val all: List<SymbolCategory> = listOf(
        SymbolCategory(
            "common", "1?#", "Common",
            s(
                // page 1
                "1 2 3 4 5 6 7 8 9 0",
                "! @ # $ % ^ & * ( )",
                "' \" = _ ` : ; ?",
                // page 2
                "~ | + - \\ / [ ] { }",
                "< > “ ” · ‘ ’ ¡ ¿ ¥",
                "€ £ ¢ © ® ™ ℃ ℉",
                // page 3
                "° § № † ‡ ‥ … ‰ ※ ￣",
                "⁄ ‼ ⁇ ⁈ ⁉ √ π ± × ÷",
                "¶ Δ ¤ µ ‹ › « »",
            ),
        ),
        SymbolCategory(
            "brackets", "( )", "Brackets & quotes",
            s(
                "( ) [ ] { } （ ） ［ ］",
                "｛ ｝ ﹙ ﹚ 〔 〕 ⦃ ⦄ ‘ ’",
                "“ ” ❛ ❜ ❝ ❞ < >",
                "〈 〉 《 》 〔 〕 【 】 〖 〗",
                "「 」 『 』 ︵ ︶ ︷ ︸ ︹ ︺",
                "︻ ︼ ︽ ︾ ︿ ﹀ ﹁ ﹂",
                "⟨ ⟩ ⟪ ⟫ ⟦ ⟧ ⦅ ⦆ ⦇ ⦈",
                "‹ › « » „ ‚ ‟ ‛ ⸢ ⸣",
                "⸤ ⸥ ⌈ ⌉ ⌊ ⌋ ⎡ ⎤",
            ),
        ),
        SymbolCategory(
            "arrows", "→", "Arrows",
            s(
                "← → ↑ ↓ ↔ ↕ ↖ ↗ ↘ ↙",
                "⇐ ⇒ ⇑ ⇓ ⇔ ⇕ ⇖ ⇗ ⇘ ⇙",
                "⟵ ⟶ ⟷ ⟸ ⟹ ⟺ ↩ ↪",
                "⬅ ➡ ⬆ ⬇ ↺ ↻ ⟲ ⟳ ⇄ ⇆",
                "⇅ ⇵ ↞ ↠ ↢ ↣ ↤ ↦ ↥ ↧",
                "➔ ➜ ➝ ➞ ➟ ➠ ➢ ➤",
                "⇦ ⇨ ⇧ ⇩ ⇪ ↯ ⤴ ⤵ ➥ ➦",
                "➘ ➙ ➚ ➛ ⇠ ⇢ ⇡ ⇣ ↜ ↝",
                "↶ ↷ ⇜ ⇝ ⇷ ⇸ ⇹ ⇻",
            ),
        ),
        SymbolCategory(
            "math", "+−×÷", "Maths",
            s(
                "+ − × ÷ = ≠ ≈ ≡ ± ∓",
                "< > ≤ ≥ ≪ ≫ ∞ √ ∛ ∜",
                "∑ ∏ ∫ ∬ ∮ ∂ ∆ ∇",
                "∈ ∉ ∋ ⊂ ⊃ ⊆ ⊇ ∪ ∩ ∅",
                "∀ ∃ ∄ ¬ ∧ ∨ ⊕ ⊗ ⊥ ∥",
                "∠ ∟ ∝ ∴ ∵ ∷ ∼ ≅",
                "½ ⅓ ⅔ ¼ ¾ ⅕ ⅙ ⅛ ⅜ ⅝",
                "⁰ ¹ ² ³ ⁴ ⁵ ⁶ ⁷ ⁸ ⁹",
                "₀ ₁ ₂ ₃ ₄ ₅ ⁿ ⁱ",
                "′ ″ ‰ ‱ ° ⌈ ⌉ ⌊ ⌋ ℵ",
                "ℕ ℤ ℚ ℝ ℂ ℙ ℏ ∘ ⋅ ∗",
                "⊢ ⊨ ≺ ≻ ≲ ≳ ≜ ≝",
            ),
        ),
        SymbolCategory(
            "numbers", "①", "Numbers",
            range(0x2460, 0x2473) + range(0x2474, 0x2487) + range(0x2488, 0x249B) +
                range(0x2776, 0x277F) + range(0x2170, 0x217B) + range(0x2160, 0x216B) +
                range(0x24D0, 0x24E9) + range(0x24B6, 0x24CF) + range(0x3220, 0x3229),
        ),
        SymbolCategory(
            "shapes", "◇", "Shapes",
            s(
                "★ ☆ ● ○ ◎ ◇ ◆ □ ■ ◯",
                "△ ▲ ▽ ▼ ◁ ◀ ▷ ▶ ◈ ◉",
                "♠ ♣ ♥ ♦ ♤ ♧ ♡ ♢",
                "✓ ✔ ✕ ✖ ✗ ✘ ☐ ☑ ☒ ⊠",
                "♪ ♫ ♬ ♩ ♭ ♮ ♯ ☀ ☁ ☂",
                "☃ ☎ ☏ ✉ ✂ ✎ ✏ ✐",
                "☞ ☜ ☝ ☟ ♀ ♂ ⚠ ♻ ☯ ☮",
                "✿ ❀ ❁ ✽ ❄ ❅ ❆ ✦ ✧ ✩",
                "✪ ✫ ✬ ✭ ✮ ✯ ✰ ⁂",
                "▪ ▫ ◘ ◙ ◊ ▣ ▤ ▥ ▦ ▧",
                "▨ ▩ ░ ▒ ▓ █ ▀ ▄ ▌ ▐",
                "◐ ◑ ◒ ◓ ◔ ◕ ◖ ◗",
                "─ │ ┌ ┐ └ ┘ ├ ┤ ┬ ┴",
                "┼ ═ ║ ╔ ╗ ╚ ╝ ╠ ╣ ╬",
                "╭ ╮ ╯ ╰ ╱ ╲ ╳ ┄",
            ),
        ),
        SymbolCategory(
            "currency", "$€", "Currency",
            s(
                "$ € £ ¥ ¢ ₹ ₩ ₽ ₿ ₺",
                "₱ ₫ ₦ ₴ ₸ ₼ ₾ ₪ ฿ ₡",
                "₲ ₵ ₭ ₮ ₳ ₤ ₣ ₧",
            ),
        ),
        SymbolCategory(
            "greek", "αβ", "Greek",
            range(0x03B1, 0x03C1) + range(0x03C3, 0x03C9) + range(0x0391, 0x03A1) + range(0x03A3, 0x03A9),
        ),
        SymbolCategory(
            "latin", "Àç", "Accented letters",
            s(
                "à á â ã ä å æ ā ă ą",
                "ç ć č è é ê ë ē ę ě",
                "ì í î ï ī ñ ń ň ò ó",
                "ô õ ö ø ō œ ù ú û ü",
                "ū ů ý ÿ ž ź ż ß ð þ",
                "ł ś š ş ğ ı ř ț ď ť",
                "À Á Â Ã Ä Å Æ Ç È É",
                "Ê Ë Ì Í Î Ï Ñ Ò Ó Ô",
                "Õ Ö Ø Œ Ù Ú Û Ü Ý Ž",
            ),
        ),
    )
}
