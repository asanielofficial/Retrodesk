package dev.retrodesk.keyboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import java.io.File

enum class Page { LETTERS, SYM1, SYM2, USER, NUM, EMOJI, CLIP, GIF, STICKER, IMAGE, SETTINGS, EDIT, TOOLS, KAOMOJI }

/** Pages with a scrolling area above a single control row. */
val Page.isBody get() = this == Page.EMOJI || this == Page.CLIP || isMedia || this == Page.SETTINGS || this == Page.TOOLS || this == Page.KAOMOJI
val Page.isMedia get() = this == Page.GIF || this == Page.STICKER || this == Page.IMAGE
enum class Kind { TEXT, EMAIL, URI, NUMBER, PHONE }

/** The input method: turns taps from [KeyboardView] into text and key events for the focused app. */
class RetroIme : InputMethodService() {
    var skin: KbSkin = KbSkin.default()
    private var view: KeyboardView? = null
    private var root: KeyboardRoot? = null
    private val main = Handler(Looper.getMainLooper())
    lateinit var dict: Dict

    var page = Page.LETTERS
    /** 0 off, 1 next letter, 2 caps lock. */
    var shift = 0
    private var autoShift = false
    /** Ctrl, Alt, Win: 0 off, 1 next key, 2 locked. */
    val mods = intArrayOf(0, 0, 0)
    var fnRow = false
    /** Text being typed into the media search bar, or null when keys go to the app. */
    var search: StringBuilder? = null
        private set
    var searchPage = Page.GIF
        private set
    private val queries = HashMap<Page, String>()
    fun query(p: Page) = queries[p] ?: ""
    /** The toolbar was asked for while the strip had something else to show. */
    var showTools = false
    /** Nothing typed is learned, copied into history or remembered until this is turned off. */
    var incognito = false
        private set
    /** Arrows on the editing page extend the selection. */
    var selecting = false
        private set
    private var calcResult: String? = null
    var password = false
        private set
    private var fieldSeq = 0
    /** One-handed mode is shown at full width until the next field. */
    var expanded = false
    /** Words offered after a swipe: the first is in the text, the rest can replace it. */
    var gestureAlts: List<String> = emptyList()
    private var gestureLen = 0
    /** The word before the one being typed, for context. */
    var prevWord = ""
    /** True while the strip shows predicted next words instead of completions. */
    private var nextMode = false
    val canSwipe get() = search == null && skin.swipe && page == Page.LETTERS && kind == Kind.TEXT && !noSuggest && mods.all { it == 0 }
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
        dict.setCustom(skin.words)
        Emoji.recentsInit(this)
        Clips.secure = skin.secure
        Clips.start(this)
        offerThemes()
        Custom.prefs(this).registerOnSharedPreferenceChangeListener(onLook)
        getSharedPreferences("local", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(onLook)
        IconChoices.watch(this, onLook, true)
    }

