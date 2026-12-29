package dev.glidecue

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

internal fun localSpeechRequest(language: String, partial: Boolean) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.ifBlank { java.util.Locale.getDefault().toLanguageTag() })
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        val terms = arrayListOf("SkyGlide", "Hey SkyGlide", "Stop", "Calculator", "Chrome", "Firefox",
            "new tab", "Search", "scroll down", "scroll up", "set a timer")
        when (getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)?.take(2)?.lowercase()) {
            "hi" -> terms.addAll(listOf("रुको", "नया टैब", "नीचे स्क्रॉल करो", "ऊपर स्क्रॉल करो"))
            "te" -> terms.addAll(listOf("ఆపు", "కొత్త ట్యాబ్", "కిందకి స్క్రోల్ చేయి", "పైకి స్క్రోల్ చేయి"))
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
    private val deadline = Runnable {
        stop("No speech detected. Check Android’s microphone access and the selected language, then try again.")
    }

    fun start(language: String) {
        if (recognizer != null) return
        report(true, "Starting the on-device recognizer…")
        try {
            val local = GuideSpeech.LOCAL.create(context)
            recognizer = local
            local.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (recognizer === local) report(true, if (doctor) "Listening. Say Open Calculator." else "Listening. Say a few words in the selected language.")
                }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    if (recognizer === local) report(true, "Checking what Android heard…")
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
                        stop(englishDoctorResult(first, score))
                        return
                    }
                    val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().any { it.isNotBlank() }
                    stop(if (heard) "Speech recognized on this phone. No words were saved."
                        else "No words recognized. Check your microphone and language, then try again.")
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            handler.postDelayed(deadline, 12_000)
            local.startListening(localSpeechRequest(language, false))
        } catch (_: RuntimeException) {
            stop("Android could not start local speech. Check the microphone permission and installed speech service.")
        }
    }

    fun stop(detail: String = "") {
        handler.removeCallbacks(deadline)
        val local = recognizer
        recognizer = null
        try { local?.destroy() } catch (_: RuntimeException) { }
        report(false, detail)
    }
}
