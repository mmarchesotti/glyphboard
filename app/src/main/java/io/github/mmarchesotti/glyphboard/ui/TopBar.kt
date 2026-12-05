package io.github.mmarchesotti.glyphboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.mmarchesotti.glyphboard.R

/** Small view helpers shared by the bar and the panels. */
class Ui(val context: Context, var theme: KeyboardTheme) {
    private val density = context.resources.displayMetrics.density
    fun dp(v: Float) = (v * density).toInt()

    fun ripple(bounded: Boolean = true): RippleDrawable {
        val mask = if (bounded) ColorDrawable(0xFFFFFFFF.toInt()) else null
        return RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, mask)
    }

    fun icon(res: Int, description: String, sizeDp: Float = 22f, tint: Int = theme.functionText, onClick: () -> Unit): ImageView =
        ImageView(context).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(tint)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(((44f - sizeDp) / 2f).coerceAtLeast(4f))
            setPadding(pad, pad, pad, pad)
            contentDescription = description
            background = ripple(false)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    fun text(label: String, sizeSp: Float = 16f, color: Int = theme.keyText, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = label
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }

    fun rounded(color: Int, radiusDp: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusDp * density
    }
}

/**
 * The strip above the keys. In letter mode: [›] tools-or-suggestions [▽].
 * In symbol/emoji mode: a scrollable row of category tabs.
 */
@SuppressLint("ViewConstructor")
class TopBar(context: Context, private val ui: Ui, private val actions: Actions) : FrameLayout(context) {

    interface Actions {
        fun onToolsToggled(open: Boolean)
        fun onHideKeyboard()
        fun onOpenEmoji()
        fun onOpenClipboard()
        fun onOpenEdit()
        fun onOpenSettings()
        fun onOpenSymbols()
        fun onSuggestion(index: Int, word: String)
        fun onSuggestionLongPress(word: String)
    }

    data class Tab(val label: String?, val iconRes: Int?, val description: String)

    private var toolsOpen = false
    private var slotWords: List<String?> = listOf(null, null, null)

    private val lettersBar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val toggle: ImageView
    private val center = FrameLayout(context)
    private val toolsRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val suggestionRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val suggestionViews = List(3) { ui.text("", 17f) }

    init {
        toggle = ui.icon(R.drawable.ic_chevron_right, "Show tools") { setToolsOpen(!toolsOpen) }.apply {
            background = ui.rounded(0xFF64686B.toInt(), 20f)
            imageTintList = ColorStateList.valueOf(ui.theme.background)
            setPadding(ui.dp(2f), ui.dp(2f), ui.dp(2f), ui.dp(2f))
        }
        val toggleLp = LinearLayout.LayoutParams(ui.dp(30f), ui.dp(30f)).apply { marginStart = ui.dp(4f); marginEnd = ui.dp(4f) }
        lettersBar.addView(toggle, toggleLp)
        lettersBar.addView(center, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        lettersBar.addView(
            ui.icon(R.drawable.ic_hide, "Hide keyboard", 20f) { actions.onHideKeyboard() },
            LinearLayout.LayoutParams(ui.dp(52f), ViewGroup.LayoutParams.MATCH_PARENT),
        )

        fun tool(res: Int, desc: String, f: () -> Unit) = toolsRow.addView(
            ui.icon(res, desc, 22f) { f() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f),
        )
        tool(R.drawable.ic_emoji, "Emoji") { actions.onOpenEmoji() }
        tool(R.drawable.ic_clipboard, "Clipboard") { actions.onOpenClipboard() }
        tool(R.drawable.ic_move, "Cursor and selection") { actions.onOpenEdit() }
        toolsRow.addView(
            ui.text("1?#", 16f, ui.theme.functionText).apply {
                background = ui.ripple(false)
                contentDescription = "Symbols"
                setOnClickListener { actions.onOpenSymbols() }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f),
        )
        tool(R.drawable.ic_settings, "Keyboard settings") { actions.onOpenSettings() }

        suggestionViews.forEachIndexed { i, tv ->
            tv.background = ui.ripple()
            tv.setPadding(ui.dp(4f), 0, ui.dp(4f), 0)
            if (i > 0) suggestionRow.addView(divider(), LinearLayout.LayoutParams(ui.dp(1f), ui.dp(18f)))
            suggestionRow.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        center.addView(toolsRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        center.addView(suggestionRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        showLetters()
    }

    private fun divider() = View(context).apply { setBackgroundColor(ui.theme.hintText and 0x55FFFFFF) }

    fun showLetters() {
        removeAllViews()
        addView(lettersBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        refreshCenter()
    }

    fun setToolsOpen(open: Boolean) {
        if (open == toolsOpen) return
        toolsOpen = open
        toggle.rotation = if (open) 180f else 0f
        toggle.contentDescription = if (open) "Show suggestions" else "Show tools"
        refreshCenter()
        actions.onToolsToggled(open)
    }

    fun setSuggestions(words: List<String>) {
        // Best guess in the middle, like most keyboards: [2nd] [1st] [3rd]
        val order = listOf(1, 0, 2)
        order.forEachIndexed { slot, idx ->
            val tv = suggestionViews[slot]
            val w = words.getOrNull(idx)
            tv.text = w ?: ""
            tv.typeface = if (idx == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            tv.setTextColor(if (idx == 0) ui.theme.keyText else ui.theme.functionText)
            tv.isEnabled = w != null
        }
        slotWords = order.map { words.getOrNull(it) }
        // Typing a word means the tools are no longer wanted: give the space back to suggestions.
        if (toolsOpen && words.isNotEmpty()) setToolsOpen(false) else refreshCenter()
    }

    init {
        suggestionViews.forEachIndexed { i, tv ->
            tv.setOnClickListener { slotWords.getOrNull(i)?.let { w -> actions.onSuggestion(i, w) } }
            tv.setOnLongClickListener { slotWords.getOrNull(i)?.let { w -> actions.onSuggestionLongPress(w) }; true }
        }
    }

    private fun refreshCenter() {
        // The tools only appear when the toggle opens them; otherwise the strip shows
        // suggestions, or stays empty.
        toolsRow.visibility = if (toolsOpen) VISIBLE else GONE
        suggestionRow.visibility = if (!toolsOpen && slotWords.any { it != null }) VISIBLE else GONE
    }

    /** Category tabs for the symbol and emoji panels. */
    fun showTabs(tabs: List<Tab>, selected: Int, onSelect: (Int) -> Unit) {
        removeAllViews()
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
        }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val minTabW = ui.dp(52f)
        val screenW = resources.displayMetrics.widthPixels
        val tabW = maxOf(minTabW, screenW / tabs.size.coerceAtMost(7))
        tabs.forEachIndexed { i, tab ->
            val isSel = i == selected
            val color = if (isSel) ui.theme.keyText else ui.theme.hintText and 0xBFFFFFFF.toInt()
            val v: View = if (tab.iconRes != null) {
                ui.icon(tab.iconRes, tab.description, 24f, color) { onSelect(i) }
            } else {
                ui.text(tab.label ?: "", 18f, color).apply {
                    contentDescription = tab.description
                    background = ui.ripple(false)
                    setOnClickListener { onSelect(i) }
                }
            }
            if (isSel) v.setBackgroundColor(ui.theme.barSelected)
            v.isSelected = isSel
            row.addView(v, LinearLayout.LayoutParams(tabW, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        scroll.addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        scroll.post {
            val sel = row.getChildAt(selected) ?: return@post
            if (sel.right > scroll.width) scroll.scrollTo(sel.right - scroll.width, 0)
        }
    }
}
