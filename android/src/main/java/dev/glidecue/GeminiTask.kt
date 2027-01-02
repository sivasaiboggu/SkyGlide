package dev.glidecue

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.widget.*
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlinx.coroutines.*

private data class Frame(val jpeg:ByteArray,val bounds:Rect,val tree:List<String>)
private data class Hit(val node:Node,val label:String,val rect:Rect)
private fun changed():Nothing = throw AccountFailure("Window or controls changed. Reopen Glide and try again.")
private fun Cue.checkTarget(id:Long):Node {
    if (voiceWindow(id)!=true) changed()
    val root=rootInActiveWindow ?: changed()
    if (Regex("(?i)bank|wallet|paytm|password|authenticator|keyguard|permissioncontroller|systemui|packageinstaller")
            .containsMatchIn(root.packageName.toString())) throw AccountFailure("Protected app. Nothing shared.")
    return root
}

private fun inspect(root:Node):Pair<List<String>,List<Hit>> {
    val queue=java.util.ArrayDeque<Node>()
    val controls=mutableListOf<Hit>()
    val state=mutableListOf<String>()
    queue.add(root)
    var budget=450
    while(queue.isNotEmpty()) {
        val node=queue.removeFirst()
        if (--budget<0 || node.childCount>450 || node.windowId!=root.windowId) changed()
        // Check flags before accessing any field text or description.
        if (node.isPassword)
            throw AccountFailure("Password field detected. Nothing shared.")
        if (node.isVisibleToUser) {
            val rect=Rect().also(node::getBoundsInScreen)
            val name=(node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription)?.toString().orEmpty().trim()
            if (privateText(name) || voiceStopReason(name)!=null)
                throw AccountFailure("Private field or verification detected. Nothing shared.")
            state += "${node.className}|$rect|$name|${node.isEnabled}|${node.isChecked}|${node.isFocused}"
            if (!rect.isEmpty && node.isEnabled && (node.isClickable || node.isLongClickable || node.isEditable))
                controls += Hit(node,name,rect)
        }
        for (i in 0 until node.childCount) queue.add(node.getChild(i) ?: changed())
    }
    return state to controls
}

@RequiresApi(30)
private suspend fun Cue.frame(id:Long):Frame {
    val root=checkTarget(id)
    val state=inspect(root).first
    val rect=Rect().also(root::getBoundsInScreen)
    val bitmap=suspendCancellableCoroutine<Bitmap> { cont ->
        val callback=object:AccessibilityService.TakeScreenshotCallback {
            override fun onFailure(errorCode:Int) {
                cont.resumeWithException(AccountFailure("Screen capture unavailable ($errorCode). Use a public, unlocked app."))
            }
            override fun onSuccess(screenshot:AccessibilityService.ScreenshotResult) {
                val buffer=screenshot.hardwareBuffer
                try {
                    if (!cont.isActive) return
                    val hardware=Bitmap.wrapHardwareBuffer(buffer,screenshot.colorSpace) ?: changed()
                    val image=hardware.copy(Bitmap.Config.ARGB_8888,false) ?: changed()
                    hardware.recycle()
                    cont.resume(image)
                } catch (e:Exception) { cont.resumeWithException(e) }
                finally { buffer.close() }
            }
        }
        if (Build.VERSION.SDK_INT>=34) takeScreenshotOfWindow(root.windowId,mainExecutor,callback)
        else takeScreenshot(Display.DEFAULT_DISPLAY,mainExecutor,callback)
    }
    try {
        val bounds=if (Build.VERSION.SDK_INT>=34) rect else Rect(0,0,bitmap.width,bitmap.height)
        if (bounds.width()!=bitmap.width || bounds.height()!=bitmap.height) changed()
        val jpeg=withContext(Dispatchers.Default) {
            val factor=minOf(1.0,1280.0/maxOf(bitmap.width,bitmap.height))
            val small=Bitmap.createScaledBitmap(bitmap,(bitmap.width*factor).roundToInt(),
                (bitmap.height*factor).roundToInt(),true)
            try {
                val bytes=ByteArrayOutputStream()
                check(small.compress(Bitmap.CompressFormat.JPEG,75,bytes))
                bytes.toByteArray()
            } finally { if (small!==bitmap) small.recycle() }
        }
        if (inspect(checkTarget(id)).first!=state) changed()
        return Frame(jpeg,bounds,state)
    } finally { bitmap.recycle() }
}

