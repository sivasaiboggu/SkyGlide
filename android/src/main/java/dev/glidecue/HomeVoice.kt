package dev.glidecue

import android.app.KeyguardManager
import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import androidx.compose.runtime.*

/** One foreground session. Identity checks drop late callbacks after cancellation. */
internal class HomeVoice(private val context: Context) {
    enum class Phase(val heading: String) {
        IDLE("Hi, I’m Glide."), STARTING("Starting voice…"),
        READY("I’m listening."), THINKING("Processing…"),
        RETRY("Trying again…"), BETWEEN("Next request…")
    }
    var phase by mutableStateOf(Phase.IDLE)
        private set
    var running by mutableStateOf(false)
        private set
    var caption by mutableStateOf("")
        private set
    val meter = SpeechMeter(context)
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var misses = 0
    private val recovery = SpeechRecovery()
    private lateinit var languages: SpeechLanguages
    private var route = GuideSpeech.LOCAL
    private var session = 0
    private var continuous = false
    private var standby = VoiceStandby()
    private val audio = context.getSystemService(AudioManager::class.java)
    private var devices: InputRoutes? = null
    private var restart: Runnable? = null

    // Android chooses the physical device. Re-open the selected speech service
    // once after a route change, dropping stale results and pending retries.
    private fun schedule(ticket: Int, onCommand: (String) -> Unit, delay: Long) {
        restart?.let { handler.removeCallbacks(it) }
        val next = Runnable { listen(ticket, onCommand) }
        restart = next
        handler.postDelayed(next, delay)
    }

    private fun watchInputs(ticket: Int, onCommand: (String) -> Unit) {
        val manager = audio ?: return
        devices = InputRoutes(manager, handler) {
            if (running && ticket == session) {
                recovery.progress()
                release()
                phase = Phase.RETRY
                caption = "Input changed · reconnecting…"
                schedule(ticket, onCommand, 450)
            }
        }.also { it.start() }
    }
    private fun unlocked() = context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false

    // Called only by the active recognizer, never by a delayed or revoked session.
    var onSpeechStart: (() -> Unit)? = null

    fun start(source: GuideSpeech, repeat: Boolean, onCommand: (String) -> Unit) {
        if (running) return
        if (!unlocked()) return stop("Unlock your phone to speak.")
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return stop("Allow microphone access in App info.")
        if (!source.available(context)) return stop("Speech service unavailable. Check voice settings.")
        languages = SpeechLanguages(context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
            .getString("language", "").orEmpty())
        route = source
        continuous = repeat
        standby = VoiceStandby()
        running = true
        val ticket = ++session
        fun checkLock() {
            if (!running || ticket != session) return
            if (!unlocked()) return stop()
            handler.postDelayed({ checkLock() }, 500)
        }
        checkLock()
        runCatching { watchInputs(ticket, onCommand) }
        listen(ticket, onCommand)
    }

