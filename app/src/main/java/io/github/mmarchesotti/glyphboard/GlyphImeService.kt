package io.github.mmarchesotti.glyphboard

import android.content.Intent
import android.content.SharedPreferences
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import io.github.mmarchesotti.glyphboard.clipboard.ClipboardHistory
import io.github.mmarchesotti.glyphboard.emoji.EmojiData
import io.github.mmarchesotti.glyphboard.keyboard.Key
import io.github.mmarchesotti.glyphboard.keyboard.KeyType
import io.github.mmarchesotti.glyphboard.keyboard.KeyboardLayout
import io.github.mmarchesotti.glyphboard.keyboard.Layouts
import io.github.mmarchesotti.glyphboard.keyboard.SymbolCategories
import io.github.mmarchesotti.glyphboard.keyboard.SymbolCategory
import io.github.mmarchesotti.glyphboard.text.Suggester
import io.github.mmarchesotti.glyphboard.ui.ClipboardPanel
import io.github.mmarchesotti.glyphboard.ui.EditPanel
import io.github.mmarchesotti.glyphboard.ui.EmojiPanel
import io.github.mmarchesotti.glyphboard.ui.EnterAction
import io.github.mmarchesotti.glyphboard.ui.ImeRootView
import io.github.mmarchesotti.glyphboard.ui.KeyboardTheme
import io.github.mmarchesotti.glyphboard.ui.KeyboardView
import io.github.mmarchesotti.glyphboard.ui.ShiftState
import io.github.mmarchesotti.glyphboard.ui.TopBar
import io.github.mmarchesotti.glyphboard.ui.Ui

