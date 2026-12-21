package dev.glidecue

import android.content.Context

// Only first-party user commands reach here. Store canonical navigation
// clauses, never a search query, draft, observation or ChatGPT reply.
private val routineName = Regex("[a-z][a-z ]{1,27}")
private val launchStep = Regex("open (?:settings|clock|calculator|chrome|youtube|maps|photos|calendar)")
private val moveStep = Regex("scroll (?:down|up)|tap (?:search|home|library|menu|photos|view|filter|help)")
internal fun storedRoute(body: String): String? {
    val steps = body.split(Regex(",? (?:and )?then "))
    if (steps.size !in 2..8 || !launchStep.matches(steps.first()) ||
        steps.count { it.startsWith("tap ") } > 1 || !steps.drop(1).all { moveStep.matches(it) }) return null
    return steps.joinToString(" then ").takeIf { phonePlan(it) != null }
}

internal data class PhoneRoutine(val message: String, val plan: String? = null)
internal fun Context.localRoutine(raw: String): PhoneRoutine? {
    val text = raw.trim().trimEnd('.', '!', '?').lowercase().replace(Regex(" +"), " ")
    if (!Regex("""^(?:(?:remember|run|show|forget) routine\b|(?:show|list) (?:my )?routines\b)""").containsMatchIn(text)) return null
    val prefs = getSharedPreferences("navigationRoutines", Context.MODE_PRIVATE)
    if (text.matches(Regex("(?:show|list) (?:my )?routines")))
        return PhoneRoutine(prefs.all.keys.sorted().joinToString(" · ").ifEmpty { "No saved routines." })
    val hint = PhoneRoutine("Try “Remember routine reading as open Settings then scroll down”.")
    val match = Regex("""(run|show|remember|forget) routine (.+?)(?: as (.+))?""").matchEntire(text) ?: return hint
    val (verb, name, body) = match.destructured
    if (!routineName.matches(name) || (verb == "remember") != body.isNotEmpty() ||
        privateText(name) || name in setOf("stop","cancel","pay","send","approve")) return hint
    if (verb == "remember") {
        val route = storedRoute(body) ?: return hint
        if (prefs.contains(name) || prefs.all.size >= 8) return PhoneRoutine("Forget a routine first.")
        prefs.edit().putString(name, route).apply()
        return PhoneRoutine("Saved on this phone. Say “Run routine $name”.")
    }
    if (verb == "forget") {
        prefs.edit().remove(name).apply()
        return PhoneRoutine("Removed routine $name.")
    }
    val plan = prefs.getString(name, null)?.let(::storedRoute) ?: return PhoneRoutine("No matching routine. Try “List routines”.")
    return if (verb == "run") PhoneRoutine("", plan) else PhoneRoutine(plan)
}
