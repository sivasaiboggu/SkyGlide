package dev.glidecue

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.*
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject

// No model-generated words, screen data, actions or tool calls. Show only
// microphone hypotheses and return one editable utterance. No automatic submit.
internal class TranscriptTurn {
    private var words = ""
    fun read(content: JSONObject): Pair<String,Boolean>? {
        if (content.optBoolean("interrupted")) throw AccountFailure("Speech interrupted. Please repeat.")
        val final = content.optJSONObject("inputTranscription")
        val partial = content.optJSONObject("interimInputTranscription")
        if (final != null) words += final.optString("text","")
        val value = if (final == null && partial != null) partial.optString("text","") else words
        if (value.length>200 || value.any { it.isISOControl() } || privateText(value))
            throw AccountFailure("Private or long speech hidden. Use a short public phrase.")
        if (endConversation(value)) throw AccountFailure("Listening stopped.")
        val done = final?.optBoolean("finished")==true || content.optBoolean("turnComplete") ||
            content.optBoolean("generationComplete")
        if (done) {
            if (words.isBlank()) throw AccountFailure("No final words. Check microphone access and try again.")
            return words.trim() to true
        }
        return if (value.isBlank()) null else value to false
    }
}

internal suspend fun transcribeSession(app: Context, selected: String, client: OkHttpClient, key: String,
                                      report: suspend (String,Boolean)->Unit, language:String="") = coroutineScope {
    require(language in listOf("","en-IN","en-US","hi-IN","te-IN"))
    if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
        throw AccountFailure("Allow microphone access or use typing.")
    val inbox=Channel<String>(32)
    val request=okhttp3.Request.Builder().url("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
        .header("x-goog-api-key",key).build()
    val socket=client.newWebSocket(request,object:WebSocketListener(){
        override fun onOpen(webSocket:WebSocket,response:Response) {
            val setup=JSONObject().put("model","models/"+GeminiConfig.transcription)
                .put("generationConfig",JSONObject().put("responseModalities",JSONArray().put("TEXT")))
                .put("inputAudioTranscription",JSONObject().put("languageCodes",if(language.isEmpty()) JSONArray() else JSONArray().put(language))
                    .put("mode","VERBATIM").put("customVocabulary",JSONArray(listOf(
                        "SkyGlide","Gemini","Chrome","Google Keep","Google Maps","Calculator","File Explorer","Paint","Firefox","browser","tab","tabs","scroll","zoom","window","desktop","folder","bookmark","address bar","search box","नोटपैड","क्रोम","टैब","स्क्रॉल","నోట్‌ప్యాడ్","క్రోమ్","ట్యాబ్","స్క్రోల్"))))
            if(language.isNotEmpty()) setup.put("realtimeInputConfig",
                JSONObject().put("automaticActivityDetection",JSONObject().put("disabled",true)))
            if (!webSocket.send(JSONObject().put("setup",setup).toString())) inbox.close()
        }
        override fun onMessage(webSocket:WebSocket,text:String) {
            if (text.length>32768 || !inbox.trySend(text).isSuccess) inbox.close()
        }
        override fun onMessage(webSocket:WebSocket,bytes:ByteString) {
            if (bytes.size>32768) inbox.close() else onMessage(webSocket,bytes.utf8())
        }
        override fun onClosing(webSocket:WebSocket,code:Int,reason:String) { inbox.close() }
        override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?) {
            inbox.close(AccountFailure(accountNotice(response?.code ?: 503)))
            response?.close()
        }
    })
    suspend fun receive(): JSONObject {
        val raw=inbox.receiveCatching().getOrThrow()
        val message=JSONObject(raw)
        message.optJSONObject("error")?.let { throw AccountFailure(accountNotice(it.optInt("code",400))) }
        if (message.has("goAway") || message.has("toolCall") || app.activeModel()!=selected)
            throw AccountFailure("Transcription ended. Tap to start a new session.")
        return message
    }
    try {
        val setup=withTimeoutOrNull(10000){ receive() }
        if (setup?.has("setupComplete")!=true) throw AccountFailure("Speech connection failed. Check model access.")
        val turn=TranscriptTurn()
        val capture=launch(Dispatchers.IO) {
            val format=AudioFormat.ENCODING_PCM_16BIT
            val mono=AudioFormat.CHANNEL_IN_MONO
            val size=AudioRecord.getMinBufferSize(16000,mono,format)
            if (size<=0) throw AccountFailure("Microphone cannot use 16 kHz. Try local speech.")
            val buffer=ByteArray(1280)
            val recording=openVoiceInput(app,maxOf(size,16000))
            val input=recording.recorder
            try {
                report("",false)
                val boundary=if(language.isEmpty()) null else SpeechBoundary()
                fun signal(name:String) {
                    if (!socket.send(JSONObject().put("realtimeInput",JSONObject().put(name,JSONObject())).toString()))
                        throw AccountFailure("Speech connection interrupted. Please repeat.")
                }
                if (boundary!=null) signal("activityStart")
                var route:Int?=null
                while(isActive) {
                    val n=input.read(buffer,0,buffer.size,AudioRecord.READ_NON_BLOCKING)
                    if (n==0) { delay(10);continue }
                    if (n<0 || n%2!=0) throw AccountFailure("Microphone disconnected. Check the input and retry.")
                    input.routedDevice?.id?.let {
                        if (route!=null && route!=it) throw AccountFailure("Input changed. Please repeat the request.")
                        route=it
                    }
                    ensureActive()
                    val state=boundary?.feed(buffer,0,n)
                    if (state==SpeechBoundary.State.CLIPPED) throw AccountFailure("Audio clipped. Move the microphone farther away.")
                    val audio=media("audio/pcm;rate=16000",if(n==buffer.size)buffer else buffer.copyOf(n))
                    if(socket.queueSize()>16384 || !socket.send(JSONObject().put("realtimeInput",
                            JSONObject().put("audio",audio)).toString()))
                        throw AccountFailure("Audio connection slow. Try local speech.")
                    if (state==SpeechBoundary.State.COMPLETE) {
                        signal("activityEnd")
                        break
                    }
                }
            } finally {
                buffer.fill(0)
                recording.close()
            }
        }
        try {
            withTimeout(600000L) {
                while(true) {
                    val content=receive().optJSONObject("serverContent") ?: continue
                    val (text,done)=turn.read(content) ?: continue
                    if(done) capture.cancelAndJoin()
                    report(text,done)
                    if(done) break
                }
            }
        } finally { capture.cancel() }
    } finally { socket.cancel();inbox.cancel() }
}
