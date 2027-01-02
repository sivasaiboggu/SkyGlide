package dev.glidecue

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.ContextThemeWrapper
import androidx.appcompat.widget.AppCompatImageButton
import android.widget.Toast
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference

internal fun verifiedDraft(expected: String, field: Node): Boolean =
    expected.isNotEmpty() && !field.isPassword && !field.isShowingHintText &&
        field.text?.toString() == expected

// A pause freezes only the remaining observation budget. It cannot grant
// a fresh timeout for a tap or cause a pending write to be repeated.
internal class StepPause {
    private var since: Long? = null
    private var budget = 15_000L
    val held get() = since != null
    fun hold(now: Long, deadline: Long): Boolean {
        if (held || budget <= 0 || now >= deadline) return false
        since = now
        return true
    }
    fun expired(now: Long) = since?.let { now - it >= budget } ?: false
    fun resume(now: Long, deadline: Long): Long? {
        val start = since ?: return null
        if (now < start || expired(now)) return null
        budget -= now - start
        since = null
        return deadline + (now - start)
    }
}

class Cue : AccessibilityService() {
    companion object {
        private var service = WeakReference<Cue>(null)
        val active: Cue? get() = service.get()
    }

    private val manager by lazy { getSystemService(WindowManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private var button: View? = null
    private var editor: Node? = null
    private var panelTicket: Long? = null

    internal fun panelVisible(id: Long, visible: Boolean) {
        if (visible && id == session) panelTicket = id
        if (!visible && panelTicket == id) panelTicket = null
        refreshVisibility()
    }

    internal fun showBubble(show: Boolean) {
        getSharedPreferences("appearance", MODE_PRIVATE).edit().putBoolean("bubble", show).apply()
        refreshVisibility()
    }

    private fun refreshVisibility() {
        val enabled = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("bubble", true)
        button?.visibility = if (enabled && panelTicket == null && !locked()) View.VISIBLE else View.GONE
    }
    internal fun currentPanel(id: Long) = id == session && active === this && !locked() &&
        SystemClock.elapsedRealtime() - started < 60_000

    private var highlight: View? = null
    private var session = java.security.SecureRandom().nextLong()
    private var started = 0L
    private var app = ""
    private var windowId = -1
    private var followingUntil = 0L
    private var watchingLabel = false
    private val updateHeadings = Runnable {
        val root = rootInActiveWindow
        if (!canFollow(root)) cancel()
        else if (root != null) perform(Command("headings"), root)
    }

    private fun canFollow(root: Node?): Boolean =
        followingUntil > SystemClock.elapsedRealtime() && active === this && !locked() &&
            root != null && root.windowId == windowId && root.packageName?.toString() == app &&
            root.findFocus(Node.FOCUS_INPUT)?.isPassword != true

    private fun watchControl(root: Node, label: String): Boolean {
        if (watchLabel("watch for $label")?.label != label || button?.isShown != true ||
            Regex("(?i)bank|wallet|payment|terminal|termux|password|authenticator").containsMatchIn(app)) return false
        followingUntil = SystemClock.elapsedRealtime() + 60_000
        if (!canFollow(root)) { followingUntil = 0; return false }
        watchingLabel = true
        markFollowing()
        val token = session
        var previous: Rect? = null
        fun scan() {
            if (token != session || !watchingLabel) return
            val current = rootInActiveWindow
            if (current == null || !canFollow(current) || button?.isShown != true) {
                cancel()
                return
            }
            // Count exact, visible names. A partial scan cannot prove uniqueness.
            val pending = java.util.ArrayDeque<Node>()
            pending.add(current)
            var available = 1200
            var match: Rect? = null
            while (pending.isNotEmpty()) {
                val node = pending.removeFirst()
                if (node.windowId != windowId || node.packageName?.toString() != app || node.isPassword) continue
                if (node.isVisibleToUser && node.isEnabled && !node.isEditable &&
                    listOf(node.text, node.contentDescription).any { it?.toString()?.trim().equals(label, true) }) {
                    if (match != null) {
                        cancel()
                        message("Several controls match. Choose a unique label.")
                        return
                    }
                    match = Rect().also(node::getBoundsInScreen)
                }
                if (node.childCount > available) {
                    cancel()
                    message("Too many controls. Try a smaller window.")
                    return
                }
                available -= node.childCount
                for (i in 0 until node.childCount) node.getChild(i)?.let { pending.add(it) }
            }
            if (match != null && !match.isEmpty && match == previous && canFollow(rootInActiveWindow)) {
                cancel()
                if (!showHighlight(match, "circle")) message("The target changed. Watch stopped.")
                return
            }
            previous = match
            handler.postDelayed({ scan() }, 600)
        }
        message("Watching this window. Tap the floating icon to stop.")
        handler.post { scan() }
        return true
    }

    private fun follow(root: Node): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 28) return false
        followingUntil = SystemClock.elapsedRealtime() + 60_000
        if (!canFollow(root) || !perform(Command("headings"), root)) {
            followingUntil = 0
            return false
        }
        markFollowing()
        val token = session
        handler.postDelayed({ if (token == session) cancel() }, 60_000)
        return true
    }

