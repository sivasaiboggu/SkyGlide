package dev.glidecue

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** No Accessibility service, companion connection, calendar permission, or generative model needed. */
class FocusActivity : ComponentActivity() {
    private var plan by mutableStateOf(FocusPlan.empty())
    private var command by mutableStateOf("")
    private var dirty by mutableStateOf(false)
    private var status by mutableStateOf("Nothing is listening.")
    private var listening by mutableStateOf(false)
    private var localMic by mutableStateOf(false)
    private var feedback by mutableStateOf(false)
    private var hasVoice by mutableStateOf(false)
    private var tts: TextToSpeech? = null
    private var listener: SpeechRecognizer? = null
    private var startMs = 0L
    private var foreground = false
    private val handler = Handler(Looper.getMainLooper())

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        status = if (granted) "Microphone allowed. Tap Speak to start." else "Microphone is off. You can still type."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.filterTouchesWhenObscured = true
        setContent {
            Screen("Focus session") {
                Text("One idea, two steps", style = MaterialTheme.typography.titleMedium)
                Text("Make a focus card here, then choose whether to open a draft in Calendar. No accessibility setup needed.")
                OutlinedTextField(command, { if (it.length <= 180) { command = it; dirty = true } },
                    label = { Text("Your instruction") }, placeholder = { Text("Focus on database revision for 25 minutes") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !listening)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ preview(command) }, enabled = !listening && command.isNotBlank() && dirty) { Text("Preview") }
                    if (listening) OutlinedButton({ stopMic(); status = "Microphone stopped. No action taken." }) { Text("Stop mic") }
                    else if (localMic) OutlinedButton({ startMic() }) { Text("Speak") }
                }
                if (!localMic) Text("On-device dictation isn’t available here. Typing works without a speech model.",
                    style = MaterialTheme.typography.bodySmall)
                if (plan.stage == FocusPlan.Stage.EMPTY && !listening)
                    TextButton({ preview("Focus on database revision for 25 minutes") }) { Text("Try a 25-minute session") }
                Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary)
                if (plan.stage != FocusPlan.Stage.EMPTY) {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(when (plan.stage) {
                                FocusPlan.Stage.CARD -> "01 / FOCUS CARD"
                                FocusPlan.Stage.HANDED_OFF -> "02 / DRAFT HANDED OFF"
                                else -> "PROPOSED PLAN"
                            }, style = MaterialTheme.typography.labelLarge)
                            Text(plan.topic, style = MaterialTheme.typography.headlineSmall)
                            Text("${plan.minutes} minutes")
                            if (plan.stage == FocusPlan.Stage.REVIEW)
                                Text("1. Keep a temporary card on this screen.\n2. Open a Calendar draft with this title and duration; you decide whether to save.")
                            else Text("Starts ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(startMs))}. This card clears when you close the screen.")
                        }
                    }
                    if (plan.stage != FocusPlan.Stage.HANDED_OFF) {
                        Text("Change your plan by typing or saying “Make it fifteen minutes” or “Change topic to physics”.")
                        if (plan.stage == FocusPlan.Stage.REVIEW)
                            Button({ keep() }, enabled = !dirty && !listening, modifier = Modifier.fillMaxWidth()) { Text("Keep focus card") }
                        if (plan.stage == FocusPlan.Stage.CARD)
                            Button({ openCalendar() }, enabled = !dirty && !listening, modifier = Modifier.fillMaxWidth()) { Text("Open Calendar draft") }
                    }
                }
                if (hasVoice) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Switch(feedback, { feedback = it; if (it) announce("Spoken feedback is on.") else tts?.stop() })
                    Text("Read confirmations aloud")
                }
                if (plan.stage != FocusPlan.Stage.EMPTY || command.isNotEmpty() || listening)
                    TextButton({ clear() }, Modifier.fillMaxWidth()) { Text("Stop and clear") }
            }
        }
        localMic = runCatching { GuideSpeech.LOCAL.available(this) }.getOrDefault(false)
        tts = TextToSpeech(this) { code ->
            if (code == TextToSpeech.SUCCESS) handler.post {
                if (isDestroyed) return@post
                val engine = tts ?: return@post
                val voice = runCatching { engine.voices?.filter {
                    !it.isNetworkConnectionRequired && it.locale.language == "en" && "notInstalled" !in it.features.orEmpty()
                }?.maxByOrNull { if (it.locale == Locale.getDefault()) 1 else 0 } }.getOrNull()
                hasVoice = voice != null && engine.setVoice(voice) == TextToSpeech.SUCCESS
            }
        }
    }

    private fun announce(text: String) {
        if (feedback && hasVoice && foreground && !listening) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "focus-feedback")
    }

    private fun preview(input: String) {
        if (!foreground) return
        command = input
        val next = plan.propose(input)
        if (next == null) {
            dirty = true
            status = "No change made. Try “Focus on physics for 20 minutes” (1–120 minutes)."
            announce(status)
            return
        }
        if (next.stage == FocusPlan.Stage.EMPTY) { clear(); return }
        plan = next
        dirty = false
        startMs = 0L
        status = "Review the steps below. Nothing has been opened."
        announce("Your plan: ${next.topic}, ${next.minutes} minutes. Review before continuing.")
    }

    private fun keep() {
        if (!foreground || dirty || listening || plan.stage != FocusPlan.Stage.REVIEW) return
        plan = plan.keepCard()
        startMs = System.currentTimeMillis()
        status = "Card ready. Opening Calendar will share only this title and the start and end times."
        announce("Focus card ready. Calendar has not been opened.")
    }

    private fun openCalendar() {
        if (!foreground || dirty || listening || plan.stage != FocusPlan.Stage.CARD) return
        val candidate = plan
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, candidate.topic)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + candidate.minutes * 60_000L)
        try {
            startActivity(intent)
            plan = candidate.handedOff()
            status = "Draft handed to Calendar. SkyGlide cannot tell whether you saved it."
        } catch (_: ActivityNotFoundException) {
            status = "No calendar editor is available. Your focus card is still here."
        } catch (_: SecurityException) {
            status = "Android blocked Calendar. Your focus card is still here."
        }
    }

    private fun clear() {
        stopMic()
        tts?.stop()
        plan = FocusPlan.empty()
        command = ""
        dirty = false
        startMs = 0L
        status = "Plan and card cleared from SkyGlide."
    }

    private fun startMic() {
        if (!foreground || listening || !localMic) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        tts?.stop()
        try {
            val rec = GuideSpeech.LOCAL.create(this)
            listener = rec
            listening = true
            dirty = true
            status = "Listening locally for one instruction…"
            rec.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(results: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onError(error: Int) {
                    if (listener !== rec || !foreground) return
                    stopMic()
                    status = "Local dictation stopped. Type an instruction or try again."
                }
                override fun onResults(results: Bundle?) {
                    if (listener !== rec || !foreground) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    stopMic()
                    val confidence = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()
                    if (!text.isNullOrBlank() && !needsRepeat(confidence)) preview(text)
                    else status = "No words recognized. Try again or type."
                }
            })
            val language = getSharedPreferences("appearance", MODE_PRIVATE).getString("language", "").orEmpty()
            rec.startListening(localSpeechRequest(language, false))
            handler.postDelayed({
                if (listener === rec) { stopMic(); status = "Listening timed out. No action taken." }
            }, 15_000L)
        } catch (_: RuntimeException) { stopMic(); status = "Local speech unavailable. You can still type." }
    }

    private fun stopMic() {
        val old = listener
        listener = null
        listening = false
        old?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
    }

    override fun onResume() { super.onResume(); foreground = true }
    override fun onPause() {
        foreground = false
        if (listening) status = "Listening ended when you left the screen."
        stopMic()
        tts?.stop()
        super.onPause()
    }
    override fun onDestroy() {
        stopMic()
        handler.removeCallbacksAndMessages(null)
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}
