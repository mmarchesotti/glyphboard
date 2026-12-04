package io.github.mmarchesotti.glyphboard.text

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.mmarchesotti.glyphboard.isUserUnlocked
import java.io.File
import java.text.Normalizer
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.ln

/** Lower-case and strip accents, so "nao" finds "não" and "cafe" finds "café". */
fun normalizeWord(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

/** One language: words sorted by their normalized form, for prefix lookups. */
class Dictionary(val lang: String, val words: Array<String>, val keys: Array<String>, val freqs: IntArray) {

    /** First index whose key is >= [prefix]. */
    fun lowerBound(prefix: String): Int {
        var lo = 0
        var hi = keys.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (keys[mid] < prefix) lo = mid + 1 else hi = mid
        }
        return lo
    }

    fun contains(word: String): Boolean {
        val k = normalizeWord(word)
        var i = lowerBound(k)
        while (i < keys.size && keys[i] == k) { if (words[i].equals(word, ignoreCase = true)) return true; i++ }
        return false
    }

    companion object {
        fun load(context: Context, lang: String): Dictionary? = try {
            val rows = context.assets.open("dict_$lang.txt").bufferedReader().readLines().mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) null else Triple(line.substring(0, tab), normalizeWord(line.substring(0, tab)), line.substring(tab + 1).toIntOrNull() ?: 1)
            }.sortedBy { it.second }
            Dictionary(
                lang,
                rows.map { it.first }.toTypedArray(),
                rows.map { it.second }.toTypedArray(),
                rows.map { it.third }.toIntArray(),
            )
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Word completion and simple typo correction from the bundled frequency lists plus words the
 * user types. Learned words are stored in the app's private files only.
 */
class Suggester(private val context: Context) {
    @Volatile private var dictionaries: List<Dictionary> = emptyList()
    private val userFile by lazy { File(context.filesDir, "user_words.tsv") }
    private val userWords = HashMap<String, Int>()
    private val blocked = HashSet<String>()
    private val io = Executors.newSingleThreadExecutor()
    private var loadedLangs: Set<String> = emptySet()

    private var userWordsLoaded = false

    // Learned words are private: credential-protected storage, available after the first unlock.
    init { if (context.isUserUnlocked()) loadUserWords() }

    fun onUnlocked() { if (!userWordsLoaded) loadUserWords() }

    fun setLanguages(langs: Set<String>) {
        if (langs == loadedLangs) return
        loadedLangs = langs
        io.execute { dictionaries = langs.sorted().mapNotNull { Dictionary.load(context, it) } }
    }

    fun suggest(typed: String, max: Int = 3): List<String> {
        if (typed.isEmpty()) return emptyList()
        val norm = normalizeWord(typed)
        val scores = HashMap<String, Double>()
        fun offer(word: String, score: Double) {
            if (normalizeWord(word) in blocked) return
            val prev = scores[word]
            if (prev == null || score > prev) scores[word] = score
        }

        for (d in dictionaries) {
            var i = d.lowerBound(norm)
            var scanned = 0
            while (i < d.keys.size && d.keys[i].startsWith(norm) && scanned < 30000) {
                val exact = d.keys[i] == norm
                var s = d.freqs[i].toDouble() - (d.keys[i].length - norm.length) * 1.5
                if (exact) s += 50
                if (d.words[i] == typed) s += 30
                offer(d.words[i], s)
                i++; scanned++
            }
        }
        for ((w, count) in userWords) {
            if (count < 2) continue
            val k = normalizeWord(w)
            if (k.startsWith(norm)) offer(w, 120 + 25 * ln(count.toDouble()) + if (k == norm) 50 else 0)
        }
        // Typo correction: one edit away (substitution, insertion, deletion, transposition).
        if (norm.length >= 3 && scores.size < max + 3) {
            for (d in dictionaries) {
                var i = d.lowerBound(norm.substring(0, 1))
                while (i < d.keys.size && d.keys[i].startsWith(norm.substring(0, 1))) {
                    val k = d.keys[i]
                    if (abs(k.length - norm.length) <= 1 && k != norm && withinOneEdit(k, norm)) {
                        offer(d.words[i], d.freqs[i] - 45.0)
                    }
                    i++
                }
            }
        }
        return scores.entries.sortedByDescending { it.value }.take(max).map { matchCase(it.key, typed) }
    }

    fun isKnown(word: String): Boolean = dictionaries.any { it.contains(word) } || (userWords[word.lowercase()] ?: 0) >= 2

    fun learn(word: String) {
        if (!userWordsLoaded) return
        if (word.length < 2 || word.any { it.isDigit() }) return
        val k = word.lowercase()
        blocked.remove(normalizeWord(k))
        userWords[k] = (userWords[k] ?: 0) + 1
        saveUserWordsLater()
    }

    /** Stop suggesting [word] (long-press on a suggestion). */
    fun forget(word: String) {
        if (!userWordsLoaded) return
        userWords.remove(word.lowercase())
        blocked += normalizeWord(word)
        saveUserWordsLater()
    }

    private fun matchCase(word: String, typed: String): String = when {
        typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> word.uppercase()
        typed.first().isUpperCase() -> word.replaceFirstChar { it.uppercase() }
        else -> word
    }

    private fun withinOneEdit(a: String, b: String): Boolean {
        if (a.length == b.length) {
            var diff = -1
            var count = 0
            for (i in a.indices) if (a[i] != b[i]) { if (count == 0) diff = i; count++ }
            if (count == 1) return true
            return count == 2 && diff + 1 < a.length && a[diff] == b[diff + 1] && a[diff + 1] == b[diff]
        }
        val (s, l) = if (a.length < b.length) a to b else b to a
        var i = 0
        var j = 0
        var skipped = false
        while (i < s.length && j < l.length) {
            if (s[i] == l[j]) { i++; j++ } else { if (skipped) return false; skipped = true; j++ }
        }
        return true
    }

    private fun loadUserWords() {
        userWordsLoaded = true
        if (!userFile.exists()) return
        userFile.forEachLine { line ->
            val parts = line.split('\t')
            when {
                parts.size == 2 && parts[0] == "!" -> blocked += parts[1]
                parts.size == 2 -> parts[1].toIntOrNull()?.let { userWords[parts[0]] = it }
            }
        }
    }

    private var saveScheduled = false
    private val main = Handler(Looper.getMainLooper())

    /** Batches writes: snapshot on the main thread after a short delay, write on the io thread. */
    private fun saveUserWordsLater() {
        if (saveScheduled) return
        saveScheduled = true
        main.postDelayed({
            saveScheduled = false
            val text = buildString {
                userWords.entries.sortedByDescending { it.value }.take(MAX_USER_WORDS)
                    .forEach { append(it.key).append('\t').append(it.value).append('\n') }
                blocked.forEach { append("!\t").append(it).append('\n') }
            }
            io.execute { userFile.writeText(text) }
        }, 2000)
    }

    /** Re-reads learned words after the settings screen cleared or restored them. */
    fun reloadUserWords() {
        if (!context.isUserUnlocked()) return
        userWords.clear()
        blocked.clear()
        loadUserWords()
    }

    companion object {
        private const val MAX_USER_WORDS = 5000
    }
}
