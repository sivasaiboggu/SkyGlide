package dev.glidecue

import java.io.IOException
import kotlin.math.roundToInt

internal class AccountFailure(val notice: String) : IOException(notice)

internal object GeminiConfig {
    const val live = "gemini-4-live"
    const val flash = "gemini-3.5-flash-lite"
    const val backup = "gemini-3.1-flash-lite"
    const val manual = "gemini-helium"
    const val thinking = "MINIMAL"
    const val spacing = 4000L
    const val maxBytes = 131072L
    val models = listOf(live,flash,backup,manual)
    const val transcription = "gemini-transcribe-live-1"
    val metered = models + transcription
    fun route(model: String, screen: Boolean) = when(model) {
        manual, backup -> listOf(model)
        flash -> listOf(flash,backup)
        live -> if (screen) listOf(live,flash,backup) else listOf(flash,backup)
        else -> throw AccountFailure("Choose a Gemini model.")
    }
}

internal fun pixel(value: Int, size: Int): Int {
    require(value in 0..1000 && size > 0)
    return (value / 1000.0 * (size-1)).roundToInt()
}

internal fun visibleGoal(command: String): String? {
    if (command.length > 500 || Regex("""(?i)^(type|write|enter|dictate)\b""").containsMatchIn(command.trim())) return null
    val match = Regex("""(?i)\buntil\s+(?:"([^"]{1,80})"|“([^”]{1,80})”|([\p{L}\p{M}0-9 _()-]{1,80}?))\s+(?:appears|is visible|is shown)[.!?]?$""")
        .find(command) ?: return null
    return (match.groups[1] ?: match.groups[2] ?: match.groups[3])?.value?.trim()?.takeIf { it.isNotEmpty() }
}

internal data class LocalHandoff(val command:String,val plan:PhonePlan)

// Called only on the user's reviewed text. Keep the second app and literal
// completely out of the provider prompt and the provider response parser.
internal fun localHandoff(raw:String):LocalHandoff? {
    val match=Regex("""(?i)^(.+?\buntil\s+(?:"[^"]{1,80}"|“[^”]{1,80}”|[\p{L}\p{M}0-9 _()-]{1,80}?)\s+(?:appears|is visible|is shown))[,\s]+(?:and\s+)?then\s+((?:open|launch)\s+.+)$""").matchEntire(raw.trim()) ?: return null
    val (command,local)=match.destructured
    fun blocked():Nothing=throw AccountFailure("Use a public target and a supported local app action.")
    if (visibleGoal(command)==null || ordinaryScreenRequest(raw)?.second!=false ||
        Regex("""(?i)^(?:type|write|dictate|paste|fill|set|enter|note)\b""").containsMatchIn(command) ||
        command.split(Regex("""(?i)\buntil\s+""")).first().any { it in "\"“”" }) blocked()
    val plan=phoneStages(local)?.singleOrNull() ?: blocked()
    if (plan.app==null || plan.actions.isEmpty() ||
        plan.actions.any { it.verb !in setOf("up","down") && it.field!="note body" &&
            !(it.verb=="tap" && it.canNavigate() && safeToInvoke(it.label)) }) blocked()
    return LocalHandoff(command,plan)
}

internal fun observedControl(goal: String, labels: List<String>): Boolean {
    fun key(s:String) = java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFC)
        .lowercase().replace(Regex("""\s+"""), " ")
    return goal.isNotBlank() && labels.count { key(it)==key(goal) }==1
}

internal class GeminiHistory {
    private val previous = mutableListOf<String>()
    var total = 0
        private set
    private val views = mutableListOf<Int>()
    private var stalled = 0

    // Check a candidate without consuming a step. A transport retry or a
    // live microphone refresh must never count as an additional action.
    fun guidance(view: Int): String {
        if (view !in views) return ""
        if (stalled >= 2) throw AccountFailure("Three attempts returned to the same screen. Check the target or redirect the task.")
        return "The app returned to a recent state. Avoid repeating the failed input. Try a different visible route to the same goal or return error."
    }

    fun observe(view: Int) {
        guidance(view)
        stalled = if (view in views) stalled + 1 else 0
        if (views.size == 6) views.removeAt(0)
        views += view
    }
    val results = mutableListOf<String>()
    private var readbacks = 0
    private var missing = 0
    val initial get() = total == 0 && missing == 0

    // Reobserve before dispatch only. A miss cannot advance a user clause
    // or return the session to the recording branch.
    fun missedTarget() {
        if (++missing >= 3) throw AccountFailure("The target changed or was missing on three checks. Check the app or redirect the task.")
        record("Target missing or changed. No input sent. Check the new view and choose another visible route.")
    }
    var clauseIndex=0
        private set
    fun delivered(kind:String, clause:String="") {
        if (kind!="wait") missing=0
        if (kind!="wait" || Regex("""(?i)^(?:please )?wait\b""").containsMatchIn(clause.trim())) clauseIndex++
    }
    fun outcome(status: String): String = when {
        status != "done" -> "Task stopped. Check the screen before retrying."
        total == 0 -> "No input was sent. Check the target and try again."
        total == readbacks -> "Text verified in the field."
        else -> "I sent input but could not verify the whole task. Check the screen."
    }
    fun allow(signature: String): Boolean {
        if (previous.count { it == signature } >= 2) return false
        if (previous.size == 6) previous.removeAt(0)
        total++
        previous += signature
        return true
    }
    fun record(value: String) {
        if (results.size >= 5) results.removeAt(0)
        if (value == "$total type verified") readbacks++
        results += value
    }
}

