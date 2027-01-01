package dev.glidecue

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

// Session-scoped. A missing language pack must never switch a private
// recognizer to a network service or override an explicit language choice.
internal class SpeechLanguages(selected: String, locale: String = java.util.Locale.getDefault().toLanguageTag()) {
    private val choices = if (selected.isNotBlank()) listOf(selected)
        else listOf(locale, "en-IN", "en-US").filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    private var index = 0
    private var maySwitch = selected.isBlank() && android.os.Build.VERSION.SDK_INT >= 34
    private var switching = false
    private var checked = false
    // Main thread only. Never delay capture or restart it from a callback.
    // Later turns can use the local service's advertised language inventory.
    fun observePacks(service: SpeechRecognizer, context: Context) {
        if (checked || !maySwitch || android.os.Build.VERSION.SDK_INT < 34) return
        checked = true
        try {
            service.checkRecognitionSupport(localSpeechRequest(current, true), context.mainExecutor,
                object : android.speech.RecognitionSupportCallback {
                    override fun onError(error: Int) { checked = false }
                    override fun onSupportResult(support: android.speech.RecognitionSupport) {
                        installed = support.installedOnDeviceLanguages.map { it.replace('_','-').lowercase() }.toSet()
                    }
                })
        } catch (_: RuntimeException) { checked = false }
    }
    companion object {
        private var installed: Set<String>? = null
        fun allowed(base: String, available: Set<String>?): List<String> =
            (listOf(base) + listOf("en-IN", "hi-IN", "te-IN").filter {
                available == null || it.lowercase() in available
            }).distinctBy { it.lowercase() }
    }
    fun request(onDevice: Boolean): Intent {
        val intent = localSpeechRequest(current, true)
        switching = false
        if (!onDevice) {
            intent.removeExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE)
            return intent
        }
        if (android.os.Build.VERSION.SDK_INT >= 34 && maySwitch &&
            current.substringBefore('-').lowercase() in setOf("en", "hi", "te")) {
            val languages = allowed(current, installed)
            if (languages.size < 2) return intent
            switching = true
            // The base locale can be English even when the user switches
            // language mid-session. Only supply static, public vocabulary.
            val hints = intent.getStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS).orEmpty()
            intent.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS,
                ArrayList((hints + hindiHints + teluguHints).distinct()))

            intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_HIGH_PRECISION)
            intent.putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, ArrayList(languages))
        }
        return intent
    }
    val current: String get() = choices[index]
    fun advance(error: Int): Boolean {
        // A provider can reject the optional switch or a secondary pack.
        // Retry this same locale once before considering another language.
        if (switching && (error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
            switching = false
            maySwitch = false
            return true
        }
        if (error != SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED &&
            error != SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) return false
        if (index >= choices.lastIndex) return false
        index++
        return true
    }
}

private val hindiHints = listOf("रुको", "नया टैब", "नीचे स्क्रॉल करो", "ऊपर स्क्रॉल करो", "क्रोम खोलो", "नोट्स में लिखो", "यूट्यूब", "गूगल", "गिटहब", "शहर में", "सर्च बॉक्स में", "लिखो", "टाइप करो")
private val teluguHints = listOf("ఆపు", "కొత్త ట్యాబ్", "కిందకి స్క్రోల్ చేయి", "పైకి స్క్రోల్ చేయి", "క్రోమ్ తెరువు", "నోట్స్ లో రాయి", "యూట్యూబ్", "గూగుల్", "గిట్‌హబ్", "నగరంలో", "సెర్చ్ బాక్స్ లో", "రాయి", "టైప్ చేయి")

internal fun localSpeechRequest(language: String, partial: Boolean) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.ifBlank { java.util.Locale.getDefault().toLanguageTag() })
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        val terms = arrayListOf("SkyGlide", "Hey SkyGlide", "Stop", "Calculator", "Chrome", "Firefox",
            "new tab", "Search", "scroll down", "scroll up", "set a timer",
            "Google Keep", "open notes", "search YouTube", "open Chrome", "fill city", "tap search", "wait for Filters", "go to Library", "set City to",
            "open the notes app", "take a note", "GitHub", "search GitHub", "Microsoft Edge", "Google Chrome")
        when (getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)?.take(2)?.lowercase()) {
            "hi" -> terms.addAll(hindiHints)
            "te" -> terms.addAll(teluguHints)
        }
        putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, terms)
    }
    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partial)
    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
}

