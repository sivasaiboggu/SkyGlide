package dev.glidecue

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.*
import kotlinx.coroutines.*

internal fun localAddress(raw: String): Boolean {
    val p = raw.split('.')
    if (p.size != 4 || p.any { (it.toIntOrNull() ?: -1) !in 0..255 || it.toInt().toString() != it }) return false
    return p[0] == "10" || p[0] == "192" && p[1] == "168" ||
        p[0] == "172" && p[1].toInt() in 16..31
}

internal class PhoneSession(code: String) {
    private val fields = code.split('|')
    init {
        require(fields.size == 4 && fields[0] in setOf("SG1","SG2"))
        require(fields[1].matches(Regex("""[0-9.]{7,15}:[0-9]{4,5}""")))
        require(localAddress(fields[1].substringBefore(':')) && fields[1].substringAfter(':').toInt() in 1024..65535)
        require(fields[2].matches(Regex("[A-Za-z0-9_-]{43}")) && fields[3].matches(Regex("[A-Za-z0-9_-]{32}")))
    }
    private var bearer = fields[3]
    val paired = fields[0] == "SG2"
    val deadline = SystemClock.elapsedRealtime() + 900_000L
    suspend fun join(): String {
        require(paired)
        val reply = post("join").split('|')
        require(reply.size == 2 && reply[0].matches(Regex("[A-Za-z0-9_-]{32}")) &&
            reply[1].matches(Regex("[0-9]{6}")))
        bearer = reply[0]
        return reply[1]
    }
    private val pin = java.util.Base64.getUrlDecoder().decode(fields[2])
    // The ephemeral leaf from the physical code is the only trust anchor.
    private val tls = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf<TrustManager>(object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                throw CertificateException()
            }
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val leaf = chain.singleOrNull() ?: throw CertificateException()
                leaf.checkValidity()
                if (!MessageDigest.isEqual(pin, MessageDigest.getInstance("SHA-256").digest(leaf.encoded))) {
                    throw CertificateException()
                }
            }
        }), null)
    }

    suspend fun post(path: String): String = withContext(Dispatchers.IO) {
        val connection = URL("https://" + fields[1] + "/" + path).openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try {
            connection.sslSocketFactory = tls.socketFactory
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 4000
            connection.readTimeout = 4500
            connection.setRequestProperty("Authorization", "Bearer " + bearer)
            if (path == "request" || path == "join" || path == "poll" || path.startsWith("pc/")) {
                require(connection.responseCode == 200 && connection.contentLength in 1..96)
                val bytes = ByteArray(connection.contentLength)
                java.io.DataInputStream(connection.inputStream).use { it.readFully(bytes) }
                String(bytes, Charsets.US_ASCII)
            } else {
                require(connection.responseCode == 204)
                ""
            }
        } finally { connection.disconnect() }
    }
}

class PhoneLink : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var allow: Button
    private lateinit var cancelButton: Button

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        status = TextView(this).apply { text = "Scan a one-time SkyGlide code on your PC."; textSize = 19f }
        allow = Button(this).apply { visibility = View.GONE; filterTouchesWhenObscured = true }
        cancelButton = Button(this).apply { text = "Cancel"; setOnClickListener { finish() } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 110, 48, 48)
            addView(status)
            addView(allow)
            addView(cancelButton)
        })
        LinkedPC.current()?.let {
            LinkPanel(this, it).show()
            return
        }
        if (intent.hasExtra("desktop")) {
            status.text = "Pair first. On the PC choose Settings → Pair phone. Then use Scan PC code here."
            return
        }
        GmsBarcodeScanning.getClient(this).startScan()
            .addOnSuccessListener(this) { scan(it.rawValue.orEmpty()) }
            .addOnCanceledListener(this) { finish() }
            .addOnFailureListener(this) { status.text = "Scanner unavailable. Update Google Play services and retry online." }
    }

    private fun scan(code: String) {
        status.text = "Connecting to your PC…"
        lifecycleScope.launch {
            try {
                val session = PhoneSession(code)
                if (session.paired) {
                    val digits = session.join()
                    if (isFinishing || isDestroyed) return@launch
                    LinkedPC.connect(session, digits)
                    LinkPanel(this@PhoneLink, session).show()
                    return@launch
                }
                val name = session.post("request")
                require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 .&+-]{0,47}")))
                val app = resolveLauncher(name)
                if (app == null || !name.equals(app.title, true) || app.component.packageName == packageName ||
                    !PhoneResult.Preview(Destination.APP, name, "Open $name").immediate(app.component.packageName, true)) {
                    status.text = "No single permitted app matched. Nothing opened."
                    session.post("cancel")
                    return@launch
                }
                status.text = "PC request · Open " + app.title + "?\n" + app.component.packageName +
                    "\nOnly this launch is allowed. Accessibility checks the active app locally."
                val expires = SystemClock.elapsedRealtime() + 30000
                cancelButton.setOnClickListener {
                    allow.isEnabled = false
                    lifecycleScope.launch { runCatching { session.post("cancel") }; finish() }
                }
                allow.visibility = View.VISIBLE
                allow.text = "Open " + app.title
                allow.setOnClickListener {
                    allow.isEnabled = false
                    cancelButton.isEnabled = false
                    lifecycleScope.launch {
                        try {
                            require(hasWindowFocus() && SystemClock.elapsedRealtime() < expires)
                            session.post("ready")
                            require(hasWindowFocus() && SystemClock.elapsedRealtime() < expires &&
                                resolveLauncher(name)?.component == app.component)
                            startActivity(Intent.makeMainActivity(app.component))
                            val verified = withTimeoutOrNull(4000) {
                                while (Cue.active?.rootInActiveWindow?.packageName?.toString() != app.component.packageName) delay(80)
                                true
                            } == true
                            session.post(if (verified) "verified" else "unknown")
                            finish()
                        } catch (_: Exception) {
                            status.text = "The handoff failed or expired. Ask again on the PC."
                            cancelButton.isEnabled = true
                            cancelButton.setOnClickListener { finish() }
                        }
                    }
                }
            } catch (_: Exception) {
                status.text = "Code invalid, expired or unreachable. Use the same Wi-Fi, check the PC firewall and ask again."
            }
        }
    }
}
