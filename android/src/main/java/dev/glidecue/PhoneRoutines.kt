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
private val modeName = Regex("[a-z]{2,16}(?: [a-z]{2,6})? mode")
private val reservedWord = Regex("""\b(stop|cancel|approve|no|yes|pay|password|delete|run|send|forget|preview|show|help|new|open|type|write|tap|click|zoom|scroll|search|label|note|remember|voice|list|command|commands|secret|token|pin|key|private|watch|wait|then|and|not|never|safe|admin|developer|airplane|dark|light)\b""")
private fun validMode(name: String) = modeName.matches(name) && !reservedWord.containsMatchIn(name) && !privateText(name)

internal fun Context.localRoutine(raw: String): PhoneRoutine? {
    var text = raw.trim().trimEnd('.', '!', '?').lowercase().replace(Regex(" +"), " ")
    if (text.length > 300 || raw.any { it.isISOControl() }) return null
    val prefs = getSharedPreferences("navigationRoutines", Context.MODE_PRIVATE)
    // An explicit key prefix prevents old routine names from becoming triggers.
    val modeHint = PhoneRoutine("Try “When I say reading mode, open Settings then scroll down”.")
    if (text.startsWith("when i say ")) {
        val (name, steps) = Regex("""when i say ([a-z ]+? mode)[,.:]? +(.+)""").matchEntire(text)?.destructured ?: return modeHint
        if (!validMode(name)) return modeHint
        val plan = storedRoute(steps) ?: return modeHint
        if (prefs.contains(":$name") || prefs.contains(name) || prefs.all.size >= 8) return PhoneRoutine("Forget a routine first.")
        prefs.edit().putString(":$name", plan).apply()
        return PhoneRoutine("Saved “$name” · $plan. Say “$name” to run.")
    }
    if (text == "list modes" || text == "list my modes")
        return PhoneRoutine(prefs.all.keys.filter { it.startsWith(":") }.map { it.drop(1) }.filter(::validMode)
            .sorted().joinToString(" · ").ifEmpty { "No saved modes." })
    val mode = Regex("""(?:(preview|show|remove) )?([a-z ]+ mode)""").matchEntire(text)
    if (mode != null && !text.contains(" routine ")) {
        val (task, name) = mode.destructured
        if (validMode(name) && prefs.contains(":$name")) {
            if (task == "remove") {
                prefs.edit().remove(":$name").apply()
                return PhoneRoutine("Removed $name.")
            }
            val route = (prefs.all[":$name"] as? String)?.let(::storedRoute) ?: return modeHint
            return if (task.isEmpty()) PhoneRoutine("", route) else PhoneRoutine(route)
        }
        if (task.isNotEmpty()) return PhoneRoutine("No matching mode. Try “List modes”.")
    }
    if (text.startsWith("preview routine ")) text = text.replaceFirst("preview ", "show ")
    if (!Regex("""^(?:(?:remember|run|show|forget) routine\b|(?:show|list) (?:my )?routines\b)""").containsMatchIn(text)) return null
    if (text.matches(Regex("(?:show|list) (?:my )?routines")))
        return PhoneRoutine(prefs.all.keys.filterNot { it.startsWith(":") }.sorted().joinToString(" · ").ifEmpty { "No saved routines." })
    val hint = PhoneRoutine("Try “Remember routine reading as open Settings then scroll down”.")
    val match = Regex("""(run|show|remember|forget) routine (.+?)(?: as (.+))?""").matchEntire(text) ?: return hint
    val (verb, name, body) = match.destructured
    if (!routineName.matches(name) || (verb == "remember") != body.isNotEmpty() ||
        privateText(name) || name in setOf("stop","cancel","pay","send","approve")) return hint
    if (verb == "remember") {
        val route = storedRoute(body) ?: return hint
        if (prefs.contains(name) || prefs.contains(":$name") || prefs.all.size >= 8) return PhoneRoutine("Forget a routine first.")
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