/** One visible recognition check. No transcripts are retained or passed to the view. Calls run on the main thread. */
internal class LocalSpeechCheck(
    private val context: Context,
    private val handler: Handler,
    private val doctor: Boolean = false,
    private val report: (checking: Boolean, detail: String) -> Unit
) {
    private var recognizer: SpeechRecognizer? = null
    private var startedAt = 0L
    private var readyAt: Long? = null
    private var speechAt: Long? = null
    private var partialAt: Long? = null
    private var ended = false
    private fun elapsed() = SystemClock.elapsedRealtime() - startedAt
    private val deadline = Runnable {
        stop(when {
            ended || speechAt != null || partialAt != null ->
                "Speech started but no final result arrived. Retry with a shorter phrase or check the offline language pack."
            readyAt != null ->
                "Recognizer ready but no speech detected. Check Record and replay and the microphone privacy switch."
            else -> "No recognizer response. Check the on-device speech service and installed language pack."
        })
    }

    fun start(language: String) {
        if (recognizer != null) return
        startedAt = SystemClock.elapsedRealtime()
        readyAt = null
        speechAt = null
        partialAt = null
        ended = false
        report(true, "Starting the on-device recognizer…")
        try {
            val local = GuideSpeech.LOCAL.create(context)
            recognizer = local
            local.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (recognizer !== local) return
                    if (readyAt == null) readyAt = elapsed()
                    report(true, if (doctor) "Listening. Say " + checkPhrase(language) else "Listening. Say a few words in the selected language.")
                }
                override fun onBeginningOfSpeech() {
                    if (recognizer !== local || speechAt != null) return
                    speechAt = elapsed()
                    if (doctor) report(true, "Speech detected. Waiting for recognition…")
                }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    if (recognizer !== local) return
                    ended = true
                    report(true, "Checking what Android heard…")
                }
                override fun onError(error: Int) {
                    if (recognizer !== local) return
                    stop(when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "No speech recognized. Check mic access, then retry in the selected language."
                        SpeechRecognizer.ERROR_AUDIO -> "Android could not read the microphone. Close other voice apps and retry."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "The on-device recognizer did not complete. Check the installed language pack. No provider fallback was started."
                        else -> speechFailure(error)
                    })
                }
                override fun onResults(results: Bundle?) {
                    if (recognizer !== local) return
                    if (doctor) {
                        val first = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        val score = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()
                        stop(checkPhraseResult(language, first, score))
                        return
                    }
                    val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().any { it.isNotBlank() }
                    stop(if (heard) "Speech recognized on this phone. No words were saved."
                        else "No words recognized. Check your microphone and language, then try again.")
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    if (!doctor || recognizer !== local || partialAt != null) return
                    if (partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            .orEmpty().any { it.isNotBlank() }) {
                        partialAt = elapsed()
                        report(true, "First partial received. Waiting for final words…")
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            handler.postDelayed(deadline, 12_000)
            local.startListening(localSpeechRequest(language, doctor))
        } catch (_: RuntimeException) {
            stop("Android could not start local speech. Check the microphone permission and installed speech service.")
        }
    }

    fun stop(detail: String = "") {
        handler.removeCallbacks(deadline)
        val local = recognizer
        recognizer = null
        try { local?.destroy() } catch (_: RuntimeException) { }
        // A missing optional callback is unknown, never a zero-latency result.
        val timing = if (doctor && startedAt != 0L && detail.isNotEmpty()) {
            val latency = speechAt?.let { start -> partialAt?.let { it - start } }?.takeIf { it >= 0 }
            "\nFrom start (ms) · ready ${readyAt ?: "—"} · speech ${speechAt ?: "—"} · first partial ${partialAt ?: "—"}" +
                "\nSpeech to partial (ms) · ${latency ?: "—"}"
        } else ""
        startedAt = 0L
        report(false, detail + timing)
    }
}
