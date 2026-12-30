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
    const val maxSteps = 10
    const val maxBytes = 131072L
    val models = listOf(live,flash,backup,manual)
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

internal class GeminiHistory {
    private val previous = mutableListOf<String>()
    val total get() = previous.size
    val results = mutableListOf<String>()
    private var readbacks = 0
    fun outcome(status: String): String = when {
        status != "done" -> "Task stopped. Check the screen before retrying."
        total == 0 -> "No input was sent. Check the target and try again."
        total >= GeminiConfig.maxSteps -> "Step limit reached. Check the screen before continuing."
        total == readbacks -> "Text verified in the field."
        else -> "I sent input but could not verify the whole task. Check the screen."
    }
    fun allow(signature: String): Boolean {
        if (previous.size >= GeminiConfig.maxSteps || previous.count { it == signature } >= 2) return false
        previous += signature
        return true
    }
    fun record(value: String) {
        if (results.size >= 5) results.removeAt(0)
        if (value == "$total type verified") readbacks++
        results += value
    }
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
    return clauses.size<=GeminiConfig.maxSteps && clauses.all { part ->
        val words=part.trim().lowercase().replace(Regex("""[^\p{L}\p{N}]+""")," ").trim()
        words.isNotEmpty() && !Regex("""(?:hey |ok |okay )?(?:sky ?)?glide""").matches(words) &&
            !Regex("""\b(stop|cancel|never|without|do not|don t|dont|avoid)\b""").containsMatchIn(words) &&
            (preview || !Regex("""\b(guide me|show me|point to|where is)\b""").containsMatchIn(words))
    }
}

// Explicit preview wording and Guide always narrow authority, even with a Task prefix.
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
