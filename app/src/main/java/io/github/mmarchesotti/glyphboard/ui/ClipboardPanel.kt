package io.github.mmarchesotti.glyphboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.mmarchesotti.glyphboard.R
import io.github.mmarchesotti.glyphboard.clipboard.Clip
import io.github.mmarchesotti.glyphboard.clipboard.ClipboardHistory

/** Clipboard history: tap to paste, pin to keep, delete with undo. */
@SuppressLint("ViewConstructor")
class ClipboardPanel(
    context: Context,
    private val ui: Ui,
    private val history: ClipboardHistory,
    private val actions: Actions,
) : LinearLayout(context) {

    interface Actions {
        fun onPaste(text: String)
        fun onBackToLetters()
        fun historyEnabled(): Boolean
    }

    private val list = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = ScrollView(context)
    private val empty = ui.text("", 15f, ui.theme.hintText).apply { maxLines = 4; setPadding(ui.dp(24f), 0, ui.dp(24f), 0) }
    private val undoBar = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = ui.rounded(ui.theme.popupBackground, 6f)
        visibility = GONE
    }
    private val undoText = ui.text("", 14f, ui.theme.keyText).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START }
    private var pendingUndo: List<Clip> = emptyList()
    private val hideUndo = Runnable { undoBar.visibility = GONE; pendingUndo = emptyList() }

    init {
        orientation = VERTICAL
        val header = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(
            ui.text("ABC", 16f, ui.theme.functionText).apply {
                background = ui.ripple(); contentDescription = "Back to letters"
                setOnClickListener { actions.onBackToLetters() }
            },
            LayoutParams(ui.dp(64f), LayoutParams.MATCH_PARENT),
        )
        header.addView(ui.text("Clipboard", 15f, ui.theme.hintText).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        header.addView(
            ui.text("Clear", 15f, ui.theme.accent).apply {
                background = ui.ripple(); contentDescription = "Clear unpinned clips"
                setPadding(ui.dp(16f), 0, ui.dp(16f), 0)
                setOnClickListener {
                    val removed = history.clearUnpinned()
                    if (removed.isNotEmpty()) offerUndo(removed, "Cleared ${removed.size} clip${if (removed.size == 1) "" else "s"}")
                }
            },
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT),
        )
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(40f)))

        val frame = FrameLayout(context)
        scroll.addView(list)
        frame.addView(scroll, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        frame.addView(empty, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        undoBar.addView(undoText, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = ui.dp(14f) })
        undoBar.addView(
            ui.text("Undo", 15f, ui.theme.accent, bold = true).apply {
                background = ui.ripple(); setPadding(ui.dp(16f), 0, ui.dp(16f), 0)
                setOnClickListener { pendingUndo.forEach(history::restore); removeCallbacks(hideUndo); hideUndo.run() }
            },
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT),
        )
        frame.addView(undoBar, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(44f), Gravity.BOTTOM).apply {
            setMargins(ui.dp(8f), 0, ui.dp(8f), ui.dp(8f))
        })
        addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun refresh() {
        list.removeAllViews()
        val items = history.items()
        empty.text = when {
            !context.getSystemService(android.os.UserManager::class.java).isUserUnlocked ->
                "Unlock your phone once to use clipboard history."
            !actions.historyEnabled() -> "Clipboard history is off. Turn it on in keyboard settings."
            else -> "Nothing copied yet. Text you copy in any app appears here for an hour; pin a clip to keep it."
        }
        empty.visibility = if (items.isEmpty()) VISIBLE else GONE
        items.forEach { list.addView(row(it)) }
    }

    private fun row(clip: Clip): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.ripple()
            setPadding(ui.dp(14f), ui.dp(6f), ui.dp(4f), ui.dp(6f))
            contentDescription = "Paste: ${clip.text.take(60)}"
            setOnClickListener { actions.onPaste(clip.text) }
        }
        val texts = LinearLayout(context).apply { orientation = VERTICAL }
        texts.addView(TextView(context).apply {
            text = clip.text.trim().replace(Regex("\\s+"), " ")
            setTextColor(ui.theme.keyText)
            textSize = 15f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        texts.addView(TextView(context).apply {
            val now = System.currentTimeMillis()
            val age = if (now - clip.time < DateUtils.MINUTE_IN_MILLIS) "Just now"
            else DateUtils.getRelativeTimeSpanString(clip.time, now, DateUtils.MINUTE_IN_MILLIS)
            text = if (clip.pinned) "Pinned · $age" else age
            setTextColor(ui.theme.hintText)
            textSize = 12f
        })
        row.addView(texts, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        row.addView(
            ui.icon(R.drawable.ic_pin, if (clip.pinned) "Unpin" else "Pin", 20f, if (clip.pinned) ui.theme.accent else ui.theme.hintText) {
                history.togglePin(clip)
            }.apply { imageTintList = ColorStateList.valueOf(if (clip.pinned) ui.theme.accent else ui.theme.hintText) },
            LayoutParams(ui.dp(44f), ui.dp(44f)),
        )
        row.addView(
            ui.icon(R.drawable.ic_delete, "Delete clip", 20f, ui.theme.hintText) {
                history.remove(clip)
                offerUndo(listOf(clip), "Clip deleted")
            },
            LayoutParams(ui.dp(44f), ui.dp(44f)),
        )
        return row
    }

    private fun offerUndo(clips: List<Clip>, message: String) {
        pendingUndo = clips
        undoText.text = message
        undoBar.visibility = VISIBLE
        removeCallbacks(hideUndo)
        postDelayed(hideUndo, 5000)
    }
}