    /** Theme changes show at once, so the editor's try-it box follows along. Held here so it is not collected. */
    private val onLook = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> main.post { reloadSkin() } }

    /** Puts the Themes button on an already arranged toolbar, once. It can be dragged off again. */
    private fun offerThemes() {
        val p = Custom.prefs(this)
        if (p.getBoolean("themesOffered", false)) return
        p.edit().putBoolean("themesOffered", true).apply()
        if ("themes" !in skin.toolbar) p.edit().putString("toolbar", (listOf("themes") + skin.toolbar).joinToString(",")).apply()
    }

    override fun onDestroy() {
        Custom.prefs(this).unregisterOnSharedPreferenceChangeListener(onLook)
        getSharedPreferences("local", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(onLook)
        IconChoices.watch(this, onLook, false)
        root?.drop(); Clips.stop(); dict.flush(); super.onDestroy() }

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View {
        root?.drop()
        val keys = KeyboardView(this).also { view = it }
        return KeyboardRoot(this, keys).also { root = it }
    }

    override fun onWindowHidden() { super.onWindowHidden(); root?.drop() }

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
        password = (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        Clips.blocked = password || incognito
        search = null; showTools = false; selecting = false; fieldSeq++
        noSuggest = password || kind == Kind.EMAIL || kind == Kind.URI || (t and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        val a = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val multi = (t and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        enterAction = if ((info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 || multi ||
            a == EditorInfo.IME_ACTION_NONE || a == EditorInfo.IME_ACTION_UNSPECIFIED) 0 else a
        plainEditor = cls == 0
        page = if (kind == Kind.NUMBER || kind == Kind.PHONE) Page.NUM else Page.LETTERS
        shift = 0; autoShift = false
        mods.fill(0); lastFix = null; skipFix = null; expanded = false; gestureAlts = emptyList(); gestureLen = 0
        if (skin.secure) Media.wipe(this)
        refresh()
        view?.relayout()
        Thread {
            val s = KbSkin.fetch(this)
            if (s != null) main.post {
                skin = s
                dict.setCustom(s.words)
                Clips.secure = s.secure
                if (s.secure) { Clips.wipeMemory(); Media.wipe(this); if (page.isMedia) page = Page.LETTERS; search = null }
                refresh(); view?.relayout()
            }
        }.start()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candStart: Int, candEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candStart, candEnd)
        refresh()
    }

    /** Suggestions, corrections and shortcuts are on for this field. */
    private val suggestOk get() = skin.suggest && !noSuggest && kind == Kind.TEXT
    /** Words and word pairs may be remembered: never in Secure Mode, never in password fields. */
    private val learnOk get() = suggestOk && !skin.secure && !incognito

    /** Re-reads the word at the cursor, the suggestions and the automatic capital. */
    fun refresh() {
        if (search != null) { word = ""; prevWord = ""; suggestions = emptyList(); view?.invalidate(); return }
        val ic = currentInputConnection
        val before = ic?.getTextBeforeCursor(40, 0)?.toString() ?: ""
        var i = before.length
        while (i > 0 && (before[i - 1].isLetter() || before[i - 1] == '\'')) i--
        word = before.substring(i)
        val head = before.substring(0, i)
        val trimmed = head.trimEnd()
        var j = trimmed.length
        while (j > 0 && (trimmed[j - 1].isLetter() || trimmed[j - 1] == '\'')) j--
        prevWord = if (head.length > trimmed.length && j < trimmed.length) trimmed.substring(j) else ""
        nextMode = false
        suggestions = emptyList()
        calcResult = if (skin.calc && !password) Calc.answer(before) else null
        calcResult?.let { suggestions = listOf(it) }
        if (suggestOk && calcResult == null) {
            if (word.isNotEmpty()) suggestions = dict.suggest(word, prevWord)
            else if (prevWord.isNotEmpty() && before.endsWith(" ")) {
                val n = dict.next(prevWord)
                if (n.isNotEmpty()) { suggestions = n.map { if (shift > 0) it.replaceFirstChar { c -> c.uppercase() } else it }; nextMode = true }
            }
        }
        if (shift != 2 && skin.autoCap) {
            val caps = if (ic != null && kind == Kind.TEXT && !noSuggest) ic.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) else 0
            if (caps != 0 && shift == 0) { shift = 1; autoShift = true }
            else if (caps == 0 && autoShift && shift == 1) { shift = 0; autoShift = false }
        }
        view?.invalidate()
    }

    // ---- Keys -------------------------------------------------------------------------------

    fun type(label: String) {
        search?.let { q ->
            q.append(if (shift > 0 && label.length == 1 && label[0].isLetter()) label.uppercase() else label)
            if (shift == 1) shift = 0
            view?.invalidate(); return
        }
        val ic = currentInputConnection ?: return
        lastFix = null; gestureAlts = emptyList(); gestureLen = 0
        val s = if (shift > 0 && label.length == 1 && label[0].isLetter()) label.uppercase() else label
        if (mods.any { it > 0 }) { sendChar(s); return }
        val ends = s.length == 1 && !s[0].isLetterOrDigit() && s[0] != '\''
        if (ends && word.isNotEmpty()) endWord(true)
        ic.commitText(s, 1)
        if (shift == 1) { shift = 0; autoShift = false }
        refresh()
    }

    /** Finishes the word before the cursor: expands a shortcut, fixes it, or counts it for learning. Returns true if it was changed. */
    private fun endWord(allowFix: Boolean): Boolean {
        val ic = currentInputConnection ?: return false
        val w = word
        if (w.isEmpty() || !suggestOk) return false
        if (allowFix) {
            val exp = dict.expansion(w)
            if (exp != null) {
                val out = if (w[0].isUpperCase()) exp.replaceFirstChar { it.uppercase() } else exp
                ic.deleteSurroundingText(w.length, 0)
                ic.commitText(out, 1)
                lastFix = w to out
                return true
            }
            if (skin.autoFix && !w.equals(skipFix, true)) {
                val fix = dict.correct(w)
                if (fix != null) {
                    ic.deleteSurroundingText(w.length, 0)
                    ic.commitText(fix, 1)
                    lastFix = w to fix
                    if (learnOk) dict.notePair(prevWord, fix)
                    return true
                }
            }
        }
        if (learnOk) { dict.learn(w); dict.notePair(prevWord, w) }
        return false
    }

    fun space() {
        search?.let { it.append(' '); view?.invalidate(); return }
        val ic = currentInputConnection ?: return
        if (mods.any { it > 0 }) { sendKey(KeyEvent.KEYCODE_SPACE); return }
        val now = SystemClock.uptimeMillis()
        lastFix = null; gestureAlts = emptyList(); gestureLen = 0
        if (skin.doubleSpace && now - lastSpace < 500 && kind == Kind.TEXT && !noSuggest) {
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
        search?.let { if (it.isNotEmpty()) it.setLength(it.length - Character.charCount(it.codePointBefore(it.length))); view?.invalidate(); return }
        val ic = currentInputConnection ?: return
        if (mods.any { it > 0 }) { sendKey(KeyEvent.KEYCODE_DEL); return }
        if (gestureLen > 0) {
            ic.deleteSurroundingText(gestureLen, 0)
            gestureLen = 0; gestureAlts = emptyList(); lastFix = null
            refresh(); return
        }
        gestureAlts = emptyList()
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
        if (search != null) { runSearch(); return }
        val ic = currentInputConnection ?: return
        lastFix = null; gestureAlts = emptyList(); gestureLen = 0
        if (mods.any { it > 0 }) { sendKey(KeyEvent.KEYCODE_ENTER); return }
        endWord(false)
        if (enterAction != 0) ic.performEditorAction(enterAction) else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        refresh()
    }

    /** A swiped word: types the best match and a space, and keeps the other matches for the strip. */
    fun gesture(cands: List<String>) {
        val ic = currentInputConnection ?: return
        val cap = { w: String -> if (shift == 2) w.uppercase() else if (shift == 1) w.replaceFirstChar { it.uppercase() } else w }
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
        val lead = if (before.isNotEmpty() && before[0].isLetterOrDigit()) " " else ""
        val w = cap(cands[0])
        ic.commitText("$lead$w ", 1)
        gestureLen = w.length + 1
        gestureAlts = cands.map(cap)
        if (learnOk) dict.notePair(prevWord, w)
        if (shift == 1) { shift = 0; autoShift = false }
        lastFix = null
        refresh()
    }

    fun pickGesture(i: Int) {
        val ic = currentInputConnection ?: return
        val w = gestureAlts.getOrNull(i) ?: return
        if (i > 0) {
            ic.deleteSurroundingText(gestureLen, 0)
            ic.commitText("$w ", 1)
            gestureLen = w.length + 1
            gestureAlts = listOf(w) + gestureAlts.filterIndexed { k, _ -> k != i && k != 0 } + gestureAlts[0]
            gestureAlts = gestureAlts.distinct().take(3)
        }
        refresh()
    }

    fun pick(i: Int) {
        val ic = currentInputConnection ?: return
        val s = suggestions.getOrNull(i) ?: return
        if (calcResult != null) { ic.commitText(s, 1); refresh(); return }
        gestureAlts = emptyList(); gestureLen = 0
        ic.deleteSurroundingText(word.length, 0)
        ic.commitText("$s ", 1)
        if (learnOk) {
            if (!nextMode && i == 0) dict.learn(s)
            dict.notePair(prevWord, s)
        }
        lastFix = null
        refresh()
    }

    fun paste(text: String) { search?.let { it.append(text.take(80)); view?.invalidate(); return }; currentInputConnection?.commitText(text, 1); lastFix = null; gestureAlts = emptyList(); gestureLen = 0; refresh() }

    fun emoji(e: String) { search?.let { it.append(e); view?.invalidate(); return }; currentInputConnection?.commitText(e, 1); if (!incognito) Emoji.used(e); lastFix = null; gestureAlts = emptyList(); gestureLen = 0; refresh() }

    fun toggleShift(double: Boolean) {
        shift = if (double) 2 else if (shift == 0) 1 else 0
        autoShift = false
        view?.invalidate()
    }

    fun toggleMod(i: Int, double: Boolean) {
        mods[i] = if (double) 2 else if (mods[i] == 0) 1 else 0
        view?.invalidate()
    }

    fun goPage(p: Page) {
        if (p.isMedia && skin.secure) return
        if (p.isBody) search = null
        showTools = false
        page = p
        view?.relayout()
        if (p.isMedia) Media.load(this, p, query(p), skin)
    }

    // ---- Media search -------------------------------------------------------------------------

    fun startSearch() {
        searchPage = page
        search = StringBuilder(query(page))
        shift = 0; autoShift = false; mods.fill(0)
        page = Page.LETTERS
        suggestions = emptyList(); gestureAlts = emptyList()
        view?.relayout()
    }

    fun clearQuery(p: Page) { queries.remove(p) }

    fun kaomoji(face: String) {
        currentInputConnection?.commitText(face, 1)
        if (!incognito && !password && !skin.secure) Kaomoji.used(this, face)
        lastFix = null; gestureAlts = emptyList(); gestureLen = 0
    }

    fun manageKaomoji() {
        startActivity(Intent(this, KaomojiActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        hide()
    }

    fun editLayout() {
        startActivity(Intent(this, LayoutEditorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        hide()
    }

    fun setToolbar(ids: List<String>) {
        Custom.prefs(this).edit().putString("toolbar", ids.joinToString(",")).apply()
        reloadSkin()
    }

    fun cancelSearch() {
        search = null
        goPage(searchPage)
    }

    fun runSearch() {
        val q = search?.toString()?.trim() ?: return
        queries[searchPage] = q
        search = null
        if (searchPage.isMedia) Media.forget()
        goPage(searchPage)
    }

    fun cycleSource() {
        when (page) {
            Page.IMAGE -> {
                val all = listOf("openverse", "wikimedia", "google", "yahoo")
                setOption("imgsrc", all[(all.indexOf(skin.imgSource) + 1) % all.size])
            }
            // Stickers go KLIPY, GIPHY, then the packs on the phone.
            Page.STICKER -> when {
                skin.stickerPacks -> { setOption("packs", "0"); setOption("gifsrc", "klipy") }
                skin.gifSource == "klipy" -> setOption("gifsrc", "giphy")
                else -> setOption("packs", "1")
            }
            else -> setOption("gifsrc", if (skin.gifSource == "klipy") "giphy" else "klipy")
        }
        Media.load(this, page, query(page), skin)
    }

    fun nextPack() {
        queries.remove(Page.STICKER)
        Media.nextPack()
        Media.load(this, page, "", skin)
        view?.relayout()
    }

    fun managePacks() {
        startActivity(Intent(this, StickerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        hide()
    }

    // ---- Editing --------------------------------------------------------------------------------

    fun edit(id: String) {
        val ic = currentInputConnection ?: return
        lastFix = null; gestureAlts = emptyList(); gestureLen = 0
        fun menu(action: Int) { ic.performContextMenuAction(action) }
        when (id) {
            "up" -> sendKey(KeyEvent.KEYCODE_DPAD_UP, selecting)
            "down" -> sendKey(KeyEvent.KEYCODE_DPAD_DOWN, selecting)
            "left" -> sendKey(KeyEvent.KEYCODE_DPAD_LEFT, selecting)
            "right" -> sendKey(KeyEvent.KEYCODE_DPAD_RIGHT, selecting)
            "home" -> sendKey(KeyEvent.KEYCODE_MOVE_HOME, selecting)
            "end" -> sendKey(KeyEvent.KEYCODE_MOVE_END, selecting)
            "select" -> selecting = !selecting
            "all" -> menu(android.R.id.selectAll)
            "cut" -> { menu(android.R.id.cut); selecting = false }
            "copy" -> { menu(android.R.id.copy); selecting = false }
            "paste" -> { menu(android.R.id.paste); selecting = false }
            "undo" -> menu(android.R.id.undo)
            "redo" -> menu(android.R.id.redo)
        }
        view?.invalidate()
    }

    /** Deletes back to the start of the previous word, for swiping left from the delete key. */
    fun deleteWord() {
        search?.let { q ->
            val cut = q.toString().trimEnd().lastIndexOf(' ')
            q.setLength(cut + 1); view?.invalidate(); return
        }
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        if (i < before.length) ic.deleteSurroundingText(before.length - i, 0)
        lastFix = null; gestureAlts = emptyList(); gestureLen = 0
        refresh()
    }

    // ---- Tools ----------------------------------------------------------------------------------

    /** Changes the selected text, or the word before the cursor when nothing is selected. */
    fun transform(change: (String) -> String) {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotEmpty()) ic.commitText(change(selected), 1)
        else {
            val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
            val w = before.takeLastWhile { !it.isWhitespace() }
            if (w.isEmpty()) return
            ic.beginBatchEdit()
            ic.deleteSurroundingText(w.length, 0)
            ic.commitText(change(w), 1)
            ic.endBatchEdit()
        }
        lastFix = null; gestureAlts = emptyList(); gestureLen = 0
    }

    fun insert(text: String) { currentInputConnection?.commitText(text, 1); lastFix = null; gestureAlts = emptyList(); gestureLen = 0 }

    fun countWords() {
        val ic = currentInputConnection ?: return
        val t = ic.getSelectedText(0)?.toString()?.takeIf { it.isNotEmpty() }
            ?: ((ic.getTextBeforeCursor(20_000, 0)?.toString().orEmpty()) + (ic.getTextAfterCursor(20_000, 0)?.toString().orEmpty()))
        val words = t.split(Regex("\\s+")).count { it.isNotEmpty() }
        Toast.makeText(this, "$words words, ${t.length} characters", Toast.LENGTH_SHORT).show()
    }

    fun customize() {
        startActivity(Intent(this, CustomizeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        hide()
    }

    fun toggleIncognito() {
        incognito = !incognito
        Clips.blocked = password || incognito
        showTools = false
        view?.invalidate()
    }

    // ---- Google and Yahoo images ----------------------------------------------------------------

    val webImages get() = page == Page.IMAGE && (skin.imgSource == "google" || skin.imgSource == "yahoo")

    /** The page the web view should show, or null when it should be out of the way. */
    fun webUrl(): String? {
        val q = query(Page.IMAGE)
        if (!webImages || search != null || skin.secure || q.isBlank()) return null
        val e = Uri.encode(q)
        return if (skin.imgSource == "google") "https://www.google.com/search?udm=2&q=$e" + (if (skin.safe) "&safe=active" else "")
        else "https://images.search.yahoo.com/search/images?p=$e" + (if (skin.safe) "&vm=r" else "")
    }

    fun webBack() { root?.back() }

    /** A picture held on the web page: sent if the app takes pictures, else its link is typed. */
    fun sendWebImage(src: String) {
        if (skin.secure) return
        val link = src.takeIf { it.startsWith("https://") }
        val info = currentInputEditorInfo ?: return
        val accepted = EditorInfoCompat.getContentMimeTypes(info)
        fun takes(m: String) = accepted.any { ClipDescription.compareMimeTypes(m, it) }
        fun fallback() {
            val ic = currentInputConnection
            if (link != null && ic != null) ic.commitText("$link ", 1)
            else Toast.makeText(this, "Could not send that picture here", Toast.LENGTH_SHORT).show()
        }
        if (accepted.isEmpty()) { fallback(); return }
        val seq = fieldSeq
        Media.grab(this, src) { file ->
            val ic = currentInputConnection
            if (seq != fieldSeq || ic == null) return@grab
            val sent = file != null && runCatching {
                val type = Stickers.mimeOf(file)
                val mime = if (takes(type)) type else if (takes("image/png")) "image/png" else null
                if (mime == null) false else {
                    val out = if (mime != type) asPng(file) else file
                    val uri = FileProvider.getUriForFile(this, "$packageName.media", out)
                    val content = InputContentInfoCompat(uri, ClipDescription("picture", arrayOf(mime)), link?.let { Uri.parse(it) })
                    InputConnectionCompat.commitContent(ic, info, content, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
                }
            }.getOrDefault(false)
            if (!sent) fallback()
        }
    }

    /** Puts the picture into the app if it takes pictures, and its link if not. */
    fun sendMedia(item: MediaItem) {
        if (skin.secure) return
        val info = currentInputEditorInfo ?: return
        if (page == Page.STICKER && item.full.startsWith("/") && !incognito) Stickers.used(this, item.full)
        val accepted = EditorInfoCompat.getContentMimeTypes(info)
        fun takes(m: String) = accepted.any { ClipDescription.compareMimeTypes(m, it) }
        val local = item.full.startsWith("/")
        // WhatsApp only treats a picture from a keyboard as a sticker under its own type.
        val asSticker = item.mime == "image/webp" && page == Page.STICKER && accepted.contains("image/webp.wasticker")
        val mime = when {
            asSticker -> "image/webp.wasticker"
            takes(item.mime) -> item.mime
            local && takes("image/png") -> "image/png"
            else -> null
        }
        // A saved sticker has no link to type instead.
        if (mime == null) { if (!local) currentInputConnection?.commitText(item.full + " ", 1); return }
        val seq = fieldSeq
        Media.download(this, item) { file ->
            val ic = currentInputConnection
            if (ic == null || seq != fieldSeq) return@download
            val sent = file != null && runCatching {
                val out = if (mime == "image/png" && item.mime != mime) asPng(file) else file
                val uri = FileProvider.getUriForFile(this, "$packageName.media", out)
                val content = InputContentInfoCompat(uri, ClipDescription("picture", arrayOf(mime)), if (local) null else Uri.parse(item.full))
                InputConnectionCompat.commitContent(ic, info, content, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
            }.getOrDefault(false)
            if (!sent && !local) ic.commitText(item.full + " ", 1)
        }
    }

    private fun asPng(src: File): File {
        val out = File(cacheDir, "media").apply { mkdirs() }.resolve("converted.png")
        val bmp = BitmapFactory.decodeFile(src.path)
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return out
    }

    // ---- Quick settings -----------------------------------------------------------------------

    fun setOption(k: String, v: String) {
        KbSkin.setLocal(this, k, v)
        reloadSkin()
    }

    fun resetOptions() {
        KbSkin.clearLocal(this)
        Custom.prefs(this).edit().remove("toolbar").apply()
        reloadSkin()
    }

    private fun reloadSkin() {
        skin = KbSkin.cached(this)
        view?.relayout(keepScroll = true)
    }

    fun pasteKey(k: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: return
        if (t.length in 10..200 && t.all { it.isLetterOrDigit() || it == '-' || it == '_' }) setOption(k, t)
    }

    fun hide() = requestHideSelf(0)

    /** Moves the cursor one step, for swiping along the space bar. */
    fun moveCursor(dir: Int) {
        if (search != null) return
        sendDownUpKeyEvents(if (dir < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
        lastFix = null
        refresh()
    }

    fun toggleExpanded() { expanded = !expanded; view?.relayout() }

    fun picker() { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker() }

    // ---- Real key events (PC row, shortcuts) --------------------------------------------------

    /** Sends a key with whichever of Shift, Ctrl, Alt and Win are held, then lets the one-shot ones go. */
    fun sendKey(code: Int, forceShift: Boolean = false) {
        if (search != null) return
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
        lastFix = null; gestureAlts = emptyList(); gestureLen = 0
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
