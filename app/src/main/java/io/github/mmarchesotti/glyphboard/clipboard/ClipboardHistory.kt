package io.github.mmarchesotti.glyphboard.clipboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import io.github.mmarchesotti.glyphboard.isUserUnlocked
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Clip(val text: String, val time: Long, var pinned: Boolean)

/**
 * Remembers copied text while the keyboard is the active input method.
 * Unpinned clips expire after [EXPIRY_MS]; pinned clips are kept until removed.
 * Clips the source app marks as sensitive (passwords) are never stored.
 */
class ClipboardHistory(private val context: Context) {
    private val file by lazy { File(context.filesDir, "clipboard.json") }
    private val clips = ArrayList<Clip>()
    private val manager = context.getSystemService(ClipboardManager::class.java)
    var enabled = true
    var onChanged: (() -> Unit)? = null

    private val listener = ClipboardManager.OnPrimaryClipChangedListener { capture() }

    private var loaded = false

    // Clips are private: they stay in credential-protected storage, which is only readable after
    // the first unlock. Before that the history is simply off (see onUnlocked).
    init { if (context.isUserUnlocked()) load() }

    fun onUnlocked() { if (!loaded) load() }

    fun start() = manager?.addPrimaryClipChangedListener(listener)

    fun stop() = manager?.removePrimaryClipChangedListener(listener)

    fun items(): List<Clip> {
        prune()
        return clips.sortedWith(compareByDescending<Clip> { it.pinned }.thenByDescending { it.time })
    }

    private fun capture() {
        if (!enabled || !loaded) return
        val clip = try { manager?.primaryClip } catch (_: SecurityException) { null } ?: return
        val desc = clip.description
        if (Build.VERSION.SDK_INT >= 33 && desc?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true) return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).coerceToText(context)?.toString() ?: return
        add(text)
    }

    fun add(text: String) {
        if (text.isBlank()) return
        val existing = clips.firstOrNull { it.text == text }
        val pinned = existing?.pinned ?: false
        clips.remove(existing)
        clips.add(Clip(text, System.currentTimeMillis(), pinned))
        trim()
        save()
        onChanged?.invoke()
    }

    fun remove(clip: Clip) { clips.remove(clip); save(); onChanged?.invoke() }

    fun restore(clip: Clip) { if (clip !in clips) clips.add(clip); save(); onChanged?.invoke() }

    fun togglePin(clip: Clip) { clip.pinned = !clip.pinned; save(); onChanged?.invoke() }

    fun clearUnpinned(): List<Clip> {
        val removed = clips.filter { !it.pinned }
        clips.removeAll(removed.toSet())
        save()
        onChanged?.invoke()
        return removed
    }

    private fun prune() {
        val now = System.currentTimeMillis()
        if (clips.removeAll { !it.pinned && now - it.time > EXPIRY_MS }) save()
    }

    private fun trim() {
        val unpinned = clips.filter { !it.pinned }.sortedBy { it.time }
        if (unpinned.size > MAX_UNPINNED) clips.removeAll(unpinned.take(unpinned.size - MAX_UNPINNED).toSet())
    }

    private fun load() {
        loaded = true
        if (!file.exists()) return
        try {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                clips += Clip(o.getString("text"), o.getLong("time"), o.optBoolean("pinned"))
            }
        } catch (_: Exception) {
            clips.clear()
        }
    }

    private fun save() {
        if (!loaded) return
        val arr = JSONArray()
        clips.forEach { arr.put(JSONObject().put("text", it.text).put("time", it.time).put("pinned", it.pinned)) }
        file.writeText(arr.toString())
    }

    companion object {
        const val EXPIRY_MS = 60 * 60 * 1000L
        const val MAX_UNPINNED = 30
    }
}
