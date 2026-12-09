package dev.retrodesk.keyboard

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager

enum class Page { LETTERS, SYM1, SYM2, NUM, EMOJI, CLIP }
enum class Kind { TEXT, EMAIL, URI, NUMBER, PHONE }

/** The input method: turns taps from [KeyboardView] into text and key events for the focused app. */
class RetroIme : InputMethodService() {
    var skin: KbSkin = KbSkin.default()
    private var view: KeyboardView? = null
    private val main = Handler(Looper.getMainLooper())
    lateinit var dict: Dict

    var page = Page.LETTERS
    /** 0 off, 1 next letter, 2 caps lock. */
    var shift = 0
    private var autoShift = false
    /** Ctrl, Alt, Win: 0 off, 1 next key, 2 locked. */
    val mods = intArrayOf(0, 0, 0)
    var fnRow = false
    var kind = Kind.TEXT
    var enterAction = 0
    private var noSuggest = false
    private var plainEditor = false

    var word = ""
    var suggestions: List<String> = emptyList()
    private var lastFix: Pair<String, String>? = null
    private var skipFix: String? = null
    private var lastSpace = 0L

    override fun onCreate() {
        super.onCreate()
        skin = KbSkin.cached(this)
        dict = Dict.get(this)
        Emoji.recentsInit(this)
        Clips.secure = skin.secure
        Clips.start(this)
    }

