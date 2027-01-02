package dev.glidecue

import android.content.Context
import android.util.Base64
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request as HttpRequest
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val host = "generativelanguage.googleapis.com"
private val transport = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).connectTimeout(8,TimeUnit.SECONDS).callTimeout(25,TimeUnit.SECONDS).build()
private val meter = Mutex()
private fun day() = LocalDate.now(ZoneId.of("America/Los_Angeles")).toString()
private fun Context.usage() = getSharedPreferences("googleAttempts",Context.MODE_PRIVATE)
internal fun Context.attemptCounts() = GeminiConfig.metered.associateWith {
    if (usage().getString("day","")==day()) usage().getInt(it,0) else 0
}

internal fun monthAttempts(savedDay: String, savedAttempts: Int, today: String): Int {
    if (savedDay.isEmpty()) return 0
    val previous = LocalDate.parse(savedDay)
    val current = LocalDate.parse(today)
    require(!previous.isAfter(current) && savedAttempts >= 0)
    return if (previous.year == current.year && previous.month == current.month) savedAttempts else 0
}

internal fun Context.monthlyAttempts(today: String = day()): Int {
    val data = usage()
    val baseline = GeminiConfig.metered.sumOf { data.getInt(it, 0) }
    return monthAttempts(data.getString("day","").orEmpty(), data.getInt("monthCount", baseline), today)
}

internal fun Context.monthlyRequestLimit() = getSharedPreferences("account", Context.MODE_PRIVATE)
    .getInt("monthLimit", 0).coerceIn(0,3100)

internal fun geminiText(root: JSONObject): String {
    val candidates = root.getJSONArray("candidates")
    require(candidates.length()==1)
    val candidate = candidates.getJSONObject(0)
    require(candidate.getString("finishReason")=="STOP")
    val parts = candidate.getJSONObject("content").getJSONArray("parts")
    val part = (0 until parts.length()).map { parts.getJSONObject(it) }.single { !it.optBoolean("thought") }
    require(part.keys().asSequence().all { it in setOf("text","thought","thoughtSignature") })
    return (part.get("text") as String).also { require(it.isNotBlank() && it.length<=60000) }
}