class GlyphImeService : InputMethodService(),
    KeyboardView.Listener, TopBar.Actions, EmojiPanel.Actions, ClipboardPanel.Actions, EditPanel.Actions {

    private enum class Mode { LETTERS, SYMBOLS, NUMPAD, EMOJI, CLIPBOARD, EDIT }

    private lateinit var prefs: Prefs
    private lateinit var feedback: Feedback
    private lateinit var clipboard: ClipboardHistory
    private lateinit var suggester: Suggester

    private var root: ImeRootView? = null
    private lateinit var ui: Ui
    private lateinit var theme: KeyboardTheme
    private lateinit var keyboard: KeyboardView
    private lateinit var topBar: TopBar
    private var emojiPanel: EmojiPanel? = null
    private var clipboardPanel: ClipboardPanel? = null
    private var editPanel: EditPanel? = null

    private var mode = Mode.LETTERS
    private var modeBeforeNumpad = Mode.LETTERS
    /** The number pad opened by itself for a number, phone or date field. */
    private var numberField = false
    private var lettersLayout: KeyboardLayout? = null
    private var viewDirty = false
    private var userWordsVersion = 0L

    // Shift / auto-capitalisation
    private var shift = ShiftState.OFF
    private var manualShift = false
    private var lastShiftTap = 0L

    // Symbols
    private var symbolCategoryId = "common"
    private var symbolPage = 0

    // Emoji
    private var emojiGroup = -1 // -1 = recent

    // Text state
    private var selStart = 0
    private var selEnd = 0
    private var lastSpaceTime = 0L
    private var autoSpaceAfterSuggestion = false
    private var suggestionsAllowed = true
    private var learningAllowed = true
    private var deleteSwipeAnchor = -1

    // Top bar: hidden in the letter and number layouts until the space bar is held.
    private var barShown = false
    private var headroomPx = 0
    private var barPx = 0
    private var contentPx = 0

    private var unlockReceiverRegistered = false
    private val unlockReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            clipboard.onUnlocked()
            suggester.onUnlocked()
            // Settings saved by an older version in normal storage can be migrated now.
            Prefs.open(this@GlyphImeService)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> viewDirty = true }

    // ------------------------------------------------------------ lifecycle

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        feedback = Feedback(this, prefs)
        clipboard = ClipboardHistory(this)
        clipboard.enabled = prefs.clipboardHistory
        clipboard.onChanged = { if (mode == Mode.CLIPBOARD) clipboardPanel?.refresh() }
        clipboard.start()
        suggester = Suggester(this)
        suggester.setLanguages(prefs.languages)
        prefs.sp.registerOnSharedPreferenceChangeListener(prefListener)
        // Started before the first unlock (direct boot): load private data once the user unlocks.
        if (!isUserUnlocked()) {
            androidx.core.content.ContextCompat.registerReceiver(
                this, unlockReceiver, android.content.IntentFilter(Intent.ACTION_USER_UNLOCKED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            unlockReceiverRegistered = true
        }
        // Warm the emoji table off the main thread so the first open is instant.
        Thread { EmojiData.load(this) }.start()
    }

    override fun onDestroy() {
        if (unlockReceiverRegistered) unregisterReceiver(unlockReceiver)
        clipboard.stop()
        prefs.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        theme = KeyboardTheme.resolve(this, prefs.theme)
        ui = Ui(this, theme)
        val r = ImeRootView(this)
        r.applyTheme(theme)
        keyboard = KeyboardView(this, r.overlay).also {
            it.listener = this
            it.theme = theme
        }
        topBar = TopBar(this, ui, this)
        emojiPanel = null
        clipboardPanel = null
        editPanel = null
        root = r
        applyNavBarAppearance()
        applyPrefsToViews()
        viewDirty = false
        return r
    }

    /** Dark navigation buttons on light themes, light buttons on dark ones. */
    private fun applyNavBarAppearance() {
        val controller = window?.window?.insetsController ?: return
        val light = android.graphics.Color.luminance(theme.background) > 0.5f
        val flag = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        controller.setSystemBarsAppearance(if (light) flag else 0, flag)
    }

    private fun applyPrefsToViews() {
        val r = root ?: return
        val wordsVersion = prefs.sp.getLong("user_words_version", 0)
        if (wordsVersion != userWordsVersion) { userWordsVersion = wordsVersion; suggester.reloadUserWords() }
        val metrics = resources.displayMetrics
        val density = metrics.density
        val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        // Shorter rows in landscape so the text field stays visible.
        val rowH = (if (landscape) 40f else 54f) * density * prefs.keyHeightPercent / 100f
        val rows = if (prefs.numberRow) 4.8f else 4f
        val contentH = (rowH * rows).toInt()
        val barH = ((if (landscape) 36 else 42) * density).toInt()
        val cellH = minOf(rowH * 0.95f, 56 * density)
        // Room above the keys for long-press panels, but never so much that the window
        // (headroom + bar + keys + navigation bar) is taller than the screen.
        val wanted = (cellH * 3 - barH + 8 * density).toInt().coerceAtLeast(0)
        val available = metrics.heightPixels - barH - contentH - (96 * density).toInt()
        val headroom = wanted.coerceAtMost(available.coerceAtLeast(0))
        headroomPx = headroom
        barPx = barH
        contentPx = contentH
        applyBarSizes()
        keyboard.showHints = prefs.showHints
        keyboard.showPreview = prefs.keyPreview
        keyboard.swipeUpForHint = prefs.swipeUpForHint
        keyboard.longPressDelayMs = prefs.longPressDelay
        lettersLayout = Layouts.letters(prefs.numberRow)
        clipboard.enabled = prefs.clipboardHistory
        suggester.setLanguages(prefs.languages)
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val r = root ?: return
        if (!r.isAttachedToWindow) return
        val top = r.visibleTop()
        outInsets.contentTopInsets = top
        outInsets.visibleTopInsets = top
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(0, top, r.width, r.rootView.height.coerceAtLeast(r.height + top))
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (viewDirty) setInputView(onCreateInputView())
        selStart = info.initialSelStart
        selEnd = info.initialSelEnd
        autoSpaceAfterSuggestion = false
        readEditorFlags(info)
        keyboard.enterAction = enterActionFor(info)
        if (!restarting) {
            topBar.setToolsOpen(false)
            manualShift = false
            shift = ShiftState.OFF
            val cls = info.inputType and InputType.TYPE_MASK_CLASS
            val numeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME
            modeBeforeNumpad = Mode.LETTERS
            numberField = numeric
            setMode(if (numeric) Mode.NUMPAD else Mode.LETTERS)
        } else {
            setMode(mode)
        }
        updateShiftFromContext()
        updateSuggestions()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (::keyboard.isInitialized) keyboard.cancelAllPointers()
        if (::topBar.isInitialized) topBar.setSuggestions(emptyList())
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val moved = newSelStart != selStart || newSelEnd != selEnd
        selStart = newSelStart
        selEnd = newSelEnd
        if (moved && deleteSwipeAnchor < 0) {
            updateShiftFromContext()
            updateSuggestions()
        }
    }

    private fun readEditorFlags(info: EditorInfo) {
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val password = cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        ) || cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val noSuggest = info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        val technical = cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        )
        suggestionsAllowed = cls == InputType.TYPE_CLASS_TEXT && !password && !noSuggest && !technical
        learningAllowed = suggestionsAllowed && info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0
        clipboard.enabled = prefs.clipboardHistory && !password
    }

    private fun enterActionFor(info: EditorInfo): EnterAction {
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return EnterAction.NEWLINE
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEARCH -> EnterAction.SEARCH
            EditorInfo.IME_ACTION_SEND -> EnterAction.SEND
            EditorInfo.IME_ACTION_GO -> EnterAction.GO
            EditorInfo.IME_ACTION_NEXT -> EnterAction.NEXT
            EditorInfo.IME_ACTION_PREVIOUS -> EnterAction.PREVIOUS
            EditorInfo.IME_ACTION_DONE -> EnterAction.DONE
            else -> EnterAction.NEWLINE
        }
    }

    // ------------------------------------------------------------ modes

    private fun setMode(m: Mode) {
        val r = root ?: return
        if (mode != m) keyboard.cancelAllPointers()
        mode = m
        applyBarSizes()
        // The language label belongs to the letter layout only (the reference shows a blank bar elsewhere).
        keyboard.spaceLabel = if (m == Mode.LETTERS) prefs.spaceLabel else ""
        when (m) {
            Mode.LETTERS -> {
                keyboard.pageCount = 0
                keyboard.layout = lettersLayout
                keyboard.shiftState = shift
                r.setContent(keyboard)
                topBar.showLetters()
                r.setBar(topBar)
            }
            Mode.SYMBOLS -> {
                showSymbolPage()
                r.setContent(keyboard)
                r.setBar(topBar)
            }
            Mode.NUMPAD -> {
                keyboard.pageCount = 0
                keyboard.layout = Layouts.numpad(numberField && modeBeforeNumpad == Mode.LETTERS)
                r.setContent(keyboard)
                topBar.showLetters()
                r.setBar(topBar)
            }
            Mode.EMOJI -> {
                val panel = emojiPanel ?: EmojiPanel(this, ui, this).also { emojiPanel = it }
                r.setContent(panel)
                if (emojiGroup == -1 && prefs.recentEmoji.isEmpty()) emojiGroup = 0
                showEmojiGroup()
                r.setBar(topBar)
            }
            Mode.CLIPBOARD -> {
                val panel = clipboardPanel ?: ClipboardPanel(this, ui, clipboard, this).also { clipboardPanel = it }
                panel.refresh()
                r.setContent(panel)
                topBar.showLetters()
                r.setBar(topBar)
            }
            Mode.EDIT -> {
                val panel = editPanel ?: EditPanel(this, ui, this).also { editPanel = it }
                panel.reset()
                r.setContent(panel)
                topBar.showLetters()
                r.setBar(topBar)
            }
        }
        updateSuggestions()
    }

    // ------------------------------------------------------------ symbols

    private fun symbolCategories(): List<SymbolCategory> {
        val recent = SymbolCategory(SymbolCategories.RECENT_ID, "", "Recently used", prefs.recentSymbols.take(56))
        return listOf(recent) + SymbolCategories.all
    }

    private fun showSymbolPage() {
        val cats = symbolCategories()
        var idx = cats.indexOfFirst { it.id == symbolCategoryId }
        if (idx < 0 || (idx == 0 && cats[0].symbols.isEmpty())) { idx = 1; symbolCategoryId = cats[1].id }
        val cat = cats[idx]
        val pages = cat.pages
        symbolPage = symbolPage.coerceIn(0, pages.size - 1)
        keyboard.layout = Layouts.symbolPage(pages[symbolPage])
        keyboard.pageCount = pages.size
        keyboard.pageIndex = symbolPage
        keyboard.shiftState = ShiftState.OFF
        topBar.showTabs(
            cats.map { c ->
                if (c.id == SymbolCategories.RECENT_ID) TopBar.Tab(null, R.drawable.ic_clock, c.description)
                else TopBar.Tab(c.tabLabel, null, c.description)
            },
            idx,
        ) { i ->
            feedback.keyDown(KeyType.CHAR)
            val c = cats[i]
            if (c.id == SymbolCategories.RECENT_ID && c.symbols.isEmpty()) return@showTabs
            symbolCategoryId = c.id
            symbolPage = 0
            if (c.id != SymbolCategories.RECENT_ID) prefs.symbolCategory = c.id
            showSymbolPage()
        }
    }

    private fun addRecentSymbol(s: String) {
        if (s == "," || s == ".") return
        prefs.recentSymbols = (listOf(s) + prefs.recentSymbols.filter { it != s }).take(56)
    }

    override fun onPageSwipe(direction: Int) {
        val cats = symbolCategories().filter { it.symbols.isNotEmpty() }
        val idx = cats.indexOfFirst { it.id == symbolCategoryId }.coerceAtLeast(0)
        val pages = cats[idx].pages.size
        val next = symbolPage + direction
        when {
            next in 0 until pages -> symbolPage = next
            direction > 0 && idx + 1 < cats.size -> { symbolCategoryId = cats[idx + 1].id; symbolPage = 0 }
            direction < 0 && idx - 1 >= 0 -> { symbolCategoryId = cats[idx - 1].id; symbolPage = cats[idx - 1].pages.size - 1 }
            else -> return
        }
        showSymbolPage()
    }

    // ------------------------------------------------------------ emoji

    private fun showEmojiGroup() {
        val groups = EmojiData.load(this)
        val tabs = listOf(TopBar.Tab(null, R.drawable.ic_clock, "Recently used")) +
            groups.map { TopBar.Tab(it.icon, null, it.name) }
        topBar.showTabs(tabs, emojiGroup + 1) { i ->
            feedback.keyDown(KeyType.CHAR)
            emojiGroup = i - 1
            showEmojiGroup()
        }
        val panel = emojiPanel ?: return
        if (emojiGroup == -1) {
            val byValue = EmojiData.byValue(this)
            val recent = prefs.recentEmoji.map { v ->
                byValue[v]?.let { e -> if (e.value == v) e else io.github.mmarchesotti.glyphboard.emoji.Emoji(v, e.name, emptyList()) }
                    ?: io.github.mmarchesotti.glyphboard.emoji.Emoji(v, "", emptyList())
            }
            panel.show(recent, "Emoji you use show up here.")
        } else {
            panel.show(groups[emojiGroup.coerceIn(0, groups.size - 1)].emoji, "")
        }
    }

    override fun onEmoji(value: String) {
        commit(value)
        prefs.recentEmoji = (listOf(value) + prefs.recentEmoji.filter { it != value }).take(40)
    }

    override fun onDelete() = handleDelete()

    override fun onSpace() = handleSpace()

    override fun onBackToLetters() = setMode(Mode.LETTERS)

    override fun onKeyFeedback() = feedback.keyDown(KeyType.CHAR)

    // ------------------------------------------------------------ keyboard listener

    override fun onKeyDown(key: Key) = feedback.keyDown(key.type)

    override fun onKey(key: Key, text: String?) {
        when (key.type) {
            KeyType.CHAR, KeyType.EMOJI_COMMA -> {
                val t = text ?: key.output
                if (mode == Mode.SYMBOLS) addRecentSymbol(t)
                typeText(t)
            }
            KeyType.SHIFT -> handleShiftTap()
            KeyType.DELETE -> handleDelete()
            KeyType.ENTER -> handleEnter()
            KeyType.SPACE -> handleSpace()
            KeyType.SYMBOLS -> {
                symbolCategoryId = prefs.symbolCategory
                symbolPage = 0
                setMode(Mode.SYMBOLS)
            }
            KeyType.LETTERS -> setMode(if (mode == Mode.NUMPAD) modeBeforeNumpad else Mode.LETTERS)
            KeyType.NUMPAD -> { modeBeforeNumpad = mode; numberField = false; setMode(Mode.NUMPAD) }
            KeyType.SPACER -> Unit
        }
    }

    override fun onLongPress(key: Key): Boolean = when (key.type) {
        KeyType.SPACE -> { toggleBar(); true }
        KeyType.EMOJI_COMMA -> { setMode(Mode.EMOJI); true }
        KeyType.SHIFT -> { shift = ShiftState.LOCKED; keyboard.shiftState = shift; true }
        KeyType.SYMBOLS -> { modeBeforeNumpad = Mode.LETTERS; numberField = false; setMode(Mode.NUMPAD); true }
        else -> false
    }

    override fun onShiftChord() {
        if (shift != ShiftState.LOCKED) { shift = ShiftState.OFF; manualShift = false; keyboard.shiftState = shift }
    }

    override fun onCursorSwipe(steps: Int) {
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(kotlin.math.abs(steps)) { sendKey(code, 0) }
    }

    /** Swipe left on backspace: select whole words backwards; releasing deletes them. */
    override fun onDeleteSwipe(steps: Int) {
        val ic = currentInputConnection ?: return
        if (deleteSwipeAnchor < 0) deleteSwipeAnchor = selEnd.coerceAtLeast(0)
        val end = deleteSwipeAnchor
        if (steps == 0) { ic.setSelection(end, end); return }
        // Text up to the anchor = text before the current selection + the selected text.
        val full = (ic.getTextBeforeCursor(1000, 0)?.toString() ?: "") + (ic.getSelectedText(0)?.toString() ?: "")
        var pos = full.length
        repeat(steps) {
            while (pos > 0 && full[pos - 1].isWhitespace()) pos--
            while (pos > 0 && !full[pos - 1].isWhitespace()) pos--
        }
        ic.setSelection((end - (full.length - pos)).coerceAtLeast(0), end)
    }

    override fun onDeleteSwipeEnd(steps: Int) {
        val ic = currentInputConnection
        if (steps > 0 && ic != null && selStart != selEnd) ic.commitText("", 1)
        deleteSwipeAnchor = -1
        updateSuggestions()
        updateShiftFromContext()
    }

    // ------------------------------------------------------------ editing

    private fun commit(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun typeText(t: String) {
        val ic = currentInputConnection ?: return
        val isPunct = t.length == 1 && t[0] in ".,!?;:"
        ic.beginBatchEdit()
        if (autoSpaceAfterSuggestion && isPunct) {
            val before = ic.getTextBeforeCursor(1, 0)
            if (before == " ") ic.deleteSurroundingText(1, 0)
            ic.commitText(t + " ", 1)
        } else {
            if (!(t.length == 1 && (t[0].isLetterOrDigit() || t[0] == '\''))) learnWordBeforeCursor()
            ic.commitText(t, 1)
        }
        ic.endBatchEdit()
        autoSpaceAfterSuggestion = false
        if (shift == ShiftState.ON) { shift = ShiftState.OFF; manualShift = false; keyboard.shiftState = shift }
        updateShiftFromContext()
        updateSuggestions()
    }

    private fun handleSpace() {
        val ic = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        if (prefs.doubleSpacePeriod && now - lastSpaceTime < 700 && mode == Mode.LETTERS) {
            val before = ic.getTextBeforeCursor(2, 0)?.toString()
            if (before != null && before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
                ic.beginBatchEdit()
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                ic.endBatchEdit()
                lastSpaceTime = 0
                autoSpaceAfterSuggestion = false
                updateShiftFromContext()
                updateSuggestions()
                return
            }
        }
        learnWordBeforeCursor()
        ic.commitText(" ", 1)
        lastSpaceTime = if (autoSpaceAfterSuggestion) 0 else now
        autoSpaceAfterSuggestion = false
        updateShiftFromContext()
        updateSuggestions()
    }

    private fun handleEnter() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        learnWordBeforeCursor()
        autoSpaceAfterSuggestion = false
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val hasAction = info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 &&
            action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        if (hasAction) ic.performEditorAction(action) else sendKeyChar('\n')
    }

    private fun handleDelete() {
        val ic = currentInputConnection ?: return
        autoSpaceAfterSuggestion = false
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            val before = ic.getTextBeforeCursor(64, 0)
            if (before.isNullOrEmpty()) {
                // Nothing we can see (terminals, games): send a real key event.
                sendKey(KeyEvent.KEYCODE_DEL, 0)
            } else {
                // Delete one whole grapheme (emoji with modifiers, accented letters...).
                val bi = BreakIterator.getCharacterInstance()
                bi.setText(before.toString())
                val end = before.length
                val start = bi.preceding(end).let { if (it == BreakIterator.DONE) end - 1 else it }
                ic.deleteSurroundingText(end - start, 0)
            }
        }
        updateShiftFromContext()
        updateSuggestions()
    }

    private fun sendKey(code: Int, meta: Int) {
        val ic = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
    }

    private fun handleShiftTap() {
        val now = SystemClock.uptimeMillis()
        shift = when {
            shift == ShiftState.LOCKED -> ShiftState.OFF
            shift == ShiftState.ON && now - lastShiftTap < 350 -> ShiftState.LOCKED
            shift == ShiftState.ON -> ShiftState.OFF
            else -> ShiftState.ON
        }
        manualShift = shift != ShiftState.OFF
        lastShiftTap = now
        keyboard.shiftState = shift
    }

    private fun updateShiftFromContext() {
        if (mode != Mode.LETTERS || shift == ShiftState.LOCKED || manualShift) return
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        if (!prefs.autoCapitalize || (info.inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT || !suggestionsAllowedForCaps(info)) {
            if (shift != ShiftState.OFF) { shift = ShiftState.OFF; keyboard.shiftState = shift }
            return
        }
        val req = when {
            info.inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS != 0 -> InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            info.inputType and InputType.TYPE_TEXT_FLAG_CAP_WORDS != 0 -> InputType.TYPE_TEXT_FLAG_CAP_WORDS
            else -> InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val caps = ic.getCursorCapsMode(req) != 0
        shift = if (caps) ShiftState.ON else ShiftState.OFF
        keyboard.shiftState = shift
    }

    /** No automatic capitals in passwords, e-mail addresses and URLs. */
    private fun suggestionsAllowedForCaps(info: EditorInfo): Boolean {
        val v = info.inputType and InputType.TYPE_MASK_VARIATION
        return v !in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        )
    }

    // ------------------------------------------------------------ suggestions

    /** The word the cursor sits at the end of, or "" when the cursor is not right after a word. */
    private fun currentWord(ic: InputConnection): String {
        if (selStart != selEnd) return ""
        val before = ic.getTextBeforeCursor(48, 0)?.toString() ?: return ""
        val after = ic.getTextAfterCursor(1, 0)?.toString() ?: ""
        if (after.isNotEmpty() && after[0].isLetter()) return ""
        var i = before.length
        while (i > 0 && (before[i - 1].isLetter() || (before[i - 1] == '\'' && i > 1 && before[i - 2].isLetter()))) i--
        return before.substring(i).trimStart('\'')
    }

    private fun updateSuggestions() {
        if (!::topBar.isInitialized) return
        val ic = currentInputConnection
        if (!barShown || !prefs.suggestions || !suggestionsAllowed || ic == null || (mode != Mode.LETTERS)) {
            topBar.setSuggestions(emptyList()); return
        }
        val word = currentWord(ic)
        topBar.setSuggestions(if (word.isEmpty()) emptyList() else suggester.suggest(word))
    }

    private fun learnWordBeforeCursor() {
        if (!prefs.learnWords || !learningAllowed) return
        val ic = currentInputConnection ?: return
        val w = currentWord(ic)
        if (w.length >= 2) suggester.learn(w)
    }

    override fun onSuggestion(index: Int, word: String) {
        val ic = currentInputConnection ?: return
        feedback.keyDown(KeyType.CHAR)
        val typed = currentWord(ic)
        ic.beginBatchEdit()
        if (typed.isNotEmpty()) ic.deleteSurroundingText(typed.length, 0)
        ic.commitText("$word ", 1)
        ic.endBatchEdit()
        if (prefs.learnWords && learningAllowed) suggester.learn(word)
        autoSpaceAfterSuggestion = true
        if (shift == ShiftState.ON) { shift = ShiftState.OFF; manualShift = false; keyboard.shiftState = shift }
        updateShiftFromContext()
        topBar.setSuggestions(emptyList())
    }

    override fun onSuggestionLongPress(word: String) {
        suggester.forget(word)
        updateSuggestions()
    }

    // ------------------------------------------------------------ top bar actions

    /** The symbol, emoji, clipboard and edit panels need the bar (tabs, way back); the keys don't. */
    private fun barHidden() = !barShown && (mode == Mode.LETTERS || mode == Mode.NUMPAD)

    /**
     * A hidden bar's height goes to the headroom, so the window keeps its size and the app
     * underneath doesn't jump; only the visible (touchable) part of the keyboard shrinks.
     */
    private fun applyBarSizes() {
        val r = root ?: return
        val hidden = barHidden()
        r.applySizes(headroomPx + if (hidden) barPx else 0, if (hidden) 0 else barPx, contentPx)
    }

    private fun toggleBar() {
        barShown = !barShown
        // Opened on purpose: show the tools right away (typing a word swaps them for suggestions).
        topBar.setToolsOpen(barShown)
        applyBarSizes()
        updateSuggestions()
    }

    override fun onToolsToggled(open: Boolean) = Unit

    override fun onHideKeyboard() { requestHideSelf(0) }

    override fun onOpenEmoji() = setMode(Mode.EMOJI)

    override fun onOpenClipboard() = setMode(if (mode == Mode.CLIPBOARD) Mode.LETTERS else Mode.CLIPBOARD)

    override fun onOpenEdit() = setMode(if (mode == Mode.EDIT) Mode.LETTERS else Mode.EDIT)

    override fun onOpenSymbols() {
        symbolCategoryId = prefs.symbolCategory
        symbolPage = 0
        setMode(Mode.SYMBOLS)
    }

    override fun onOpenSettings() {
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ------------------------------------------------------------ clipboard / edit panels

    override fun onPaste(text: String) {
        commit(text)
        setMode(Mode.LETTERS)
    }

    override fun historyEnabled(): Boolean = prefs.clipboardHistory

    override fun onEditCommand(command: EditPanel.Command, selecting: Boolean) {
        val ic = currentInputConnection ?: return
        val meta = if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        when (command) {
            EditPanel.Command.LEFT -> sendKey(KeyEvent.KEYCODE_DPAD_LEFT, meta)
            EditPanel.Command.RIGHT -> sendKey(KeyEvent.KEYCODE_DPAD_RIGHT, meta)
            EditPanel.Command.UP -> sendKey(KeyEvent.KEYCODE_DPAD_UP, meta)
            EditPanel.Command.DOWN -> sendKey(KeyEvent.KEYCODE_DPAD_DOWN, meta)
            EditPanel.Command.HOME -> sendKey(KeyEvent.KEYCODE_MOVE_HOME, meta)
            EditPanel.Command.END -> sendKey(KeyEvent.KEYCODE_MOVE_END, meta)
            EditPanel.Command.SELECT_ALL -> ic.performContextMenuAction(android.R.id.selectAll)
            EditPanel.Command.COPY -> ic.performContextMenuAction(android.R.id.copy)
            EditPanel.Command.CUT -> ic.performContextMenuAction(android.R.id.cut)
            EditPanel.Command.PASTE -> ic.performContextMenuAction(android.R.id.paste)
            EditPanel.Command.UNDO -> ic.performContextMenuAction(android.R.id.undo)
            EditPanel.Command.REDO -> ic.performContextMenuAction(android.R.id.redo)
            EditPanel.Command.DELETE -> handleDelete()
        }
    }
}
