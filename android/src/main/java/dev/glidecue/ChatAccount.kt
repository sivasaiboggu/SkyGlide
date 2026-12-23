package dev.glidecue

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.math.BigInteger
import java.net.*
import java.security.*
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.UUID
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray
import org.json.JSONObject

/** OAuth and proposal transport only. Execution stays in the review UI. */
internal class ChatAccount(context: Context) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val auth = "https://auth.openai.com"
    private val api = "https://api.openai.com/v1"
    private val encode = Base64.getUrlEncoder().withoutPadding()
    private val decode = Base64.getUrlDecoder()
    private fun random() = encode.encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private fun form(values: Map<String,String>) = values.entries.joinToString("&") {
        it.key + "=" + URLEncoder.encode(it.value, "UTF-8")
    }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val name = "SkyGlideAccount"
        (store.getKey(name, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun save(data: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val blob = cipher.iv + cipher.doFinal(data.toString().toByteArray())
        check(prefs.edit().putString("session", encode.encodeToString(blob)).commit())
    }
    private fun session(): JSONObject? {
        val blob = decode.decode(prefs.getString("session", null) ?: return null)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 0, 12))
        return JSONObject(String(cipher.doFinal(blob, 12, blob.size - 12), Charsets.UTF_8))
    }
    // One local registration per installation. Serialize token rotation and
    // sign-out across Activity recreations, including pending network work.
    companion object {
        private val sessionLock = Any()
    }
    data class Identity(val label: String = "", val sharing: Boolean = false)
    fun identity(): Identity = synchronized(sessionLock) {
        val data = session() ?: return@synchronized Identity()
        Identity(data.getString("label"), hasPlanAccess(data.optString("scope"), data.optString("access_token")))
    }
    fun registered() = prefs.contains("client")
    private fun request(url: String, body: String? = null, bearer: String? = null, stream: Boolean = false): String {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12000
            connection.readTimeout = 45000
            connection.useCaches = false
            connection.setRequestProperty("Accept", if (stream) "text/event-stream" else "application/json")
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", if (stream) "application/json" else "application/x-www-form-urlencoded")
                val bytes = body.toByteArray()
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            if (connection.responseCode !in 200..299) throw AccountFailure(accountNotice(connection.responseCode))
            connection.inputStream.bufferedReader().use { reader ->
                if (!stream) return reader.readBounded(4 * 1024 * 1024)
                var remaining = 8 * 1024 * 1024
                val answer = StringBuilder()
                while (true) {
                    val line = reader.boundedLine(minOf(remaining, 2 * 1024 * 1024)) ?: break
                    remaining -= line.length + 1
                    if (!line.startsWith("data:")) continue
                    val event = JSONObject(line.substring(5).trim())
                    when (event.optString("type")) {
                        "response.output_text.delta" -> answer.append(event.getString("delta"))
                        "response.refusal.delta", "response.refusal.done" -> throw IOException("Request refused")
                        "response.completed" -> return completedText(event.getJSONObject("response"), answer.toString())
                        "response.failed", "response.incomplete", "error" -> break
                    }
                    check(answer.length <= 60000)
                }
                throw IOException("Incomplete response")
            }
        } finally { connection.disconnect() }
    }
    private fun validate(id: String, client: String, nonce: String?): JSONObject {
        val part = id.split('.')
        require(part.size == 3)
        fun json(value: String) = JSONObject(String(decode.decode(value), Charsets.UTF_8))
        val header = json(part[0])
        require(header.getString("alg") == "RS256")
        val keys = JSONObject(request("$auth/.well-known/jwks.json")).getJSONArray("keys")
        val jwk = (0 until keys.length()).map { keys.getJSONObject(it) }.single {
            it.getString("kid") == header.getString("kid") && it.optString("kty") == "RSA"
        }
        fun number(field: String) = BigInteger(1, decode.decode(jwk.getString(field)))
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(number("n"), number("e")))
        val signature = Signature.getInstance("SHA256withRSA")
        signature.initVerify(publicKey)
        signature.update((part[0] + "." + part[1]).toByteArray())
        require(signature.verify(decode.decode(part[2])))
        val claims = json(part[1])
        val aud = claims.get("aud")
        require(aud == client || (aud is JSONArray && (0 until aud.length()).any { aud.getString(it) == client }))
        require(claims.optString("azp",client) == client && claims.getString("iss") == auth)
        require(claims.getLong("exp") > System.currentTimeMillis()/1000 && claims.getString("sub").isNotBlank())
        if (nonce != null) require(claims.getString("nonce") == nonce)
        return claims
    }
    private fun exchange(values: Map<String,String>, nonce: String?, previous: JSONObject? = null): JSONObject {
        val client = prefs.getString("client", null) ?: error("Register first")
        val data = JSONObject(request("$auth/api/accounts/oauth/token", form(values + mapOf("resource" to api, "client_id" to client))))
        val lifetime = data.getLong("expires_in")
        val now = System.currentTimeMillis()/1000
        require(lifetime in 1L..(Long.MAX_VALUE - now))
        require(data.opt("access_token") is String && data.getString("access_token").isNotBlank())
        val record = previous ?: JSONObject()
        if (nonce != null || data.has("id_token")) {
            val claims = validate(data.getString("id_token"), client, nonce)
            val subject = claims.getString("sub")
            if (prefs.getString("subject",subject) != subject)
                throw AccountFailure("Different account selected. Sign out and choose another account first.")
            check(prefs.edit().putString("subject",subject).commit())
            record.put("label",claims.optString("email").ifBlank { "Connected account" })
        }
        record.remove("id_token")
        for (k in listOf("access_token","refresh_token","scope")) if (data.has(k)) {
            require(data.opt(k) is String)
            record.put(k,data.getString(k))
        }
        record.put("until",now + lifetime)
        if (nonce != null) check(!closed)
        save(record)
        return record
    }
    @Volatile private var listener: ServerSocket? = null
    @Volatile private var closed = false
    fun cancel() { listener?.close() }
    fun close() { closed = true; cancel() }
    fun connect(renew: Boolean, open: (Uri) -> Unit) = synchronized(sessionLock) {
        check(!closed && prefs.contains("session") == renew)
        if (renew) check(registered() && prefs.contains("subject"))
        connectInBrowser(open)
    }
    private fun connectInBrowser(open: (Uri) -> Unit) {
        val state = random()
        val nonce = random()
        val verifier = random()
        val host = prefs.getString("host",null) ?: "urn:uuid:" + UUID.randomUUID()
        check(prefs.edit().putString("host",host).commit())
        val client = prefs.getString("client",null)
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { socket ->
            listener = socket
            check(!closed)
            val redirect = "http://127.0.0.1:${socket.localPort}/auth/callback"
            val args = mutableMapOf("client_id" to (client ?: "dynamic_agent_client"), "ext_agent_host_id" to host,
                "redirect_uri" to redirect, "response_type" to "code", "resource" to api, "nonce" to nonce,
                "state" to state, "scope" to "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct",
                "code_challenge_method" to "S256", "code_challenge" to encode.encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())))
            if (client == null) args["agent_name_hint"] = "SkyGlide"
            open(Uri.parse("$auth/api/accounts/authorize?" + form(args)))
            val end = SystemClock.elapsedRealtime() + 135000
            while (SystemClock.elapsedRealtime() < end) {
                socket.soTimeout = (end - SystemClock.elapsedRealtime()).toInt().coerceAtLeast(1)
                val incoming = try { socket.accept() } catch (_: SocketTimeoutException) {
                    throw AccountFailure("Browser sign-in timed out. Start again on this phone.")
                }
                val callback = incoming.use { peer ->
                    peer.soTimeout = 4000
                    try {
                        val reader = peer.getInputStream().bufferedReader(Charsets.US_ASCII)
                        val target = callbackTarget(reader, "127.0.0.1:${socket.localPort}") ?: return@use null
                        val uri = Uri.parse("http://127.0.0.1" + target)
                        if (uri.getQueryParameters("state") != listOf(state)) return@use null
                        val clients = uri.getQueryParameters("client_id")
                        if (clients.size > 1) return@use null
                        if ("error" !in uri.queryParameterNames) {
                            if (uri.getQueryParameters("code").singleOrNull().isNullOrBlank()) return@use null
                            val issued = clients.singleOrNull() ?: client
                            if (issued.isNullOrBlank() || issued == "dynamic_agent_client" ||
                                (client != null && client != issued)) return@use null
                        }
                        runCatching { peer.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\nReturn to SkyGlide to check your connection.").toByteArray()) }
                        uri
                    } catch (_: IOException) { null }
                } ?: continue
                check(!closed)
                if ("error" in callback.queryParameterNames) throw AccountFailure(
                    if (callback.getQueryParameter("error") == "3p_delegated_access_policy_denied")
                        "Your workspace denied plan access. Check with your admin or use local Home commands."
                    else if (callback.getQueryParameter("error") == "access_denied") "Permission declined. Reconnect when ready."
                    else "The browser could not complete sign-in. Try again with the same account.")
                val code = callback.getQueryParameters("code").single()
                val issued = callback.getQueryParameter("client_id") ?: client ?: error("Missing client")
                check(prefs.edit().putString("client",issued).commit())
                exchange(mapOf("grant_type" to "authorization_code","code" to code,"code_verifier" to verifier,
                    "redirect_uri" to redirect),nonce)
                return
            }
            throw SocketTimeoutException()
        }
    }
    fun disconnect(): Boolean = synchronized(sessionLock) {
        val confirmed = runCatching {
            val token = session()?.optString("refresh_token").orEmpty()
            if (token.isBlank()) return@runCatching false
            repeat(2) { attempt ->
                if (attempt == 1) Thread.sleep(900)
                if (runCatching { request("$auth/api/accounts/oauth/revoke",form(mapOf("token" to token,
                    "client_id" to prefs.getString("client","").orEmpty(),"token_type_hint" to "refresh_token"))) }.isSuccess)
                    return@runCatching true
            }
            false
        }.getOrDefault(false)
        check(prefs.edit().remove("session").commit())
        confirmed
    }
    fun forget() = synchronized(sessionLock) { check(!prefs.contains("session")); check(prefs.edit().remove("client").remove("subject").commit()) }
    private fun access(): String {
        var data = session() ?: error("Sign in")
        check(!closed && hasPlanAccess(data.optString("scope"), data.optString("access_token")))
        if (data.getLong("until") <= System.currentTimeMillis()/1000 + 90) {
            data = exchange(mapOf("grant_type" to "refresh_token","refresh_token" to data.getString("refresh_token")),null,data)
        }
        check(!closed && hasPlanAccess(data.optString("scope"), data.optString("access_token")) && data.getLong("until") > System.currentTimeMillis()/1000)
        return data.getString("access_token")
    }
    fun models(): List<Pair<String,String>> = synchronized(sessionLock) {
        val list = JSONObject(request("$api/models",bearer=access())).getJSONArray("models")
        (0 until list.length()).map { list.getJSONObject(it) }.filter { it.optString("visibility") == "list" }
            .map { it.getString("slug") to it.optString("display_name").ifBlank { it.getString("slug") } }
    }
    fun ask(model: String, text: String, instructions: String = "Answer the user concisely."): String = synchronized(sessionLock) {
        require(model.isNotBlank() && text.isNotBlank() && text.length <= 3000)
        val message = JSONObject().put("role","user").put("content",text)
        val body = JSONObject().put("model",model).put("instructions",instructions).put("input",JSONArray().put(message)).put("stream",true).put("store",false)
        request("$api/responses",body.toString(),access(),true)
    }
}

