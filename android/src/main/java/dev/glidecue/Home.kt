package dev.glidecue

import android.Manifest
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import android.os.SystemClock
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val paper = Color(0xfffff8ef)
private val ink = Color(0xff171e32)
private val cobalt = Color(0xff2055d5)
internal val daylight = lightColorScheme(primary = cobalt, background = paper, surface = paper,
    onBackground = ink, onSurface = ink, secondaryContainer = Color(0xffe6ecff), onSecondaryContainer = ink)
private enum class Page { HOME, TOOLS, SETTINGS }
private enum class Sheet { BROWSE, APPS, PLACE, TIMER, ACCESS, PRACTICE }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Home(host: Main) {
    val prefs = remember { host.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    val voice = host.voice
    val speaker = remember(host) { SpokenReply(host) }
    var readAnswers by remember { mutableStateOf(prefs.getBoolean("readAnswers", false)) }
    var duplex by remember { mutableStateOf(prefs.getBoolean("duplex", false)) }
    val overlap = remember { PlaybackOverlap() }
    var answering by remember { mutableStateOf(false) }
    fun silence() { speaker.stop(); answering = false }
    var phoneSpeech by remember { mutableStateOf(prefs.getBoolean("phoneSpeech", false)) }
    var continuous by remember { mutableStateOf(prefs.getBoolean("continuous", true)) }
    var speechLanguage by remember { mutableStateOf("") }
    var askDictation by remember { mutableStateOf(false) }
    var askSpeech by remember { mutableStateOf(false) }
    var pendingSource by remember { mutableStateOf(GuideSpeech.LOCAL) }
    val focus = LocalFocusManager.current
    var page by remember { mutableStateOf(Page.HOME) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var command by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<PhoneResult.Preview?>(null) }
    var selected by remember { mutableStateOf<LauncherApp?>(null) }
    var alternate by remember { mutableStateOf(false) }
    val choices = if (alternate) listOf("Dawn","Cove") else listOf("Tide","Reef")
    var last by remember { mutableStateOf<String?>(null) }
    var quick by remember { mutableStateOf(prefs.getBoolean("direct", true)) }
    var bubble by remember { mutableStateOf(prefs.getBoolean("bubble", true)) }
    val scope = rememberCoroutineScope()
    var automatic by remember { mutableStateOf(prefs.getBoolean("updates", true)) }
    var release by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    fun checkNow() {
        if (checking) return
        checking = true
        scope.launch {
            release = withContext(Dispatchers.IO) {
                try { checkRelease() } catch (_: Exception) { "Unavailable" }
            }
            checking = false
        }
    }
    LaunchedEffect(automatic) {
        while (automatic) {
            checkNow()
            delay(21_600_000L)
        }
    }
    fun releases() {
        val link = if (newerVersion(release, releaseTag)) "$releasePage/tag/$release" else releasePage
        runCatching { host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
            .onFailure { feedback = "Open SkyGlide releases on GitHub in a browser." }
    }
    var inFlight by remember { mutableStateOf<Job?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var model by remember { mutableStateOf(host.activeModel()) }
    fun cancelPlan() {
        generation++
        inFlight?.cancel()
        inFlight = null
    }
    var language by remember { mutableStateOf(prefs.getString("language", "").orEmpty()) }
    val scroll = rememberScrollState()
    val resultView = remember { BringIntoViewRequester() }
    var reviewDeadline by remember { mutableLongStateOf(0L) }
    var countdown by remember { mutableStateOf(0) }
    var policyOpen by remember { mutableStateOf(false) }
    fun review(task: PhoneResult.Preview) {
        countdown = 0
        if (task.risks().isNotEmpty()) {
            if (approvalMode(prefs, task.risks()) == "Never") {
                pending = null
                feedback = "Blocked by Action approvals."
                return
            }
            voice.stop()
            speaker.speak("Review this draft. Cancel to stop.") {}
        }
        pending = task
        reviewDeadline = SystemClock.elapsedRealtime() + 60_000L
    }
    var needsVoiceSetup by remember { mutableStateOf(false) }
    fun clear() {
        overlap.clear()
        silence()
        cancelPlan()
        needsVoiceSetup = false
        voice.stop()
        command = ""
        feedback = ""
        pending = null
        last = null
        selected = null
        focus.clearFocus()
    }
    fun go(to: Page) {
        clear()
        page = to
        sheet = null
    }
    fun show(to: Sheet) {
        silence()
        cancelPlan()
        voice.stop()
        focus.clearFocus()
        pending = null
        selected = null
        sheet = to
    }
    fun account() {
        clear()
        host.startActivity(Intent(host, AccountActivity::class.java))
    }
    fun talk() {
        clear()
        host.startActivity(Intent(host, TalkActivity::class.java))
    }
    fun confirm() {
        val one = pending ?: return
        if (SystemClock.elapsedRealtime() >= reviewDeadline) {
            clear()
            feedback = "Preview expired. Ask again to review."
            return
        }
        if (one.risks().isNotEmpty()) {
            if (countdown != 0 || approvalMode(prefs, one.risks()) == "Never") return
            voice.stop()
            val turn = generation
            countdown = 3
            scope.launch {
                for (seconds in 3 downTo 1) {
                    if (turn != generation || pending !== one) return@launch
                    countdown = seconds
                    delay(1000)
                }
                if (turn != generation || pending !== one) return@launch
                countdown = 0
                if (!host.hasWindowFocus() || SystemClock.elapsedRealtime() >= reviewDeadline ||
                    approvalMode(prefs, one.risks()) == "Never") { clear(); return@launch }
                clear()
                feedback = host.executePhoneAction(one, null)
            }
            return
        }
        val app = selected
        if (continuous && voice.running) {
            pending = null
            selected = null
            command = ""
            focus.clearFocus()
        } else clear()
        feedback = host.executePhoneAction(one, app)
    }
    lateinit var resumeVoice: () -> Unit
    var recentAnswer by remember { mutableStateOf("") }
    fun present(result: PhoneResult, explicit: Boolean = false, repeat: Boolean = false, localNote: Boolean = false) {
        when (result) {
            is PhoneResult.Answer -> {
                feedback = result.text
                if (!localNote) recentAnswer = if (privateText(result.text)) "" else result.text.take(420)
                if ((readAnswers || repeat) && !privateText(result.text)) {
                    val resume = voice.running && continuous
                    val simultaneous = resume && duplex && pendingSource == GuideSpeech.LOCAL
                    if (!simultaneous) voice.stop() else overlap.begin()
                    answering = true
                    speaker.speak(result.text) {
                        answering = false
                        if (simultaneous) overlap.end(SystemClock.elapsedRealtime())
                        if (resume && !simultaneous && host.hasWindowFocus() &&
                            host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) resumeVoice()
                    }
                }
            }
            is PhoneResult.Practice -> {
                last = result.name
                page = Page.TOOLS
                if (result.open) show(Sheet.PRACTICE)
                feedback = "${result.name} is highlighted below."
            }
            is PhoneResult.Preview -> {
                if (result.target == Destination.APP) {
                    val match = host.resolveLauncher(result.value)
                    if (match != null) {
                        selected = match
                        review(result.copy(description = "Open " + match.title))
                        if (quick && result.immediate(match.component.packageName, explicit)) confirm()
                        return
                    }
                    command = "Open ${result.value}"
                    show(Sheet.APPS)
                } else {
                    review(result)
                    if (quick && result.risks().isEmpty() && result.immediate(explicit = explicit))
                        confirm()
                }
            }
            PhoneResult.Unknown -> feedback = "Try a phone tool or choose a model for more requests."
        }
    }
    fun submit(text: String, spoken: Boolean = false) {
        focus.clearFocus()
        val reviewOverlap = spoken && overlap.consume(SystemClock.elapsedRealtime())
        if (!spoken) overlap.clear()
        silence()
        if (!spoken || !continuous) voice.stop()
        voiceStopReason(text)?.let { clear(); feedback = it; return }
        if (text.isBlank()) { feedback = "What can I do on your phone?"; return }
        if (endConversation(text)) { clear(); return }
        if (reviewOverlap) {
            voice.stop()
            cancelPlan()
            pending = null
            selected = null
            command = if (privateText(text)) "" else text.take(200)
            feedback = "Speech overlapped playback. Review the text before pressing Run."
            return
        }
        if (spoken && pending != null) return
        if (inFlight != null) return
        cancelPlan()
        pending = null
        selected = null
        feedback = ""
        if (text.length > 200) { feedback = "Try a shorter request."; return }
        if (Regex("""(?i)^on (?:my |the )?(?:pc|computer|windows)\b""").containsMatchIn(text.trim())) {
            voice.stop()
            command = ""
            val app = desktopRequest(text)
            if (app == null) feedback = "Try “On my PC, open Calculator”. Only Calculator, Notepad and Paint are supported."
            else host.startActivity(Intent(host, PhoneLink::class.java).putExtra("desktop", app))
            return
        }
        if (repeatAnswer(text)) {
            command = ""
            if (recentAnswer.isEmpty()) feedback = "No recent answer to repeat."
            else present(PhoneResult.Answer(recentAnswer), repeat = true)
            return
        }
        reviewedHandoff(text)?.let {
            voice.stop()
            command = ""
            present(it, explicit = true)
            return
        }
        host.localNote(text)?.let {
            command = ""
            present(PhoneResult.Answer(it), localNote = true)
            return
        }
        if (screenRead(text)) {
            feedback = "Open the floating SkyGlide bar over the app and choose Read this screen."
            return
        }
        diagramRequest(text)?.let {
            clear()
            host.startActivity(Intent(host, StudioActivity::class.java).putExtra("diagram", it))
            return
        }
        val routine = host.localRoutine(text)
        if (routine != null && routine.plan == null) {
            command = ""
            feedback = routine.message
            return
        }
        command = routine?.plan ?: scopedCommand(mixedLocalCommand(text.trim()))
        if (wantsWatch(command)) {
            feedback = if (watchLabel(command) == null) "Choose one non-private label, like “Watch for Downloads”."
                else "Tap Glide over the app you want to watch and repeat the request."
            return
        }
        if (isSequence(command)) {
            voice.stop()
            feedback = host.runPhonePlan(command, quick)
            if (feedback.isEmpty()) command = ""
            return
        }
        if (page != Page.TOOLS && panelCommand(command, 0) != null &&
            !command.startsWith("open ", true) && !command.startsWith("where is ", true)) {
            feedback = if (Cue.active == null) "Set up Glide and enable Accessibility to control another app."
                else "Tap Glide over the app you want to control, or say “Open Settings then scroll down”."
            return
        }
        val chosen = host.activeModel()
        // Apply the same local destination checks to both routes.
        val local = PhoneCommands.parse(command, choices, last)
        if (page == Page.TOOLS || chosen.isBlank() || local != PhoneResult.Unknown) {
            present(local, explicit = true)
            return
        }
        val ticket = generation
        val goal = command
        feedback = "Asking ${if (model == nanoName) nanoName else "Gemini"}…"
        inFlight = scope.launch {
            try {
                val proposal = withContext(Dispatchers.IO) {
                    host.askSelected(chosen, goal)
                }
                if (generation == ticket && host.activeModel() == chosen &&
                    host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && host.hasWindowFocus()) {
                    feedback = ""
                    present(proposal)
                } else if (ticket == generation) feedback = "Focus changed. Ask again."
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ticket == generation) feedback = (e as? AccountFailure)?.notice
                    ?: if (chosen == nanoName) "Check Gemini Nano in Models." else "Check your connection or reconnect Gemini."
            } finally { if (ticket == generation) inFlight = null }
        }
    }
    resumeVoice = { voice.start(pendingSource, continuous) { submit(it, true) } }
    fun begin() {
        if (host.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
            (pendingSource == GuideSpeech.LOCAL || phoneSpeech)) {
            clear()
            voice.start(pendingSource, continuous) { submit(it, true) }
        }
    }
    var micAllowed by remember { mutableStateOf(host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val setupPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micAllowed = granted
        needsVoiceSetup = !granted
        feedback = if (granted) "Microphone allowed. Tap the mic when you’re ready."
            else "Allow microphone access in App info or keep typing."
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micAllowed = granted
        if (granted) host.window.decorView.post { if (!host.isFinishing) begin() } else {
            needsVoiceSetup = true
            feedback = "Microphone access is off. Allow it in App info or keep typing."
        }
    }
    fun dictate() {
        if (inFlight!=null || command.isNotBlank() || voice.running || model !in GeminiConfig.models) return
        if (host.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            setupPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        clear()
        val selectedModel=model
        val ticket=generation
        feedback="Connecting for speech only…"
        inFlight=scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    GeminiClient(host.applicationContext).dictate(selectedModel,speechLanguage) { text, final ->
                        withContext(Dispatchers.Main) {
                            if (ticket==generation) {
                                if (final) command=text
                                feedback=when {
                                    final -> "Review the transcript above. Nothing has run."
                                    text.isBlank() -> "Listening · tap Stop to cancel"
                                    else -> speechCaption(text)
                                }
                            }
                        }
                    }
                }
            } catch(e:AccountFailure) {
                if (ticket==generation) feedback=e.notice
            } catch(e:kotlinx.coroutines.TimeoutCancellationException) {
                if (ticket==generation) feedback="Speech session expired. Tap Live transcription again."
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(_:Exception) {
                if(ticket==generation) feedback="Could not transcribe. Check the microphone, internet and model access."
            } finally { if(ticket==generation) inFlight=null }
        }
    }
    fun mic() {
        if (answering || voice.running || inFlight != null) { clear(); return }
        clear()
        pendingSource = speechRoute(phoneSpeech, GuideSpeech.LOCAL.available(host),
            GuideSpeech.SYSTEM.available(host)) ?: GuideSpeech.LOCAL
        if (!pendingSource.available(host)) {
            if (!phoneSpeech && GuideSpeech.SYSTEM.available(host)) askSpeech = true
            else {
                needsVoiceSetup = true
                feedback = "No speech service is ready. Check Voice settings or type a request."
            }
        } else if (host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun edit(text: String) {
        if (text != command && text.length <= 200) {
            voice.stop()
            cancelPlan()
            command = text
            needsVoiceSetup = false
            feedback = ""
            pending = null
            selected = null
        }
    }
    BackHandler(enabled = page != Page.HOME || inFlight != null || voice.running || pending != null) {
        if (inFlight != null || voice.running || pending != null) clear() else go(Page.HOME)
    }
    DisposableEffect(host) {
        voice.onSpeechStart = {
            if (overlap.onset(SystemClock.elapsedRealtime())) {
                silence()
                feedback = "Interrupted · checking the words…"
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                overlap.clear()
                silence()
                voice.stop()
                if (inFlight != null) feedback = "Request stopped."
                cancelPlan()
                pending = null
                selected = null
                sheet = null
            } else if (event == Lifecycle.Event.ON_RESUME) {
                micAllowed = host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                model = host.activeModel()
                bubble = prefs.getBoolean("bubble", true)
                quick = prefs.getBoolean("direct", true)
                language = prefs.getString("language", "").orEmpty()
            }
        }
        host.lifecycle.addObserver(observer)
        onDispose { voice.onSpeechStart = null; speaker.close(); host.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(reviewDeadline, pending) {
        if (pending != null) {
            delay((reviewDeadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            if (pending != null && SystemClock.elapsedRealtime() >= reviewDeadline) {
                pending = null
                selected = null
                feedback = "Preview expired. Ask again to review."
            }
        }
    }
    LaunchedEffect(page) { scroll.scrollTo(0) }
    LaunchedEffect(voice.running) {
        if (voice.running) scroll.animateScrollTo(0)
    }
    LaunchedEffect(pending, feedback) {
        if (pending != null || feedback.isNotBlank()) {
            withFrameNanos { }
            resultView.bringIntoView()
        }
    }
    MaterialTheme(colorScheme = if (page == Page.TOOLS) colors else daylight) {
        if (askDictation) AlertDialog(
            onDismissRequest={ askDictation=false },
            title={ Text("Stream microphone audio to Google?") },
            text={ Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Google may use free-tier audio to improve products and human reviewers may see it. Only use public speech and a project with billing disabled. No screen is shared. Stop cancels. One final phrase becomes an editable draft.")
                for ((tag,label) in listOf("" to "Auto · mixed speech","en-IN" to "English (India)","en-US" to "English (US)","hi-IN" to "हिन्दी","te-IN" to "తెలుగు")) {
                    TextButton({ speechLanguage=tag }) { Text(if(tag==speechLanguage) "✓ $label" else label) }
                }
            } },
            confirmButton={ TextButton({ askDictation=false; dictate() }) { Text("Start transcription") } },
            dismissButton={ TextButton({ askDictation=false }) { Text("Cancel") } })
        if (askSpeech) AlertDialog(
            onDismissRequest = { askSpeech = false },
            title = { Text("Use your phone’s speech service?") },
            text = { Text("It may send audio to its provider. SkyGlide listens in repeated turns while open. Tap Stop or say “Stop” to finish. Change this in Settings.") },
            confirmButton = {
                TextButton({
                    askSpeech = false
                    phoneSpeech = true
                    prefs.edit { putBoolean("phoneSpeech", true) }
                    if (page != Page.SETTINGS) mic()
                }) { Text(if (page == Page.SETTINGS) "Use phone speech" else "Use and listen") }
            },
            dismissButton = { TextButton({ askSpeech = false }) { Text("Cancel") } }
        )
        val palette = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = palette.background) {
            BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
                // Leave the composer, setup button and account choices visible on small phones.
                val heroLimit = (maxHeight - 362.dp).coerceAtLeast(170.dp)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    AnimatedVisibility(visible = voice.running, enter = fadeIn() + expandVertically(), exit = fadeOut()) {
                        Surface(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                            shape = RoundedCornerShape(32.dp), color = ink, contentColor = Color.White, shadowElevation = 5.dp) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Image(painterResource(R.drawable.icon), null, Modifier.size(30.dp))
                                AndroidView({ voice.meter }, Modifier.size(44.dp, 26.dp))
                                Text(if (pending != null) "Awaiting review · say Stop to cancel" else voice.caption, Modifier.weight(1f), maxLines = 2)
                                Button({ clear() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xffb12a2e))) { Text("Stop") }
                            }
                        }
                    }
                    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(scroll)
                        .padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        key(page) {
                            if (page == Page.HOME) {
                                Hero({ go(Page.SETTINGS) }, voice.phase, pending != null || feedback.isNotBlank(), heroLimit)
                            } else Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ go(Page.HOME) }) { Icon(painterResource(R.drawable.sg_back), "Back") }
                                Text(if (page == Page.TOOLS) "Phone tools" else "Settings", style = MaterialTheme.typography.headlineSmall)
                            }
                            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (page == Page.HOME && newerVersion(release, releaseTag) && !voice.running) {
                                    TextButton({ releases() }) { Text("Update available · $release ↗") }
                                }
                                if (page==Page.HOME && model in GeminiConfig.models && command.isBlank() &&
                                    inFlight==null && pending==null && !voice.running && !answering) {
                                    TextButton({ askDictation=true }) { Text("Live transcription · English / हिन्दी / తెలుగు") }
                                }
                                if (page != Page.SETTINGS) {

                                    Surface(shape = RoundedCornerShape(28.dp), shadowElevation = 5.dp,
                                        border = BorderStroke(1.dp, Color(0xffd3e1f5)),
                                        color = if (page == Page.HOME) Color.White else colors.surface) {
                                        Column(Modifier.padding(10.dp)) {
                                            TextField(command, ::edit, Modifier.fillMaxWidth(),
                                                placeholder = { Text("Ask me to do something…") },
                                                singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                                keyboardActions = KeyboardActions(onSend = { submit(command) }),
                                                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                                                    unfocusedContainerColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                TextButton({ account() }, Modifier.weight(1f)) {
                                                    Icon(painterResource(R.drawable.sg_layers), null)
                                                    Text(if (page == Page.TOOLS) "Tools" else model.ifBlank { "Choose a model" }, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp))
                                                    Icon(painterResource(R.drawable.sg_chevron), null, Modifier.size(16.dp))
                                                }
                                                val micColor by animateColorAsState(
                                                    if (voice.running) Color(0xffb12a2e) else palette.primary,
                                                    tween(180), label = "Microphone state"
                                                )
                                                IconButton({ mic() },
                                                    modifier = Modifier.background(micColor.copy(alpha = .10f), RoundedCornerShape(24.dp))) {
                                                    Icon(painterResource(if (answering || voice.running || inFlight != null) R.drawable.sg_stop else R.drawable.sg_mic), when {
                                                        answering -> "Stop reading"
                                                        voice.running -> "Stop listening"
                                                        inFlight != null -> "Stop request"
                                                        else -> if (continuous) "Speak until stopped" else "Speak once"
                                                    }, tint = if (voice.running && page == Page.TOOLS) Color(0xffffb4ab) else micColor)
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                FilledIconButton({ submit(command) }, Modifier.size(48.dp), enabled = command.isNotBlank() && inFlight == null) {
                                                    Icon(painterResource(R.drawable.sg_send), "Run")
                                                }
                                            }
                                        }
                                    }
                                    AnimatedVisibility(visible = !voice.running && voice.caption.isNotBlank()) {
                                        Column {
                                            Text(voice.caption, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                                            Row {
                                                TextButton({ go(Page.SETTINGS) }) { Text("Voice settings") }
                                                if (!phoneSpeech && GuideSpeech.SYSTEM.available(host)) {
                                                    TextButton({ askSpeech = true }) { Text("Try phone speech") }
                                                }
                                            }
                                        }
                                    }
                                    if (pending != null || feedback.isNotBlank()) Column(
                                        Modifier.fillMaxWidth().bringIntoViewRequester(resultView),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (feedback.isNotBlank()) key(feedback) {
                                            val arrive = remember { Animatable(0f) }
                                            LaunchedEffect(Unit) { arrive.animateTo(1f, tween(240)) }
                                            Surface(Modifier.fillMaxWidth().graphicsLayer {
                                                translationY = 8.dp.toPx()*(1f-arrive.value)
                                                alpha = .55f + .45f*arrive.value
                                            }, shape = RoundedCornerShape(18.dp), color = palette.secondaryContainer) {
                                                if (planLimited(feedback)) PlanNotice() else Text(feedback, Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                                    color = palette.onSecondaryContainer, style = MaterialTheme.typography.titleMedium)
                                            }
                                        }
                                        if (needsVoiceSetup) {
                                            TextButton({
                                                host.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", host.packageName, null)))
                                            }) { Text("Open app permissions") }
                                            TextButton({ go(Page.SETTINGS) }) { Text("Check voice settings") }
                                        }
                                        pending?.let { task ->
                                            val reveal = remember { Animatable(0f) }
                                            LaunchedEffect(Unit) { reveal.animateTo(1f, tween(230)) }
                                            ElevatedCard(Modifier.fillMaxWidth().graphicsLayer {
                                                translationY = 12.dp.toPx()*(1f-reveal.value)
                                                alpha = .65f + .35f*reveal.value
                                            }) {
                                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text("Review before opening", color = palette.primary, style = MaterialTheme.typography.labelLarge)
                                                    Text(task.description, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                                        style = MaterialTheme.typography.titleMedium)
                                                    selected?.let { Text(it.component.packageName) }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Button(::confirm, enabled = countdown == 0) { Text(if (countdown > 0) "Opening in $countdown" else "Confirm") }
                                                        TextButton({ pending = null; selected = null; command = ""; feedback = "" }) { Text("Cancel") }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                when (page) {
                                    Page.HOME -> {
                                        Button({
                                            when {
                                                inFlight != null || voice.running -> clear()
                                                Cue.active == null -> show(Sheet.ACCESS)
                                                else -> {
                                                    val next = !bubble
                                                    Cue.active?.showBubble(next)
                                                    bubble = next
                                                    if (next) host.moveTaskToBack(true)
                                                }
                                            }
                                        }, Modifier.fillMaxWidth().animateContentSize().heightIn(min = 56.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = ink)) {
                                            Text(when {
                                                voice.running -> "Stop listening"
                                                inFlight != null -> "Stop request"
                                                !host.connected -> "Set up Glide"
                                                bubble -> "Hide Glide"
                                                else -> "Show Glide"
                                            }, fontSize = 17.sp)
                                        }
                                        Text(if (host.connected && bubble) "Tap the logo over another app" else "Use Glide over your apps",
                                            Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                                            style = MaterialTheme.typography.bodyMedium, color = Color(0xff66616b))
                                    }
                                    Page.TOOLS -> {
                                        Tools(choices, last,
                                            { show(it) }, { submit(it) }, { clear(); alternate = !alternate }, {
                                                val today = LocalDate.now()
                                                clear()
                                                DatePickerDialog(host, { _, y, m, d ->
                                                    val date = LocalDate.of(y, m + 1, d)
                                                    review(PhoneResult.Preview(Destination.CALENDAR, date.toString(), "Draft a calendar event on $date at 9 AM"))
                                                }, today.year, today.monthValue - 1, today.dayOfMonth).show()
                                            })
                                        Action("Plan a focus session") { host.startActivity(Intent(host, FocusActivity::class.java)) }
                                        Action("Connect to Windows") { host.startActivity(Intent(host, CompanionActivity::class.java)) }
                                        Action("Assistant setup") { go(Page.SETTINGS) }
                                    }
                                    Page.SETTINGS -> {
                                        Heading("Models")
                                        Setting(R.drawable.sg_send, "Choose a model", model.ifBlank { "Phone commands · No account required" }) {
                                            host.startActivity(Intent(host, AccountActivity::class.java))
                                        }
                                        Heading("Assistant")
                                        Setting(R.drawable.sg_tune, "Screen access", if (host.connected) "Connected" else "Set up") { show(Sheet.ACCESS) }
                                        Text("Glide can mark visible labels or show notes. Your screen stays on your phone.",
                                            style = MaterialTheme.typography.bodyMedium)
                                        Setting(R.drawable.sg_grid, "Phone tools", "Shortcuts, practice and pairing") { go(Page.TOOLS) }
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Quick navigation")
                                                Text("Open common apps, start timers and navigate directly. Glide checks suggested actions too. Review private or unfamiliar destinations.",
                                                    style = MaterialTheme.typography.bodySmall)
                                            }
                                            Switch(quick, { quick = it; prefs.edit { putBoolean("direct", it) } },
                                                Modifier.semantics { contentDescription = "Quick navigation" })
                                        }
                                        Setting(R.drawable.sg_tune, "Read one screen", "Optional Android screen sharing · local text only") {
                                            clear()
                                            host.startActivity(Intent(host, ProjectionConsent::class.java))
                                        }
                                        Setting(R.drawable.sg_tune, "Scan PC code", "Pair or reopen a session. Try “On my PC, open Calculator”.") {
                                            clear()
                                            host.startActivity(Intent(host, PhoneLink::class.java))
                                        }
                                        TextButton({ policyOpen = !policyOpen }) { Text("Action approvals") }
                                        if (policyOpen) {
                                            Text("Sensitive steps require confirmation and a three-second cancel window. Passwords, payments and blocked controls still require manual completion.")
                                            for (risk in Risk.entries) {
                                                val key = "risk_" + risk.name
                                                var mode by remember(key) { mutableStateOf(approvalMode(prefs, listOf(risk))) }
                                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                    Text(risk.label, Modifier.weight(1f))
                                                    TextButton({
                                                        mode = if (mode == "Ask") "Never" else "Ask"
                                                        prefs.edit { putString(key, mode) }
                                                    }) { Text(mode) }
                                                }
                                            }
                                        }
                                        Heading("Voice")
                                        Setting(R.drawable.sg_mic, "Microphone test", "Voice Doctor · English, Hindi and Telugu") {
                                            voice.stop()
                                            host.startActivity(Intent(host, MicTest::class.java))
                                        }
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Continuous listening")
                                                Text("Say Stop or tap the square to finish. Wait for a reply before the next request. The floating guide stays in one window.",
                                                    style = MaterialTheme.typography.bodySmall)
                                            }
                                            Switch(continuous, { continuous = it; prefs.edit { putBoolean("continuous", it) } },
                                                Modifier.semantics { contentDescription = "Continuous listening" })
                                        }
                                        Setting(R.drawable.sg_mic, "Microphone", if (micAllowed) "Allowed" else "Allow microphone") {
                                            if (!micAllowed && !needsVoiceSetup) setupPermission.launch(Manifest.permission.RECORD_AUDIO)
                                            else host.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", host.packageName, null)))
                                        }
                                        if (needsVoiceSetup) Text("Microphone access is off. Tap Microphone again to open App info.")
                                        Setting(R.drawable.sg_mic, "Read answers aloud",
                                            if (readAnswers) "On · installed voice" else "Off · text only") {
                                            readAnswers = !readAnswers
                                            prefs.edit { putBoolean("readAnswers", readAnswers) }
                                            if (!readAnswers) silence()
                                        }
                                        Setting(R.drawable.sg_mic, "Duplex with headphones",
                                            if (duplex) "On · local continuous speech can interrupt a reply. Check overlapping words." else "Off · requires local continuous speech and spoken replies") {
                                            clear()
                                            overlap.clear()
                                            duplex = !duplex
                                            prefs.edit { putBoolean("duplex", duplex) }
                                        }
                                        Setting(R.drawable.sg_mic, "Home voice", if (phoneSpeech) "Phone service · may use network" else
                                            if (GuideSpeech.LOCAL.available(host)) "On device · private" else "On-device speech unavailable") {
                                            if (phoneSpeech) {
                                                phoneSpeech = false
                                                prefs.edit { remove("phoneSpeech") }
                                            } else askSpeech = true
                                        }
                                        Text(if (phoneSpeech) "Tap Home voice to switch back to on-device speech."
                                            else "Tap Home voice to choose the phone service. No screen access needed.")
                                        for ((code, label) in listOf("" to "Device default", "en-IN" to "English (India)", "hi-IN" to "हिन्दी", "te-IN" to "తెలుగు")) {
                                            Row(Modifier.fillMaxWidth().clickable {
                                                language = code
                                                prefs.edit { putString("language", code) }
                                            }, verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(language == code, { language = code; prefs.edit { putString("language", code) } })
                                                Text(label)
                                            }
                                        }
                                        Action("Voice setup and speech test") { talk() }
                                        Setting(R.drawable.sg_mic, "LiquidLilly call",
                                            "Open your own local server on port 8765. Start and end audio in the browser. No device control.") {
                                            clear()
                                            go(Page.HOME)
                                            submit("Open LiquidLilly")
                                        }
                                        Action("Practice SkyGlide in your browser ↗") {
                                            go(Page.HOME)
                                            submit("Open SkyGlide practice in browser")
                                        }
                                        Heading("App updates")
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text("Check GitHub automatically", Modifier.weight(1f))
                                            Switch(automatic, { automatic = it; prefs.edit { putBoolean("updates", it) } },
                                                Modifier.semantics { contentDescription = "Automatic updates" })
                                        }
                                        Text(when {
                                            checking -> "Checking for updates…"
                                            release == releaseTag -> "Up to date · $releaseTag"
                                            release == "Unavailable" -> "Update check unavailable. Try again later."
                                            release.isBlank() -> releaseTag
                                            else -> "Available · $release"
                                        })
                                        Row {
                                            TextButton({ checkNow() }, enabled = !checking) { Text("Check now") }
                                            TextButton({ releases() }) { Text("Releases ↗") }
                                        }
                                        if (newerVersion(release, releaseTag)) {
                                            Text("Test APK · The signing key can change between previews. Keep existing data on a separate profile.")
                                            Action("Download $release APK ↗") {
                                                apkDownload(release)?.let { link ->
                                                    runCatching { host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                                                        .onFailure { releases() }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        sheet?.let { dialog ->
            HomeDialog(dialog, host, last, command, { sheet = null }, {
                sheet = null
                submit(it)
            }, { app ->
                sheet = null
                selected = app
                command = "Open ${app.title}"
                review(PhoneResult.Preview(Destination.APP, app.title, command))
            }, { go(Page.SETTINGS) })
        }
    }
}

@Composable
private fun Action(label: String, click: () -> Unit) {
    FilledTonalButton(click, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(16.dp)) {
        Text(label, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(top = 10.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Setting(icon: Int, label: String, detail: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = action)
        .heightIn(min = 60.dp).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(painterResource(R.drawable.sg_chevron), null, Modifier.size(18.dp).graphicsLayer { rotationZ = -90f })
    }
}

@Composable
private fun Hero(settings: () -> Unit, phase: HomeVoice.Phase, hasResult: Boolean, limit: androidx.compose.ui.unit.Dp) {
    val listening = phase == HomeVoice.Phase.READY
    val flight = remember { Animatable(0f) }
    LaunchedEffect(Unit) { flight.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Reserve space for the answer instead of pushing it below the keyboard.
        val expanded = (maxWidth * 1.04f).coerceIn(222.dp, 375.dp).coerceAtMost(limit)
        val pictureHeight by animateDpAsState(
            if (hasResult || phase != HomeVoice.Phase.IDLE) 136.dp else expanded,
            tween(275, easing = FastOutSlowInEasing), label = "Make room for response"
        )
        val lift by animateFloatAsState(if (listening) 1f else 0f, tween(340), label = "Voice lift")
        Box(Modifier.fillMaxWidth().height(pictureHeight).clipToBounds().background(
            Brush.verticalGradient(listOf(Color(0xffa6cbff), Color(0xffe9e7ff), paper)))) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val drift = 1f - flight.value
                fun hill(x: Float, y: Float, radius: Float, light: Long, deep: Long, speed: Float) {
                    val r = radius*w
                    val center = Offset(x*w, y*h + drift*speed*h)
                    drawCircle(Brush.radialGradient(listOf(Color(light), Color(deep)),
                        center - Offset(r*.34f, r*.64f), r*1.6f), r, center)
                }
                // Layered dunes move at different speeds during the short arrival.
                hill(.94f, .89f, .37f, 0xffffad90, 0xffed7374, .12f)
                hill(.10f, .93f, .36f, 0xffffeda4, 0xffffbc78, .17f)
                hill(.60f, 1.10f, .48f, 0xffd1cbff, 0xff9785df, .21f)
                hill(.93f, 1.15f, .44f, 0xffaaebeb, 0xff559aca, .26f)
                hill(.20f, 1.33f, .56f, 0xffffc2ac, 0xffff9371, .30f)
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, paper), startY=h*.77f, endY=h))
                val center = Offset(w*.5f, h*.54f - 6.dp.toPx()*lift)
                val r = h * (.275f + lift*.035f)
                drawCircle(Brush.radialGradient(listOf(Color(0x99ffffff),Color.Transparent),center,r*1.24f),r*1.24f,center)
                drawCircle(Color.White.copy(alpha=.42f),r*.85f,center)
                for (i in 0..2) {
                    drawCircle(Color.White.copy(alpha=flight.value*.94f), (1.5f+i*.45f).dp.toPx(),
                        Offset((.16f+i*.04f)*w,(.45f-.04f*i)*h))
                }
                if (lift > 0f) drawArc(Color(0xff2055d5).copy(alpha = lift), -90f, 360f*lift,
                    false, center - Offset(h*.26f, h*.26f),
                    androidx.compose.ui.geometry.Size(h*.52f, h*.52f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
            Image(painterResource(R.drawable.icon), "Glide", Modifier.align(Alignment.Center)
                .size(pictureHeight * .45f).graphicsLayer {
                    val progress = flight.value
                    scaleX = .78f + .22f*progress + .06f*lift
                    scaleY = scaleX
                    translationX = -96.dp.toPx()*(1f-progress)
                    translationY = size.height*.10f + 32.dp.toPx()*(1f-progress) - 6.dp.toPx()*lift
                    rotationZ = -22f*(1f-progress) + 8f*lift
                })
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("SkyGlide", Modifier.weight(1f).padding(start = 2.dp), fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-.7).sp)
                FilledIconButton(settings, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = paper, contentColor = ink)) {
                    Icon(painterResource(R.drawable.sg_tune), "Settings")
                }
            }
        }
    }
    if (hasResult && phase == HomeVoice.Phase.IDLE) return
    Text(phase.heading, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.SemiBold,
        fontSize = 31.sp, lineHeight = 42.sp, letterSpacing = (-1.3).sp)
    Text(when (phase) {
        HomeVoice.Phase.IDLE -> "What can I do on your phone?"
        HomeVoice.Phase.READY -> "Say “Stop” when you’re done."
        HomeVoice.Phase.THINKING -> "Checking your request on this device."
        else -> "Wait for the listening signal."
    },
        Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 22.dp),
        textAlign = TextAlign.Center, color = Color(0xff525965), fontSize = 17.sp)
}

@Composable
private fun Tools(choices: List<String>, last: String?,
                  show: (Sheet) -> Unit, run: (String) -> Unit, change: () -> Unit, calendar: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((name, icon) in listOf("Timer" to R.drawable.sg_clock, "Find a place" to R.drawable.sg_place, "Pick a date" to R.drawable.sg_day)) {
            Surface(onClick = {
                when (icon) {
                    R.drawable.sg_clock -> show(Sheet.TIMER)
                    R.drawable.sg_place -> show(Sheet.PLACE)
                    else -> calendar()
                }
            }, modifier = Modifier.weight(1f), color = colors.surface, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(icon), null, tint = colors.primary)
                    Text(name, Modifier.padding(top = 6.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ show(Sheet.BROWSE) }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Browse commands") }
        OutlinedButton({ show(Sheet.APPS) }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("My apps") }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Practice list", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        TextButton(change) { Text("Change list") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        choices.forEachIndexed { i, label ->
            val chosen = label == last
            val elevation by animateFloatAsState(if (chosen) -4f else 0f, tween(240), label = "Practice lift")
            val outline by animateColorAsState(if (chosen) colors.primary else Color.Transparent, label = "Practice selection")
            Surface(onClick = { run("Open $label") }, modifier = Modifier.weight(1f).graphicsLayer { translationY = elevation.dp.toPx() }.semantics { selected = chosen },
                color = colors.surface, shape = RoundedCornerShape(20.dp), border = BorderStroke(3.dp, outline)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Landscape(i == 0, label == "Dawn" || label == "Cove")
                    Text(label, Modifier.padding(12.dp), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (phrase in listOf("Where is ${choices.first()}?", "Open it", "Open ${choices.last()}")) {
            FilledTonalButton({ run(phrase) }, Modifier.weight(1f).heightIn(min = 52.dp),
                contentPadding = PaddingValues(6.dp), shape = RoundedCornerShape(14.dp)) {
                Text(phrase, textAlign = TextAlign.Center)
            }
        }
    }
    Heading("Android shortcuts")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (label in listOf("Camera","Wi-Fi","Settings")) {
            FilledTonalButton({ run("Open $label") }, Modifier.weight(1f).heightIn(min = 50.dp),
                contentPadding = PaddingValues(6.dp), shape = RoundedCornerShape(14.dp)) { Text(label) }
        }
    }
}

@Composable
private fun Landscape(sun: Boolean, evening: Boolean) {
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(if (evening) listOf(Color(0xff9082df), Color(0xffffb398))
            else listOf(Color(0xff63e5c6), Color(0xffdaf6ca))))
        if (sun) drawCircle(Color(0xffffe59d), h * .22f, androidx.compose.ui.geometry.Offset(w * .72f, h * .37f))
        listOf(0xff31bdb7, 0xff087f93, 0xff083d64).forEachIndexed { i, shade ->
            val y = h * ((if (sun) .56f else .12f) + .17f * i)
            val wave = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, y)
                cubicTo(.38f*w, y - .47f*h, .58f*w, y + .49f*h, w, y - .09f*h)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(wave, Color(shade))
        }
        if (!sun) for (i in 0..2) {
            val x = w * (.27f + .24f * i)
            val y = h * (if (i == 1) .65f else .42f)
            drawOval(Color(0xffffbe67), androidx.compose.ui.geometry.Offset(x,y), androidx.compose.ui.geometry.Size(w*.13f,h*.12f))
            drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(x + 1, y + h*.06f); lineTo(x - w*.06f,y); lineTo(x - w*.06f,y+h*.12f); close()
            }, Color(0xffffbe67))
        }
    }
}

