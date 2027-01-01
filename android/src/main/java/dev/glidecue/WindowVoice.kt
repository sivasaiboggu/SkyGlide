package dev.glidecue

import android.app.*
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

// Launched only from a visible review activity after the microphone grant.
// The accessibility service owns the window identity and all rendering.
class WindowVoice : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val context = Natural()
    private val recovery = SpeechRecovery()
    private var listener: SpeechRecognizer? = null
    private var cue: Cue? = null
    private var ticket = 0L
    private var deadline = 0L
    private var stopped = false
    private var muted = false
    private var focusLost = false
    private var focusRequest: AudioFocusRequest? = null
    private fun requestSpeechFocus(): Boolean {
        val manager = getSystemService(AudioManager::class.java) ?: return false
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener({ change ->
                if (!stopped) {
                    focusLost = change != AudioManager.AUDIOFOCUS_GAIN
                    if (focusLost) {
                        release()
                        meter.reset()
                        caption.text = "Audio paused"
                        if (change == AudioManager.AUDIOFOCUS_LOSS) end()
                    } else if (!muted) schedule(250)
                }
            }, handler).build()
        focusRequest = request
        return manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }
    private var misses = 0
    private var continuous = false
    private val standby = VoiceStandby()
    private var inputs: InputRoutes? = null
    private val restart = Runnable { listen() }
    private fun schedule(delay: Long) {
        handler.removeCallbacks(restart)
        if (!stopped) handler.postDelayed(restart, delay)
    }
    private fun watchInputs() {
        val manager = getSystemService(android.media.AudioManager::class.java) ?: return
        inputs = InputRoutes(manager, handler) {
            if (muted || focusLost) return@InputRoutes
            if (valid()) {
                release()
                meter.reset()
                misses = 0
                recovery.progress()
                context.remember(null, now())
                caption.text = "Input changed · reconnecting…"
                schedule(450L)
            } else end()
        }.also { it.start() }
    }
    private val watchdog = Runnable {
        if (!valid() || !continuous) end() else reconnect()
    }
    private fun reconnect() {
        release()
        meter.reset()
        caption.text = "Reconnecting to speech…"
        schedule(recovery.retryDelay() ?: 6000L)
    }
    private fun arm(timeout: Long) {
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, timeout)
    }
    private lateinit var languages: SpeechLanguages
    private lateinit var route: GuideSpeech
    private lateinit var meter: SpeechMeter
    private lateinit var caption: TextView
    private lateinit var panel: LinearLayout

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != "listen" || cue != null || stopped) {
            end()
            return START_NOT_STICKY
        }
        try {
            languages = SpeechLanguages(getSharedPreferences("appearance", MODE_PRIVATE)
                .getString("language", "").orEmpty())
            route = GuideSpeech.entries.firstOrNull { it.name == intent.getStringExtra("route") }
                ?: error("Missing voice permission")
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("guide", "Voice guide", NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this, 0, Intent(this, WindowVoice::class.java).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startForeground(73, Notification.Builder(this, "guide")
                .setSmallIcon(R.drawable.icon).setContentTitle("SkyGlide is listening")
                .setContentText("${route.description} · tap to stop").setContentIntent(stop)
                .setOngoing(true).build())
            ticket = intent.getLongExtra("session", -1)
            continuous = route == GuideSpeech.CONTINUOUS || intent.getBooleanExtra("continue", false)
            deadline = if (continuous) Long.MAX_VALUE else now() + route.duration
            if (!continuous) handler.postDelayed({ end() }, route.duration)
            cue = Cue.active
            if (cue == null || !route.available(this)) {
                end()
                return START_NOT_STICKY
            }
            panel = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = android.graphics.drawable.GradientDrawable().apply {
                    orientation = android.graphics.drawable.GradientDrawable.Orientation.TL_BR
                    colors = intArrayOf(0xff182f57.toInt(), 0xff10192e.toInt(), 0xff103248.toInt())
                    setStroke(dp(1), 0xff69bcfa.toInt())
                    cornerRadius = dp(24).toFloat()
                }
                setPadding(dp(16), dp(10), dp(16), dp(10))
                setOnClickListener { end() }
                contentDescription = "Stop SkyGlide voice guide"
                filterTouchesWhenObscured = true
            }
            meter = SpeechMeter(this)
            caption = TextView(this).apply {
                setTextColor(0xffecfffa.toInt())
                maxLines = 2
                textSize = 14f
                setPadding(dp(10), 0, 0, 0)
                text = "${route.description} · tap to stop"
            }
            panel.addView(android.widget.ImageView(this).apply { setImageResource(R.drawable.icon) }, dp(30), dp(30))
            panel.addView(meter, dp(36), dp(26))
            panel.addView(TextView(this).apply {
                setTextColor(0xffa2e4fc.toInt())
                text = "Mute"
                gravity = Gravity.CENTER
                minHeight = dp(48)
                minWidth = dp(54)
                filterTouchesWhenObscured = true
                setOnClickListener {
                    muted = !muted
                    text = if (muted) "Resume" else "Mute"
                    release()
                    meter.reset()
                    this@WindowVoice.context.remember(null, now())
                    caption.text = if (muted) "Muted" else "Resuming…"
                    if (!muted && !focusLost) schedule(0)
                }
            })
            caption.maxWidth = (resources.displayMetrics.widthPixels - dp(278)).coerceAtLeast(dp(60))
            panel.addView(caption, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            panel.addView(TextView(this).apply {
                text = "■  Stop"
                textSize = 15f
                setTextColor(0xffffccbf.toInt())
                setPadding(dp(12), 0, 0, 0)
            })
            panel.minimumHeight = dp(52)
            if (!requestSpeechFocus()) {
                android.widget.Toast.makeText(this, "Audio busy. End the other call and retry.", android.widget.Toast.LENGTH_LONG).show()
                end()
            } else awaitWindow(now() + 2000)
        } catch (_: RuntimeException) { end() }
        return START_NOT_STICKY
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun now() = SystemClock.elapsedRealtime()

    private fun awaitWindow(until: Long) {
        val owner = cue ?: return end()
        if (stopped || now() >= until) return end()
        when (owner.voiceWindow(ticket)) {
            null -> handler.postDelayed({ awaitWindow(until) }, 80)
            false -> end()
            true -> {
                if (!owner.attachVoice(ticket, panel, ::end)) return end()
                watch()
                runCatching { watchInputs() }
                listen()
            }
        }
    }

    private fun valid() = !stopped && now() < deadline && cue?.voiceWindow(ticket) == true

    private fun watch() {
        if (!valid()) return end()
        handler.postDelayed({ watch() }, 500)
    }

    private fun listen() {
        if (muted || focusLost) return
        if (!valid()) return end()
        try {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                return end()
            arm(8000)
            val requestedAt = now()
            val recognizer = route.create(this)
            listener = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                private var onset = -1L
                private fun current() = listener === recognizer && !stopped
                private var ready = false
                override fun onReadyForSpeech(params: Bundle?) {
                    if (!current() || ready) return
                    ready = true
                    arm(30_000)
                    if (resumeWhenReady && valid()) cue?.holdVoiceSteps(ticket, false)
                    resumeWhenReady = false
                    val steps = pendingNavigation
                    pendingNavigation = null
                    if (steps != null && valid()) cue?.runSteps(null, steps, voiceId = ticket)
                    VoiceTimings[route].ready.add(now() - requestedAt)
                    caption.text = if (standby.required) standby.hint else "Listening · ${route.description}"
                }
                override fun onBeginningOfSpeech() { if (current()) { interruptSteps(); arm(30_000); onset = now(); caption.text = "Listening…" } }
                override fun onRmsChanged(rmsdB: Float) { if (current()) meter.level(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                private var speechEnd = -1L
                override fun onEndOfSpeech() {
                    if (current()) { arm(8000); speechEnd = now(); meter.reset() }
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onPartialResults(results: Bundle?) {
                    if (!current()) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                    if (text.isNotBlank()) interruptSteps()
                    if (text.isNotBlank() && onset >= 0) {
                        VoiceTimings[route].firstPartial.add(now() - onset)
                        onset = -1L
                    }
                    if (endConversation(text)) end() else caption.text = if (standby.required) standby.hint else speechCaption(text)
                }
                override fun onError(error: Int) {
                    if (!current()) return
                    if (route != GuideSpeech.SYSTEM && languages.advance(error)) {
                        release()
                        meter.reset()
                        context.remember(null, now())
                        caption.text = "Trying on-device speech · " + languages.current
                        schedule(350L)
                        return
                    }
                    if (continuous && error == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS) {
                        release()
                        meter.reset()
                        context.remember(null, now())
                        caption.text = "Speech service busy · retrying in 30 seconds"
                        schedule(30000L)
                        return
                    }
                    if (continuous && (error == SpeechRecognizer.ERROR_AUDIO || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_NETWORK ||
                        error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT || error == SpeechRecognizer.ERROR_SERVER ||
                        error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED)) {
                        reconnect()
                        return
                    }
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                        finishTurn(emptyList(), null)
                    else {
                        android.widget.Toast.makeText(this@WindowVoice, speechFailure(error), android.widget.Toast.LENGTH_LONG).show()
                        end()
                    }
                }
                override fun onResults(results: Bundle?) {
                    if (!current()) return
                    if (speechEnd >= 0) VoiceTimings[route].finalResult.add(now() - speechEnd)
                    finishTurn(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().take(3),
                        results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull())
                }
            })
            recognizer.startListening(languages.request(route != GuideSpeech.SYSTEM))
            if (route != GuideSpeech.SYSTEM) languages.observePacks(recognizer, this)
        } catch (_: SecurityException) {
            end()
        } catch (_: RuntimeException) {
            if (continuous && valid()) reconnect() else end()
        }
    }

    private var resumeWhenReady = false
    private var pendingNavigation: List<Command>? = null

    private fun interruptSteps(): Boolean {
        resumeWhenReady = false
        pendingNavigation = null
        return cue?.holdVoiceSteps(ticket, true) == true
    }

    private fun finishTurn(options: List<String>, confidence: Float?) {
        recovery.progress()
        val finalAt = now()
        release()
        if (!valid() || options.any(::endConversation)) return end()
        options.firstNotNullOfOrNull(::voiceStopReason)?.let {
            android.widget.Toast.makeText(this, it, android.widget.Toast.LENGTH_LONG).show()
            return end()
        }
        val accepted = (if (continuous) standby.accept(options, confidence) else options).map(::englishVoiceTurn)
        if (continuous) {
            val held = cue?.holdVoiceSteps(ticket, true) == true
            val turn = liveTurn(accepted, confidence)
            val plan = if (turn != null && getSharedPreferences("appearance", MODE_PRIVATE)
                    .getBoolean("direct", true)) liveNavigation(turn) else null
            if (held || plan != null || accepted.any { it.contains(" then ", true) }) {
                context.remember(null, now())
                caption.text = when {
                    plan != null -> {
                        pendingNavigation = plan
                        "Navigation ready · say Stop to end"
                    }
                    held && turn in listOf("resume", "continue", "resume task") -> {
                        resumeWhenReady = true
                        "Continuing…"
                    }
                    held -> "Paused · say Resume or Instead…"
                    else -> "Repeat one clear navigation request"
                }
                meter.reset()
                if (!stopped) schedule(100L)
                return
            }
        }
        val command = context.safeFinal(accepted, confidence, now())
            ?: if (getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("direct", true))
                quickVoiceTap(accepted, confidence) else null
        val success = try {
            command != null && valid() && cue?.applyVoice(ticket, command) == true
        } catch (_: RuntimeException) { return end() }
        if (stopped) return
        if (success) VoiceTimings[route].action.add(now() - finalAt)
        context.remember(if (success) command else null, now())
        misses = if (options.isEmpty()) misses + 1 else 0
        if (!continuous && misses >= 2) return end()
        caption.text = when {
            standby.required -> standby.hint
            needsRepeat(confidence) -> "Unclear speech · please repeat"
            options.isEmpty() -> "Waiting for speech…"
            success -> "Listening · say “Stop” to end"
            command == null -> "Try “Show me more”"
            else -> "Choose one visible control, then try again"
        }
        meter.reset()
        schedule(silenceDelay(misses))
    }

    private fun release() {
        interruptSteps()
        handler.removeCallbacks(watchdog)
        val old = listener
        listener = null
        try { old?.destroy() } catch (_: RuntimeException) { /* Provider already disconnected. */ }
    }

    private fun end() {
        if (stopped) return
        stopped = true
        focusRequest?.let { getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(it) }
        focusRequest = null
        inputs?.close()
        inputs = null
        handler.removeCallbacksAndMessages(null)
        release()
        cue?.detachVoice(ticket)
        cue = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        end()
        super.onDestroy()
    }
}
