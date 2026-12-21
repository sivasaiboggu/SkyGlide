package dev.glidecue

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONTokener

/** Local asset only. No network, JavaScript interface, or general storage permission. */
class StudioActivity : ComponentActivity() {
    private lateinit var editor: WebView
    private var draft: String? = null
    private val destination = registerForActivityResult(ActivityResultContracts.CreateDocument("application/xml")) { uri ->
        val copy = draft
        draft = null
        if (uri != null && copy != null) lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { checkNotNull(contentResolver.openOutputStream(uri, "wt")).use {
                    it.write(copy.toByteArray(Charsets.UTF_8))
                } }.isSuccess
            }
            message(if (ok) "Diagram saved" else "Could not save the diagram")
        }
    }
    private fun message(value: String) = Toast.makeText(this, value, Toast.LENGTH_SHORT).show()
    private fun save(format: String) {
        if (draft != null) return
        editor.evaluateJavascript("outputs.$format || ''") { result ->
            val text = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull()
            if (text.isNullOrEmpty() || text.length > 64000) message("Check the labels first")
            else {
                draft = text
                try { destination.launch("SkyGlide.$format") }
                catch (_: android.content.ActivityNotFoundException) { draft = null; message("No document picker available") }
            }
        }
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val query = intent.getStringExtra("diagram").orEmpty().take(200)
        val source = assets.open("studio.html").bufferedReader().use { it.readText() }
            .replace("@@INPUT@@", Uri.encode(query).replace("'", "%27"))
            .replace("<footer id=\"exports\"", "<footer hidden id=\"exports\"")
        editor = WebView(this)
        editor.settings.apply {
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptEnabled = true
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(editor, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(LinearLayout(context).apply {
                for (format in listOf("drawio", "svg")) addView(Button(context).apply {
                    text = if (format == "drawio") "Save for draw.io" else "Save SVG"
                    setOnClickListener { save(format) }
                }, LinearLayout.LayoutParams(0,-2,1f))
            })
        })
        editor.loadDataWithBaseURL(null, source, "text/html", "utf-8", null)
    }
    override fun onDestroy() {
        (editor.parent as? LinearLayout)?.removeView(editor)
        editor.destroy()
        super.onDestroy()
    }
}