@Composable
private fun HomeDialog(sheet: Sheet, host: Main, last: String?, command: String, close: () -> Unit,
                       run: (String) -> Unit, choose: (LauncherApp) -> Unit, settings: () -> Unit) {
    var field by remember(sheet) { mutableStateOf(if (sheet == Sheet.APPS && command.startsWith("open ", true))
        command.drop(5) else "") }
    val title = when (sheet) {
        Sheet.APPS -> "My apps"
        Sheet.PLACE -> "Find a place"
        Sheet.TIMER -> "Set a timer"
        Sheet.ACCESS -> "Glide over apps"
        Sheet.BROWSE -> "Browse commands"
        Sheet.PRACTICE -> last.orEmpty()
    }
    AlertDialog(onDismissRequest = close, title = { Text(title) }, confirmButton = { TextButton(close) { Text("Close") } },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (sheet) {
                    Sheet.APPS -> {
                        val apps by produceState<List<LauncherApp>?>(null) {
                            value = withContext(Dispatchers.IO) { runCatching { host.launchers() }.getOrDefault(emptyList()) }
                        }
                        OutlinedTextField(field, { field = it.take(80) }, label = { Text("Filter apps") }, singleLine = true)
                        val results = apps.orEmpty().filter { it.title.contains(field.trim(), true) || launcherRank(field.trim(), it.title) > 0 }
                        if (apps == null) LinearProgressIndicator() else if (results.isEmpty()) Text("No matching launcher apps.")
                        LazyColumn(Modifier.heightIn(max = 300.dp)) {
                            items(results) { app ->
                                Column(Modifier.fillMaxWidth().clickable { choose(app) }.padding(vertical = 12.dp)) {
                                    Text(app.title, fontWeight = FontWeight.SemiBold)
                                    Text(app.component.packageName, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    Sheet.ACCESS -> {
                        Text("Try “When I say reading mode, open Settings then scroll down”. Use “Preview reading mode” to check it or “Remove reading mode” to forget it.")
                        Text("In Glide over an app, try “Watch for Downloads”. A circle marks the label when it appears. Tap Glide to stop.")
                        Text("Enable SkyGlide voice controls in Android Accessibility to use Glide over apps. Glide reads labels locally to navigate. It asks before inserting text or tapping unfamiliar controls.")
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            Text("For a trusted sideloaded build only, open App info → ⋮ → Allow restricted settings and authenticate. If your phone blocks this, keep using Home. A managed device may require its administrator.")
                            TextButton({ host.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", host.packageName, null))) }) { Text("App info") }
                        }
                        Text("In another app, tap the glider to speak or type. Drag to move it. Use the sliders to hide it or draw on screen.")
                        Action("Open accessibility settings") { close(); host.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        TextButton(settings) { Text("Voice and privacy settings") }
                    }
                    Sheet.PLACE, Sheet.TIMER -> {
                        val timer = sheet == Sheet.TIMER
                        OutlinedTextField(field, { field = it.take(90) }, singleLine = true, label = { Text(if (timer) "Minutes" else "Place or address") })
                        Button({ run(if (timer) "Timer for $field minutes" else "Map $field") },
                            enabled = if (timer) (field.toIntOrNull() ?: 0) in 1..1440 && field.length <= 4 else field.isNotBlank()) { Text("Preview") }
                        if (timer) Text("Choose 1 to 1,440 minutes.")
                    }
                    Sheet.BROWSE -> for (sample in listOf("5 miles to km","What time is it?", "Timer for 5 minutes",
                        "Map Hyderabad", "Search for red pandas", "Open camera",
                        "Draft an email to hello@example.com", "Add contact Maya", "Play music",
                        "Search Stack Overflow for Kotlin", "Open SkyGlide practice in browser", "Open LiquidLilly")) {
                        Action(sample) { run(sample) }
                    }
                    Sheet.PRACTICE -> {
                        Landscape(last == "Tide" || last == "Dawn", last == "Dawn" || last == "Cove")
                        Text("You opened $last. This practice card stays inside SkyGlide.")
                    }
                }
            }
        })
}