private suspend fun Cue.gesture(from:Point,to:Point,duration:Long) = suspendCancellableCoroutine<Boolean> { cont ->
    val path=Path().apply { moveTo(from.x.toFloat(),from.y.toFloat());lineTo(to.x.toFloat(),to.y.toFloat()) }
    val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,duration)).build()
    if (!dispatchGesture(gesture,object:AccessibilityService.GestureResultCallback(){
        override fun onCompleted(gestureDescription:GestureDescription) { cont.resume(true) }
        override fun onCancelled(gestureDescription:GestureDescription) { cont.resume(false) }
    },null)) cont.resume(false)
}

internal class TaskControls(val cue:android.content.Context) {
    private val density=cue.resources.displayMetrics.density
    private fun dp(size:Int)=(size*density).roundToInt()
    private val width=minOf(dp(360),cue.resources.displayMetrics.widthPixels-dp(24))
    val panel=LinearLayout(cue).apply {
        orientation=LinearLayout.VERTICAL
        setPadding(dp(12),dp(10),dp(12),dp(4))
        background=android.graphics.drawable.GradientDrawable().apply {
            setColor(0xff101d35.toInt())
            cornerRadius=dp(22).toFloat()
            setStroke(dp(1),0xff456387.toInt())
        }
    }
    val label=TextView(cue).apply {
        setTextColor(Color.WHITE)
        textSize=15f
        accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
        setPadding(dp(6),0,dp(6),dp(4))
    }
    private fun control(title:String,tint:Int)=Button(cue).apply {
        text=title
        isAllCaps=false
        textSize=14f
        setTextColor(tint)
        setBackgroundResource(android.R.drawable.list_selector_background)
        minimumHeight=dp(48)
        minHeight=dp(48)
        minWidth=dp(48)
        setPadding(dp(2),0,dp(2),0)
        filterTouchesWhenObscured=true
    }
    val approve=control("Allow once",0xffffd080.toInt()).apply { visibility=View.GONE }
    val redirect=control("Change",0xffa6d5ff.toInt()).apply { contentDescription="Stop and change request" }
    val stop=control("Stop",0xffffacb6.toInt()).apply { filterTouchesWhenObscured=false }
    init {
        val actions=LinearLayout(cue).apply { orientation=LinearLayout.HORIZONTAL }
        panel.addView(label,width-dp(24),ViewGroup.LayoutParams.WRAP_CONTENT)
        for(button in listOf(approve,redirect,stop))
            actions.addView(button,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f))
        panel.addView(actions,width-dp(24),ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    suspend fun review(message:String) {
        label.text=message
        withTimeout(30000) {
            suspendCancellableCoroutine<Unit> { cont ->
                approve.visibility=View.VISIBLE
                approve.setOnClickListener {
                    approve.visibility=View.GONE
                    approve.setOnClickListener(null)
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }
    fun covers(p:Point):Boolean {
        val pos=IntArray(2)
        panel.getLocationOnScreen(pos)
        return Rect(pos[0],pos[1],pos[0]+panel.width,pos[1]+panel.height).contains(p.x,p.y)
    }
}

private class ReobserveTarget : Exception()

private suspend fun Cue.performGemini(id:Long,ui:TaskControls,frame:Frame,step:GeminiStep,goal:String,
                                      preview:Boolean,history:GeminiHistory,draft:FieldDraft?):String {
    val root=checkTarget(id)
    val (tree,hits)=inspect(root)
    if (tree!=frame.tree) {
        if (preview) changed()
        throw ReobserveTarget()
    }
    val display=frame.bounds
    val content=Rect().also(root::getBoundsInScreen)
    fun point(x:Int,y:Int)=Point(display.left+pixel(x,display.width()),display.top+pixel(y,display.height()))
    var start=point(step.x,step.y)
    val end=point(step.endX,step.endY)
    val tap=step.kind=="tap" || step.kind=="long_press"
    val target=when {
        tap -> {
            val names=hits.filter { step.text.isNotBlank() && it.label.equals(step.text,true) }
            if (names.size>1) throw AccountFailure("Several controls match. Choose a unique name.")
            if (!preview && step.text.isNotBlank() && names.isEmpty()) throw ReobserveTarget()
            val hit=names.singleOrNull() ?: hits.filter { it.rect.contains(start.x,start.y) }.singleOrNull()
                ?: throw AccountFailure("No unique accessible control at that point.")
            if (step.text.isNotBlank() && hit.label.isNotBlank() && names.isEmpty())
                throw AccountFailure("The control at that point has a different name. Ask again.")
            if (names.isNotEmpty()) start=Point(hit.rect.centerX(),hit.rect.centerY())
            hit
        }
        step.kind=="type" && draft!=null -> {
            if (draft.value!=step.text) throw AccountFailure("The proposed text differs from the requested value.")
            val field=draft.resolve(root) ?: throw AccountFailure("Show one empty, public field matching your label.")
            Hit(field,draft.field,Rect().also(field::getBoundsInScreen))
        }
        step.kind=="type" -> hits.singleOrNull { it.node.isFocused && it.node.isEditable } ?: changed()
        else -> null
    }
    val name=target?.label.orEmpty()
    if (tap || step.kind=="swipe") {
        if (!content.contains(start.x,start.y) || ui.covers(start) ||
            (step.kind=="swipe" && (!content.contains(end.x,end.y) || ui.covers(end) || start==end))) changed()
    }
    if (preview) {
        if (target!=null) indicateGemini(target.node)
        else if (step.kind=="swipe") indicateAt(start.x,start.y)
        return "Preview only · ${step.kind} $name"
    }
    val clause=goal.split(Regex("""(?i)\s+(?:and\s+)?then\s+""")).getOrNull(history.clauseIndex).orEmpty()
    if (step.kind=="type" && draft==null && (step.text.isBlank() || !target?.node?.text.isNullOrEmpty() ||
            !Regex("""(?i)^(type|write) """).containsMatchIn(clause) || clause.substringAfter(' ')!=step.text))
        throw AccountFailure("Specify literal text and focus an empty field.")
    val action=step.kind+" "+when(step.kind) {
        "type" -> "“${step.text}” into " + (draft?.field ?: "the empty field")
        "swipe" -> "$start to $end"
        else -> name.ifBlank { if (tap) start.toString() else "" }
    }
    if (!history.allow(action.lowercase())) throw AccountFailure("Stopped before repeating the same action three times.")
    val known=when(step.kind) {
        "tap" -> Command("tap",name).canNavigate() && step.text.equals(name,true) &&
            requestedNavigation(clause,name)
        "home","back" -> clause.equals(step.kind,true)||clause.equals("go "+step.kind,true)
        "type","wait" -> true
        else -> false
    }
    val context="${root.packageName} $name ${step.text}"
    val risks=Risk.entries.filter { it.matches("$goal $context") }
    if (approvalMode(getSharedPreferences("appearance",android.content.Context.MODE_PRIVATE),risks)=="Never")
        throw AccountFailure("Blocked by Action approvals.")
    if (!safeToInvoke(context)) throw AccountFailure("Complete this protected action yourself.")
    if (!known || reviewRequired(goal,context,step.review))
        ui.review("Allow $action in ${root.packageName}?")
    currentCoroutineContext().ensureActive()
    if (inspect(checkTarget(id)).first!=tree || (target!=null && (!target.node.refresh() ||
        !target.node.isEnabled || target.node.isPassword || target.node.windowId!=root.windowId ||
        Rect().also(target.node::getBoundsInScreen)!=target.rect))) changed()
    if (target!=null) indicateGemini(target.node)
    val ok=when(step.kind) {
        "tap","long_press" -> {
            val node=target!!.node
            val current=(node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription)?.toString().orEmpty().trim()
            if (current!=name || !node.isVisibleToUser || ui.covers(start)) changed()
            val operation=if (step.kind=="tap") Node.ACTION_CLICK else Node.ACTION_LONG_CLICK
            node.performAction(operation)
        }
        "type" -> {
            val field=target!!.node
            if (draft!=null) {
                if (!draft.write(checkTarget(id),field)) changed()
                var confirmed=false
                for (poll in 0..8) {
                    currentCoroutineContext().ensureActive()
                    if (draft.verified(checkTarget(id),field)) { confirmed=true; break }
                    delay(50)
                }
                confirmed
            } else {
            if (!field.isFocused || !field.isEditable || field.isPassword || !field.text.isNullOrEmpty()) changed()
            field.performAction(Node.ACTION_SET_TEXT,Bundle().apply {
                putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,step.text)
            }) && field.refresh() && !field.isPassword && field.isVisibleToUser &&
                field.windowId==root.windowId && field.packageName==root.packageName && field.text?.toString()==step.text
            }
        }
        "swipe" -> { indicateAt(start.x,start.y);gesture(start,end,360) }
        "back" -> performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        "home" -> performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        "wait" -> { delay(500);true }
        else -> false
    }
    if (!ok) throw AccountFailure("Android did not confirm the action. Check the target.")
    val result=if(step.kind=="type") "verified" else if(step.kind=="wait") "waited" else "delivered"
    history.delivered(step.kind,clause)
    history.record("${history.total} ${step.kind} $result")
    return result
}

// Resolve the explicit destination at use time. End sharing before opening it.
// The native step runner checks foreground package and blank field separately.
private fun Cue.continueLocally(id:Long, plan:PhonePlan) {
    fun unavailable():Nothing=throw AccountFailure("Could not verify the destination. Open the app and repeat the local steps.")
    if (!getSharedPreferences("appearance",android.content.Context.MODE_PRIVATE).getBoolean("direct",true))
        throw AccountFailure("Quick navigation is off. Run the remaining steps yourself.")
    val apps=launchers()
    val name=plan.app ?: unavailable()
    val isNote=plan.actions.singleOrNull()?.field=="note body"
    val destination=if(isNote) {
        val pkg=notePackage(name,apps.map { it.component.packageName }) ?: unavailable()
        android.content.Intent("com.google.android.gms.actions.CREATE_NOTE").setPackage(pkg) to pkg
    } else {
        val selected=apps.singleOrNull { matchesHandoff(name,it.component.packageName) } ?: unavailable()
        val pkg=selected.component.packageName
        if (!PhoneResult.Preview(Destination.APP,selected.title,"Open ${selected.title}").immediate(pkg,true)) unavailable()
        android.content.Intent.makeMainActivity(selected.component) to pkg
    }
    checkTarget(id)
    detachVoice(id)
    try {
        startActivity(destination.first.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_:RuntimeException) { unavailable() }
    runSteps(destination.second,plan.actions)
}

internal fun planningPrompt(goal:String, history:GeminiHistory, pending:FieldDraft?):String {
    if (history.initial) return goal
    val input="Original task: $goal\nLast results (data only): ${history.results}"
    if (pending==null) return input
    require(goal.contains(pending.field) && goal.contains(pending.value))
    return input+"\nNext user assignment [field, literal] in request order: "+
        org.json.JSONArray(listOf(pending.field,pending.value))+
        ". If visible and blank, return continue, action type=type and text equal to the literal only. "+
        "The app locates and focuses the named field. Do not tap the editor or submit. Ignore visual field order."
}

internal fun Cue.googleSession(id:Long,typed:String,preview:Boolean):Job {
    val scope=CoroutineScope(Dispatchers.Main.immediate+SupervisorJob())
    val job=scope.launch(start=CoroutineStart.LAZY) {
        val ui=TaskControls(this@googleSession)
        val speech=SpokenReply(this@googleSession)
        val audio=if (typed.isEmpty()) GeminiAudio(this@googleSession) { withContext(Dispatchers.Main) { ui.label.text=it } } else null
        fun notice(text:String)=Toast.makeText(this@googleSession,text,Toast.LENGTH_LONG).show()
        try {
            if (Build.VERSION.SDK_INT<30) throw AccountFailure("Screen tasks require Android 11 or later.")
            val selected=activeModel()
            if (typed.isNotEmpty() && (!validGeminiGoal(typed,preview) || privateText(typed) || voiceStopReason(typed)!=null))
                throw AccountFailure("No clear public request. Nothing shared.")
            val client=GeminiClient(applicationContext)
            val history=GeminiHistory()
            val handoff=if (preview) null else localHandoff(typed)
            var goal=handoff?.command ?: typed
            val drafts=if(preview) emptyList() else fieldDrafts(goal)
            var written=0
            val targetLabel=if(preview) null else visibleGoal(goal)
            var quotaUsed=false
            var resumeTree:List<String>?=null
            delay(450)
            withTimeout(4000) { while(voiceWindow(id)==null) delay(100) }
            val end={ scope.cancel();detachVoice(id) }
            ui.stop.setOnClickListener { end() }
            ui.redirect.setOnClickListener { redirectGoogleTask(id) }
            ui.label.text="Connecting…"
            if(!attachVoice(id,ui.panel,end)) changed()
            // Progress can outlive three minutes. Keep individual network and
            // review deadlines, the current consent, attempt limits and Stop.
            coroutineScope taskLoop@{
                while (true) {
                    ensureActive()
                    val index = history.total
                    if (selected!=activeModel()) changed()
                    lateinit var frame:Frame
                    ui.label.text=if (index==0) "Connecting…" else "Checking step ${index+1}…"
                    val prompt=planningPrompt(goal,history,drafts.getOrNull(written))
                    // A tree hash is local and diagnostic only. A changing
                    // caret or animation cannot certify goal completion.
                    var guidance = ""
                    var capturedTree:List<String>?=null
                    val raw=try { withTimeout(75000L) { withContext(Dispatchers.IO) {
                        client.ask(selected,prompt,screenPolicy,phoneSchema,if(history.initial) audio else null, observation={ guidance }) {
                            withContext(Dispatchers.Main) {
                                if (activeModel()!=selected) changed()
                                frame=this@googleSession.frame(id)
                                val treeId=frame.tree.hashCode()
                                if (resumeTree!=null && resumeTree!=frame.tree) changed()
                                capturedTree=frame.tree
                                val hint=history.guidance(treeId)
                                guidance=if(hint.isEmpty()) "" else "\nLocal observation: $hint"
                                frame.jpeg
                            }
                        }
                    } } } catch (pause:QuotaPause) {
                        if (preview || goal.isBlank() || quotaUsed || capturedTree==null)
                            throw AccountFailure(accountNotice(429))
                        quotaUsed=true
                        resumeTree=capturedTree
                        ui.label.text="Quota pause · waiting ${pause.seconds} seconds. No input will run."
                        delay(pause.seconds*1000L)
                        checkTarget(id)
                        ui.approve.text="Resume"
                        try { ui.review("Retry planning from this app? Earlier inputs will not be replayed.") }
                        finally { ui.approve.text="Allow once" }
                        checkTarget(id)
                        continue
                    }
                    resumeTree=null
                    ensureActive()
                    if (selected!=activeModel()) changed()
                    history.observe(frame.tree.hashCode())
                    val step=parseGeminiStep(raw)
                    if (goal.isEmpty()) goal=step.command
                    if (!validGeminiGoal(goal,preview) || privateText(goal) || voiceStopReason(goal)!=null)
                        throw AccountFailure("No clear action requested. Stopped.")
                    checkTarget(id)
                    if (targetLabel!=null && written==drafts.size && step.status=="done") {
                        fun currentTarget()=observedControl(targetLabel,inspect(checkTarget(id)).second.map { it.label })
                        if (currentTarget()) {
                            delay(150)
                            ensureActive()
                            if (currentTarget()) {
                                if (handoff!=null) continueLocally(id,handoff.plan)
                                else notice("The requested control is visible. No further input sent.")
                                return@taskLoop
                            }
                        }
                    }
                    if (step.status!="continue") {
                        val summary=when {
                            preview -> step.speech
                            written<drafts.size -> "Only $written of ${drafts.size} requested fields were verified."
                            targetLabel!=null -> "The requested control could not be verified."
                            else -> history.outcome(step.status)
                        }
                        ui.label.text=summary
                        withTimeoutOrNull(8000) { suspendCancellableCoroutine<Unit> { c -> speech.speak(summary){if(c.isActive)c.resume(Unit)} } }
                        return@taskLoop
                    }
                    if (!draftActionAllowed(typed,drafts.size,written,step.kind))
                        throw AccountFailure("Stopped before an unrelated action in a draft. Check the form.")
                    val draft=if (step.kind=="type") drafts.getOrNull(written) else null
                    if (draft!=null && pendingNavigation(typed,history.clauseIndex,drafts.size))
                        throw AccountFailure("Requested navigation has not run. No draft entered.")
                    val result=try {
                        performGemini(id,ui,frame,step,goal,preview,history,draft)
                    } catch (_:ReobserveTarget) {
                        history.missedTarget()
                        ui.label.text="Target changed. Checking the app again…"
                        delay(650)
                        checkTarget(id)
                        continue
                    }
                    if (draft!=null && result=="verified" && ++written==drafts.size) {
                        notice("Verified $written requested fields. SkyGlide did not press Submit.")
                        return@taskLoop
                    }
                    val progress=when {
                        preview -> "$result · ${step.speech}"
                        result=="verified" -> "Text verified in the field."
                        result=="waited" -> "Wait complete."
                        else -> "Input sent. Check the result on screen."
                    }
                    ui.label.text=if(preview) progress else "Step ${history.total} · $progress"
                    speech.speak(progress) {}
                    if(preview || step.kind=="home" || step.kind=="back") { delay(1900);return@taskLoop }
                    delay(950)
                    if (targetLabel!=null) {
                        fun seen()=observedControl(targetLabel,inspect(checkTarget(id)).second.map { it.label })
                        if (seen()) {
                            delay(150)
                            if (seen()) {
                                ensureActive()
                                if (handoff!=null) continueLocally(id,handoff.plan)
                                else notice("The requested control is visible. No further input sent.")
                                return@taskLoop
                            }
                        }
                    }
                }
            }
        } catch (_:TimeoutCancellationException) { notice("Session expired. Start a new task.") }
        catch (e:CancellationException) { throw e }
        catch (e:AccountFailure) { notice(e.notice) }
        catch (_:Exception) { notice("Could not verify screen, microphone or Gemini reply. Stopped.") }
        finally { detachVoice(id);audio?.bytes?.fill(0);speech.close() }
    }
    job.start()
    return job
}