internal class Refused(code: Int,body: String="",header: String?=null) : IOException() {
    val code = if (code==400 && "API_KEY_INVALID" in body) 401 else code
    val daily = Regex("(?i)per.?day|daily|requests/day|rpd").containsMatchIn(body)
    val seconds = (header?.toDoubleOrNull()
        ?: Regex(""""retryDelay"\s*:\s*"(\d+(?:\.\d+)?)s"""").find(body)?.groupValues?.get(1)?.toDoubleOrNull())
        ?.let { kotlin.math.ceil(it).toInt() }
}
internal class QuotaPause(val seconds: Int) : Exception()

internal fun Refused.pauseSeconds(): Int? = if (code != 429 || daily) null
    else (seconds ?: 4).takeIf { it in 1..15 }?.coerceAtLeast(4)

internal fun encoded(bytes: ByteArray): String = Base64.encodeToString(bytes,Base64.NO_WRAP)
internal fun media(type: String, bytes: ByteArray) = JSONObject().put("mimeType",type).put("data",encoded(bytes))

// Only obtain the image after pacing, connection setup and any REST recording.
// A retry must recheck the current window. Text-only requests cannot capture it.
internal suspend fun currentImage(screen:Boolean, fresh:(suspend ()->ByteArray)?):ByteArray? {
    if (!screen) return null
    currentCoroutineContext().ensureActive()
    val image=fresh?.invoke()?.takeIf { it.isNotEmpty() }
        ?: throw AccountFailure("Window cannot be verified. Ask again.")
    currentCoroutineContext().ensureActive()
    return image
}

internal class GeminiClient(private val app: Context) {
    private suspend fun <T> attempt(model: String, block: suspend (String)->T): T = meter.withLock {
        val usage = app.usage()
        val delayMs = usage.getLong("last",0) + GeminiConfig.spacing - System.currentTimeMillis()
        if (delayMs>GeminiConfig.spacing) throw AccountFailure("Check the phone clock.")
        if (delayMs>0) delay(delayMs)
        if (app.activeModel() !in GeminiConfig.models) throw AccountFailure("Model disconnected.")
        if (!app.getSharedPreferences("account", Context.MODE_PRIVATE).getBoolean("unbilledProject",false))
            throw AccountFailure("Confirm billing is disabled in Models before using Gemini.")
        val today = day()
        val monthCount = runCatching { app.monthlyAttempts(today) }.getOrElse {
            throw AccountFailure("Check the phone date and usage record before trying Gemini.")
        }
        val limit = app.monthlyRequestLimit()
        if (limit == 0) throw AccountFailure("Gemini requests are off. Set a monthly request limit in Models or use Local.")
        if (monthCount >= limit) throw AccountFailure("Monthly Gemini request limit reached. Use Local.")
        val sameDay = usage.getString("day","") == today
        if (sameDay && GeminiConfig.metered.sumOf { usage.getInt(it,0) } >= 100)
            throw AccountFailure("Daily usage limit reached. Use local commands until midnight Pacific.")
        val key = GeminiKey(app).read()
        val edit = usage.edit()
        if (!sameDay) edit.clear()
        val count = if (sameDay) usage.getInt(model,0) else 0
        if (!edit.putString("day",today).putLong("last",System.currentTimeMillis())
            .putInt("monthCount",monthCount+1).putInt(model,count+1).commit())
            throw AccountFailure("Could not save usage. Check device storage. No request sent.")
        try { block(key) }
        finally { usage.edit().putLong("last",System.currentTimeMillis()).apply() }
    }

    suspend fun dictate(selected:String, language:String="", report:suspend (String,Boolean)->Unit) {
        attempt(GeminiConfig.transcription) { key ->
            if (app.activeModel()!=selected) throw AccountFailure("Choose Gemini again.")
            transcribeSession(app, selected, transport, key, report, language)
        }
    }

    suspend fun phone(model: String, goal: String): PhoneResult {
        if (goal.length !in 1..300 || privateText(goal) || goal.any { it.isISOControl() })
            throw AccountFailure("Use a public request without private details.")
        return parseProposal(ask(model,goal,phonePolicy,null,null))
    }

    suspend fun ask(selected: String, goal: String, policy: String, schema: JSONObject?,
                    voice: GeminiAudio?, observation: () -> String = { "" }, fresh: (suspend ()->ByteArray)?=null): String {
        for (model in GeminiConfig.route(selected,schema!=null)) {
            try {
                return attempt(model) { key ->
                    if (app.activeModel()!=selected) throw AccountFailure("Model changed. Ask again.")
                    val output = if (model==GeminiConfig.live)
                        live(key,goal,policy,requireNotNull(schema),voice,observation,requireNotNull(fresh))
                    else {
                        val parts = JSONArray()
                        // Finish the same utterance before collecting the REST image.
                        // The callback updates the accessibility snapshot used at dispatch.
                        voice?.collect { }
                        val image = currentImage(schema!=null,fresh)
                        currentCoroutineContext().ensureActive()
                        if (app.activeModel()!=selected) throw AccountFailure("Model changed. Ask again.")
                        if (image!=null) parts.put(JSONObject().put("inlineData",media("image/jpeg",image)))
                        if (voice!=null) {
                            parts.put(JSONObject().put("inlineData",media("audio/wav",voice.wav())))
                        } else parts.put(JSONObject().put("text",goal + observation()))
                        val config = JSONObject().put("responseMimeType","application/json")
                            .put("thinkingConfig",JSONObject().put("thinkingLevel",GeminiConfig.thinking))
                        if (schema!=null) config.put("responseJsonSchema",schema)
                        val body = JSONObject().put("systemInstruction",JSONObject().put("parts",
                            JSONArray().put(JSONObject().put("text",policy)))).put("contents",JSONArray()
                            .put(JSONObject().put("role","user").put("parts",parts))).put("generationConfig",config)
                        rest(model,key,body)
                    }
                    require(!output.contains(key))
                    output
                }
            } catch (e: AccountFailure) { throw e }
            catch (e: Refused) {
                when(e.code) {
                    400,401,403 -> throw AccountFailure(accountNotice(e.code))
                    429 -> {
                        val seconds = e.pauseSeconds()
                        if (schema != null && voice == null && seconds != null) throw QuotaPause(seconds)
                        throw AccountFailure(accountNotice(429))
                    }
                    404, in 500..599 -> continue
                    else -> throw AccountFailure("Google refused this request.")
                }
            } catch (_: IOException) { currentCoroutineContext().ensureActive(); continue }
        }
        throw AccountFailure("No selected Gemini model available. Check connection and quota.")
    }

    private suspend fun rest(model:String,key:String,body:JSONObject):String = suspendCancellableCoroutine { cont ->
        val call = transport.newCall(HttpRequest.Builder().url("https://$host/v1beta/models/$model:generateContent")
            .header("x-goog-api-key",key).post(body.toString().toRequestBody("application/json".toMediaType())).build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object:Callback {
            override fun onFailure(call:Call,e:IOException) { cont.resumeWithException(e) }
            override fun onResponse(call:Call,response:Response) {
                val result = runCatching { response.use {
                    val source = requireNotNull(it.body).source()
                    require(!source.request(GeminiConfig.maxBytes+1))
                    val text = source.readUtf8()
                    if (!it.isSuccessful) throw Refused(it.code,text,it.header("Retry-After"))
                    geminiText(JSONObject(text))
                } }
                cont.resumeWith(result)
            }
        })
    }

    private suspend fun live(key:String,goal:String,policy:String,schema:JSONObject,
                             voice:GeminiAudio?,observation:()->String,fresh:suspend ()->ByteArray):String {
        val inbox = Channel<String>(32)
        val socket = transport.newWebSocket(HttpRequest.Builder()
            .url("wss://$host/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
            .header("x-goog-api-key",key).build(),object:WebSocketListener(){
            override fun onMessage(webSocket:WebSocket,text:String) {
                if (text.length>GeminiConfig.maxBytes || !inbox.trySend(text).isSuccess) inbox.close(IOException())
            }
            override fun onMessage(webSocket:WebSocket,bytes:ByteString) { onMessage(webSocket,bytes.utf8()) }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?) {
                inbox.close(Refused(response?.code ?: 503,header=response?.header("Retry-After"))); response?.close()
            }
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String) {
                inbox.close(Refused(when(code) { 1008 -> 403; 1007 -> 400; 1013 -> 429; else -> 503 }))
            }
        })
        fun send(kind:String,payload:Any) {
            if (!socket.send(JSONObject().put(kind,payload).toString())) throw IOException()
        }
        fun emit(kind:String,payload:Any) = send("realtimeInput",JSONObject().put(kind,payload))
        suspend fun receive(): JSONObject {
            val msg=JSONObject(withTimeoutOrNull(14000){ inbox.receive() } ?: throw IOException())
            // Setup errors must obey the same key and quota policy as later packets.
            if (msg.optJSONObject("serverContent")?.optBoolean("interrupted")==true)
                throw AccountFailure("Voice interrupted. Nothing else will run.")
            if (msg.has("toolCallCancellation"))
                throw AccountFailure("Google cancelled or rejected this turn.")
            if (msg.has("error")) {
                val error=msg.getJSONObject("error")
                throw Refused(error.optInt("code",400),error.toString())
            }
            if (msg.has("goAway")) throw IOException()
            return msg
        }
        try {
            val fn = JSONObject().put("name","phone_step").put("description","Return one phone proposal")
                .put("behavior","BLOCKING").put("parametersJsonSchema",schema)
            val config = JSONObject().put("responseModalities",JSONArray().put("AUDIO"))
                .put("thinkingConfig",JSONObject().put("thinkingLevel",GeminiConfig.thinking))
            send("setup",JSONObject().put("model","models/"+GeminiConfig.live).put("generationConfig",config)
                .put("systemInstruction",JSONObject().put("parts",JSONArray().put(JSONObject().put("text","$policy Call phone_step once."))))
                .put("tools",JSONArray().put(JSONObject().put("functionDeclarations",JSONArray().put(fn))))
                .put("realtimeInputConfig",JSONObject().put("automaticActivityDetection",JSONObject().put("disabled",voice!=null))))
            if (!receive().has("setupComplete")) throw IOException()
            val frame=requireNotNull(currentImage(true,fresh))
            if (app.activeModel()!=GeminiConfig.live) throw AccountFailure("Model changed. Ask again.")
            if (voice!=null) emit("activityStart",JSONObject())
            emit("video",media("image/jpeg",frame))
            if (voice==null) emit("text",goal + observation()) else {
                var last=android.os.SystemClock.elapsedRealtime()
                var lastSent=frame
                var disconnected=false
                voice.collect { bytes ->
                    if (disconnected) return@collect
                    try { emit("audio",media("audio/pcm;rate=16000",bytes)) }
                    catch (_:IOException) { disconnected=true;return@collect }
                    if (android.os.SystemClock.elapsedRealtime()-last>=1000) {
                        val latest=fresh()
                        if (!latest.contentEquals(lastSent)) {
                            try { emit("video",media("image/jpeg",latest));lastSent=latest }
                            catch (_:IOException) { disconnected=true }
                        }
                        last=android.os.SystemClock.elapsedRealtime()
                    }
                }
                if (disconnected) throw IOException()
                emit("activityEnd",JSONObject())
            }
            repeat(256) {
                val msg=receive()
                if (msg.has("toolCall")) {
                    val calls=msg.getJSONObject("toolCall").getJSONArray("functionCalls")
                    require(!msg.has("serverContent") && calls.length()==1)
                    val fnCall=calls.getJSONObject(0)
                    require(fnCall.getString("name")=="phone_step" && !fnCall.optBoolean("willContinue"))
                    return fnCall.getJSONObject("args").toString()
                }
                if (msg.optJSONObject("serverContent")?.optBoolean("turnComplete")==true) throw IOException()
            }
            throw IOException()
        } finally { socket.cancel();inbox.cancel() }
    }
}
