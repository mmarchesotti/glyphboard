package io.github.mmarchesotti.glyphboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Transparent layer above the whole keyboard window. It draws key previews and long-press
 * panels, which may extend above the keyboard into the (transparent, untouchable) headroom.
 * It never consumes touches: the keyboard view keeps the gesture and drives the selection.
 */
@SuppressLint("ViewConstructor")
class PopupOverlay(context: Context) : View(context) {

    class Cell(val text: String, val rect: RectF)

    class Panel(val bounds: RectF, val stem: RectF?, val cells: List<Cell>, var selected: Int)

    class Preview(val rect: RectF, val text: String)

    var theme: KeyboardTheme = KeyboardTheme.DARK
        set(value) { field = value; invalidate() }

    var panel: Panel? = null
        set(value) { field = value; invalidate() }

    var preview: Preview? = null
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val radius = 4f * density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Never asks for height of its own: the parent stretches it over the keyboard column. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec) else 0
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean = false

    override fun onDraw(canvas: Canvas) {
        preview?.let { drawPreview(canvas, it) }
        panel?.let { drawPanel(canvas, it) }
    }

    private fun drawPreview(canvas: Canvas, p: Preview) {
        shadowPaint.color = 0x55000000
        canvas.drawRoundRect(p.rect.left, p.rect.top + 2 * density, p.rect.right, p.rect.bottom + 2 * density, radius, radius, shadowPaint)
        bgPaint.color = theme.popupBackground
        canvas.drawRoundRect(p.rect, radius, radius, bgPaint)
        textPaint.color = theme.keyText
        textPaint.textSize = fitTextSize(p.text, p.rect.width() * 0.8f, p.rect.height() * 0.55f)
        drawCentered(canvas, p.text, p.rect)
    }

    private fun drawPanel(canvas: Canvas, p: Panel) {
        shadowPaint.color = 0x66000000
        canvas.drawRoundRect(p.bounds.left, p.bounds.top + 3 * density, p.bounds.right, p.bounds.bottom + 3 * density, radius, radius, shadowPaint)
        bgPaint.color = theme.popupBackground
        canvas.drawRoundRect(p.bounds, radius, radius, bgPaint)
        p.stem?.let { canvas.drawRoundRect(it, radius, radius, bgPaint) }
        val cellH = p.cells.firstOrNull()?.rect?.height() ?: return
        val cellW = p.cells.first().rect.width()
        p.cells.forEachIndexed { i, cell ->
            val selected = i == p.selected
            if (selected) {
                bgPaint.color = theme.popupSelected
                canvas.drawRoundRect(cell.rect, radius, radius, bgPaint)
            }
            textPaint.color = if (selected) theme.popupSelectedText else theme.keyText
            textPaint.textSize = fitTextSize(cell.text, cellW * 0.8f, cellH * 0.42f)
            drawCentered(canvas, cell.text, cell.rect)
        }
    }

    private fun fitTextSize(text: String, maxWidth: Float, preferred: Float): Float {
        textPaint.textSize = preferred
        val w = textPaint.measureText(text)
        return if (w > maxWidth && w > 0) preferred * maxWidth / w else preferred
    }

    private fun drawCentered(canvas: Canvas, text: String, rect: RectF) {
        val fm = textPaint.fontMetrics
        val y = rect.centerY() - (fm.ascent + fm.descent) / 2
        canvas.drawText(text, rect.centerX(), y, textPaint)
    }
}
