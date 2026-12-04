package io.github.mmarchesotti.glyphboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Window content of the keyboard:
 *
 *   headroom  (transparent, not touchable: room for long-press panels above the keys)
 *   top bar   (tools / suggestions / symbol tabs)
 *   content   (letters, symbols, emoji, clipboard ...)
 *   nav space (system navigation bar inset)
 *
 * The [overlay] covers everything and draws popups.
 */
@SuppressLint("ViewConstructor")
class ImeRootView(context: Context) : FrameLayout(context) {
    val overlay = PopupOverlay(context)
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val headroom = View(context)
    val bar = FrameLayout(context)
    val content = FrameLayout(context)
    private val navSpace = View(context)

    init {
        column.addView(headroom, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        column.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        column.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        column.addView(navSpace, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(overlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setOnApplyWindowInsetsListener { _, insets ->
            applyNavInset(insets)
            insets
        }
    }

    /**
     * A keyboard view created after a settings change is attached to a window that already
     * dispatched its insets, so the listener alone may never fire: read them on attach too.
     */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        rootWindowInsets?.let(::applyNavInset)
        requestApplyInsets()
    }

    private fun applyNavInset(insets: WindowInsets) {
        // The IME draws its own navigation bar (back + switcher buttons); it is reported as a
        // tappable element, which can be taller than the gesture-only navigation bar inset.
        val bottom = maxOf(
            insets.getInsets(WindowInsets.Type.navigationBars()).bottom,
            insets.getInsets(WindowInsets.Type.tappableElement()).bottom,
        )
        setHeight(navSpace, bottom)
    }

    fun applySizes(headroomPx: Int, barPx: Int, contentPx: Int) {
        setHeight(headroom, headroomPx)
        setHeight(bar, barPx)
        setHeight(content, contentPx)
    }

    fun applyTheme(theme: KeyboardTheme) {
        bar.setBackgroundColor(theme.barBackground)
        content.setBackgroundColor(theme.background)
        navSpace.setBackgroundColor(theme.background)
        overlay.theme = theme
    }

    /** Top of the visible keyboard (the bar), in window coordinates. */
    fun visibleTop(): Int {
        val loc = IntArray(2)
        bar.getLocationInWindow(loc)
        return loc[1]
    }

    fun setContent(view: View) {
        if (content.childCount == 1 && content.getChildAt(0) === view) return
        (view.parent as? ViewGroup)?.removeView(view)
        content.removeAllViews()
        content.addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setBar(view: View) {
        if (bar.childCount == 1 && bar.getChildAt(0) === view) return
        (view.parent as? ViewGroup)?.removeView(view)
        bar.removeAllViews()
        bar.addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun setHeight(v: View, h: Int) {
        val lp = v.layoutParams
        if (lp.height != h) { lp.height = h; v.layoutParams = lp }
    }
}