internal fun Context.planModel() = getSharedPreferences("account", Context.MODE_PRIVATE)
    .getString("selectedModel", null).orEmpty()

internal fun Context.choosePlanModel(model: String?) {
    getSharedPreferences("account", Context.MODE_PRIVATE).edit().remove("nano").putString("selectedModel", model).apply()
}

internal const val phonePolicy = """Return one JSON object. Answer questions with {"answer":"brief answer"}.
        For one device action reply with {"command":"..."} using only these commands:
        Open camera, Open settings, Open Wi-Fi, Open APP, Timer for N minutes,
        Find a place PLACE, Search for QUERY. Use exact user names. No URLs, credentials,
        sending, payment or destructive steps. Never claim to have acted. Ask if unclear."""

internal fun ChatAccount.propose(model: String, goal: String): PhoneResult {
    val raw = ask(model, goal, phonePolicy).trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    return parseProposal(raw)
}

// Only a complete assistant message may supply a proposal. Deltas are optional.
internal fun completedText(response: JSONObject, deltas: String): String {
    require(response.getString("status") == "completed" && response.isNull("error") && response.isNull("incomplete_details"))
    val output = response.getJSONArray("output")
    var text: String? = null
    for (i in 0 until output.length()) {
        val item = output.getJSONObject(i)
        if (item.getString("type") == "reasoning") continue
        require(text == null && item.getString("type") == "message" &&
            item.getString("role") == "assistant" && item.getString("status") == "completed")
        val parts = item.getJSONArray("content")
        require(parts.length() == 1 && parts.getJSONObject(0).getString("type") == "output_text")
        text = parts.getJSONObject(0).get("text") as String
    }
    val result = requireNotNull(text)
    require(result.isNotBlank() && result.length <= 60000 && (deltas.isEmpty() || result == deltas))
    return result
}

internal fun parseProposal(raw: String): PhoneResult {
    val fields = runCatching { JSONObject(raw) }.getOrNull()
        ?: return PhoneResult.Answer(raw.take(1400))
    if (fields.length() == 1 && fields.opt("answer") is String)
        return PhoneResult.Answer(fields.getString("answer").take(1400))
    if (fields.length() == 1 && fields.opt("command") is String) {
        val command = fields.getString("command")
        if (command.length > 300 || command.any { it.isISOControl() } || "://" in command)
            return PhoneResult.Answer("Try one short command without links.")
        val action = PhoneCommands.parse(command, emptyList(), null)
        if (action is PhoneResult.Preview && action.target in setOf(Destination.APP, Destination.CAMERA,
                Destination.WIFI, Destination.SETTINGS, Destination.TIMER, Destination.SEARCH, Destination.PLACE))
            return action
    }
    return PhoneResult.Answer("No supported action found. Try a single task.")
}