    private fun markFollowing() {
        button?.apply {
            contentDescription = if (watchingLabel) "Stop watching" else getString(R.string.stop_follow)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xff102034.toInt())
                setStroke((3 * resources.displayMetrics.density).toInt(), 0xff83f4d5.toInt())
            }
        }
    }
    private fun locked() = getSystemService(KeyguardManager::class.java).isDeviceLocked
    private fun message(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun layout(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    )

    private inner class CompanionButton(private val params: WindowManager.LayoutParams) : AppCompatImageButton(
        ContextThemeWrapper(this@Cue, androidx.appcompat.R.style.Theme_AppCompat)
    ) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var initialX = 0
        private var initialY = 0
        private var dragging = false
        private var dismissTarget: TextView? = null
        private fun clearTarget() {
            dismissTarget?.let { if (it.isAttachedToWindow) manager.removeView(it) }
            dismissTarget = null
        }
        override fun onDetachedFromWindow() {
            clearTarget()
            super.onDetachedFromWindow()
        }
        private fun overTarget(event: MotionEvent): Boolean {
            val target = dismissTarget ?: return false
            if (!target.isLaidOut) return false
            val p = IntArray(2)
            target.getLocationOnScreen(p)
            return event.rawX.toInt() in p[0]..p[0]+target.width && event.rawY.toInt() in p[1]..p[1]+target.height
        }


        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                dragging = false
                downX = event.rawX
                downY = event.rawY
                initialX = params.x
                initialY = params.y
            }
            val dx = event.rawX - downX
            val dy = event.rawY - downY
            if (event.actionMasked == MotionEvent.ACTION_MOVE && dx * dx + dy * dy > slop * slop && !dragging) {
                // Cancel the framework's tap and long-press timers as soon as the drag starts.
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
                dragging = true
                val dp = resources.displayMetrics.density
                val target = TextView(context).apply {
                    text = "×  Hide Glide"
                    gravity = Gravity.CENTER
                    setTextColor(0xffffffff.toInt())
                    background = GradientDrawable().apply { cornerRadius = 28*dp; setColor(0xff202c44.toInt()) }
                }
                val spec = this@Cue.layout((154*dp).toInt(),(56*dp).toInt()).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    y = (22*dp).toInt()
                    flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                }
                runCatching { manager.addView(target,spec) }.onSuccess { dismissTarget = target }
            }
            if (!dragging) return super.dispatchTouchEvent(event)
            val inside = overTarget(event)
            dismissTarget?.alpha = if (inside) 1f else .78f
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                clearTarget()
                dragging = false
                if (inside && event.actionMasked == MotionEvent.ACTION_UP) {
                    params.x = 0
                    params.y = 0
                    if (isAttachedToWindow) manager.updateViewLayout(this,params)
                    showBubble(false)
                    message("Glide hidden. Restore it in SkyGlide settings.")
                    return true
                }
            }
            if (event.actionMasked == MotionEvent.ACTION_UP && isAttachedToWindow) {
                val limit = (resources.displayMetrics.widthPixels - width).coerceAtLeast(0)
                params.x = if (params.x > limit / 2) limit else 0
                manager.updateViewLayout(this, params)
            }
            if (event.actionMasked == MotionEvent.ACTION_MOVE && isAttachedToWindow) {
                val screen = resources.displayMetrics
                val limit = ((screen.heightPixels - height) / 2).coerceAtLeast(0)
                val sign = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) 1 else -1
                params.x = (initialX + sign * dx.toInt()).coerceIn(0, (screen.widthPixels - width).coerceAtLeast(0))
                params.y = (initialY + dy.toInt()).coerceIn(-limit, limit)
                manager.updateViewLayout(this, params)
            }
            return true
        }
    }

    override fun onServiceConnected() {
        service = WeakReference(this)
        if (button != null) return
        val size = (56 * resources.displayMetrics.density).toInt()
        val placement = layout(size, size).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        button = CompanionButton(placement).apply {
            setPadding(0, 0, 0, 0)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setImageResource(R.drawable.icon)
            contentDescription = getString(R.string.review_voice)
            setBackgroundColor(0)
            setOnClickListener { if (stepPanel != null || stopVoice != null || followingUntil != 0L) cancel() else begin() }
            setOnLongClickListener {
                if (stepPanel != null || stopVoice != null || followingUntil != 0L) cancel()
                else begin(fromHold = true)
                true
            }
            manager.addView(this, placement)
        }
        refreshVisibility()
    }

    private var stopVoice: (() -> Unit)? = null
    private var voicePanel: View? = null

    // Only the transition from the approval activity can briefly have no target.
    internal fun voiceWindow(id: Long): Boolean? {
        if (id != session || active !== this || locked() || followingUntil != 0L ||
            (stopVoice == null && SystemClock.elapsedRealtime() - started > 60_000)) return false
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() == packageName) return null
        return root.windowId == windowId && root.packageName?.toString() == app &&
            root.findFocus(Node.FOCUS_INPUT)?.isPassword != true
    }

    internal fun attachVoice(id: Long, panel: View, stop: () -> Unit): Boolean {
        if (stopVoice != null || voiceWindow(id) != true) return false
        val params = layout(-2, -2).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (36 * resources.displayMetrics.density).toInt()
            flags = flags or WindowManager.LayoutParams.FLAG_SECURE
        }
        try { manager.addView(panel, params) } catch (_: RuntimeException) { return false }
        voicePanel = panel
        stopVoice = stop
        button?.contentDescription = "Stop listening"
        return true
    }

    internal fun detachVoice(id: Long) {
        if (id != session || stopVoice == null) return
        stopVoice = null
        voicePanel?.let { if (it.isAttachedToWindow) manager.removeView(it) }
        voicePanel = null
        clearSteps()
        button?.contentDescription = getString(R.string.review_voice)
        session++
        clearHighlight()
    }

    internal fun applyVoice(id: Long, action: Command): Boolean {
        if (stepPanel != null || !action.windowRoutine() ||
            stopVoice == null || voiceWindow(id) != true) return false
        val root = rootInActiveWindow ?: return false
        return root.windowId == windowId && root.packageName?.toString() == app &&
            root.findFocus(Node.FOCUS_INPUT)?.isPassword != true && perform(action, root)
    }

    // Only the currently attached overlay may redirect. begin() cancels
    // the old scope and advances the session before opening the composer.
    internal fun redirectGoogleTask(id: Long) {
        if (stopVoice == null || id != session) return
        if (voiceWindow(id) != true) { cancel();return }
        try { begin() }
        catch (_: RuntimeException) { message("Task stopped. Tap the bubble to start again.") }
    }

    private fun begin(fromHold: Boolean = false) {
        cancel()
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (locked() || pkg == packageName || root.findFocus(Node.FOCUS_INPUT)?.isPassword == true) {
            message("Choose an unlocked app without a focused password field.")
            return
        }
        editor = root.findFocus(Node.FOCUS_INPUT)?.takeIf {
            it.isEditable && it.isEnabled && !it.isPassword && it.isVisibleToUser &&
                it.windowId == root.windowId && it.packageName?.toString() == pkg && (it.isShowingHintText || it.text.isNullOrEmpty())
        }
        app = pkg
        windowId = root.windowId
        started = SystemClock.elapsedRealtime()
        startActivity(Intent(this, Request::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("session", session)
            putExtra("package", app)
            putExtra("fromHold", fromHold)
        })
    }

    private var stepPanel: View? = null
    private var lastScroll = 0L
    private var lastChange = 0L
    private var cursor: View? = null

    private fun removeCursor() {
        cursor?.let {
            it.animate().cancel()
            if (it.isAttachedToWindow) manager.removeView(it)
        }
        cursor = null
    }

    internal fun offlineGemini(id: Long) {
        handler.postDelayed({
            if (voiceWindow(id)==true && currentPanel(id)) {
                val root=rootInActiveWindow ?: return@postDelayed
                val bounds=Rect().also(root::getBoundsInScreen)
                val step=parseGeminiStep(offlineReply)
                if (!bounds.isEmpty) indicateAt(bounds.left+pixel(step.x,bounds.width()),bounds.top+pixel(step.y,bounds.height()))
            }
        },500)
    }

    internal fun indicateGemini(target: Node) = indicate(target)
    internal fun indicateAt(x: Int,y: Int) = indicateRect(Rect(x-1,y-1,x+1,y+1))
    private fun indicate(target: Node) = indicateRect(Rect().also(target::getBoundsInScreen))
    private fun indicateRect(bounds: Rect) {
        if (bounds.isEmpty || locked()) return
        removeCursor()
        val size = (34 * resources.displayMetrics.density).toInt()
        val icon = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.icon)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val params = layout(size, size).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_SECURE
            gravity = Gravity.TOP or Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR)
            x = bounds.centerX() - size / 2
            y = bounds.centerY() - size / 2
        }
        if (runCatching { manager.addView(icon, params) }.isFailure) return
        cursor = icon
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            icon.scaleX = .5f
            icon.scaleY = .5f
            icon.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
        }
        handler.postDelayed({ if (cursor === icon) removeCursor() }, 450)
    }

    private var voiceHold: ((Boolean) -> Unit)? = null

    internal fun holdVoiceSteps(id: Long, held: Boolean): Boolean {
        if (id != session || stopVoice == null) return false
        val hold = voiceHold ?: return false
        hold(held)
        return true
    }

    private fun clearSteps() {
        voiceHold = null
        stepPanel?.let { if (it.isAttachedToWindow) manager.removeView(it) }
        stepPanel = null
    }

    internal fun runSteps(destination: String?, commands: List<Command>, remaining: List<PhoneStage> = emptyList(), search: PhoneResult.Preview? = null, voiceId: Long? = null) {
        if (locked() || (commands.isEmpty() && destination == null) || commands.size > MAX_PHONE_STEPS ||
            commands.any { !it.planStep() } || remaining.size > 2) return
        if (search != null && (destination == null || destination != browserPackages[search.browser] ||
                commands.isNotEmpty() || remaining.isNotEmpty() || siteIntent(search) == null)) return
        if (commands.any { it.field == "note body" } &&
            (destination == null || destination !in notesPackages || remaining.isNotEmpty() || commands.size != 1)) return
        if (voiceId == null) cancel() else {
            if (destination != null || remaining.isNotEmpty() || search != null ||
                stopVoice == null || voiceWindow(voiceId) != true || commands.size !in 1..6 ||
                commands.any { !it.liveStep() } ||
                !getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("direct", true)) return
            clearSteps()
        }
        val token = session
        val expected = destination ?: app
        val fastest = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("fastestSteps", false)
        val panel = TextView(this).apply {
            val density = resources.displayMetrics.density
            setTextColor(0xffedf7ff.toInt())
            textSize = 15f
            minimumHeight = (48 * density).toInt()
            setPadding((18*density).toInt(), (10*density).toInt(), (18*density).toInt(), (10*density).toInt())
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xff193c68.toInt(), 0xff10192e.toInt(), 0xff13344a.toInt())).apply {
                cornerRadius = 30 * density
                setStroke(density.toInt().coerceAtLeast(1), 0xff72ccff.toInt())
            }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            text = "SkyGlide  ·  Stop"
            filterTouchesWhenObscured = true
            setOnClickListener { cancel() }
        }
        val pause = StepPause()
        val toggle = TextView(this).apply {
            text = "Pause"
            textSize = 14f
            gravity = Gravity.CENTER
            minWidth = (78 * resources.displayMetrics.density).toInt()
            minHeight = panel.minimumHeight
            setTextColor(0xffa1ebff.toInt())
            filterTouchesWhenObscured = true
            visibility = View.GONE
        }
        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            val surface = panel.background
            panel.background = null
            background = surface
            addView(toggle)
            addView(panel, LinearLayout.LayoutParams(-2, -2, 1f))
        }
        try {
            manager.addView(controls, layout(-2, -2).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                flags = flags or WindowManager.LayoutParams.FLAG_SECURE
            })
        } catch (_: RuntimeException) { message("Could not show Stop. Task cancelled."); return }
        stepPanel = controls
        var bound = destination == null
        var index = 0
        var deadline = SystemClock.elapsedRealtime() + if (search == null && commands.firstOrNull()?.verb != "await") 5000L else 8000L
        var stableTarget: Node? = null
        var confirmedDocument: Node? = null
        var sentAt = -1L
        var awaitingTap = false
        var written: Node? = null
        var verified = 0
        var scrolls = 0
        fun stop(reason: String) { cancel(); message(reason) }
        toggle.setOnClickListener {
            if (token != session || stepPanel !== controls) return@setOnClickListener
            val now = SystemClock.elapsedRealtime()
            val root = rootInActiveWindow
            if (locked() || !bound || root == null || root.windowId != windowId ||
                root.packageName?.toString() != expected || root.findFocus(Node.FOCUS_INPUT)?.isPassword == true)
                return@setOnClickListener stop("Window or field changed. Stopped.")
            if (pause.held) {
                deadline = pause.resume(now, deadline) ?: return@setOnClickListener stop("Pause expired.")
                toggle.text = "Pause"
                panel.text = "Continuing  ·  Stop"
            } else if (pause.hold(now, deadline)) {
                toggle.text = "Resume"
                panel.text = "Paused  ·  Stop"
                confirmedDocument = null
                stableTarget = null
            }
        }
        if (voiceId != null) voiceHold = { held ->
            if (pause.held != held) toggle.performClick()
        }
        fun completeStage() {
            val stage = remaining.firstOrNull()
            if (stage == null) {
                clearSteps()
                message(when (commands.lastOrNull()?.verb) {
                    null -> "App opened."
                    "tap" -> "Tap sent. Screen change detected."
                    "fill" -> if (verified > 1) "Verified $verified fields. Nothing submitted." else "Verified the draft. Nothing submitted."
                    else -> "Scroll detected."
                })
                return
            }
            val next = stage.launcher ?: return stop("Missing destination.")
            val target = next.component.packageName
            val root = rootInActiveWindow
            if (locked() || token != session || active !== this || root == null ||
                root.windowId != windowId || root.packageName?.toString() != expected ||
                root.findFocus(Node.FOCUS_INPUT)?.isPassword == true ||
                !matchesHandoff(next.title, target) || stage.actions.any { !it.planStep() })
                return stop("App or field changed. Stopped.")
            try {
                if (next !in launchers()) return stop("App changed. Stopped.")
                startActivity(Intent.makeMainActivity(next.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: RuntimeException) {
                return stop("Android could not open the next app.")
            }
            runSteps(target, stage.actions, remaining.drop(1))
        }
        fun advance() {
            if (stepPanel !== controls || token != session || active !== this) return
            if (locked()) return cancel()
            val now = SystemClock.elapsedRealtime()
            val root = rootInActiveWindow
            val pkg = root?.packageName?.toString()
            if (pause.held) {
                if (pause.expired(now)) return stop("Pause expired. Task stopped.")
                if (root == null || pkg != expected || root.windowId != windowId ||
                    root.findFocus(Node.FOCUS_INPUT)?.isPassword == true)
                    return stop("Window or field changed. Stopped.")
                handler.postDelayed({ advance() }, 100)
                return
            }
            if (search != null && now >= deadline)
                return stop(if (sentAt >= 0) "Scroll not confirmed. Check the page." else "Search address not verified. Check the browser tab.")
            if (now >= deadline) return stop(if (written != null) "Check the field. Draft not verified." else if (sentAt >= 0) "No screen change detected. Stopped." else "App or control not ready.")
            if (root == null || pkg != expected) {
                if (bound && (index > 0 || (pkg != null && pkg != packageName))) return stop("Window changed. Stopped.")
                handler.postDelayed({ advance() }, 90)
                return
            }
            if (!bound) { app = expected; windowId = root.windowId; bound = true }
            if (root.windowId != windowId || root.findFocus(Node.FOCUS_INPUT)?.isPassword == true)
                return stop("Window or field changed. Stopped.")
            if (voiceId != null || commands.size > 1 || remaining.isNotEmpty() || search != null)
                toggle.visibility = View.VISIBLE
            if (search != null) {
                panel.text = "Checking search  ·  Stop"
                if (sentAt >= 0) {
                    if (lastScroll >= sentAt) return stop("Search address verified. Scroll detected.")
                    handler.postDelayed({ advance() }, 90)
                    return
                }
                val document = searchDocument(root, expected, search)
                if (document == null || document != confirmedDocument) {
                    confirmedDocument = document
                    handler.postDelayed({ advance() }, 220)
                    return
                }
                if (!search.scrollAfterSearch) return stop("Verified the search address in " + search.browser + ".")
                if (!document.refresh() || !document.isVisibleToUser || document.isPassword ||
                    document.windowId != windowId || !document.isScrollable ||
                    document.actionList.none { it.id == Node.ACTION_SCROLL_FORWARD } ||
                    rootInActiveWindow != root || locked() || token != session ||
                    searchDocument(root, expected, search) != document)
                    return stop("No verified scrollable results page. Check the browser.")
                lastScroll = 0L
                sentAt = SystemClock.uptimeMillis()
                if (!document.performAction(Node.ACTION_SCROLL_FORWARD)) return stop("The browser declined scrolling.")
                deadline = now + 2200
                handler.postDelayed({ advance() }, 90)
                return
            }
            if (commands.isEmpty()) return completeStage()
            val field = written
            if (field != null) {
                if (!field.refresh() || !validEdit(field)) return stop("Field changed. Check the draft.")
                if (verifiedDraft(commands[index].label, field)) {
                    written = null
                    verified++
                    index++
                    if (index == commands.size) return completeStage()
                    deadline = now + 2500
                }
                handler.postDelayed({ advance() }, if (fastest) 60L else 120L)
                return
            }
            if (sentAt >= 0) {
                val eventTime = if (awaitingTap) lastChange else lastScroll
                if (eventTime < sentAt) { handler.postDelayed({ advance() }, 80); return }
                sentAt = -1
                awaitingTap = false
                if (index == commands.size) return completeStage()
            }
            val pending = commands[index]
            val action = if (pending.verb == "await") Command("tap", pending.label) else pending
            if (action.verb == "fill") {
                val drafts = commands.drop(index)
                if (remaining.isNotEmpty() || drafts.any { it.verb != "fill" || !it.planStep() })
                    return stop("Finish navigation before entering a draft.")
                val names = drafts.map { it.field }
                if (names.distinct().size != names.size) return stop("Duplicate field. Stopped.")
                val target = namedEditors(root, names)?.get(action.field)
                if (target == null) {
                    panel.text = "Looking for " + action.field + "  ·  Stop"
                    handler.postDelayed({ advance() }, 180)
                    return
                }
                if (!target.refresh() || !validEdit(target) || !editNamed(target, action.field) ||
                    (!target.text.isNullOrEmpty() && !target.isShowingHintText) || locked() ||
                    rootInActiveWindow?.windowId != windowId) return stop("Choose an empty, non-private field.")
                indicate(target)
                written = target
                if (!target.performAction(Node.ACTION_SET_TEXT, android.os.Bundle().apply {
                        putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, action.label)
                    })) return stop("Could not insert the draft. Check the field.")
                panel.text = "Checking " + action.field + "  ·  Stop"
                deadline = now + 2200
                handler.postDelayed({ advance() }, 100)
                return
            }
            if (action.verb == "seekDown" || action.verb == "seekUp") {
                panel.text = "Looking for a label  ·  $scrolls/6   ■ Stop"
                if (perform(Command("find", action.label), root)) {
                    clearSteps()
                    message("Marked the label. Nothing tapped.")
                    return
                }
                if (scrolls >= 6) return stop("No unique match after six scrolls.")
                lastScroll = 0L
                sentAt = SystemClock.uptimeMillis()
                val direction = if (action.verb == "seekDown") "down" else "up"
                if (!perform(Command(direction), root)) return stop("No available scroll area. Stopped.")
                scrolls++
                deadline = now + 2200
                handler.postDelayed({ advance() }, if (fastest) 250L else 380L)
                return
            }
            val stepName = when (action.verb) {
                "tap" -> "Tap"
                "up" -> "Scroll up"
                "down" -> "Scroll down"
                "fill" -> "Draft"
                else -> "SkyGlide"
            }
            panel.text = "$stepName  ·  ${index + 1}/${commands.size}   ■ Stop"
            val dispatched = SystemClock.uptimeMillis()
            val scrolling = action.verb in setOf("down", "up")
            if (scrolling) lastScroll = 0L
            if (action.verb == "tap") lastChange = 0L
            var attempted = false
            var observed = false
            val ready: (Node) -> Boolean = { node ->
                observed = true
                if (pending.verb != "await") true else {
                    val previous = stableTarget
                    stableTarget = node
                    previous != null && previous == node && previous.refresh() && previous.isVisibleToUser
                }
            }
            if (!perform(action, root, ready) { attempted = true }) {
                if (!observed) stableTarget = null
                if (pending.verb == "await") panel.text = "Waiting for ${pending.label}  ·  Stop"
                // A slow page may need new observations. Never dispatch a second time.
                if (attempted || action.verb !in setOf("find", "circle", "underline", "tap", "up", "down"))
                    return stop("Could not confirm action. Check the app.")
                handler.postDelayed({ advance() }, 180)
                return
            }
            if (++index == commands.size && !scrolling && action.verb != "tap") {
                clearSteps()
                reviewedActionFeedback(action.verb, true)?.let(::message)
                return
            }
            deadline = now + 2200
            awaitingTap = action.verb == "tap"
            if (scrolling || awaitingTap) sentAt = dispatched
            // Only advance when a matching accessibility event is observed.
            handler.postDelayed({ advance() }, if (sentAt >= 0) 80L else if (fastest) 140L else 350L)
        }
        handler.post { advance() }
    }

    fun allow(id: Long, command: Command, keepSession: Boolean = false) {
        if (stopVoice != null || id != session || locked() || SystemClock.elapsedRealtime() - started > 60_000) {
            message("Review expired. Tap your companion again.")
            return
        }
        val token = if (keepSession && command.windowRoutine()) session else ++session
        val deadline = SystemClock.elapsedRealtime() + 1500
        fun resume() {
            if (token != session || active !== this || locked()) return
            val root = rootInActiveWindow
            if (SystemClock.elapsedRealtime() >= deadline) {
                message("Could not return to the original window.")
            } else if (root == null || root.packageName?.toString() == packageName) {
                handler.postDelayed({ resume() }, 80)
            } else if (root.packageName?.toString() != app || root.windowId != windowId ||
                    root.findFocus(Node.FOCUS_INPUT)?.isPassword == true) {
                message("The app or focused field changed. Action cancelled.")
            } else {
                val applied = perform(command, root)
                if (applied && command.verb == "type") {
                    verifyInsertion(token, command.label)
                } else reviewedActionFeedback(command.verb, applied)?.let(::message)
            }
        }
        handler.postDelayed({ resume() }, 150)
    }

    // Read only the original, previously empty foreground editor. A slow
    // editor may update asynchronously. Check again without writing twice.
    private fun verifyInsertion(token: Long, expected: String) {
        val original = editor ?: return message("Could not verify the draft. Check the field.")
        val deadline = SystemClock.elapsedRealtime() + 1500L
        fun checkDraft() {
            if (token != session || active !== this || locked()) return
            val root = rootInActiveWindow
            if (root == null || root.windowId != windowId || root.packageName?.toString() != app ||
                root.findFocus(Node.FOCUS_INPUT) != original || !original.refresh() || !validEdit(original)) {
                message("Focus changed. Check the draft before trying again.")
                return
            }
            if (verifiedDraft(expected, original)) {
                message("Verified the draft. Nothing submitted.")
                return
            }
            if (SystemClock.elapsedRealtime() >= deadline) {
                message("Draft not verified. Check the field before retrying.")
                return
            }
            handler.postDelayed({ checkDraft() }, 90L)
        }
        handler.postDelayed({ checkDraft() }, 80L)
    }

    private fun validEdit(node: Node) = DraftEditors(app, windowId).validEdit(node)
    private fun editNamed(node: Node, name: String) = DraftEditors(app, windowId).editNamed(node, name)
    private fun namedEditors(root: Node, names: List<String>) = DraftEditors(app, windowId).namedEditors(root, names)

    private fun perform(command: Command, root: Node, ready: (Node) -> Boolean = { true }, beforeInput: () -> Unit = {}): Boolean {
        voiceStopReason(command.label)?.let { message(it); return false }
        if (command.verb == "tap" && !safeToInvoke(command.label)) {
            message("Complete this sensitive step yourself in the app.")
            return false
        }
        if (command.verb == "type") {
            val target = root.findFocus(Node.FOCUS_INPUT) ?: return false
            if (editor != target || !target.refresh() || !target.isFocused || !target.isEditable ||
                !validEdit(target) || (!target.isShowingHintText && !target.text.isNullOrEmpty()) ||
                target.windowId != windowId || target.packageName?.toString() != app ||
                rootInActiveWindow?.windowId != windowId || locked()) return false
            return target.performAction(Node.ACTION_SET_TEXT, android.os.Bundle().apply {
                putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, command.label)
            })
        }
        if (command.verb == "swipe") {
            // Only the foreground review panel may issue one directional swipe.
            val bounds = Rect().also(root::getBoundsInScreen)
            val target = rootInActiveWindow ?: return false
            if (target.packageName?.toString() != app || target.windowId != windowId ||
                target.findFocus(Node.FOCUS_INPUT)?.isPassword == true || locked() ||
                bounds.width() < 160 || bounds.height() < 200 ||
                command.label !in setOf("left", "right", "up", "down")) return false
            val dx = when (command.label) { "left" -> -1; "right" -> 1; else -> 0 } * bounds.width() * .21f
            val dy = when (command.label) { "up" -> -1; "down" -> 1; else -> 0 } * bounds.height() * .18f
            val stroke = android.graphics.Path().apply {
                moveTo(bounds.centerX() - dx, bounds.centerY() - dy)
                lineTo(bounds.centerX() + dx, bounds.centerY() + dy)
            }
            val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(
                android.accessibilityservice.GestureDescription.StrokeDescription(stroke, 0, 250)).build()
            return dispatchGesture(gesture, null, handler)
        }
        if (command.verb == "watchLabel") return watchControl(root, command.label)
        if (command.verb == "follow") return follow(root)
        when (command.verb) {
            "home" -> return performGlobalAction(GLOBAL_ACTION_HOME)
            "back" -> return performGlobalAction(GLOBAL_ACTION_BACK)
            "recent" -> return performGlobalAction(GLOBAL_ACTION_RECENTS)
            "notifications" -> return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        }
        if (command.verb == "note") return showNotes(command.label.split(';'))
        if (command.browserControl()) {
            fun resolve(tree: Node) = uniqueToolbarRow(tree, app, windowId) { row, names ->
                toolbarTarget(app, command.label, row.viewIdResourceName, names)
            }
            val original = resolve(root) ?: return false
            val current = rootInActiveWindow ?: return false
            if (current != root || locked()) return false
            val fresh = resolve(current) ?: return false
            if (original != fresh || !fresh.refresh() || !toolbarTarget(app, command.label,
                    fresh.viewIdResourceName, toolbarRowNames(fresh, current, app, windowId)) ||
                locked() || rootInActiveWindow != current) return false
            indicate(fresh)
            beforeInput()
            return fresh.performAction(Node.ACTION_CLICK)
        }
        val headings = linkedSetOf<String>()
        val scrolling = command.verb == "down" || command.verb == "up"
        var budget = 2000
        val matches = mutableListOf<Node>()
        fun visit(node: Node, depth: Int) {
            if (--budget < 0 || depth > 32) { budget = -1; return }
            if (node.isPassword || node.packageName?.toString() != app) return
            if (node.isVisibleToUser && node.isEnabled) {
                if (command.verb == "headings") {
                    if (android.os.Build.VERSION.SDK_INT >= 28 && node.isHeading && !node.isEditable) {
                        val text = node.text?.toString()?.trim().orEmpty()
                        if (text.isNotEmpty() && text.length <= 120 && draftFrame(text) != null) headings.add(text)
                    }
                } else if (if (scrolling) node.isScrollable && node.actionList.any {
                    it.id == (if (command.verb == "down") Node.ACTION_SCROLL_FORWARD else Node.ACTION_SCROLL_BACKWARD)
                } else
                    listOf(node.text, node.contentDescription).any { sameControl(command.label, it?.toString().orEmpty()) }
                ) matches.add(node)
            }
            for (i in 0 until node.childCount) {
                if (headings.size == 3) return
                if (budget <= 0 || (!scrolling && matches.size > 1) || i > 2000) { budget = -1; return }
                val child = node.getChild(i) ?: continue
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        if (command.verb == "headings") {
            return budget > 0 && showNotes(headings.toList(), true)
        }
        // Ignore small horizontal carousels when the main page can scroll.
        val chosen = if (scrolling && matches.size > 1) {
            val ranked = matches.map {
                val r = Rect().also(it::getBoundsInScreen)
                it to (r.width().toLong() * r.height())
            }.sortedByDescending { it.second }
            ranked.first().takeIf { it.second > 2L * ranked[1].second }?.first
        } else matches.singleOrNull()
        var target = chosen ?: return false
        if (budget <= 0 || locked() || !target.refresh() || target.isPassword) return false
        if (target.packageName?.toString() != app || target.windowId != windowId ||
            !target.isVisibleToUser || !target.isEnabled) return false
        if (!scrolling && listOf(target.text, target.contentDescription).none {
            sameControl(command.label, it?.toString().orEmpty())
        }) return false
        if (command.verb in setOf("find","circle","underline")) {
            val bounds = Rect().also(target::getBoundsInScreen)
            if (bounds.isEmpty) return false
            return showHighlight(bounds, command.verb)
        }
        if (!scrolling) {
            if (!ready(target)) return false
            var parents = 3
            while (!target.isClickable && parents-- > 0) {
                target = target.parent ?: return false
                if (listOf(target.text, target.contentDescription).any {
                        !safeToInvoke(it?.toString().orEmpty()) || it?.toString()?.matches(Regex("(?i).*(send|post|submit|share|publish|discard|overwrite).*")) == true
                    }) return false
                if (target.isPassword || target.windowId != windowId || target.packageName?.toString() != app) return false
            }
            if (!target.isClickable) return false
            // A benign visible name cannot hide a different destructive description.
            if (command.canNavigate() && listOf(target.text, target.contentDescription).any {
                    val other = it?.toString().orEmpty()
                    !safeToInvoke(other) || Regex("""(?i)\b(send|post|submit|share|publish|discard|overwrite|reset|sign out|remove)\b""").containsMatchIn(other)
                }) return false
        }
        if (!target.isEnabled || target.isPassword || !target.isVisibleToUser ||
            target.windowId != windowId || target.packageName?.toString() != app ||
            rootInActiveWindow?.windowId != windowId || locked()) return false
        indicate(target)
        beforeInput()
        return target.performAction(when (command.verb) {
            "down" -> Node.ACTION_SCROLL_FORWARD
            "up" -> Node.ACTION_SCROLL_BACKWARD
            "tap" -> Node.ACTION_CLICK
            else -> return false
        })
    }

    // Permission is scoped to the original app, window, session and one frame.
    @androidx.annotation.RequiresApi(30)
    internal fun readOnce(id: Long) {
        val deadline = SystemClock.elapsedRealtime() + 2200
        fun validTarget() = currentPanel(id) && voiceWindow(id) == true &&
            !Regex("(?i)bank|wallet|paytm|password|authenticator|keyguard|permissioncontroller").containsMatchIn(app)
        fun capture() {
            if (!currentPanel(id)) return
            if (voiceWindow(id) == null && SystemClock.elapsedRealtime() < deadline) {
                handler.postDelayed({ capture() }, 100)
                return
            }
            if (!validTarget()) { message("Window unavailable. Nothing read."); return }
            val callback = object : TakeScreenshotCallback {
                override fun onFailure(code: Int) {
                    if (currentPanel(id)) message("Screen unavailable. Try Show headings.")
                }
                override fun onSuccess(result: ScreenshotResult) {
                    val buffer = result.hardwareBuffer
                    val image = try {
                        if (!validTarget()) return
                        android.graphics.Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            ?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    } catch (_: RuntimeException) { null }
                    finally { buffer.close() }
                    if (image == null) { onFailure(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR); return }
                    val reader = com.google.mlkit.vision.text.TextRecognition.getClient(
                        com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
                    try {
                        reader.process(com.google.mlkit.vision.common.InputImage.fromBitmap(image, 0))
                            .addOnCompleteListener { task ->
                                try {
                                    if (validTarget()) {
                                        val text = if (task.isSuccessful) task.result.text else ""
                                        if (text.isBlank()) message("No text found. Try Show headings.")
                                        else if (privateText(text)) message("Private text detected. Reading stopped.")
                                        else showReading(text.take(3500))
                                    }
                                } finally { reader.close(); image.recycle() }
                            }
                    } catch (_: RuntimeException) {
                        reader.close()
                        image.recycle()
                        onFailure(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR)
                    }
                }
            }
            try {
                if (android.os.Build.VERSION.SDK_INT >= 34) takeScreenshotOfWindow(windowId, mainExecutor, callback)
                else takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, callback)
            } catch (_: RuntimeException) { callback.onFailure(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR) }
        }
        handler.postDelayed({ capture() }, 400)
    }

    private fun showReading(value: String) {
        val density = resources.displayMetrics.density
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff17273e.toInt())
            setPadding(24, 18, 24, 18)
        }
        content.addView(android.widget.Button(this).apply {
            text = "Close screen text"
            setOnClickListener { clearHighlight() }
        })
        content.addView(android.widget.ScrollView(this).apply {
            addView(TextView(this@Cue).apply {
                setTextColor(android.graphics.Color.WHITE)
                textSize = 17f
                text = value
                setPadding(12, 12, 12, 12)
            })
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        display(content, layout(minOf(resources.displayMetrics.widthPixels - 36, (390*density).toInt()),
            resources.displayMetrics.heightPixels / 2).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_SECURE
            gravity = Gravity.CENTER
        }, 30000)
    }

    private fun showNotes(lines: List<String>, headings: Boolean = false): Boolean {
        if (lines.isEmpty() || locked()) return false
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        lines.forEachIndexed { index, line ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(14))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(0xfff9fcff.toInt())
                    setStroke(dp(1), 0xffbad2ed.toInt())
                }
            }
            card.addView(TextView(this).apply {
                setTextColor(0xff205fb0.toInt())
                textSize = 11f
                text = getString(if (headings) R.string.heading_tag else R.string.note_tag, index + 1, lines.size)
            })
            card.addView(TextView(this).apply {
                setTextColor(0xff122236.toInt())
                textSize = 17f
                maxLines = 5
                ellipsize = android.text.TextUtils.TruncateAt.END
                text = line
            })
            container.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        val width = minOf(dp(318), resources.displayMetrics.widthPixels - dp(32))
        if (width <= 0) return false
        val params = layout(width, -2).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(14)
            y = dp(24)
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_SECURE
        }
        return display(container, params, 20_000)
    }

    private fun display(view: View, params: WindowManager.LayoutParams, duration: Long): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.windowId != windowId || root.packageName?.toString() != app ||
            locked() || root.findFocus(Node.FOCUS_INPUT)?.isPassword == true) return false
        clearHighlight()
        try {
            manager.addView(view, params)
        } catch (_: WindowManager.BadTokenException) {
            return false
        }
        highlight = view
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            view.alpha = 0f
            view.translationY = -8 * resources.displayMetrics.density
            view.animate().alpha(1f).translationY(0f).setDuration(175).start()
        }
        handler.postDelayed({ if (highlight === view) clearHighlight() }, duration)
        return true
    }

    private fun showHighlight(bounds: Rect, style: String): Boolean {
        if (style == "underline") bounds.top = bounds.bottom - minOf(bounds.height(), 7)
        val ring = View(this).apply {
            background = GradientDrawable().apply {
                if (style == "circle") shape = GradientDrawable.OVAL
                setStroke(6, 0xff257bff.toInt())
                cornerRadius = 22f
                setColor(if (style == "underline") 0xff257bff.toInt() else 0x2459ecc7)
            }
        }
        return display(ring, layout(bounds.width(), bounds.height()).apply {
            // Accessibility screen bounds use physical coordinates in every locale.
            gravity = Gravity.TOP or Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR)
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            x = bounds.left
            y = bounds.top
        }, 4000)
    }
    private fun clearHighlight() {
        highlight?.let {
            it.animate().cancel()
            if (it.isAttachedToWindow) manager.removeView(it)
        }
        highlight = null
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Ignore content churn outside active navigation. No event text is read.
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (stepPanel != null && event.windowId == windowId && event.packageName?.toString() == app)
                lastChange = event.eventTime
            return
        }
        refreshVisibility()
        if (stepPanel != null && event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.windowId == windowId && event.packageName?.toString() == app) lastChange = event.eventTime
        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED && event.windowId == windowId &&
            event.packageName?.toString() == app) lastScroll = event.eventTime
        if (stopVoice != null && voiceWindow(session) != true) { cancel(); return }
        if (followingUntil != 0L) {
            if (!canFollow(rootInActiveWindow)) {
                cancel()
            } else if (!watchingLabel && event?.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
                    event.windowId == windowId && event.packageName?.toString() == app) {
                clearHighlight()
                handler.removeCallbacks(updateHeadings)
                handler.postDelayed(updateHeadings, 250)
            }
            return
        }
        if (highlight != null) {
            val root = rootInActiveWindow
            if (root == null || root.windowId != windowId || root.packageName?.toString() != app ||
                event?.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
                root.findFocus(Node.FOCUS_INPUT)?.isPassword == true) clearHighlight()
        }
        if (locked()) cancel()
    }
    private fun cancel() {
        clearSteps()
        removeCursor()
        editor = null
        stopVoice?.invoke()
        if (followingUntil != 0L) {
            watchingLabel = false
            followingUntil = 0
            button?.setBackgroundColor(0)
            button?.contentDescription = getString(R.string.review_voice)
        }
        session++
        handler.removeCallbacksAndMessages(null)
        clearHighlight()
    }
    override fun onInterrupt() = cancel()
    override fun onDestroy() {
        cancel()
        if (active === this) service.clear()
        button?.let { manager.removeView(it) }
        button = null
        super.onDestroy()
    }
}