internal fun requestedNavigation(clause:String, target:String):Boolean {
    val named=Regex("""(?i)^(?:(?:can|could|would) you )?(?:please )?(?:tap|click|open|select|choose|visit|go to|navigate to) (?:the )?(.+?)(?: button| link| control)?[.?!]*$""")
        .matchEntire(if (visibleGoal(clause)==null) clause.trim() else
            clause.substring(0,Regex("""(?i)\s+until\s+""").find(clause)?.range?.first ?: return false).trim())
        ?: return false
    return target.isNotBlank() && target.equals(named.groupValues[1],true) && !reviewRequired(clause,target,false)
}

internal fun reviewRequired(command: String, target: String, model: Boolean): Boolean {
    val context = "$command $target"
    return model || Risk.entries.any { it.matches(context) } ||
        Regex("""(?i)\b(confirm|approve|allow|accept|agree|change|reset|log out|apply|continue|ok|book|unsubscribe|cancel order)\b""").containsMatchIn(context)
}

// Do not echo URLs, provider response bodies, request text or keys.
internal fun accountNotice(status:Int) = when(status) {
    400 -> "Check your Gemini API key, model and request."
    401 -> "Invalid Gemini API key. Replace it in Choose a model."
    403 -> "Google denied access. Check key permissions, model and region."
    429 -> "Usage limit reached. Wait before retrying."
    else -> "Google refused this request."
}

// The user can ask for a guide in preview mode. A question or wake word
// cannot authorize an action, even as a later clause in a longer task.
internal fun geminiBarRequest(raw: String): Pair<String,Boolean>? {
    val match = Regex("""(?i)^gemini[,:]?\s+(?:(?:can|could|would) you\s+)?(?:please\s+)?(task|preview|guide me|tap|click|scroll|swipe|go back|go home)(?:\s+(.+))?$""").matchEntire(raw.trim()) ?: return null
    val verb = match.groupValues[1].lowercase()
    val rest = match.groupValues[2].trim()
    return when (verb) {
        "guide me", "preview" -> rest to true
        "task" -> rest to false
        else -> if (rest.isEmpty() && !verb.startsWith("go ")) null else "$verb $rest".trim() to false
    }
}

internal fun validGeminiGoal(goal:String, preview:Boolean):Boolean {
    if (goal.isBlank() || goal.length>500) return false
    val clauses=goal.split(Regex("""(?i)\s+(?:and\s+)?then\s+"""))
    // Catch decoder loops in the request itself without limiting distinct
    // clauses. The rolling runtime guard independently checks actual actions.
    val commands=clauses.map { it.trim().lowercase().replace(Regex("""[.!,?]+$"""),"").replace(Regex("""\s+""")," ") }
    if (commands.windowed(3).any { (a,b,c) -> a==b && b==c }) return false
    return clauses.all { part ->
        val words=part.trim().lowercase().replace(Regex("""[^\p{L}\p{N}]+""")," ").trim()
        words.isNotEmpty() && !Regex("""(?:hey |ok |okay )?(?:sky ?)?glide""").matches(words) &&
            !Regex("""\b(stop|cancel|never|without|do not|don t|dont|avoid)\b""").containsMatchIn(words) &&
            (preview || !Regex("""\b(guide me|show me|point to|where is)\b""").containsMatchIn(words))
    }
}

// Explicit preview wording and Guide always narrow authority, even with a Task prefix.
internal fun ordinaryScreenRequest(raw:String):Pair<String,Boolean>? {
    val goal=raw.trim()
    if (goal.none { it.isWhitespace() } || goal.any { it.isISOControl() } ||
        privateText(goal) || Risk.entries.any { it.matches(goal) } ||
        Regex("""(?i)://|\b(captcha|unless|instead|robot check|verify you are human)\b|^(type|write|note|paste|dictate|who|why|what|when|is|are|does|did|tell me)\b""").containsMatchIn(goal)) return null
    val preview=Regex("""(?i)\b(guide me|show me|point to|where is|explain|how do i|how can i)\b""").containsMatchIn(goal)
    return if (validGeminiGoal(goal,preview)) goal to preview else null
}

internal fun screenRoute(raw:String, route:String):Pair<String,Boolean>? {
    val parsed=geminiBarRequest(raw)
    if (parsed==null && route=="Local") return null
    val goal=parsed?.first ?: raw.trim()
    val guide=route=="Guide" || parsed?.second==true ||
        Regex("""(?i)\b(guide me|show me|point to|where is)\b""").containsMatchIn(goal)
    return goal to guide
}

// HomeVoice calls this only with a final accepted transcript. A second tap is
// required to share the displayed text. Never open another recorder from speech.
internal fun spokenScreenRequest(words:String):Pair<String,Boolean>? {
    val text=words.trim().replace(Regex("""(?i)^(?:hey[, ]+)?sky *glide[ ,:.!]+"""),"")
        .trimEnd('.','!','?')
    val request=screenRoute(text,"Local") ?: return null
    return request.takeIf { validGeminiGoal(it.first,it.second) && voiceStopReason(it.first)==null }
}
