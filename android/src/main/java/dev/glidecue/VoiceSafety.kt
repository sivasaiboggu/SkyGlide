package dev.glidecue

private val robotCheck = Regex("""(?i)\b((re|h)?captcha|robot check|i('m| am|’m) not a robot|verify (that )?you( are|'re|’re) (a )?human|human verification)\b""")
private val veto = Regex("""(?i)\b(do\s+not|don['’]?t|never|without|avoid|no)\s+((ever|please|press|click|tap|actually|automatically)\s+)*(send(ing)?|submit(ting)?|post(ing)?|publish(ing)?)\b""")

internal fun voiceStopReason(text: String): String? = when {
    robotCheck.containsMatchIn(text) -> "Robot check detected. Complete it yourself."
    veto.containsMatchIn(text) && formDrafts(text) == null -> "Nothing sent or submitted. Request a draft separately."
    else -> null
}

internal enum class Risk(val label: String, private val pattern: String) {
    SEND("Send", "send|reply|submit|publish|post|share|upload"),
    DELETE("Delete", "delete|erase|remove|discard|overwrite|wipe"),
    PURCHASE("Purchase", "purchase|buy|subscribe|checkout|order"),
    PAYMENT("Payment", "pay|transfer|authorize|payment|donate"),
    PASSWORD("Password", "password|passcode|pin code|sign in|log in"),
    SETTINGS("System settings", "settings|install|uninstall|grant|enable|disable|toggle|turn on|turn off|wi-fi|wifi|bluetooth|airplane mode|save changes");
    private val find = Regex("""(?i)\b($pattern)\b""")
    fun matches(title: String) = find.containsMatchIn(title)
}

internal fun approvalMode(prefs: android.content.SharedPreferences, risks: List<Risk>): String {
    val modes = risks.map { prefs.getString("risk_" + it.name, "Ask") }
    return when {
        modes.contains("Never") -> "Never"
        modes.isNotEmpty() && modes.all { it == "Go ahead" } -> "Go ahead"
        else -> "Ask"
    }
}

internal fun PhoneResult.Preview.risks(): List<Risk> = when (target) {
    Destination.EMAIL, Destination.SMS -> listOf(Risk.SEND)
    else -> emptyList()
}

// Recognition can complete after TTS has stopped. Remember when speech
// began, and require review even if the final result arrives much later.
internal class PlaybackOverlap {
    private var playing = false
    private var interrupted = false
    private var tail = 0L
    fun begin() {
        playing = true
        interrupted = false
        tail = 0L
    }
    fun end(now: Long) {
        playing = false
        tail = now + 400
    }
    fun onset(now: Long): Boolean {
        if (!playing && now >= tail) return false
        interrupted = true
        end(now)
        return true
    }
    fun consume(now: Long): Boolean {
        val review = playing || interrupted || now < tail
        clear()
        return review
    }
    fun clear() {
        playing = false
        interrupted = false
        tail = 0L
    }
}
