package dev.glidecue

import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import com.google.mlkit.genai.common.FeatureStatus

class AccountActivity : ComponentActivity() {
    private val keyStore by lazy { GeminiKey(applicationContext) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            MaterialTheme(colorScheme = daylight) {
                Surface(Modifier.fillMaxSize(), color = daylight.background) {
                    Account()
                }
            }
        }
    }

    @Composable private fun Account() {
        val scope = rememberCoroutineScope()
        var secret by remember { mutableStateOf("") }
        var saved by remember { mutableStateOf(keyStore.saved()) }
        var monthly by remember { mutableStateOf(monthlyRequestLimit().toString()) }
        var unbilled by remember { mutableStateOf(false) }
        var accepted by remember { mutableStateOf(false) }
        var selected by remember { mutableStateOf(planModel().ifBlank { GeminiConfig.live }) }
        var advanced by remember { mutableStateOf(selected != GeminiConfig.live) }
        var status by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }

        fun runTask(progress: String, task: suspend () -> String) {
            if (busy) return
            busy = true
            status = progress
            scope.launch {
                try { status = task() }
                catch (e: CancellationException) { throw e }
                catch (e: AccountFailure) { status = e.notice }
                catch (_: java.net.SocketTimeoutException) { status = "Connection timed out. Check your network." }
                catch (_: java.net.SocketException) { status = "Connection closed. Please retry." }
                catch (_: java.io.IOException) { status = "Check your connection and try again." }
                catch (_: Exception) {
                    status = "Couldn’t access Android Keystore. Unlock the phone and try again."
                } finally { busy = false }
            }
        }
        var downloadable by remember { mutableStateOf(false) }
        fun checkNano(download: Boolean) {
            runTask(if (download) "Downloading Gemini Nano…" else "Checking this device…") {
                try {
                    val available = withContext(Dispatchers.IO) { nanoStatus(download) }
                    downloadable = available == FeatureStatus.DOWNLOADABLE
                    when (available) {
                        FeatureStatus.AVAILABLE -> {
                            chooseNano()
                            finish()
                            "Gemini Nano selected."
                        }
                        FeatureStatus.DOWNLOADABLE -> "Download the model to use it. Wi-Fi is recommended."
                        FeatureStatus.DOWNLOADING -> "Download in progress. Check again when it finishes."
                        else -> "Gemini Nano is unavailable here. Built-in commands still work."
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { "Couldn’t start Gemini Nano. Check device support and free storage." }
            }
        }
        Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ finish() }) { Icon(painterResource(R.drawable.sg_back), "Back to SkyGlide") }
                Text("Choose a model", style = MaterialTheme.typography.headlineMedium)
            }
            Text("On this phone", style = MaterialTheme.typography.titleLarge)
            Text("Use phone commands for free. Gemini Nano can also answer questions on supported devices. Only the words of your request go to Nano.")
            OutlinedButton({ choosePlanModel(null); finish() }, Modifier.fillMaxWidth(), enabled = !busy) {
                Text("Use built-in commands only")
            }
            Button({ checkNano(downloadable) }, Modifier.fillMaxWidth(), enabled = !busy) {
                Text(if (downloadable) "Download and use Gemini Nano" else "Check and use Gemini Nano")
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (planLimited(status)) PlanNotice() else if (status.isNotEmpty()) Text(status)
            Text("Google Gemini", style = MaterialTheme.typography.titleLarge)
            Text("Use your own Google AI Studio key. Unmatched requests send text to Google. Screen tasks require separate consent in the floating bar. Use public content only. Use a Free Tier project with billing off. SkyGlide cannot check billing.")
            OutlinedTextField(secret, { secret = it.take(201); unbilled=false }, singleLine=true,
                modifier=Modifier.fillMaxWidth(), visualTransformation=PasswordVisualTransformation(),
                label={ Text(if (saved) "Replace API key" else "Gemini API key") })
            val total = runCatching { monthlyAttempts().toString() }.getOrDefault("Check date")
            Text("This month · $total attempts on this phone. Includes retries. Resets on Pacific time.")
            OutlinedTextField(monthly, { next ->
                if (next.length <= 4 && next.all { it in '0'..'9' }) monthly = next
            }, singleLine=true, enabled=!busy, modifier=Modifier.fillMaxWidth(),
                label={ Text("Monthly request limit (0–3100)") })
            Text("Zero blocks new Gemini requests, including for saved keys. This is a request count, not a billing limit.")
            OutlinedButton({
                val limit = monthly.toIntOrNull()
                if (limit == null || limit !in 0..3100) status = "Choose 0 to 3100 attempts."
                else runTask("Saving limit…") {
                    val ok = withContext(Dispatchers.IO) {
                        getSharedPreferences("account", android.content.Context.MODE_PRIVATE).edit().putInt("monthLimit",limit).commit()
                    }
                    if (ok) "Monthly limit saved." else "Could not save limit. Check device storage."
                }
            }, enabled=!busy) { Text("Save request limit") }
            val counts = attemptCounts()
            Text("Today · ${counts.values.sum()} / 100 device attempts")
            Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(unbilled,{unbilled=it},enabled=!busy)
                Text("I checked that billing is disabled in AI Studio.")
            }
            Text(if (selected==GeminiConfig.live) "Automatic · Live for screen tasks, Flash-Lite for text and fallback" else "Manual · $selected")
            OutlinedButton({ advanced=!advanced }, enabled=!busy) {
                Text(if (advanced) "Hide model choices" else "Model choices and usage")
            }
            if (advanced) {
            Text("Live transcription · ${counts[GeminiConfig.transcription]} sessions today")
            GeminiConfig.models.forEach { model ->
                Row(Modifier.fillMaxWidth().clickable(enabled=!busy) { selected=model },verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(model==selected,{ selected=model },enabled=!busy)
                    Text("$model · ${counts[model]} today")
                }
            }
            Text("Local attempts since midnight Pacific. Live uses Flash-Lite for text-only questions and fallback. Helium is manual only.")
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(accepted,{accepted=it})
                Text("I am 18+ and agree to share my requests with Google. People may review them to improve Google products.")
            }
            Button({
                val limit = monthly.toIntOrNull()
                if (limit == null || limit !in 1..3100) status="Set a monthly request limit from 1 to 3100 to use Gemini."
                else if (!accepted) status="Read and accept the sharing terms first."
                else if (!unbilled) status="Check billing in Google AI Studio first."
                else if (secret.isBlank() && !saved) status="Enter your Gemini API key."
                else runTask("Saving…") {
                    val copy = secret.trim()
                    val choice = selected
                    secret = ""
                    withContext(Dispatchers.IO) {
                        if (copy.isNotEmpty()) keyStore.save(copy)
                        keyStore.read()
                    }
                    saved=true
                    getSharedPreferences("account", android.content.Context.MODE_PRIVATE).edit().putBoolean("unbilledProject",true).putInt("monthLimit",limit).apply()
                    choosePlanModel(choice)
                    finish()
                    "Saved."
                }
            }, Modifier.fillMaxWidth(),enabled=!busy) { Text("Use Gemini") }
            if (saved) OutlinedButton({
                runTask("Removing…") {
                    withContext(Dispatchers.IO) { keyStore.forget() }
                    secret=""; saved=false; accepted=false; unbilled=false
                    getSharedPreferences("account", android.content.Context.MODE_PRIVATE).edit().remove("unbilledProject").apply()
                    "Gemini key removed from this phone."
                }
            },enabled=!busy){ Text("Forget key") }
            OutlinedButton({ finish() },Modifier.fillMaxWidth()){ Text("Back to SkyGlide") }
        }
    }
}
