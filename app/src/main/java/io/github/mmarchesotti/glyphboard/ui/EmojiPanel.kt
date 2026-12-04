package io.github.mmarchesotti.glyphboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.mmarchesotti.glyphboard.R
import io.github.mmarchesotti.glyphboard.emoji.Emoji

/** Grid of emoji for one category, with a bottom row: ABC, space, backspace. */
@SuppressLint("ViewConstructor")
class EmojiPanel(context: Context, private val ui: Ui, private val actions: Actions) : LinearLayout(context) {

    interface Actions {
        fun onEmoji(value: String)
        fun onDelete()
        fun onSpace()
        fun onBackToLetters()
        fun onKeyFeedback()
    }

    private var items: List<Emoji> = emptyList()
    private val grid = RecyclerView(context)
    private val empty = ui.text("", 15f, ui.theme.hintText).apply {
        maxLines = 3
        setPadding(ui.dp(24f), 0, ui.dp(24f), 0)
    }
    private val adapter = Adapter()

    init {
        orientation = VERTICAL
        val frame = android.widget.FrameLayout(context)
        grid.layoutManager = GridLayoutManager(context, 8)
        grid.adapter = adapter
        grid.setHasFixedSize(true)
        grid.itemAnimator = null
        frame.addView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(empty, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bottom.addView(
            ui.text("ABC", 17f, ui.theme.functionText).apply {
                background = ui.ripple()
                contentDescription = "Back to letters"
                setOnClickListener { actions.onKeyFeedback(); actions.onBackToLetters() }
            },
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.5f),
        )
        val space = View(context).apply {
            background = ui.rounded(ui.theme.spaceBar, 4f)
            contentDescription = "Space"
            setOnClickListener { actions.onKeyFeedback(); actions.onSpace() }
        }
        bottom.addView(space, LayoutParams(0, ui.dp(30f), 6f).apply { marginStart = ui.dp(6f); marginEnd = ui.dp(6f) })
        bottom.addView(
            ui.icon(R.drawable.ic_backspace, "Delete", 24f) {}.also { repeatOnHold(it) { actions.onKeyFeedback(); actions.onDelete() } },
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.5f),
        )
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(48f)))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val span = (w / ui.dp(46f)).coerceIn(6, 14)
        (grid.layoutManager as GridLayoutManager).spanCount = span
    }

    fun show(list: List<Emoji>, emptyMessage: String) {
        items = list
        @SuppressLint("NotifyDataSetChanged")
        adapter.notifyDataSetChanged()
        grid.scrollToPosition(0)
        empty.text = emptyMessage
        empty.visibility = if (list.isEmpty()) VISIBLE else GONE
    }

    private inner class Holder(val tv: TextView) : RecyclerView.ViewHolder(tv)

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val tv = TextView(parent.context).apply {
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                background = ui.ripple()
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48f))
            }
            return Holder(tv)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val e = items[position]
            holder.tv.text = e.value
            holder.tv.contentDescription = e.name
            holder.tv.setOnClickListener { actions.onKeyFeedback(); actions.onEmoji(e.value) }
            holder.tv.setOnLongClickListener {
                if (e.variants.isEmpty()) false else { showVariants(holder.tv, e); true }
            }
        }
    }

    private fun showVariants(anchor: View, e: Emoji) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            background = ui.rounded(ui.theme.popupBackground, 6f)
            elevation = ui.dp(6f).toFloat()
        }
        val popup = PopupWindow(row, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        for (v in listOf(e.value) + e.variants) {
            row.addView(
                TextView(context).apply {
                    text = v
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                    background = ui.ripple()
                    setOnClickListener { actions.onEmoji(v); popup.dismiss() }
                },
                LayoutParams(ui.dp(46f), ui.dp(50f)),
            )
        }
        popup.isOutsideTouchable = true
        row.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val x = (loc[0] + anchor.width / 2 - row.measuredWidth / 2).coerceIn(0, (rootView.width - row.measuredWidth).coerceAtLeast(0))
        val y = (loc[1] - row.measuredHeight).coerceAtLeast(0)
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
    }
}

/** Runs [action] on press and keeps repeating while held (backspace, arrows). */
@SuppressLint("ClickableViewAccessibility")
fun repeatOnHold(view: View, action: () -> Unit) {
    val handler = Handler(Looper.getMainLooper())
    val repeat = object : Runnable {
        override fun run() { action(); handler.postDelayed(this, 50) }
    }
    view.setOnTouchListener { v, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { v.isPressed = true; action(); handler.postDelayed(repeat, 400) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; handler.removeCallbacks(repeat) }
        }
        true
    }
}
