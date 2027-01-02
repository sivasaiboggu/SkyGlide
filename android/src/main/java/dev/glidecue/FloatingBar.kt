package dev.glidecue

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*

private val plum = Color(0xff101e3a)
private val cream = Color(0xfff0f8ff)
private val tint = Color(0xff9ee5ff)

class Request : ComponentActivity() {
    private val ticket get() = intent.getLongExtra("session", -1)
    private val prefs by lazy { getSharedPreferences("appearance", MODE_PRIVATE) }
    private val voice by lazy { HomeVoice(this) }
    private lateinit var speaker: SpokenReply
    private var speaking by mutableStateOf(false)
    private var recentAnswer = ""
    private var lastSource: GuideSpeech? = null
    override fun onDestroy() {
        speaker.close()
        super.onDestroy()
    }
    private fun answer(text: String, repeat: Boolean = false, note: Boolean = false) {
        hint = text
        if (!note) recentAnswer = if (privateText(text)) "" else text.take(420)
        if (privateText(text) || (!repeat && !prefs.getBoolean("readAnswers",false))) return
        val route = lastSource?.takeIf { voice.running && prefs.getBoolean("continuous",true) }
        val turn = generation
        voice.stop()
        speaking = true
        speaker.speak(text) {
            if (turn == generation) {
                speaking = false
                if (route != null && resumed && !isFinishing && hasWindowFocus() &&
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    grantedRoute = route
                    beginWhenReady()
                }
            }
        }
    }
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN && (voice.running || speaking || waiting || review.isNotEmpty())) {
            reset()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
    private var draft by mutableStateOf("")
    private var hint by mutableStateOf("")
    private var options by mutableStateOf(false)
    private var drawing by mutableStateOf(false)
    private var quick by mutableStateOf(true)
    private var fastest by mutableStateOf(false)
    private var model by mutableStateOf("")
    private var route by mutableStateOf("Local")
    private var useModel by mutableStateOf(false)
    private var denied by mutableStateOf(false)
    private var confirmPhone by mutableStateOf(false)
    private var review by mutableStateOf("")
    private var accept: (() -> Unit)? = null
    private var waiting by mutableStateOf(false)
    private var job: Job? = null
    private var generation = 0
    private var requested: GuideSpeech? = null
    private var pendingGeminiPreview: Boolean? = null
    private var grantedRoute: GuideSpeech? = null
    private var resumed = false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val source = requested
        requested = null
        denied = !granted
        if (granted) {
            grantedRoute = source
            beginWhenReady()
        } else {
            pendingGeminiPreview = null
            hint = "Microphone off. Allow it in App info or type a request."
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        speaker = SpokenReply(this)
        if (!intent.hasExtra("package")) return finish()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.filterTouchesWhenObscured = true
        setContent { MaterialTheme(colorScheme = colors) { Panel() } }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (intent.getBooleanExtra("fromHold", false)) {
            intent.removeExtra("fromHold")
            window.decorView.post {
                if (resumed && Cue.active?.currentPanel(ticket)==true) speak()
            }
        }
        Cue.active?.panelVisible(ticket, true)
        quick = prefs.getBoolean("direct", true)
        fastest = prefs.getBoolean("fastestSteps", false)
        model = activeModel()
        useModel = (model !in GeminiConfig.models || android.os.Build.VERSION.SDK_INT<30) && model.isNotBlank() && prefs.getString("floatingChoice", "") == model
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) denied = false
        beginWhenReady()
    }

    override fun onPause() {
        resumed = false
        route = "Local"
        reset()
        drawing = false
        super.onPause()
    }

    override fun onStop() {
        Cue.active?.panelVisible(ticket, false)
        super.onStop()
    }

    private fun reset() {
        generation++
        job?.cancel()
        job = null
        waiting = false
        speaker.stop()
        speaking = false
        lastSource = null
        grantedRoute = null
        voice.stop()
        accept = null
        review = ""
        hint = ""
    }

    private fun askMic(source: GuideSpeech) {
        if (requested != null) return
        reset()
        options = false
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            grantedRoute = source
            beginWhenReady()
        } else {
            requested = source
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun beginWhenReady() {
        if (!resumed || isFinishing) return
        // A system permission result may arrive before onResume. It may
        // restore the review, never start recording or approve sharing.
        pendingGeminiPreview?.let { preview ->
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) {
                pendingGeminiPreview = null
                geminiConsent("",preview)
            }
            return
        }
        val source = grantedRoute ?: return
        grantedRoute = null
        if (source == GuideSpeech.CONTINUOUS) {
            if (Cue.active?.currentPanel(ticket) != true) { hint = "Reopen Glide over the target app."; return }
            try {
                startForegroundService(Intent(this, WindowVoice::class.java).setAction("listen")
                    .putExtra("session", ticket).putExtra("route", source.name))
                finish()
            } catch (_: RuntimeException) { hint = "Could not start hands-free mode. Try the mic instead." }
            return
        }
        voice.start(source, prefs.getBoolean("continuous", true)) { words ->
            if (resumed && !isFinishing) {
                if (endConversation(words)) { reset(); finish() }
                else if (!waiting && !speaking && review.isBlank()) {
                    draft = words.take(200)
                    submit(words, source)
                }
            }
        }
    }

    private fun geminiConsent(goal: String, preview: Boolean) {
        route="Local"
        reset()
        options = false
        if (android.os.Build.VERSION.SDK_INT < 30) { hint="Screen tasks need Android 11 or newer.";return }
        if (model !in GeminiConfig.models || activeModel()!=model) { hint="Choose Google Gemini and save a key first.";return }
        if (goal.isNotEmpty() && (privateText(goal) || goal.any { it.isISOControl() })) {
            hint="Use a short public command without private details.";return
        }
        if (goal.isEmpty() && checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            pendingGeminiPreview=preview
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val scope=if (android.os.Build.VERSION.SDK_INT>=34) "this app window" else "your full display, including notifications"
        val handoff=try { if (preview) null else localHandoff(goal) }
            catch (failure:AccountFailure) { hint=failure.notice;return }
        val mode=if (preview) "Mark only. No input." else "Run in this app until stopped or 3 stalled attempts. Sensitive actions need review." +
            if(handoff!=null) " After verification, end sharing and continue locally in ${handoff.plan.app}. Full request — $goal" else ""
        val media=if (goal.isEmpty()) "your microphone for up to 45 seconds" else "“${handoff?.command ?: goal}”"
        val expiry=SystemClock.elapsedRealtime()+30000
        val chosen=model
        review="I am 18+. Send $media, images of $scope and recent results to Google ($model)? Google may use free-tier data to improve products. Human reviewers may see it. Public content only. Use a project with billing disabled. $mode"
        accept={
            val service=Cue.active
            if (!resumed || !hasWindowFocus() || SystemClock.elapsedRealtime()>=expiry ||
                activeModel()!=chosen || service==null || !service.currentPanel(ticket)) hint="Reopen Glide and try again."
            else try {
                if (goal.isEmpty()) startForegroundService(Intent(this,GeminiMicrophone::class.java)
                    .setAction("microphone").putExtra("session",ticket).putExtra("preview",preview))
                else service.googleSession(ticket,goal,preview)
                finish()
            } catch (_:RuntimeException) { hint="Cannot start. Check microphone and Accessibility permissions." }
        }
    }

    private fun speak() {
        if (route!="Local") { geminiConsent("",route=="Guide");return }
        val system = GuideSpeech.SYSTEM.available(this)
        val source = speechRoute(prefs.getBoolean("phoneSpeech", false), GuideSpeech.LOCAL.available(this), system)
        when {
            source != null -> askMic(source)
            system -> confirmPhone = true
            else -> hint = "No speech service available. Type a request or install a recognizer."
        }
    }

    private fun propose(title: String, direct: Boolean, risks: List<Risk> = emptyList(), execute: () -> Unit) {
        if (risks.isNotEmpty()) {
            voice.stop()
            val mode = approvalMode(prefs, risks)
            if (mode == "Never") { hint = "Blocked by Action approvals."; return }
            val id = generation
            val until = SystemClock.elapsedRealtime() + 30000
            review = title
            speaker.speak("Review " + risks.joinToString { it.label } + ". Cancel to stop.") {}
            val proceed: () -> Unit = {
                job = lifecycleScope.launch {
                    for (remaining in 3 downTo 1) {
                        review = "$title · $remaining seconds to cancel"
                        delay(1000)
                    }
                    review = ""
                    if (generation == id && resumed && hasWindowFocus() &&
                        SystemClock.elapsedRealtime() < until && approvalMode(prefs, risks) != "Never") execute()
                    else hint = "Preview expired. Ask again."
                }
            }
            accept = proceed
            return
        }
        if (quick && direct) { execute(); return }
        val expires = SystemClock.elapsedRealtime() + 30_000L
        review = title
        accept = {
            if (resumed && hasWindowFocus() && SystemClock.elapsedRealtime() < expires) execute()
            else hint = "Preview expired. Ask again."
        }
    }

    private fun phone(result: PhoneResult, explicit: Boolean = false) {
        when (result) {
            is PhoneResult.Answer -> answer(result.text)
            is PhoneResult.Preview -> {
                val app = if (result.target == Destination.APP)
                    resolveLauncher(result.value) else null
                if (result.target == Destination.APP && app == null) {
                    hint = launcherHint(result.value)
                    return
                }
                val pkg = app?.component?.packageName.orEmpty()
                propose(result.description + if (pkg.isEmpty()) "" else " · $pkg",
                    result.immediate(pkg, explicit), result.risks()) {
                    val message = executePhoneAction(result, app)
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            else -> hint = "Try “Open Clock”, “Scroll down” or “Write on screen Buy milk”."
        }
    }

    private fun submit(raw: String, source: GuideSpeech? = null) {
        if (source==null && raw.trim().equals("Gemini demo",true)) {
            reset()
            val cue=Cue.active
            if (cue?.currentPanel(ticket)==true) { cue.offlineGemini(ticket);finish() }
            else hint="Tap the floating logo over an unlocked public app."
            return
        }
        val screenRequest=if(source==null) screenRoute(raw,route) else spokenScreenRequest(raw)
        if (screenRequest!=null) {
            if (screenRequest.first.isNotBlank() && !validGeminiGoal(screenRequest.first,screenRequest.second)) {
                reset()
                route="Local"
                hint="No clear action requested. Nothing shared."
                return
            }
            geminiConsent(screenRequest.first,screenRequest.second)
            return
        }
        voiceStopReason(raw)?.let { reset(); hint = it; return }
        if (source == null) reset() else {
            generation++
            hint = ""
        }
        options = false
        lastSource = source
        if (repeatAnswer(raw)) {
            draft = ""
            if (recentAnswer.isEmpty()) hint = "No recent answer to repeat." else answer(recentAnswer, repeat = true)
            return
        }
        reviewedHandoff(raw)?.let {
            reset()
            draft = ""
            phone(it, explicit = true)
            return
        }
        localNote(raw)?.let {
            draft = ""
            answer(it, note = true)
            return
        }
        if (screenRead(raw)) {
            reset()
            if (android.os.Build.VERSION.SDK_INT < 30) {
                hint = "Screen OCR needs Android 11 or later. Try Show headings."
                return
            }
            val area = if (android.os.Build.VERSION.SDK_INT >= 34) "this app window" else "the entire display, including notifications"
            propose("Read $area once? Hide private information. Text recognition runs on this device.", false) {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    Cue.active?.readOnce(ticket)
                    finish()
                }
            }
            return
        }
        diagramRequest(raw)?.let {
            reset()
            startActivity(Intent(this, StudioActivity::class.java).putExtra("diagram", it))
            finish()
            return
        }
        val routine = localRoutine(raw)
        if (routine != null && routine.plan == null) { hint = routine.message; return }
        val words = routine?.plan ?: scopedCommand(mixedLocalCommand(raw.trim()))
        // No fallback after dispatch. Routines and generated instructions cannot start sharing.
        val fallback=if (routine==null && model in GeminiConfig.models && android.os.Build.VERSION.SDK_INT>=30)
            ordinaryScreenRequest(raw) else null
        if (fallback!=null && raw.contains("field",ignoreCase=true)) {
            val named=try { fieldDrafts(raw).isNotEmpty() } catch (failure:AccountFailure) {
                hint=failure.message ?: "Use a clear public draft."
                return
            }
            if (named) {
                geminiConsent(fallback.first,fallback.second)
                return
            }
        }
        if (fallback!=null && ((isSequence(words) && phoneStages(words)==null) || words.length>200)) {
            geminiConsent(fallback.first,fallback.second)
            return
        }
        if (words.isEmpty() || words.length > 200) { hint = "Try a shorter request."; return }
        if (endConversation(words)) return finish()
        if (words.equals("draw", true) || words.equals("draw on screen", true)) { voice.stop(); drawing = true; return }
        if (wantsWatch(words) && watchLabel(words) == null) {
            hint = "Choose one non-private label, like “Watch for Downloads”."
            return
        }
        if (isSequence(words) && !wantsWatch(words)) {
            voice.stop()
            hint = runPhonePlan(words, quick, ticket)
            if (hint.isEmpty()) finish()
            return
        }
        val screen = panelCommand(words, SystemClock.elapsedRealtime())
        if (screen != null) {
            if (screen.verb == "tap" && !safeToInvoke(screen.label)) {
                hint = "Complete this sensitive step yourself in the app."
                return
            }
            val risks = if (screen.verb == "tap") Risk.entries.filter { it.matches(screen.label) } else emptyList()
            propose(screen.previewLabel(), screen.canNavigate(), risks) {
                val service = Cue.active
                if (service?.currentPanel(ticket) == true) {
                    if (source != null && quick && voice.running && screen.windowRoutine()) {
                        voice.stop()
                        // Dispatch the committed command independently of service startup.
                        service.allow(ticket, screen, keepSession = true)
                        try {
                            startForegroundService(Intent(this, WindowVoice::class.java).setAction("listen")
                                .putExtra("session", ticket).putExtra("route", source.name)
                                .putExtra("continue", true))
                        } catch (_: RuntimeException) {
                            Toast.makeText(this, "Continuous listening unavailable. Tap Glide to speak again.", Toast.LENGTH_SHORT).show()
                        }
                    } else service.allow(ticket, screen)
                    finish()
                } else hint = "Open Glide again over the app you want to control."
            }
            return
        }
        if (words.startsWith("type ", true) || words.startsWith("write ", true) || words.startsWith("note ", true)) {
            hint = "Keep notes and insertions to one line of 120 characters."
            return
        }
        val local = PhoneCommands.parse(words, emptyList(), null)
        if (local == PhoneResult.Unknown && fallback!=null) {
            geminiConsent(fallback.first,fallback.second)
            return
        }
        if (local != PhoneResult.Unknown || !useModel || model.isBlank()) return phone(local, explicit = true)
        val chosen = model
        val id = generation
        waiting = true
        job = lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { applicationContext.askSelected(chosen, words) }
                if (generation == id && resumed && hasWindowFocus() && activeModel() == chosen && useModel)
                    phone(result)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (generation == id) hint = (e as? AccountFailure)?.notice ?: if (chosen == nanoName) "Check Gemini Nano in Models." else "Check Gemini in Settings."
            } finally { if (generation == id) waiting = false }
        }
    }

    @Composable private fun Panel() {
        val focus = LocalFocusManager.current
        BackHandler {
            when {
                drawing -> drawing = false
                voice.running || speaking || waiting || review.isNotEmpty() -> reset()
                options -> options = false
                else -> finish()
            }
        }
        if (drawing) { InkPad { drawing = false }; return }
        if (confirmPhone) PhoneConsent({ confirmPhone = false }) {
            confirmPhone = false
            askMic(GuideSpeech.SYSTEM)
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null,
                onClickLabel = "Close Glide") { reset(); finish() })
            Column(Modifier.widthIn(max = 510.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 24.dp)
                .verticalScroll(rememberScrollState(), reverseScrolling = true),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val info = when {
                    waiting -> "Asking ${if (model == nanoName) nanoName else "Gemini"}…"
                    review.isNotBlank() -> review
                    hint.isNotBlank() -> hint
                    !voice.running -> voice.caption
                    else -> ""
                }
                AnimatedVisibility(options || info.isNotBlank(),
                    enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()) {
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                        color = Color(0xff14233c), contentColor = cream) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (planLimited(info)) PlanNotice() else if (info.isNotBlank()) Text(info, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            if (review.isNotBlank()) Row {
                                if (accept != null) Button({
                                    val action = accept
                                    accept = null
                                    review = ""
                                    action?.invoke()
                                }) { Text("Confirm") }
                                TextButton({ reset() }) { Text("Cancel", color = tint) }
                            }
                            if (denied) TextButton({
                                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                            }) { Text("Open app permissions", color = tint) }
                            if (!voice.running && voice.caption.isNotEmpty() && GuideSpeech.SYSTEM.available(this@Request))
                                TextButton({ confirmPhone = true }) { Text("Try phone speech", color = tint) }
                            if (options) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Image(painterResource(R.drawable.icon), null, Modifier.size(32.dp))
                                    Text("SkyGlide", Modifier.weight(1f).padding(start = 10.dp), fontSize = 20.sp)
                                    TextButton({ Cue.active?.showBubble(false); finish() }) { Text("Hide", color = tint) }
                                }
                                if (android.os.Build.VERSION.SDK_INT >= 30) TextButton({ submit("Read this screen") }) {
                                    Text("Read this screen", color = tint)
                                }
                                Option("Fastest step pacing", fastest) {
                                    fastest = it
                                    prefs.edit { putBoolean("fastestSteps", it) }
                                }
                                Option("Quick navigation", quick) {
                                    quick = it
                                    prefs.edit { putBoolean("direct", it) }
                                }
                                if (model.isNotBlank() && (model !in GeminiConfig.models || android.os.Build.VERSION.SDK_INT<30)) {
                                    Option("Use $model", useModel) {
                                        useModel = it
                                        prefs.edit { putString("floatingChoice", if (it) model else "") }
                                    }
                                    Text(if (model == nanoName) "Unmatched requests stay on this phone." else "When enabled, unmatched requests send text to Gemini. Screen tasks require Android 11 or later.", fontSize = 13.sp)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                    TextButton({ startActivity(Intent(this@Request, AccountActivity::class.java)) }) {
                                        Text(if (model.isBlank()) "Choose a model" else "Change model", color = tint)
                                    }
                                    TextButton({ options = false; drawing = true }) { Text("Draw", color = tint) }
                                }
                                if (GuideSpeech.LOCAL.available(this@Request))
                                    TextButton({ askMic(GuideSpeech.CONTINUOUS) }) { Text("Hands-free navigation", color = tint) }
                            }
                        }
                    }
                }
                val busy = voice.running || speaking || waiting
                if (!busy && review.isBlank() && options && model in GeminiConfig.models && android.os.Build.VERSION.SDK_INT>=30) {
                    Row(Modifier.fillMaxWidth().background(Color(0xff101e34),RoundedCornerShape(26.dp)).padding(4.dp),
                        horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        for (item in listOf("Local","Task","Guide")) {
                            val selected=route==item
                            TextButton(onClick={ route=item; options=false },modifier=Modifier.weight(1f).heightIn(min=48.dp),
                                colors=ButtonDefaults.textButtonColors(
                                    containerColor=if (selected) Color(0xff61e5d5) else Color.Transparent,
                                    contentColor=if (selected) Color(0xff101e34) else Color.White)) {
                                Text(item)
                            }
                        }
                    }
                }
                val stage = when {
                    review.isNotBlank() -> "Confirming"
                    waiting -> "Thinking"
                    speaking -> "Speaking"
                    voice.running -> "Listening"
                    else -> route
                }
                val accent by animateColorAsState(when (stage) {
                    "Confirming" -> Color(0xffffbf61)
                    "Thinking" -> Color(0xffba9bff)
                    "Speaking" -> Color(0xff67e6ad)
                    "Listening" -> Color(0xff6bbaff)
                    else -> Color(0xff99c7ff)
                }, androidx.compose.animation.core.tween(190), label = "Voice status")
                val iconScale by androidx.compose.animation.core.animateFloatAsState(
                    if (busy) 1f else .91f, androidx.compose.animation.core.tween(220), label = "Activity")
                val lightBar = !isSystemInDarkTheme()
                val foreground = if (lightBar) Color(0xff14233c) else cream
                val reviewing = review.isNotBlank()
                Surface(Modifier.fillMaxWidth().animateContentSize(androidx.compose.animation.core.tween(180)), shape = RoundedCornerShape(30.dp),
                    color = if (lightBar) Color(0xfff6faff) else Color(0xff10192e), contentColor = foreground,
                    border = BorderStroke(1.dp, accent.copy(alpha=if (busy) .95f else .5f)),
                    shadowElevation = 8.dp) {
                    val wash = accent.copy(alpha = if (busy) .23f else .12f)
                    Row(Modifier.background(Brush.horizontalGradient(listOf(wash, Color.Transparent,
                        Color.Transparent, wash))).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.icon), "SkyGlide",
                            Modifier.padding(start = 4.dp, end = 2.dp).size(38.dp).scale(iconScale)
                                .border(1.dp, accent.copy(alpha = if (busy) .95f else .35f), CircleShape).padding(2.dp))
                        if (busy && !reviewing) {
                            if (voice.running) {
                                AndroidView({ voice.meter }, Modifier.size(32.dp, 26.dp))
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                Crossfade(stage, animationSpec = androidx.compose.animation.core.tween(150),
                                    label = "Voice phase", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                                    Text(it, color = if (lightBar) foreground else accent, fontSize = 12.sp)
                                }
                                if (voice.running && voice.caption.isNotBlank())
                                    Text(voice.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            BasicTextField(draft, { if (it.length <= 200) { reset(); draft = it; options = false } else if (reviewing) reset() },
                                Modifier.weight(1f).padding(horizontal = 6.dp).semantics { contentDescription = "SkyGlide command" }, singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = foreground),
                                cursorBrush = SolidColor(foreground), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { if (!reviewing) { focus.clearFocus(); submit(draft) } }),
                                decorationBox = { input ->
                                    if (draft.isEmpty()) Text(if (route == "Local") "Talk or type…" else "$route · Review first", color = foreground.copy(alpha=.78f), maxLines=1, overflow=TextOverflow.Ellipsis)
                                    input()
                                })
                            if (route != "Local" && draft.isNotBlank()) Text(route, color = foreground, fontSize = 12.sp)
                        }
                        if (!busy && !reviewing) IconButton({ focus.clearFocus(); reset(); options = !options }, Modifier.size(48.dp)) {
                            Icon(painterResource(R.drawable.sg_tune), "Glide settings", tint = foreground)
                        }
                        val stopping = busy || reviewing
                        val typing = !stopping && draft.isNotBlank()
                        FilledIconButton({
                            focus.clearFocus()
                            when {
                                stopping -> reset()
                                typing -> submit(draft)
                                else -> speak()
                            }
                        }, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (stopping) Color(0xffc12a48) else Color(0xff2464df), contentColor = Color.White)) {
                            Icon(painterResource(if (stopping) R.drawable.sg_stop else if (typing) R.drawable.sg_send else R.drawable.sg_mic),
                                if (stopping) "Stop" else if (typing) "Run" else "Microphone")
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null, Modifier.padding(12.dp), colors = CheckboxDefaults.colors(checkedColor = tint, checkmarkColor = plum))
        Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable internal fun PhoneConsent(close: () -> Unit, allow: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("Use phone speech?") },
        text = { Text("Your speech provider may send audio online. Use it for this voice session? Say Stop or tap the stop button to end.") },
        confirmButton = { TextButton(allow) { Text("Allow this session") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

// Draw on this transparent activity only. Strokes never become gestures in the app below.
@Composable private fun InkPad(done: () -> Unit) {
    val strokes = remember { mutableStateListOf<MutableList<Offset>>() }
    var revision by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.matchParentSize().pointerInput(Unit) {
            detectDragGestures(onDragStart = {
                if (strokes.size >= 80) strokes.removeAt(0)
                strokes.add(mutableListOf(it))
            }) { input, _ ->
                input.consume()
                strokes.lastOrNull()?.let { if (it.size < 2000) it.add(input.position) }
                revision++
            }
        }) {
            @Suppress("UNUSED_VARIABLE") val current = revision
            for (points in strokes) for (i in 1 until points.size) {
                drawLine(Color(0xcc13214a), points[i-1], points[i], 6.dp.toPx(), StrokeCap.Round)
                drawLine(Color(0xff84f4d6), points[i-1], points[i], 3.dp.toPx(), StrokeCap.Round)
            }
        }
        Surface(Modifier.padding(16.dp), color = plum, shape = CircleShape) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }) { Text("Undo", color = cream) }
                TextButton({ strokes.clear() }) { Text("Clear", color = cream) }
                TextButton(done) { Text("Done", color = tint) }
            }
        }
    }
}
