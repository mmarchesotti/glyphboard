package io.github.mmarchesotti.glyphboard.emoji

import android.content.Context
import android.graphics.Paint

class Emoji(val value: String, val name: String, val variants: List<String>)

class EmojiGroup(val name: String, val icon: String, val emoji: List<Emoji>)

/** Loads assets/emoji.txt (see tools/gen_emoji.py), keeping only emoji this device can draw. */
object EmojiData {
    @Volatile private var cached: List<EmojiGroup>? = null

    private val groupIcons = mapOf(
        "Smileys & Emotion" to "😀",
        "People & Body" to "👋",
        "Animals & Nature" to "🐶",
        "Food & Drink" to "🍔",
        "Travel & Places" to "✈️",
        "Activities" to "⚽",
        "Objects" to "💡",
        "Symbols" to "❤️",
        "Flags" to "🏁",
    )

    fun load(context: Context): List<EmojiGroup> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val paint = Paint()
            val groups = ArrayList<EmojiGroup>()
            var name: String? = null
            var list = ArrayList<Emoji>()
            fun flush() {
                val n = name ?: return
                if (list.isNotEmpty()) groups += EmojiGroup(n, groupIcons[n] ?: list.first().value, list)
            }
            context.assets.open("emoji.txt").bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.isEmpty()) continue
                    if (line.startsWith("@")) {
                        flush()
                        name = line.substring(1)
                        list = ArrayList()
                        continue
                    }
                    val parts = line.split('\t')
                    val value = parts[0]
                    if (!paint.hasGlyph(value)) continue
                    val variants = parts.getOrNull(2)?.split(' ')?.filter { it.isNotEmpty() && paint.hasGlyph(it) }.orEmpty()
                    list += Emoji(value, parts.getOrElse(1) { "" }, variants)
                }
            }
            flush()
            cached = groups
            return groups
        }
    }

    fun byValue(context: Context): Map<String, Emoji> =
        load(context).flatMap { g -> g.emoji.flatMap { e -> (listOf(e.value) + e.variants).map { it to e } } }.toMap()
}
