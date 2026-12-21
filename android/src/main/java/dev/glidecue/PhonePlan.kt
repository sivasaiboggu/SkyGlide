package dev.glidecue

// Compile only the user's own words. Neither a model answer nor screen content
// can add a second instruction. A literal note or draft consumes its whole tail.
internal data class PhonePlan(val app: String?, val actions: List<Command>)
private val separator = Regex("""(?i),? +(?:and +)?then +""")
private val literal = Regex("""(?i)^(type|write|note|search for|map) +""")
private val seek = Regex("""(?i)scroll (?:((?:up|down)) )?(?:until (?:you (?:see|find) )?|to )(.{1,70}?)[.!?]*""")
internal fun findByScrolling(text: String): Command? {
    val (direction, label) = seek.matchEntire(text.trim())?.destructured ?: return null
    if (privateText(label) || draftFrame(label) == null || separator.containsMatchIn(label)) return null
    return Command(if (direction.equals("up", true)) "seekUp" else "seekDown", label)
}
internal fun isSequence(text: String) = findByScrolling(text) != null || siteSearch(text) == null &&
    !Regex("""(?i)^(open|launch) (?:the )?(?:calculator|calc) (?:and )?then (?:add|subtract|divide|multiply|calculate) """).containsMatchIn(text) &&
    !literal.containsMatchIn(text.trim()) && separator.containsMatchIn(text)

internal fun phonePlan(text: String): PhonePlan? {
    if (!isSequence(text) || text.length > 200 || draftFrame(text) == null) return null
    var rest = text.trim()
    val parts = mutableListOf<String>()
    while (parts.size < 8 && !literal.containsMatchIn(rest)) {
        val split = separator.find(rest) ?: break
        parts.add(rest.substring(0, split.range.first).trim())
        rest = rest.substring(split.range.last + 1).trim()
    }
    parts.add(rest)
    if (parts.size > 8 || parts.any { it.isBlank() }) return null
    val launch = PhoneCommands.parse(parts.first(), emptyList(), null) as? PhoneResult.Preview
    val app = when (launch?.target) {
        Destination.APP -> launch.value
        Destination.SETTINGS -> "Settings"
        null -> null
        else -> return null
    }
    val actions = parts.drop(if (app == null) 0 else 1).map { findByScrolling(it) ?: panelCommand(it, 0) ?: return null }
    if (actions.isEmpty() || actions.any { !it.windowRoutine() }) return null
    // One ordinary navigation tap can precede read-only guidance or scrolling.
    // Do not chain two invocations across a changed screen.
    if (actions.count { it.verb == "tap" } > 1) return null
    if (actions.dropLast(1).any { it.verb !in setOf("up", "down", "find", "circle", "underline", "tap") }) return null
    return PhonePlan(app, actions)
}

internal fun launcherKey(label: String): String = when (val key = label.trim().lowercase().replace(" ", "")) {
    "calc", "calci", "claculator" -> "calculator"
    "googlechrome" -> "chrome"
    "googlemaps" -> "maps"
    else -> key
}

internal fun PhoneResult.Preview.immediate(pkg: String = "", explicit: Boolean): Boolean {
    if (!explicit) return quickDestination(target, pkg)
    return when (target) {
        Destination.APP -> pkg.isNotBlank() && !Regex("""(?i)\b(install|uninstall|reset|wipe|root)\w*""").containsMatchIn(value)
        Destination.CAMERA -> true
        Destination.SITE -> provider in searchSites && !privateText(value)
        Destination.SEARCH -> !privateText(value)
        else -> quickDestination(target, pkg)
    }
}

internal fun privateText(text: String) = Regex(
    """(?i)@|\d{5}|(?:\d[ -]?){10}|\b(address|phone|password|passcode|bank|pin|otp|secret|token|credentials?|api key|private key|credit card|account number)\b"""
).containsMatchIn(text)

// Resolve every destination before opening anything. A model or accessibility
// label cannot introduce a handoff. Only user-named navigation is composable.
internal fun phoneStages(text: String): List<PhonePlan>? {
    if (text.length > 200 || draftFrame(text) == null || !isSequence(text)) return null
    val parts = separator.split(text.trim().trimEnd('.', '!', '?'))
    val opens = Regex("""(?i)(?:open|launch) (?:the )?([a-z0-9][a-z0-9 ]{0,36}?)(?: app)?""")
    if (parts.drop(1).none { opens.matches(it) }) return phonePlan(text)?.let { listOf(it) }
    if (parts.size !in 2..8 || !opens.matches(parts.first())) return null
    val groups = mutableListOf<MutableList<String>>()
    for (part in parts) {
        if (opens.matches(part)) groups.add(mutableListOf())
        else if (!Regex("""(?i)(?:scroll (?:up|down)(?: (?:twice|three times))?|tap (?:search|home|library|menu|view|filter|help))""").matches(part)) return null
        groups.last().add(part)
    }
    if (groups.size !in 2..3) return null
    val stages = groups.map { group ->
        val name = opens.matchEntire(group.first())!!.groupValues[1]
        if (launcherKey(name) !in setOf("calculator","settings","clock","chrome","youtube","maps","firefox","spotify")) return null
        val actions = group.drop(1).map { scopedCommand(it) }
        val stage = if (actions.isEmpty()) PhonePlan(name, emptyList())
            else phonePlan("Open $name then " + actions.joinToString(" then ")) ?: return null
        if (stage.actions.lastOrNull()?.verb == "tap" && group !== groups.last()) return null
        stage
    }
    if (stages.sumOf { it.actions.size + 1 } > 8) return null
    return stages
}

internal fun matchesHandoff(name: String, pkg: String): Boolean = when (launcherKey(name)) {
    "settings" -> pkg == "com.android.settings"
    "clock" -> pkg in setOf("com.android.deskclock","com.google.android.deskclock","com.sec.android.app.clockpackage")
    "calculator" -> pkg in setOf("com.android.calculator2","com.google.android.calculator","com.sec.android.app.popupcalculator")
    "chrome" -> pkg == "com.android.chrome"
    "youtube" -> pkg == "com.google.android.youtube"
    "maps" -> pkg == "com.google.android.apps.maps"
    "firefox" -> pkg == "org.mozilla.firefox"
    "spotify" -> pkg == "com.spotify.music"
    else -> false
}
