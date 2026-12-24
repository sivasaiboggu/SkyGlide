package dev.glidecue

import android.app.KeyguardManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*

internal val desktopApps = listOf("calculator","notepad","paint")
internal fun desktopRequest(text: String): String? {
    val match = Regex("""(?i)on (?:my |the )?(?:pc|computer|windows)[, ]+(?:open|launch|start) (calculator|notepad|paint)[.!]?""")
        .matchEntire(text.trim()) ?: return null
    return match.groupValues[1].lowercase()
}

// Kept on the main thread only. Never use preferences, saved activity state,
// backups or a background listener for these temporary session credentials.
internal object LinkedPC {
    private var session: PhoneSession? = null
    var digits = ""
        private set
    var pending: String? = null
    fun connect(client: PhoneSession, code: String) {
        session = client
        digits = code
        pending = null
        Handler(Looper.getMainLooper()).postDelayed({ forget(client) },
            (client.deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
    }
    fun current(): PhoneSession? {
        val s = session ?: return null
        if (SystemClock.elapsedRealtime() >= s.deadline) forget(s)
        return session
    }
    fun forget(client: PhoneSession) {
        if (session === client) { session = null; digits = ""; pending = null }
    }
}

internal class LinkPanel(private val host: PhoneLink, private val session: PhoneSession) {
    private val status = TextView(host).apply { textSize = 18f }
    private val actions = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private var reviewId: String? = null
    private var linked = false
    private var active = false
    private var sending = false
    private var requested = host.intent.getStringExtra("desktop")?.takeIf { it in desktopApps }

    private fun visible() = !host.isFinishing && host.hasWindowFocus() &&
        host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        host.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false

    private fun button(label: String, click: () -> Unit) = Button(host).apply {
        text = label
        isAllCaps = false
        filterTouchesWhenObscured = true
        setOnClickListener { if (visible()) click() }
    }

    fun show() {
        host.intent.removeExtra("desktop")
        status.text = "Compare " + LinkedPC.digits + " on both devices. Approve on your PC only if the numbers match."
        val body = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 36)
            addView(status)
            addView(actions)
            addView(button("Back to SkyGlide") { host.finish() })
            addView(button("Disconnect") {
                LinkedPC.forget(session)
                actions.removeAllViews()
                status.text = "Disconnected here. Closing the session on PC…"
                host.lifecycleScope.launch {
                    runCatching { session.post("leave") }
                    host.finish()
                }
            })
        }
        host.setContentView(ScrollView(host).apply { addView(body) })
        host.lifecycleScope.launch {
            var misses = 0
            while (isActive && LinkedPC.current() === session) {
                if (!visible() || active || sending) { delay(400); continue }
                try {
                    val response = session.post("poll")
                    if (LinkedPC.current() !== session) break
                    if (!active && (!sending || response.startsWith("phone|"))) receive(response)
                    misses = 0
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    if (++misses >= 3) { LinkedPC.forget(session); break }
                    status.text = "Trying to reconnect to your PC…"
                    linked = false
                }
                delay(700)
            }
            actions.removeAllViews()
            status.text = "Session closed or unavailable. Pair again on the same network."
        }
    }

    private fun controls(message: String) {
        actions.removeAllViews()
        status.text = message
        for (name in desktopApps) actions.addView(button("Request " + name.replaceFirstChar { it.uppercase() }) { send(name) })
    }

    private fun receive(reply: String) {
        if (reply == "waiting") return
        val pieces = reply.split('|')
        if (!linked) {
            linked = true
            if (LinkedPC.pending == null) controls("Paired. Keep this page open to receive requests. The PC must approve each launch.")
            else status.text = "Waiting for the PC…"
        }
        if (pieces.size == 3 && pieces[0] == "result" && pieces[1] == LinkedPC.pending) {
            LinkedPC.pending = null
            controls(if (pieces[2] == "verified") "Verified the foreground app on your PC." else "Request cancelled, expired or unverified.")
        } else if (pieces.size == 3 && pieces[0] == "phone" && pieces[1].matches(Regex("[0-9]{1,8}"))) {
            review(pieces[1], pieces[2])
            return
        }
        val app = requested
        if (app != null && LinkedPC.pending == null && visible()) {
            requested = null
            send(app)
        }
    }

    private fun send(name: String) {
        if (sending || active || name !in desktopApps || LinkedPC.pending != null || LinkedPC.current() !== session) return
        sending = true
        actions.removeAllViews()
        status.text = "Approve $name on the PC within 30 seconds."
        host.lifecycleScope.launch {
            try {
                val id = session.post("pc/$name")
                require(id.matches(Regex("[0-9]{1,8}")))
                if (LinkedPC.current() === session) LinkedPC.pending = id
            } catch (_: Exception) { if (!active) controls("Could not submit. Check the PC and any pending request before trying again.") }
            finally { sending = false }
        }
    }

    private fun review(id: String, name: String) {
        requested = null
        active = true
        reviewId = id
        actions.removeAllViews()
        val app = if (name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 .&+-]{0,47}"))) host.resolveLauncher(name) else null
        val valid = app != null && name.equals(app.title, true) && app.component.packageName != host.packageName &&
            PhoneResult.Preview(Destination.APP, name, "Open $name").immediate(app.component.packageName, true)
        val expiry = SystemClock.elapsedRealtime() + 30000
        fun respond(open: Boolean) {
            if (reviewId != id || !active || LinkedPC.current() !== session) return
            reviewId = null
            actions.removeAllViews()
            host.lifecycleScope.launch {
                try {
                    if (!open || app == null || !valid) {
                        session.post("cancel/$id")
                        controls(if (valid) "Cancelled." else "No unique permitted launcher matched.")
                    } else {
                        require(visible() && SystemClock.elapsedRealtime() < expiry)
                        session.post("ready/$id")
                        require(visible() && SystemClock.elapsedRealtime() < expiry && LinkedPC.current() === session &&
                            host.resolveLauncher(name)?.component == app.component)
                        host.startActivity(Intent.makeMainActivity(app.component))
                        val ok = withTimeoutOrNull(4000) {
                            while (Cue.active?.rootInActiveWindow?.packageName?.toString() != app.component.packageName) delay(80)
                            true
                        } == true
                        session.post(if (ok) "verified/$id" else "unknown/$id")
                        controls(if (ok) "Verified $name." else "Could not verify the active package.")
                    }
                } catch (_: Exception) { controls("Launch expired, cancelled or unverified.") }
                finally { active = false }
            }
        }
        if (!valid || app == null) return respond(false)
        host.lifecycleScope.launch {
            delay(30000)
            if (reviewId == id) respond(false)
        }
        status.text = "PC request · Open " + app.title + "?\n" + app.component.packageName
        actions.addView(button("Open " + app.title) { respond(true) })
        actions.addView(button("Decline") { respond(false) })
    }
}
