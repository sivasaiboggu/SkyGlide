package dev.glidecue

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Stop the recognizer before output. Finish only the matching utterance,
 * including on engine failure. Cancellation never reopens a microphone. */
internal class SpokenReply(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var turn = 0
    private var done: (() -> Unit)? = null
    init {
        engine = TextToSpeech(context.applicationContext) { code ->
            main.post {
                val tts = engine ?: return@post
                if (code != TextToSpeech.SUCCESS) return@post
                val voice = runCatching { tts.voices?.filter {
                    !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() &&
                        it.locale.language in setOf("en", Locale.getDefault().language)
                }?.maxByOrNull { if (it.locale == Locale.getDefault()) 1 else 0 } }.getOrNull()
                ready = voice != null && tts.setVoice(voice) == TextToSpeech.SUCCESS
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String) {}
                    override fun onDone(id: String) = finish(id)
                    @Deprecated("Android TTS callback")
                    override fun onError(id: String) = finish(id)
                })
            }
        }
    }
    private fun finish(id: String) {
        main.postDelayed({
            if (id == turn.toString()) {
                val callback = done
                stop()
                callback?.invoke()
            }
        }, 350)
    }
    fun speak(text: String, resume: () -> Unit) {
        stop()
        if (!ready || text.isBlank()) { resume(); return }
        done = resume
        val id = turn.toString()
        if (engine?.speak(text.take(420), TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS)
            finish(id)
        main.postDelayed({ finish(id) }, 45000)
    }
    fun stop() { ++turn; done = null; if (ready) engine?.stop() }
    fun close() { stop(); main.removeCallbacksAndMessages(null); engine?.shutdown(); engine = null }
}
