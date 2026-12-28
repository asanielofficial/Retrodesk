package dev.retrodesk.keyboard

import android.annotation.SuppressLint
import android.graphics.Rect
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/**
 * The keyboard, plus a small system WebView laid over its middle for Google and Yahoo image search.
 * Tapping works as on the web; holding a picture sends it. The WebView exists only while needed.
 */
@SuppressLint("ViewConstructor")
class KeyboardRoot(private val ime: RetroIme, private val keys: KeyboardView) : FrameLayout(ime) {
    private var web: WebView? = null
    private var loaded = ""
    private val area = Rect()

    init { addView(keys) }

    /** Shows, hides or loads the WebView to match the keyboard's page. */
    fun sync() {
        if (ime.skin.secure) { drop(); return }
        val url = ime.webUrl()
        if (url == null) { web?.visibility = View.GONE; return }
        val w = web ?: create() ?: return
        if (url != loaded) { loaded = url; w.loadUrl(url) }
        w.visibility = View.VISIBLE
        requestLayout()
    }

    fun back() { web?.let { if (it.canGoBack()) it.goBack() } }

    fun drop() {
        val w = web ?: return
        web = null; loaded = ""
        removeView(w)
        w.stopLoading()
        w.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(): WebView? = runCatching {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportMultipleWindows(false)
            // Only web pages: no app links, stores or dialers opening from inside the keyboard.
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.scheme != "https"
            }
            // Holding is for sending, and also keeps text selection menus (which a keyboard cannot host) away.
            setOnLongClickListener {
                val hit = hitTestResult
                val picture = hit.type == WebView.HitTestResult.IMAGE_TYPE || hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                val src = hit.extra
                if (picture && src != null) ime.sendWebImage(src)
                true
            }
        }.also { web = it; addView(it) }
    }.getOrNull()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        measureChild(keys, widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(keys.measuredWidth, keys.measuredHeight)
        keys.bodyRect(area)
        web?.measure(MeasureSpec.makeMeasureSpec(area.width(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(area.height(), MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        keys.layout(0, 0, r - l, b - t)
        keys.bodyRect(area)
        web?.let {
            // The body moves when the page changes, after the measure pass used the old one.
            it.measure(MeasureSpec.makeMeasureSpec(area.width(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(area.height(), MeasureSpec.EXACTLY))
            it.layout(area.left, area.top, area.right, area.bottom)
        }
    }
}