internal class DraftEditors(private val app: String, private val windowId: Int) {
    fun validEdit(node: Node) = node.windowId == windowId && node.packageName?.toString() == app &&
        !node.isPassword && node.isEnabled && node.isVisibleToUser && node.isEditable &&
        node.actionList.any { it.id == Node.ACTION_SET_TEXT }

    fun editNamed(node: Node, name: String): Boolean {
        if (app in browserPackages.values) {
            // A browser toolbar can expose the same Search hint as the page.
            // Only the document may receive an automatic named draft.
            var ancestor = node.parent
            var depth = 0
            while (ancestor != null && depth++ < 32) {
                if (ancestor.windowId != windowId || ancestor.packageName?.toString() != app || ancestor.isPassword)
                    return false
                if (ancestor.isWebContent()) break
                ancestor = ancestor.parent
            }
            if (ancestor == null || depth > 32 || !ancestor.isWebContent()) return false
        }
        val labels = listOfNotNull(node.hintText, node.contentDescription, node.labeledBy?.takeUnless { it.isPassword }?.text)
            .map { it.toString().trim() }.filter { it.isNotBlank() }
        if (name == "note body") return app in notesPackages && noteBodyLabel(labels)
        return labels.any { sameControl(name, it) } &&
            labels.none { privateText(it) || !safeToInvoke(it) || Regex("""(?i)\b(send|submit|otp|cvv|card|login|code)\b""").containsMatchIn(it) }
    }

    // Search just this app. A truncated tree cannot prove uniqueness.
    fun namedEditors(root: Node, names: List<String>): Map<String, Node>? {
        if (root.windowId != windowId || root.packageName?.toString() != app) return null
        if (Regex("""(?i)bank|wallet|payment|terminal|termux|password|authenticator""").containsMatchIn(app)) return null
        val queue = java.util.ArrayDeque<Node>()
        queue.add(root)
        var budget = 2000
        val matches = mutableMapOf<String, Node>()
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.packageName?.toString() != app || node.isPassword) continue
            if (validEdit(node)) {
                val keys = names.filter { editNamed(node, it) }
                if (keys.size > 1) return null
                val key = keys.singleOrNull()
                if (key != null) {
                    if (key in matches || (!node.isShowingHintText && !node.text.isNullOrEmpty())) return null
                    matches[key] = node
                }
            }
            for (i in 0 until node.childCount) {
                if (--budget <= 0) return null
                queue.add(node.getChild(i) ?: return null)
            }
        }
        return matches.takeIf { it.size == names.size }
    }
}