    override fun onDestroy() { Clips.stop(); super.onDestroy() }

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View = KeyboardView(this).also { view = it }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val t = info.inputType
        val cls = t and InputType.TYPE_MASK_CLASS
        val v = t and InputType.TYPE_MASK_VARIATION
        kind = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> Kind.NUMBER
            InputType.TYPE_CLASS_PHONE -> Kind.PHONE
            InputType.TYPE_CLASS_TEXT -> when (v) {
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Kind.EMAIL
                InputType.TYPE_TEXT_VARIATION_URI -> Kind.URI
                else -> Kind.TEXT
            }
            else -> Kind.TEXT
        }
        val password = (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        Clips.blocked = password
        noSuggest = password || kind == Kind.EMAIL || kind == Kind.URI || (t and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        val a = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val multi = (t and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        enterAction = if ((info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 || multi ||
            a == EditorInfo.IME_ACTION_NONE || a == EditorInfo.IME_ACTION_UNSPECIFIED) 0 else a
        plainEditor = cls == 0
        page = if (kind == Kind.NUMBER || kind == Kind.PHONE) Page.NUM else Page.LETTERS
        shift = 0; autoShift = false
        mods.fill(0); lastFix = null; skipFix = null
        refresh()
        view?.relayout()
        Thread {
            val s = KbSkin.fetch(this)
            if (s != null) main.post {
                skin = s
                Clips.secure = s.secure
                if (s.secure) Clips.wipeMemory()
                refresh(); view?.relayout()
            }
        }.start()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candStart: Int, candEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candStart, candEnd)
        refresh()
    }

    private val learning get() = !skin.secure && skin.suggest && !noSuggest && kind == Kind.TEXT

    /** Re-reads the word at the cursor, the suggestions and the automatic capital. */
    fun refresh() {
        val ic = currentInputConnection
        val before = ic?.getTextBeforeCursor(40, 0)?.toString() ?: ""
        var i = before.length
        while (i > 0 && (before[i - 1].isLetter() || before[i - 1] == '\'')) i--
        word = before.substring(i)
        suggestions = if (learning && word.isNotEmpty()) dict.suggest(word) else emptyList()
        if (shift != 2) {
            val caps = if (ic != null && kind == Kind.TEXT && !noSuggest) ic.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) else 0
            if (caps != 0 && shift == 0) { shift = 1; autoShift = true }
            else if (caps == 0 && autoShift && shift == 1) { shift = 0; autoShift = false }
        }
        view?.invalidate()
    }

    // ---- Keys -------------------------------------------------------------------------------

    fun type(label: String) {
        val ic = currentInputConnection ?: return
        lastFix = null
        val s = if (shift > 0 && label.length == 1 && label[0].isLetter()) label.uppercase() else label
        if (mods.any { it > 0 }) { sendChar(s); return }
        val ends = s.length == 1 && !s[0].isLetterOrDigit() && s[0] != '\''
        if (ends && word.isNotEmpty()) endWord(true)
        ic.commitText(s, 1)
        if (shift == 1) { shift = 0; autoShift = false }
        refresh()
    }

    /** Finishes the word before the cursor: fixes it, or counts it for learning. Returns true if it was changed. */
    private fun endWord(allowFix: Boolean): Boolean {
        val ic = currentInputConnection ?: return false
        val w = word
        if (w.isEmpty() || !learning) return false
        if (allowFix && skin.suggest && !w.equals(skipFix, true)) {
            val fix = dict.correct(w)
            if (fix != null) {
                ic.deleteSurroundingText(w.length, 0)
                ic.commitText(fix, 1)
                lastFix = w to fix
                return true
            }
        }
        dict.learn(w)
        return false
    }

    fun space() {
        val ic = currentInputConnection ?: return
        if (mods.any { it > 0 }) { sendKey(KeyEvent.KEYCODE_SPACE); return }
        val now = SystemClock.uptimeMillis()
        lastFix = null
        if (now - lastSpace < 500 && kind == Kind.TEXT && !noSuggest) {
            val b = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
            if (b.length == 2 && b[1] == ' ' && b[0].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0); ic.commitText(". ", 1); lastSpace = 0; refresh(); return
            }
        }
        val fixed = endWord(true)
        val keep = lastFix
        ic.commitText(" ", 1)
        lastFix = if (fixed) keep else null
        lastSpace = now
        refresh()
    }

    fun backspace() {
        val ic = currentInputConnection ?: return
        if (mods.any { it > 0 }) { sendKey(KeyEvent.KEYCODE_DEL); return }
        lastFix?.let { (orig, fix) ->
            if ((ic.getTextBeforeCursor(fix.length + 1, 0)?.toString() ?: "") == fix + " ") {
                ic.deleteSurroundingText(fix.length + 1, 0)
                ic.commitText(orig, 1)
                dict.learn(orig, now = true)
                skipFix = orig; lastFix = null
                refresh(); return
            }
        }
        lastFix = null
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) ic.commitText("", 1)
        else if ((ic.getTextBeforeCursor(1, 0) ?: "").isEmpty()) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        else ic.deleteSurroundingTextInCodePoints(1, 0)
        refresh()
    }

    fun enter() {
        val ic = currentInputConnection ?: return
        lastFix = null
        if (mods.any { it > 0 }) { sendKey(KeyEvent.KEYCODE_ENTER); return }
        endWord(false)
        if (enterAction != 0) ic.performEditorAction(enterAction) else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        refresh()
    }

    fun pick(i: Int) {
        val ic = currentInputConnection ?: return
        val s = suggestions.getOrNull(i) ?: return
        ic.deleteSurroundingText(word.length, 0)
        ic.commitText("$s ", 1)
        if (i == 0) dict.learn(s) else lastFix = null
        refresh()
    }

    fun paste(text: String) { currentInputConnection?.commitText(text, 1); lastFix = null; refresh() }

    fun emoji(e: String) { currentInputConnection?.commitText(e, 1); Emoji.used(e); lastFix = null; refresh() }

    fun toggleShift(double: Boolean) {
        shift = if (double) 2 else if (shift == 0) 1 else 0
        autoShift = false
        view?.invalidate()
    }

    fun toggleMod(i: Int, double: Boolean) {
        mods[i] = if (double) 2 else if (mods[i] == 0) 1 else 0
        view?.invalidate()
    }

    fun setPage(p: Page) { page = p; view?.relayout() }

    fun hide() = requestHideSelf(0)

    fun picker() { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker() }

    // ---- Real key events (PC row, shortcuts) --------------------------------------------------

    /** Sends a key with whichever of Shift, Ctrl, Alt and Win are held, then lets the one-shot ones go. */
    fun sendKey(code: Int, forceShift: Boolean = false) {
        val ic = currentInputConnection ?: return
        val t = SystemClock.uptimeMillis()
        var meta = 0
        val held = ArrayList<Pair<Int, Int>>()
        if (shift > 0 || forceShift) held.add(KeyEvent.KEYCODE_SHIFT_LEFT to (KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON))
        if (mods[0] > 0) held.add(KeyEvent.KEYCODE_CTRL_LEFT to (KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON))
        if (mods[1] > 0) held.add(KeyEvent.KEYCODE_ALT_LEFT to (KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON))
        if (mods[2] > 0) held.add(KeyEvent.KEYCODE_META_LEFT to (KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON))
        for ((k, f) in held) { meta = meta or f; ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k, 0, meta)) }
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta))
        for ((k, f) in held.reversed()) { ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, k, 0, meta)); meta = meta and f.inv() }
        for (i in 0..2) if (mods[i] == 1) mods[i] = 0
        if (shift == 1) { shift = 0; autoShift = false }
        lastFix = null
        view?.invalidate()
    }

    /** A character typed while Ctrl, Alt or Win is held: sent as the matching key, so shortcuts see it. */
    private fun sendChar(s: String) {
        val evs = runCatching { KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(s.toCharArray()) }.getOrNull()
        val down = evs?.firstOrNull {
            it.action == KeyEvent.ACTION_DOWN && it.keyCode != KeyEvent.KEYCODE_SHIFT_LEFT && it.keyCode != KeyEvent.KEYCODE_SHIFT_RIGHT &&
                it.keyCode != KeyEvent.KEYCODE_ALT_LEFT
        }
        if (down == null) { currentInputConnection?.commitText(s, 1); return }
        sendKey(down.keyCode, forceShift = (down.metaState and KeyEvent.META_SHIFT_ON) != 0 && shift == 0)
    }
}
