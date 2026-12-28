package dev.glidecue

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

internal class GeminiKey(private val context: Context) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val encode = Base64.getUrlEncoder().withoutPadding()
    private val decode = Base64.getUrlDecoder()
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val name = "SkyGlideGeminiV1"
        (store.getKey(name, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    fun saved() = prefs.contains("googleV1")
    fun save(value: String) {
        if (value.startsWith("gemini-",true) || !value.matches(Regex("[A-Za-z0-9._-]{20,200}")))
            throw AccountFailure("Check the key you copied from Google AI Studio.")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val blob = cipher.iv + cipher.doFinal(value.toByteArray())
        check(prefs.edit().putString("googleV1",encode.encodeToString(blob)).commit())
    }
    fun read(): String {
        val secret = prefs.getString("googleV1",null) ?: throw AccountFailure("Save a Gemini key in Models.")
        val blob = decode.decode(secret)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 0, 12))
        return String(cipher.doFinal(blob,12,blob.size-12), Charsets.UTF_8)
    }
    fun forget() {
        check(prefs.edit().remove("googleV1").remove("selectedModel").commit())
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("SkyGlideGeminiV1") }
    }
}

// Retire local credentials on upgrade. No browser callback or remote revocation.
internal fun Context.retireLogin() {
    val prefs = getSharedPreferences("account",Context.MODE_PRIVATE)
    if (prefs.contains("session") || prefs.contains("client")) {
        prefs.edit().remove("session").remove("client").remove("selectedModel").apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("SkyGlideAccount") } }
    }
}

internal fun Context.planModel() = getSharedPreferences("account", Context.MODE_PRIVATE)
    .getString("selectedModel", null).orEmpty().takeIf { it in GeminiConfig.models }.orEmpty()

internal fun Context.choosePlanModel(model: String?) {
    getSharedPreferences("account", Context.MODE_PRIVATE).edit().remove("nano").putString("selectedModel", model).apply()
}

internal const val phonePolicy = """Return one JSON object. Answer questions with {"answer":"brief answer"}.
        For one device action reply with {"command":"..."} using only these commands:
        Open camera, Open settings, Open Wi-Fi, Open APP, Timer for N minutes,
        Find a place PLACE, Search for QUERY. Use exact user names. No URLs, credentials,
        sending, payment or destructive steps. Never claim to have acted. Ask if unclear."""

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
