package io.github.mmarchesotti.glyphboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.mmarchesotti.glyphboard.R

/** Arrow keys, selection mode and clipboard actions for precise editing. */
@SuppressLint("ViewConstructor")
class EditPanel(context: Context, private val ui: Ui, private val actions: Actions) : LinearLayout(context) {

    enum class Command { LEFT, RIGHT, UP, DOWN, HOME, END, SELECT_ALL, COPY, CUT, PASTE, UNDO, REDO, DELETE }

    interface Actions {
        fun onEditCommand(command: Command, selecting: Boolean)
        fun onBackToLetters()
        fun onKeyFeedback()
    }

    private var selecting = false
    private lateinit var selectButton: TextView

    init {
        orientation = VERTICAL
        setPadding(ui.dp(4f), ui.dp(4f), ui.dp(4f), ui.dp(4f))
        row(
            cell(text("Select") { toggleSelect() }.also { selectButton = it }),
            cell(arrow(R.drawable.ic_up, "Up", Command.UP)),
            cell(command(R.drawable.ic_select_all, "Select all", Command.SELECT_ALL)),
            cell(command(R.drawable.ic_copy, "Copy", Command.COPY)),
        )
        row(
            cell(arrow(R.drawable.ic_left, "Left", Command.LEFT)),
            cell(text("Home") { fire(Command.HOME) }),
            cell(arrow(R.drawable.ic_right, "Right", Command.RIGHT)),
            cell(command(R.drawable.ic_cut, "Cut", Command.CUT)),
        )
        row(
            cell(text("End") { fire(Command.END) }),
            cell(arrow(R.drawable.ic_down, "Down", Command.DOWN)),
            cell(command(R.drawable.ic_undo, "Undo", Command.UNDO)),
            cell(command(R.drawable.ic_paste, "Paste", Command.PASTE)),
        )
        row(
            cell(text("ABC") { actions.onKeyFeedback(); actions.onBackToLetters() }),
            cell(command(R.drawable.ic_redo, "Redo", Command.REDO)),
            cell(View(context)),
            cell(arrow(R.drawable.ic_backspace, "Delete", Command.DELETE)),
        )
    }

    fun reset() { selecting = false; updateSelect() }

    private fun fire(c: Command) {
        actions.onKeyFeedback()
        actions.onEditCommand(c, selecting)
        if (c in setOf(Command.COPY, Command.CUT, Command.PASTE, Command.DELETE, Command.SELECT_ALL)) {
            selecting = false; updateSelect()
        }
    }

    private fun toggleSelect() { actions.onKeyFeedback(); selecting = !selecting; updateSelect() }

    private fun updateSelect() {
        selectButton.setTextColor(if (selecting) ui.theme.accentText else ui.theme.functionText)
        selectButton.background = if (selecting) ui.rounded(ui.theme.accent, 6f) else ui.rounded(ui.theme.keyPressed, 6f)
    }

    private fun row(vararg cells: View) {
        val r = LinearLayout(context).apply { orientation = HORIZONTAL }
        cells.forEach { r.addView(it, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }
        addView(r, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun cell(v: View): View {
        val wrap = LinearLayout(context).apply { gravity = Gravity.CENTER; setPadding(ui.dp(3f), ui.dp(3f), ui.dp(3f), ui.dp(3f)) }
        wrap.addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        return wrap
    }

    private fun text(label: String, onClick: () -> Unit) = ui.text(label, 16f, ui.theme.functionText).apply {
        background = ui.rounded(ui.theme.keyPressed, 6f)
        foreground = ui.ripple()
        setOnClickListener { onClick() }
    }

    private fun command(res: Int, desc: String, c: Command) = ui.icon(res, desc, 22f) { fire(c) }.apply {
        background = ui.rounded(ui.theme.keyPressed, 6f)
        foreground = ui.ripple()
    }

    private fun arrow(res: Int, desc: String, c: Command) = ui.icon(res, desc, 26f) {}.apply {
        background = ui.rounded(ui.theme.keyPressed, 6f)
        foreground = ui.ripple()
        repeatOnHold(this) { actions.onKeyFeedback(); actions.onEditCommand(c, selecting) }
    }
}