    private fun listen(ticket: Int, onCommand: (String) -> Unit) {
        if (!running || session != ticket) return
        if (!unlocked()) return stop()
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return stop("Microphone access is off. Allow it in App info.")
        phase = Phase.STARTING
        caption = "Starting · ${route.description}"
        try {
            val local = route.create(context)
            recognizer = local
            fun current() = running && session == ticket && recognizer === local && unlocked()
            var stage = TalkMicStage.STARTING
            var timeoutMessage = ""
            lateinit var timeout: Runnable
            fun recover(detail: String) {
                if (!current()) return
                val delay = recovery.retryDelay() ?: if (continuous) 6000L else return stop(detail)
                handler.removeCallbacks(timeout)
                release()
                phase = Phase.RETRY
                caption = "Reconnecting to speech…"
                schedule(ticket, onCommand, delay)
            }
            timeout = Runnable { recover(timeoutMessage) }
            fun arm(ms: Long, message: String) {
                handler.removeCallbacks(timeout)
                timeoutMessage = message
                handler.postDelayed(timeout, ms)
            }
            fun awaitSpeech() = arm(30_000, "Speech stopped responding. Tap the mic to retry.")
            fun next(words: String) {
                if (!current()) return
                handler.removeCallbacks(timeout)
                release()
                recovery.progress()
                if (endConversation(words)) { stop(); onCommand(words); return }
                if (!continuous) {
                    if (words.isBlank()) return stop("No speech detected. Check microphone access or try again.")
                    stop()
                    onCommand(words)
                    return
                }
                if (words.isNotBlank()) {
                    misses = 0
                    onCommand(words)
                } else misses++
                if (!running || session != ticket) return
                phase = Phase.BETWEEN
                caption = "Waiting for speech…"
                schedule(ticket, onCommand, silenceDelay(misses))
            }
            local.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (!current() || stage != TalkMicStage.STARTING) return
                    stage = stage.ready()
                    awaitSpeech()
                    phase = Phase.READY
                    caption = if (continuous && standby.required) standby.hint else if (continuous) "Listening · say “Stop” to end" else "Listening…"
                }
                override fun onRmsChanged(rmsdB: Float) {
                    if (current() && stage == TalkMicStage.LISTENING) meter.level(rmsdB)
                }
                override fun onBeginningOfSpeech() {
                    if (!current() || stage == TalkMicStage.TRANSCRIBING) return
                    onSpeechStart?.invoke()
                    stage = stage.ready()
                    phase = Phase.READY
                    caption = "Listening · ${route.description}"
                    awaitSpeech()
                }
                override fun onEndOfSpeech() {
                    if (!current() || stage == TalkMicStage.TRANSCRIBING) return
                    stage = stage.speechEnded()
                    meter.reset()
                    phase = Phase.THINKING
                    caption = "Processing · ${route.description}"
                    arm(8000, "No result from the speech service. Tap the mic to retry.")
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onError(error: Int) {
                    if (!current()) return
                    if (route != GuideSpeech.SYSTEM && languages.advance(error)) {
                        handler.removeCallbacks(timeout)
                        release()
                        phase = Phase.RETRY
                        caption = "Trying on-device speech · " + languages.current
                        schedule(ticket, onCommand, 350)
                        return
                    }
                    val detail = if (route == GuideSpeech.SYSTEM) speechFailure(error) else talkMicFailure(error)
                    when (error) {
                        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> {
                            if (!continuous) return stop(detail)
                            handler.removeCallbacks(timeout)
                            release()
                            phase = Phase.RETRY
                            caption = "Speech service busy · retrying in 30 seconds"
                            schedule(ticket, onCommand, 30000)
                        }
                        SpeechRecognizer.ERROR_SERVER,
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_AUDIO,
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
                        SpeechRecognizer.ERROR_CLIENT -> recover(detail)
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> next("")
                        else -> stop(detail)
                    }
                }
                override fun onPartialResults(results: Bundle?) {
                    if (!current()) return
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                    if (endConversation(words)) { stop(); onCommand(words); return }
                    if (stage == TalkMicStage.TRANSCRIBING) return
                    stage = stage.ready()
                    phase = Phase.READY
                    awaitSpeech()
                    if (words.isNotBlank()) caption = if (standby.required) standby.hint else speechCaption(words)
                }
                override fun onResults(results: Bundle?) {
                    if (!current()) return
                    val options = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val words = options.firstOrNull().orEmpty().trim()
                    // A competing Stop hypothesis must never allow the top action through.
                    if (options.any(::endConversation)) { stop(); onCommand("stop"); return }
                    val confidence = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()
                    if (!endConversation(words) && words.isNotBlank() && needsRepeat(confidence)) {
                        if (continuous) {
                            next("")
                            caption = if (standby.required) standby.hint else "Unclear speech · please repeat"
                        } else stop("Unclear speech. Check your microphone and try again.")
                        return
                    }
                    val accepted = if (continuous) standby.accept(options, confidence).firstOrNull().orEmpty() else words
                    next(englishVoiceTurn(accepted))
                    if (running && standby.required) caption = standby.hint
                }
            })
            arm(8000, "Speech did not start. Check your language pack in Voice setup.")
            local.startListening(localSpeechRequest(languages.current, true).apply {
                if (route == GuideSpeech.SYSTEM) removeExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE)
            })
        } catch (_: SecurityException) {
            stop("Check microphone permission in App info.")
        } catch (_: RuntimeException) {
            if (!continuous || !running || ticket != session) return stop("Speech unavailable. Check voice settings.")
            release()
            phase = Phase.RETRY
            caption = "Reconnecting to speech…"
            schedule(ticket, onCommand, recovery.retryDelay() ?: 6000L)
        }
    }

    private fun release() {
        val previous = recognizer
        recognizer = null
        runCatching { previous?.cancel() }
        runCatching { previous?.destroy() }
        meter.reset()
    }

    fun stop(detail: String = "") {
        phase = Phase.IDLE
        running = false
        session++
        devices?.close()
        devices = null
        restart = null
        handler.removeCallbacksAndMessages(null)
        release()
        caption = detail
        recovery.progress()
        misses = 0
    }
}
