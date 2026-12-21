package dev.glidecue

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout

/** Third-party pages have no native interface, file access or permission broker. */
class PlayerActivity : Activity() {
    private var player: WebView? = null
    private var interrupted = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) { finish(); return }
        val mode = intent.getStringExtra("mode")
        val value = intent.getStringExtra("query").orEmpty()
        if (value.isBlank() || value.length > 120 || privateText(value)) { finish(); return }
        val url = when (mode) {
            "board" -> "https://gabrielecirulli.github.io/2048/" + if (value == "128") "#tile128" else ""
            "video" -> "https://m.youtube.com/results?search_query=" + Uri.encode(value)
            else -> { finish(); return }
        }
        fun allowed(uri: Uri): Boolean = uri.scheme == "https" && uri.userInfo == null &&
            uri.port == -1 && if (mode == "board") {
                uri.host == "gabrielecirulli.github.io" && uri.path == "/2048/"
            } else uri.host in setOf("m.youtube.com", "www.youtube.com") &&
                uri.path in setOf("/watch", "/results")
        val controller = assets.open("play.js").bufferedReader().use { it.readText() }
        val view = WebView(this)
        player = view
        view.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            javaScriptEnabled = true
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                request.isForMainFrame && !allowed(request.url)

            override fun onPageFinished(view: WebView, address: String) {
                if (!interrupted && address == view.url && allowed(Uri.parse(address))) {
                    view.evaluateJavascript(controller, null)
                }
            }
        }
        view.setOnTouchListener { _, _ -> interrupted = true; false }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Button(this@PlayerActivity).apply {
                text = if (mode == "board") "Stop and close 2048" else "Close YouTube"
                setOnClickListener { finish() }
            })
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        view.loadUrl(url)
    }

    override fun onPause() {
        interrupted = true
        player?.evaluateJavascript("dispatchEvent(new Event('skyglide-stop'))", null)
        player?.onPause()
        super.onPause()
    }
    override fun onResume() { super.onResume(); player?.onResume() }
    override fun onDestroy() {
        player?.apply { stopLoading(); (parent as? LinearLayout)?.removeView(this); destroy() }
        player = null
        super.onDestroy()
    }
}
