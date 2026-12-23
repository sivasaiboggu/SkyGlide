package dev.glidecue

import android.content.Intent
import android.net.Uri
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
    private val account by lazy { ChatAccount(applicationContext) }
    override fun onDestroy() {
        account.close()
        stopService(Intent(this, LoginSessionService::class.java))
        super.onDestroy()
    }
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
        var identity by remember { mutableStateOf(ChatAccount.Identity()) }
        val label = identity.label
        var authorizing by remember { mutableStateOf(false) }
        var checking by remember { mutableStateOf(true) }
        var models by remember { mutableStateOf(emptyList<Pair<String,String>>()) }
        var current by remember { mutableStateOf<Pair<String,String>?>(null) }
        var filter by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var broken by remember { mutableStateOf(false) }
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
                    status = "Couldn’t verify the session. Check your phone’s clock and selected account."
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
        fun signIn(renew: Boolean) {
            runTask("Finish in your browser, then return here.") {
                authorizing = true
                val service = Intent(this@AccountActivity, LoginSessionService::class.java)
                val browserFailed = java.util.concurrent.atomic.AtomicBoolean(false)
                try {
                    startForegroundService(service)
                    withContext(Dispatchers.IO) {
                        account.connect(renew) { uri -> runOnUiThread {
                            if (!isFinishing && !isDestroyed) runCatching {
                                startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
                            }.onFailure { browserFailed.set(true); account.cancel() }
                        } }
                    }
                    identity = withContext(Dispatchers.IO) { account.identity() }
                    choosePlanModel(null); filter = ""; models = emptyList(); current = null
                    if (identity.sharing) "Choose a model to get started." else ""
                } catch (e: java.net.SocketException) {
                    if (browserFailed.get()) throw AccountFailure("No browser opened. Set a default browser and try again.")
                    throw e
                } finally {
                    authorizing = false
                    stopService(service)
                }
            }
        }
        LaunchedEffect(identity, authorizing) {
            if (authorizing || !identity.sharing) return@LaunchedEffect
            try {
                models = withContext(Dispatchers.IO) { account.models() }
                current = models.firstOrNull { it.first == planModel() }
                status = if (models.isEmpty()) "No eligible models. Check your plan." else ""
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                status = (e as? AccountFailure)?.notice ?: "Could not load models. Try again."
            }
        }
        LaunchedEffect(Unit) {
            try { identity = withContext(Dispatchers.IO) { account.identity() } }
            catch (_: Exception) { broken = true; status = "Clear this unreadable session to reconnect." }
            finally { checking = false }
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
            Text("ChatGPT", style = MaterialTheme.typography.titleLarge)
            Text("Choosing a ChatGPT model sends unmatched Home requests and speech transcripts to ChatGPT. Phone tools stay on this device.")
            Text("Your plan limits apply. Sensitive actions require review.", style = MaterialTheme.typography.bodyMedium)
            if (checking) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (label.isEmpty() && !broken) {
                Button({ signIn(false) }, Modifier.fillMaxWidth().heightIn(min=54.dp), enabled = !busy) { Text("Continue with ChatGPT") }
                if (account.registered()) TextButton({
                    runTask("Switching…") { withContext(Dispatchers.IO) { account.forget() }; "Choose a new account when signing in." }
                },enabled = !busy) { Text("Use another ChatGPT account") }
                OutlinedButton({ finish() }, Modifier.fillMaxWidth()) { Text("Back to SkyGlide") }
            } else {
                Text(label, style = MaterialTheme.typography.titleMedium)
                if (!broken && !identity.sharing) {
                    Text("Plan access is off. You can request access or go back.")
                }
                if (!broken && identity.sharing) {
                    Text("Using ChatGPT plan")
                    Button({
                        runTask("Checking available models…") {
                            models = withContext(Dispatchers.IO) { account.models() }
                            current = models.firstOrNull { it.first == planModel() }
                            if (models.isEmpty()) "No eligible models. Check your plan." else ""
                        }
                    }, Modifier.fillMaxWidth(),enabled = !busy) { Text("List available models") }
                    if (models.isNotEmpty()) {
                        Text("Tap a model to use it on Home. This saves your choice immediately.")
                        fun selectModel(item: Pair<String, String>) {
                            choosePlanModel(item.first)
                            current = item
                        }
                        OutlinedTextField(filter, { filter=it }, label={ Text("Filter models") }, singleLine=true)
                        Column(Modifier.heightIn(max=178.dp).verticalScroll(rememberScrollState())) {
                            models.filter { it.second.contains(filter,true) }.forEach { item ->
                                Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { selectModel(item) },
                                    verticalAlignment=Alignment.CenterVertically) {
                                    RadioButton(current == item, { selectModel(item) },enabled = !busy)
                                    Text(item.second)
                                }
                            }
                        }
                        val active = current
                        val recommended = models.first()
                        Button({
                            selectModel(active ?: recommended)
                            finish()
                        }, Modifier.fillMaxWidth(), enabled = !busy) {
                            Text(if (active == null) "Use " + recommended.second + " on Home" else "Back to Home")
                        }
                    }
                }
                if (!broken) OutlinedButton({ signIn(true) }, enabled=!busy) {
                    Text(if (identity.sharing) "Reconnect" else "Request plan access")
                }
                OutlinedButton({
                    runTask("Signing out…") {
                        val revoked = withContext(Dispatchers.IO) { account.disconnect() }
                        broken=false; choosePlanModel(null); filter=""; identity=ChatAccount.Identity(); current=null; models=emptyList()
                        if (revoked) "Signed out." else "Cleared locally. Check the connection in ChatGPT Settings."
                    }
                },enabled=!busy) { Text("Sign out") }
            }
            if (authorizing) TextButton({ account.cancel() }) { Text("Cancel sign-in") }
            TextButton({ runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://chatgpt.com/settings/usage"))) } }) {
                Text("Manage usage in ChatGPT ↗")
            }
        }
    }
}
