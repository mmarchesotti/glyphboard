package io.github.mmarchesotti.glyphboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import io.github.mmarchesotti.glyphboard.keyboard.EMPTY_CELL
import io.github.mmarchesotti.glyphboard.keyboard.Key
import io.github.mmarchesotti.glyphboard.keyboard.KeyType
import io.github.mmarchesotti.glyphboard.keyboard.KeyboardLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class ShiftState { OFF, ON, LOCKED }

enum class EnterAction { NEWLINE, SEARCH, SEND, GO, NEXT, PREVIOUS, DONE }

/**
 * Draws one [KeyboardLayout] and turns touches into key events. Handles multi-touch,
 * key previews, long-press popups (slide to choose, release to type), key repeat,
 * swipe-up for the hint symbol, space-bar cursor swiping and page swipes.
 */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val overlay: PopupOverlay) : View(context) {

    interface Listener {
        fun onKeyDown(key: Key)
        /** A key was activated. [text] is set for typed characters (already case-adjusted). */
        fun onKey(key: Key, text: String?)
        /** Long press on a key without a popup. Return true if handled. */
        fun onLongPress(key: Key): Boolean
        fun onCursorSwipe(steps: Int)
        fun onDeleteSwipe(steps: Int)
        fun onDeleteSwipeEnd(steps: Int)
        fun onPageSwipe(direction: Int)
        fun onShiftChord()
    }

    var listener: Listener? = null

    var theme: KeyboardTheme = KeyboardTheme.DARK
        set(value) { field = value; invalidate() }

    var layout: KeyboardLayout? = null
        set(value) { field = value; cancelAllPointers(); computeKeyRects(); invalidate() }

    var shiftState: ShiftState = ShiftState.OFF
        set(value) { if (field != value) { field = value; invalidate() } }

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) { if (field != value) { field = value; invalidate() } }

    var spaceLabel: String = ""
        set(value) { if (field != value) { field = value; invalidate() } }

    var showHints = true
    var showPreview = true
    var swipeUpForHint = true
    var longPressDelayMs = 300L

    /** Page indicator drawn between the third row and the bottom row (symbol pages). */
    var pageCount = 0
        set(value) { field = value; computeKeyRects(); invalidate() }
    var pageIndex = 0
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val scaledDensity = density * resources.configuration.fontScale.coerceIn(0.85f, 1.3f)
    private fun dp(v: Float) = v * density

    private val keyRects = mutableListOf<Pair<Key, RectF>>()
    private val indicatorRect = RectF()
    private val indicatorHeight get() = if (pageCount > 0) dp(3f) else 0f

    private val handler = Handler(Looper.getMainLooper())

    // Paints
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val tmpRect = RectF()

    // ---------------------------------------------------------------- geometry

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        computeKeyRects()
    }

    private fun computeKeyRects() {
        keyRects.clear()
        val l = layout ?: return
        if (width == 0 || height == 0) return
        val rows = l.rows.size
        val usable = height - paddingTop - paddingBottom - indicatorHeight
        val rowH = usable / rows
        var y = paddingTop.toFloat()
        l.rows.forEachIndexed { r, row ->
            if (pageCount > 0 && r == rows - 1) {
                indicatorRect.set(dp(2f), y, width - dp(2f), y + indicatorHeight)
                y += indicatorHeight
            }
            val unit = width / l.maxRowWidth
            val rowWidth = row.sumOf { it.width.toDouble() }.toFloat() * unit
            var x = (width - rowWidth) / 2f
            for (key in row) {
                val w = key.width * unit
                keyRects += key to RectF(x, y, x + w, y + rowH)
                x += w
            }
            y += rowH
        }
    }

    private fun keyAt(x: Float, y: Float): Pair<Key, RectF>? {
        var best: Pair<Key, RectF>? = null
        var bestDist = Float.MAX_VALUE
        for (kr in keyRects) {
            if (kr.first.type == KeyType.SPACER) continue
            val r = kr.second
            if (r.contains(x, y)) return kr
            // Nearest key for touches in gaps or just outside (edge of screen).
            val dx = max(0f, max(r.left - x, x - r.right))
            val dy = max(0f, max(r.top - y, y - r.bottom))
            val d = dx * dx + dy * dy
            if (d < bestDist) { bestDist = d; best = kr }
        }
        return if (bestDist < dp(24f) * dp(24f)) best else null
    }

    // ---------------------------------------------------------------- touch

    private enum class Mode { NORMAL, POPUP, CURSOR, DELETE_SWIPE, CANCELLED }

    private inner class Pointer(val id: Int, var key: Key, var rect: RectF, val downX: Float, val downY: Float) {
        var mode = Mode.NORMAL
        var lastX = downX
        var swipeOriginX = downX
        var cursorSteps = 0
        var longPressFired = false
        var repeating = false
        var popupCells: List<PopupOverlay.Cell> = emptyList()
        /** Added to the finger's x while a popup is open, so where the finger was maps to the default cell. */
        var popupShiftX = 0f
        val longPress = Runnable { onLongPressTimeout(this) }
        val repeat: Runnable = object : Runnable {
            override fun run() {
                repeating = true
                listener?.onKey(key, null)
                handler.postDelayed(this, REPEAT_INTERVAL_MS)
            }
        }
    }

    private val pointers = LinkedHashMap<Int, Pointer>()
    private var shiftChorded = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                onDown(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    pointers[event.getPointerId(i)]?.let { onMove(it, event.getX(i), event.getY(i)) }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = event.actionIndex
                pointers[event.getPointerId(i)]?.let { onUp(it, event.getX(i), event.getY(i)) }
            }
            MotionEvent.ACTION_CANCEL -> cancelAllPointers()
        }
        return true
    }

    private fun onDown(id: Int, x: Float, y: Float) {
        val hit = keyAt(x, y) ?: return
        // Fast typing: a new finger finishes the previous character key right away,
        // so characters are never reordered. Modifier keys (shift) stay held for chording.
        for (other in pointers.values.toList()) {
            if (other.mode == Mode.NORMAL && other.key.type != KeyType.SHIFT && !other.longPressFired) {
                finishPointer(other, commit = true)
            }
        }
        val p = Pointer(id, hit.first, hit.second, x, y)
        pointers[id] = p
        listener?.onKeyDown(p.key)
        if (p.key.type == KeyType.SHIFT) shiftChorded = false
        if (p.key.repeatable) {
            // Fires on release (or repeats when held) so a swipe never deletes by accident.
            handler.postDelayed(p.repeat, REPEAT_START_MS)
        } else {
            handler.postDelayed(p.longPress, longPressDelayMs)
        }
        showPreviewFor(p)
        invalidate()
    }

    private fun onMove(p: Pointer, x: Float, y: Float) {
        when (p.mode) {
            Mode.POPUP -> updatePopupSelection(p, x, y)
            Mode.CURSOR -> {
                val steps = ((x - p.downX) / dp(CURSOR_STEP_DP)).toInt()
                if (steps != p.cursorSteps) {
                    listener?.onCursorSwipe(steps - p.cursorSteps)
                    p.cursorSteps = steps
                }
            }
            Mode.DELETE_SWIPE -> {
                // One word as soon as the swipe starts, one more per step further left.
                val steps = (1 + ((p.swipeOriginX - x) / dp(DELETE_STEP_DP)).toInt()).coerceAtLeast(0)
                if (steps != p.cursorSteps) {
                    listener?.onDeleteSwipe(steps)
                    p.cursorSteps = steps
                }
            }
            Mode.CANCELLED -> Unit
            Mode.NORMAL -> {
                val dx = x - p.downX
                val dy = y - p.downY
                val type = p.key.type
                if (type == KeyType.SPACE && abs(dx) > dp(14f) && abs(dx) > abs(dy)) {
                    handler.removeCallbacks(p.longPress)
                    p.mode = Mode.CURSOR
                    hidePreview()
                    return
                }
                if (type == KeyType.DELETE && dx < -dp(20f) && abs(dx) > abs(dy) && !p.repeating) {
                    handler.removeCallbacks(p.repeat)
                    p.mode = Mode.DELETE_SWIPE
                    p.swipeOriginX = x
                    p.cursorSteps = 1
                    listener?.onDeleteSwipe(1)
                    return
                }
                if (pageCount > 0 && abs(dx) > p.rect.width() * 1.4f && abs(dx) > 2 * abs(dy) &&
                    type == KeyType.CHAR && p.rect.bottom < indicatorRect.top + 1
                ) {
                    finishPointer(p, commit = false)
                    listener?.onPageSwipe(if (dx < 0) 1 else -1)
                    return
                }
                if (type == KeyType.EMOJI_COMMA && dy < -p.rect.height() * 0.5f) {
                    finishPointer(p, commit = false)
                    listener?.onLongPress(p.key)
                    return
                }
                if (swipeUpForHint && p.key.hint != null && dy < -p.rect.height() * 0.55f && abs(dy) > abs(dx)) {
                    val hint = p.key.hint!!
                    finishPointer(p, commit = false)
                    listener?.onKey(p.key, hint)
                    return
                }
                // Slid onto a different key before the long-press: follow the finger.
                if (!p.rect.contains(x, y) && !p.key.repeatable && type != KeyType.SPACE) {
                    val hit = keyAt(x, y)
                    if (hit != null && hit.first != p.key && abs(dy) < p.rect.height() * 0.55f) {
                        handler.removeCallbacks(p.longPress)
                        p.key = hit.first
                        p.rect = hit.second
                        handler.postDelayed(p.longPress, longPressDelayMs)
                        showPreviewFor(p)
                        invalidate()
                    }
                }
            }
        }
        p.lastX = x
    }

    private fun onUp(p: Pointer, x: Float, y: Float) {
        when (p.mode) {
            Mode.POPUP -> {
                val sel = overlay.panel?.selected ?: -1
                val text = p.popupCells.getOrNull(sel)?.text
                finishPointer(p, commit = false)
                if (text != null && text != EMPTY_CELL) listener?.onKey(p.key, text)
            }
            Mode.CURSOR -> finishPointer(p, commit = false)
            Mode.DELETE_SWIPE -> {
                val steps = p.cursorSteps
                finishPointer(p, commit = false)
                listener?.onDeleteSwipeEnd(steps)
            }
            else -> finishPointer(p, commit = !p.longPressFired)
        }
    }

    private fun finishPointer(p: Pointer, commit: Boolean) {
        handler.removeCallbacks(p.longPress)
        handler.removeCallbacks(p.repeat)
        pointers.remove(p.id)
        if (p.mode == Mode.POPUP) overlay.panel = null
        hidePreview()
        if (commit && p.mode == Mode.NORMAL && p.key.repeatable) {
            if (!p.repeating) listener?.onKey(p.key, null)
        } else if (commit && p.mode == Mode.NORMAL) {
            if (p.key.type == KeyType.SHIFT && shiftChorded) {
                listener?.onShiftChord()
            } else {
                val text = if (p.key.type == KeyType.CHAR || p.key.type == KeyType.EMOJI_COMMA) displayText(p.key.output) else null
                if (p.key.type == KeyType.CHAR && pointers.values.any { it.key.type == KeyType.SHIFT }) shiftChorded = true
                listener?.onKey(p.key, text)
            }
        }
        p.mode = Mode.CANCELLED
        invalidate()
    }

    fun cancelAllPointers() {
        for (p in pointers.values.toList()) {
            handler.removeCallbacks(p.longPress)
            handler.removeCallbacks(p.repeat)
        }
        pointers.clear()
        overlay.panel = null
        hidePreview()
        invalidate()
    }

    private fun onLongPressTimeout(p: Pointer) {
        if (p.mode != Mode.NORMAL) return
        val key = p.key
        if (key.hasPopup) {
            openPopup(p)
        } else if (listener?.onLongPress(key) == true) {
            p.longPressFired = true
            hidePreview()
            if (key.type != KeyType.SHIFT) finishPointer(p, commit = false)
        }
    }

    // ---------------------------------------------------------------- popup

    private fun openPopup(p: Pointer) {
        val key = p.key
        val rows = key.popupRows.map { row -> row.map(::popupCellText) }
        val defaultText = key.popupDefault?.let(::popupCellText)
        val cellW = min(p.rect.width(), dp(46f)).coerceAtLeast(dp(34f))
        val cellH = (p.rect.height() * 0.95f).coerceAtMost(dp(56f))
        val maxCols = rows.maxOf { it.size }
        val panelW = maxCols * cellW
        val panelH = rows.size * cellH
        val bottomRow = rows.last()
        val defaultCol = bottomRow.indexOf(defaultText).coerceAtLeast(0)

        // Coordinates in overlay space.
        val off = overlayOffset()
        val keyLeft = p.rect.left + off[0]
        val keyTop = p.rect.top + off[1]
        val keyCenterX = p.rect.centerX() + off[0]
        var left = keyCenterX - (defaultCol + 0.5f) * cellW
        left = left.coerceIn(dp(2f), overlay.width - panelW - dp(2f))
        val bottom = keyTop
        val top = bottom - panelH
        val cells = ArrayList<PopupOverlay.Cell>()
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { c, text ->
                val cx = left + c * cellW
                val cy = top + r * cellH
                cells += PopupOverlay.Cell(text, RectF(cx, cy, cx + cellW, cy + cellH))
            }
        }
        val selected = cells.indexOfLast { it.text == defaultText }.let { if (it < 0) cells.indexOfFirst { c -> c.text != EMPTY_CELL } else it }
        val stem = RectF(keyLeft, keyTop - dp(2f), keyLeft + p.rect.width(), keyTop + p.rect.height())
        // Hide empty cells from drawing by giving them blank text.
        val drawCells = cells.map { if (it.text == EMPTY_CELL) PopupOverlay.Cell("", it.rect) else it }
        p.popupCells = cells
        // Near the screen edge the panel is shifted, so the finger may already sit over another
        // cell (P's panel puts "P" under the finger). Select relative to the finger's movement.
        p.popupShiftX = cells.getOrNull(selected)?.let { it.rect.centerX() - (p.lastX + off[0]) } ?: 0f
        p.mode = Mode.POPUP
        p.longPressFired = true
        hidePreview()
        overlay.panel = PopupOverlay.Panel(RectF(left, top, left + panelW, bottom), stem, drawCells, selected)
    }

    private fun updatePopupSelection(p: Pointer, x: Float, y: Float) {
        val panel = overlay.panel ?: return
        val off = overlayOffset()
        val ox = x + off[0] + p.popupShiftX
        val oy = y + off[1]
        val b = panel.bounds
        // Below the panel (back on the key) keeps the bottom row; clamp to the panel otherwise.
        val cx = ox.coerceIn(b.left + 1, b.right - 1)
        val cy = oy.coerceIn(b.top + 1, b.bottom - 1)
        val idx = p.popupCells.indexOfFirst { it.rect.contains(cx, cy) && it.text != EMPTY_CELL }
        if (idx >= 0 && idx != panel.selected) {
            panel.selected = idx
            overlay.invalidate()
        }
    }

    private fun overlayOffset(): IntArray {
        val a = IntArray(2); val b = IntArray(2)
        getLocationInWindow(a); overlay.getLocationInWindow(b)
        return intArrayOf(a[0] - b[0], a[1] - b[1])
    }

    // ---------------------------------------------------------------- case

    private val shifted get() = shiftState != ShiftState.OFF

    /** Applies the shift state to letters typed or shown on keys. */
    fun displayText(s: String): String {
        if (!shifted || s.length != 1 || !s[0].isLetter()) return s
        val up = s.uppercase()
        return if (up.length == 1) up else s
    }

    /** Popup cells swap case with shift, so the "other case" cell always offers the opposite. */
    private fun popupCellText(s: String): String {
        if (!shifted || s.length != 1 || !s[0].isLetter()) return s
        val c = s[0]
        return when {
            c.isLowerCase() -> s.uppercase().let { if (it.length == 1) it else s }
            c.isUpperCase() -> s.lowercase()
            else -> s
        }
    }

    // ---------------------------------------------------------------- preview

    private fun showPreviewFor(p: Pointer) {
        val k = p.key
        if (!showPreview || k.type != KeyType.CHAR) { hidePreview(); return }
        val off = overlayOffset()
        val w = max(p.rect.width() * 1.15f, dp(40f))
        val h = p.rect.height() * 1.05f
        val cx = p.rect.centerX() + off[0]
        val left = (cx - w / 2).coerceIn(0f, overlay.width - w)
        val bottom = p.rect.top + off[1] - dp(4f)
        overlay.preview = PopupOverlay.Preview(RectF(left, bottom - h, left + w, bottom), displayText(k.label))
    }

    private fun hidePreview() { if (overlay.preview != null) overlay.preview = null }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(theme.background)
        val pressed = pointers.values.filter { it.mode != Mode.CANCELLED }.map { it.key }.toSet()
        for ((key, rect) in keyRects) {
            if (key.type == KeyType.SPACER) continue
            drawKey(canvas, key, rect, key in pressed)
        }
        if (pageCount > 0) drawIndicator(canvas)
    }

    private fun drawIndicator(canvas: Canvas) {
        fillPaint.color = theme.indicatorTrack
        canvas.drawRect(indicatorRect, fillPaint)
        if (pageCount <= 0) return
        val segW = indicatorRect.width() / pageCount
        fillPaint.color = theme.accent
        val l = indicatorRect.left + segW * pageIndex
        canvas.drawRect(l, indicatorRect.top, l + segW, indicatorRect.bottom, fillPaint)
    }

    private fun drawKey(canvas: Canvas, key: Key, r: RectF, pressed: Boolean) {
        val radius = dp(5f)
        if (pressed && key.type != KeyType.ENTER && key.type != KeyType.SPACE) {
            fillPaint.color = theme.keyPressed
            tmpRect.set(r.left + dp(2f), r.top + dp(3f), r.right - dp(2f), r.bottom - dp(3f))
            canvas.drawRoundRect(tmpRect, radius, radius, fillPaint)
        }
        when (key.type) {
            KeyType.CHAR -> drawCharKey(canvas, key, r)
            KeyType.SHIFT -> drawShift(canvas, r)
            KeyType.DELETE -> drawDelete(canvas, r)
            KeyType.ENTER -> drawEnter(canvas, r, pressed)
            KeyType.SPACE -> drawSpace(canvas, r, pressed)
            KeyType.SYMBOLS, KeyType.LETTERS -> drawFunctionLabel(canvas, key.label, r, 19f)
            KeyType.NUMPAD -> drawNumpadLabel(canvas, r)
            KeyType.EMOJI_COMMA -> drawEmojiComma(canvas, r)
            KeyType.SPACER -> Unit
        }
    }

    private fun drawCharKey(canvas: Canvas, key: Key, r: RectF) {
        val label = displayText(key.label)
        val isLetter = key.isLetter
        val hint = if (showHints) key.hint else null
        labelPaint.color = theme.keyText
        labelPaint.typeface = Typeface.DEFAULT
        val base = if (isLetter) 27f else 23f
        // Scale with the key height so short (landscape) rows keep label and hint apart.
        labelPaint.textSize = minOf(base * scaledDensity, r.height() * if (hint != null) 0.42f else 0.52f)
        val maxW = r.width() * 0.82f
        val w = labelPaint.measureText(label)
        if (w > maxW) labelPaint.textSize *= maxW / w
        val fm = labelPaint.fontMetrics
        val centerY = if (hint != null) r.top + r.height() * 0.42f else r.centerY()
        canvas.drawText(label, r.centerX(), centerY - (fm.ascent + fm.descent) / 2, labelPaint)
        if (hint != null) {
            hintPaint.color = theme.hintText
            hintPaint.textSize = minOf(13f * scaledDensity, r.height() * 0.26f)
            hintPaint.typeface = Typeface.DEFAULT_BOLD
            val hfm = hintPaint.fontMetrics
            val hy = r.top + r.height() * 0.78f
            canvas.drawText(hint, r.centerX(), hy - (hfm.ascent + hfm.descent) / 2, hintPaint)
        }
    }

    private fun drawFunctionLabel(canvas: Canvas, text: String, r: RectF, sizeSp: Float) {
        labelPaint.color = theme.functionText
        labelPaint.typeface = Typeface.DEFAULT
        labelPaint.textSize = sizeSp * scaledDensity
        val maxW = r.width() * 0.86f
        val w = labelPaint.measureText(text)
        if (w > maxW) labelPaint.textSize *= maxW / w
        val fm = labelPaint.fontMetrics
        canvas.drawText(text, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2, labelPaint)
    }

    private fun drawNumpadLabel(canvas: Canvas, r: RectF) {
        labelPaint.color = theme.hintText
        labelPaint.typeface = Typeface.DEFAULT_BOLD
        labelPaint.textSize = 14f * scaledDensity
        labelPaint.letterSpacing = 0.15f
        val fm = labelPaint.fontMetrics
        val lineH = (fm.descent - fm.ascent) * 0.85f
        canvas.drawText("12", r.centerX(), r.centerY() - lineH * 0.5f - (fm.ascent + fm.descent) / 2, labelPaint)
        canvas.drawText("34", r.centerX(), r.centerY() + lineH * 0.5f - (fm.ascent + fm.descent) / 2, labelPaint)
        labelPaint.letterSpacing = 0f
    }

    private fun drawShift(canvas: Canvas, r: RectF) {
        val s = min(r.width(), r.height()) * 0.34f
        val cx = r.centerX()
        val cy = r.centerY() - s * 0.12f
        val arrowColor = when (shiftState) {
            ShiftState.OFF -> theme.hintText
            ShiftState.ON -> theme.keyText
            ShiftState.LOCKED -> theme.accent
        }
        path.reset()
        path.moveTo(cx, cy - s * 0.62f)
        path.lineTo(cx + s * 0.62f, cy + s * 0.05f)
        path.lineTo(cx + s * 0.28f, cy + s * 0.05f)
        path.lineTo(cx + s * 0.28f, cy + s * 0.45f)
        path.lineTo(cx - s * 0.28f, cy + s * 0.45f)
        path.lineTo(cx - s * 0.28f, cy + s * 0.05f)
        path.lineTo(cx - s * 0.62f, cy + s * 0.05f)
        path.close()
        fillPaint.color = arrowColor
        canvas.drawPath(path, fillPaint)
        fillPaint.color = if (shiftState == ShiftState.LOCKED) theme.accent else theme.hintText
        canvas.drawRect(cx - s * 0.28f, cy + s * 0.62f, cx + s * 0.28f, cy + s * 0.72f, fillPaint)
    }

    private fun drawDelete(canvas: Canvas, r: RectF) {
        val h = min(r.height() * 0.34f, r.width() * 0.4f)
        val w = h * 1.55f
        val cx = r.centerX()
        val cy = r.centerY()
        val left = cx - w / 2
        val tip = left + h * 0.42f
        path.reset()
        path.moveTo(left, cy)
        path.lineTo(tip, cy - h / 2)
        path.lineTo(cx + w / 2, cy - h / 2)
        path.lineTo(cx + w / 2, cy + h / 2)
        path.lineTo(tip, cy + h / 2)
        path.close()
        fillPaint.color = theme.functionText
        canvas.drawPath(path, fillPaint)
        strokePaint.color = theme.background
        strokePaint.strokeWidth = dp(2.4f)
        val xc = (tip + cx + w / 2) / 2
        val xs = h * 0.2f
        canvas.drawLine(xc - xs, cy - xs, xc + xs, cy + xs, strokePaint)
        canvas.drawLine(xc - xs, cy + xs, xc + xs, cy - xs, strokePaint)
    }

    private fun drawEnter(canvas: Canvas, r: RectF, pressed: Boolean) {
        val radius = min(r.width(), r.height()) * 0.36f
        fillPaint.color = theme.accent
        canvas.drawCircle(r.centerX(), r.centerY(), radius, fillPaint)
        if (pressed) {
            fillPaint.color = 0x33000000
            canvas.drawCircle(r.centerX(), r.centerY(), radius, fillPaint)
        }
        strokePaint.color = theme.accentText
        strokePaint.strokeWidth = dp(2.6f)
        val s = radius * 0.5f
        val cx = r.centerX()
        val cy = r.centerY()
        when (enterAction) {
            EnterAction.SEARCH -> {
                canvas.drawCircle(cx - s * 0.2f, cy - s * 0.2f, s * 0.55f, strokePaint)
                canvas.drawLine(cx + s * 0.2f, cy + s * 0.2f, cx + s * 0.75f, cy + s * 0.75f, strokePaint)
            }
            EnterAction.DONE -> {
                path.reset()
                path.moveTo(cx - s * 0.75f, cy)
                path.lineTo(cx - s * 0.2f, cy + s * 0.55f)
                path.lineTo(cx + s * 0.8f, cy - s * 0.5f)
                canvas.drawPath(path, strokePaint)
            }
            EnterAction.GO, EnterAction.NEXT, EnterAction.SEND -> {
                canvas.drawLine(cx - s * 0.8f, cy, cx + s * 0.8f, cy, strokePaint)
                path.reset()
                path.moveTo(cx + s * 0.25f, cy - s * 0.55f)
                path.lineTo(cx + s * 0.8f, cy)
                path.lineTo(cx + s * 0.25f, cy + s * 0.55f)
                canvas.drawPath(path, strokePaint)
            }
            EnterAction.PREVIOUS -> {
                canvas.drawLine(cx - s * 0.8f, cy, cx + s * 0.8f, cy, strokePaint)
                path.reset()
                path.moveTo(cx - s * 0.25f, cy - s * 0.55f)
                path.lineTo(cx - s * 0.8f, cy)
                path.lineTo(cx - s * 0.25f, cy + s * 0.55f)
                canvas.drawPath(path, strokePaint)
            }
            EnterAction.NEWLINE -> {
                // ↵ : vertical stroke on the right, arrow pointing left.
                path.reset()
                path.moveTo(cx + s * 0.8f, cy - s * 0.55f)
                path.lineTo(cx + s * 0.8f, cy + s * 0.15f)
                path.lineTo(cx - s * 0.8f, cy + s * 0.15f)
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(cx - s * 0.3f, cy - s * 0.35f)
                path.lineTo(cx - s * 0.8f, cy + s * 0.15f)
                path.lineTo(cx - s * 0.3f, cy + s * 0.65f)
                canvas.drawPath(path, strokePaint)
            }
        }
    }

    private fun drawSpace(canvas: Canvas, r: RectF, pressed: Boolean) {
        val h = min(r.height() * 0.42f, dp(30f))
        tmpRect.set(r.left + dp(4f), r.centerY() - h / 2, r.right - dp(4f), r.centerY() + h / 2)
        fillPaint.color = if (pressed) theme.keyPressed else theme.spaceBar
        canvas.drawRoundRect(tmpRect, dp(4f), dp(4f), fillPaint)
        if (spaceLabel.isNotEmpty()) {
            labelPaint.color = theme.spaceText
            labelPaint.typeface = Typeface.DEFAULT
            labelPaint.textSize = 16f * scaledDensity
            val fm = labelPaint.fontMetrics
            canvas.drawText(spaceLabel, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2, labelPaint)
        }
    }

    private fun drawEmojiComma(canvas: Canvas, r: RectF) {
        // Small smiley above, comma below (tap = comma, long-press or swipe up = emoji).
        val s = min(r.width(), r.height()) * 0.13f
        val cx = r.centerX()
        val cy = r.top + r.height() * 0.33f
        strokePaint.color = theme.hintText
        strokePaint.strokeWidth = dp(1.6f)
        canvas.drawCircle(cx, cy, s, strokePaint)
        fillPaint.color = theme.hintText
        canvas.drawCircle(cx - s * 0.38f, cy - s * 0.25f, s * 0.13f, fillPaint)
        canvas.drawCircle(cx + s * 0.38f, cy - s * 0.25f, s * 0.13f, fillPaint)
        tmpRect.set(cx - s * 0.5f, cy - s * 0.35f, cx + s * 0.5f, cy + s * 0.55f)
        canvas.drawArc(tmpRect, 20f, 140f, false, strokePaint)
        labelPaint.color = theme.keyText
        labelPaint.typeface = Typeface.DEFAULT
        labelPaint.textSize = 24f * scaledDensity
        canvas.drawText(",", cx, r.top + r.height() * 0.78f, labelPaint)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAllPointers()
    }

    companion object {
        private const val REPEAT_START_MS = 400L
        private const val REPEAT_INTERVAL_MS = 50L
        private const val CURSOR_STEP_DP = 9f
        private const val DELETE_STEP_DP = 30f
    }
}
