package dev.glidecue

// Compare normalized, local launcher names. A tie always needs a choice.
internal fun launcherRank(raw: String, label: String): Int {
    val q = launcherKey(raw)
    val name = launcherKey(label)
    if (q.isEmpty() || name.isEmpty()) return 0
    if (raw.equals(label, true)) return 4
    if (q == name) return 3
    if (minOf(q.length, name.length) < 4 || maxOf(q.length, name.length) > 64 ||
        Regex("""(?i)install|delete|bank|admin|password|payment|wipe|reset|terminal|shell|security""").containsMatchIn(name)) return 0
    if (name.startsWith(q)) return 2
    val edits = if (minOf(q.length, name.length) >= 9) 2 else 1
    if (kotlin.math.abs(q.length - name.length) > edits) return 0
    var prev = IntArray(name.length + 1) { it }
    var older = prev
    for (i in 1..q.length) {
        val row = IntArray(name.length + 1)
        row[0] = i
        for (j in 1..name.length) {
            row[j] = minOf(row[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (q[i - 1] == name[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && q[i - 1] == name[j - 2] && q[i - 2] == name[j - 1])
                row[j] = minOf(row[j], older[j - 2] + 1)
        }
        older = prev
        prev = row
    }
    return if (prev.last() <= edits) 1 else 0
}

internal val searchSites = mapOf(
    "youtube" to "https://www.youtube.com/results?search_query=",
    "github" to "https://github.com/search?q=",
    "githubissues" to "https://github.com/search?type=issues&q=",
    "githubrepositories" to "https://github.com/search?type=repositories&q=",
    "githubpullrequests" to "https://github.com/search?type=pullrequests&q=",
    "githubdiscussions" to "https://github.com/search?type=discussions&q=",

    "google" to "https://www.google.com/search?q=",
    "maps" to "https://www.google.com/maps/search/?api=1&query=",
    "wikipedia" to "https://en.wikipedia.org/w/index.php?search=",
    "reddit" to "https://www.reddit.com/search/?q=",
    "bing" to "https://www.bing.com/search?q=",
    "duckduckgo" to "https://duckduckgo.com/?q=",
    "spotify" to "https://open.spotify.com/search/",
    "amazon" to "https://www.amazon.in/s?k=",
    "stackoverflow" to "https://stackoverflow.com/search?q=",
    "mdn" to "https://developer.mozilla.org/en-US/search?q=",
    "hackernews" to "https://hn.algolia.com/?q=",
    "arxiv" to "https://arxiv.org/search/?searchtype=all&query=",
    "x" to "https://x.com/search?q="
)
private const val providers = "you ?tube|google maps|maps|google|git ?hub(?: issues| repositories| pull requests| discussions)?|wikipedia|reddit|bing|duck ?duck ?go|spotify|amazon|stack ?overflow|hacker ?news|mdn|arxiv|x"
private val before = Regex("""(?i)(?:(?:in|on|open|launch|use) )?($providers)[,. ]+ *(?:(?:and then|then|and|to) )?(?:search(?: for)?|look up|find) (.+)""")
private val after = Regex("""(?i)(?:search(?: for)?|look up|find) (.+) (?:on|in|using) ($providers)""")
private val named = Regex("""(?i)search ($providers) for (.+)""")
internal val browserPackages = mapOf(
    "chrome" to "com.android.chrome", "edge" to "com.microsoft.emmx",
    "firefox" to "org.mozilla.firefox", "brave" to "com.brave.browser"
)
private val scopedBrowser = Regex("""(?i)(?:open|in|on|using|launch|start) (?:the )?(chrome|firefox|edge|brave)(?: browser)?,? (?:and then |then |and |to )?(.+)""")
private val searchDomain = Regex("""(?i)^(?:go to|visit|open) (?:www\.)?(github|google|youtube|reddit)(?:\.com)?/?(?=,? (?:and then |then |and )?search )""")

internal fun siteSearch(text: String): PhoneResult.Preview? {
    if (text.length > 200 || text.any { it.isISOControl() }) return null
    val clean = text.trim().replace(Regex("(?i)^(?:(?:could|can|would) you )?(?:please )?"), "")
    val scope = scopedBrowser.matchEntire(clean)
    val browser = scope?.groupValues?.get(1)?.lowercase().orEmpty()
    val request = (scope?.groupValues?.get(2) ?: clean).replace(searchDomain) { it.groupValues[1] }
    val first = before.matchEntire(request.replace(Regex("""(?i)^(open |launch |use )?wikipedia\.org(?=[, ])"""), "Wikipedia")) ?: named.matchEntire(request)
    val match = first ?: after.matchEntire(request) ?: return null
    val provider = launcherKey(match.groupValues[if (first != null) 1 else 2])
    val words = match.groupValues[if (first != null) 2 else 1].trim()
    // A follow-up must name a browser. Never promote a phrase buried in
    // quoted text, a negation or an earlier chain into a navigation step.
    val movement = Regex("""(?i)(.{1,140}?),? (?:and )?then scroll down(?: the results)?[.!?]?""").matchEntire(words)
    val scroll = browser.isNotEmpty() && movement != null &&
        !Regex("""(?i)\b(then|never|no|not|don['’]t|stop|cancel|tap|click|type|open|submit|pay|send|delete)\b|["“”]""").containsMatchIn(movement.groupValues[1])
    val query = if (scroll) requireNotNull(movement).groupValues[1].trim() else words
    if (provider !in searchSites || query.length !in 1..160 || query.any { it.isISOControl() }) return null
    val suffix = if (browser.isEmpty()) "" else " in $browser"
    val action = if (scroll) " then scroll down once" else ""
    val source = when (provider) {
        "githubissues" -> "GitHub issues"
        "githubrepositories" -> "GitHub repositories"
        "githubpullrequests" -> "GitHub pull requests"
        "githubdiscussions" -> "GitHub discussions"
        else -> provider
    }
    return PhoneResult.Preview(Destination.SITE, query, "Search $source for “$query”$suffix$action", provider, browser, scroll)
}

internal fun mathWords(text: String): String {
    val app = """(?:the )?(?:calculator|calculater|calculatr|calc|calci)(?: app)?"""
    val value = text.replace(Regex("""^(?:(?:in|on|use|open|launch) )?$app[, ]+ *(?:(?:then|and then|and|to) )?"""), "")
        .replace(Regex(""" (?:in|on|using) $app$"""), "")
        .removePrefix("what is ").removePrefix("calculate ")
    val pair = Regex("""(add|subtract|multiply|divide) ([\d.]+) (and|from|by|to) ([\d.]+)""").matchEntire(value)
    if (pair != null) {
        val (verb, a, join, b) = pair.destructured
        return when {
            verb == "add" && join in listOf("and", "to") -> "$a+$b"
            verb == "subtract" && join == "from" -> "$b-$a"
            verb == "multiply" && join in listOf("and", "by") -> "$a*$b"
            verb == "divide" && join == "by" -> "$a/$b"
            else -> value
        }
    }
    return value.replace(Regex("""^add (?=[\d.]+ *(?:\+|plus))"""), "")
}

private val placeDraft = Regex("""(?i)(?:put|type|enter|write) (.{1,110}?) (?:in|into) (?:the )?(city|title|first name|last name|company|country|subject|search|filter)(?: field| box)?[.!?]?""")
internal fun scopedCommand(raw: String): String {
    // A local alias never loads an external runtime or introduces provider instructions.
    val text = raw.replace(Regex("""(?i)^nyx[:,]? +(?=(?:open|in|on|tap|scroll|fill|click|launch) )"""), "")
    placeDraft.matchEntire(text)?.let {
        val (value, field) = it.destructured
        val candidate = "fill $field with $value"
        return if (namedDraft(candidate) != null) candidate else text
    }
    if (text.length > 200 || siteSearch(text) != null || draftFrame(text) == null) return text
    // Preserve literal content. Only introduce a sequence for a complete,
    // explicitly requested movement repeated a bounded number of times.
    val repeated = Regex("""(?i)(?:(?:open|launch|in) (.{1,45}?)(?:,? (?:and then |and |then )?))?scroll (up|down) (twice|two times|three times|four times|[2-6] times)[.!?]*""").matchEntire(text)
    if (repeated != null) {
        val (app, direction, amount) = repeated.destructured
        if (Regex("""(?i)\b(?:and|then|type|send|pay|delete)\b""").containsMatchIn(app)) return text
        val times = when (amount.lowercase()) {
            "twice", "two times" -> 2
            "three times" -> 3
            "four times" -> 4
            else -> amount.first().digitToInt()
        }
        return (if (app.isBlank()) "" else "Open $app then ") + List(times) { "scroll $direction" }.joinToString(" then ")
    }
    // Only the user's explicit navigation and field names enter the plan.
    val guided = Regex("""(?i)(?:in|on|inside) (?:the )?([\p{L}\d][\p{L}\d .+&'()-]{0,48}?),? (go to|open|wait for) (?:the )?(library|filters?|browse|home|menu|view|edit|search)(?: section| button| tab)?,? (?:and then|then|and) (.+)""").matchEntire(text)
    if (guided != null) {
        val (name, verb, label, tail) = guided.destructured
        val wait = verb.equals("wait for",true)
        val goal = if (wait) tail.replaceFirst(Regex("""(?i)^(?:click|tap|select) it,? (?:and then|then|and) """), "") else tail
        if (wait && goal == tail) return text
        val query = Regex("""(?i)(?:look for|find|search for|look up) (.{1,120})""").matchEntire(goal)
        val place = Regex("""(?i)set (?:the )?(city|country|first name|last name|title|subject|company|filter) to (.{1,110})""").matchEntire(goal)
        val last = when {
            query != null -> "search for " + query.groupValues[1]
            place != null -> "type " + place.groupValues[2] + " into " + place.groupValues[1]
            else -> return text
        }
        val request = "In $name tap $label then $last"
        if (request.length > 200 || Regex("""(?i)\b(open|go to|wait for|then|and|tap|click|type|run|execute|or)\b""").containsMatchIn(name)) return text
        val route = scopedCommand(request)
        val plan = phonePlan(route) ?: return text
        if (plan.actions.size != 2 || plan.actions.first() != Command("tap",label) || plan.actions.last().verb != "fill") return text
        return if (wait) route.replaceFirst("tap $label then ", "await $label then ") else route
    }
    // Compile a bounded navigation prefix into existing, revalidated steps.
    val placement = Regex("""(?i)(?:in|on|open|launch|start) (?:the )?([\p{L}\d][\p{L}\d .+&'()-]{0,48}?),? (?:and then |and |then )?((?:(?:(?:click|tap|select) (?:the )?(?:menu|edit|filters?|search|browse|settings|library|home|view|more options)(?: button)?|scroll (?:up|down)),? (?:and then|then|and) ){1,4})((?:put|type|enter|write) .+)""").matchEntire(text)
    if (placement != null) {
        val (name, steps, tail) = placement.destructured
        val (value, field) = placeDraft.matchEntire(tail)?.destructured ?: return text
        if (Regex("""(?i)\b(and|then|or|send|run|type|click|execute|tap|scroll)\b""").containsMatchIn(name) ||
            Regex("""(?i)\b(then|tap|click|press|open|launch|never|not|approve|password|otp|pin|token|secret)\b|@|://|\d{5}""").containsMatchIn(value)) return text
        val draft = "fill $field with $value"
        if (namedDraft(draft) == null) return text
        val current = Regex("""(?i)(?:this |current )?(?:app|page|website|window)""").matches(name)
        val navigation = steps.replace(Regex("""(?i),? (?:and then|then|and) """), " then ")
            .replace(Regex("""(?i)\b(click|select) """), "tap ")
        val result = (if (current) "" else "Open $name then ") + navigation + draft
        return if (phonePlan(result)?.actions?.lastOrNull() == namedDraft(draft)) result else text
    }
    val lookup = Regex("""(?i)(?:in|on|open|launch|start) (?:the )?([\p{L}\d][\p{L}\d .+&'()-]{0,48}?),? (?:and then |and |then )?((?:(?:(?:click|tap|select) (?:the )?(?:library|filters?|search|browse|settings|home)(?: button)?|scroll (?:up|down)),? (?:and then|then|and) ){1,4})(?:search for|look up) (.{1,120})""").matchEntire(text)
    if (lookup != null) {
        val (name, steps, queryText) = lookup.destructured
        if (Regex("""(?i)\b(and|then|or|send|run|type|click|execute|tap|scroll)\b""").containsMatchIn(name) ||
            Regex("""(?i)\b(then|tap|click|after that|open|type|install|send|pay|submit|delete|never|not|press enter)\b""").containsMatchIn(queryText) ||
            namedDraft("fill Search with $queryText") == null) return text
        val current = Regex("""(?i)(?:this |current )?(?:app|page|website|window)""").matches(name)
        val navigation = steps.replace(Regex("""(?i),? (?:and then|then|and) """), " then ")
        val result = (if (current) "" else "Open $name then ") + navigation + "fill Search with $queryText"
        return if (phonePlan(result) != null) result else text
    }
    val query = Regex("""(?i)(?:in|on|open|launch|start) (?:the )?([\p{L}\d][\p{L}\d .+&'()-]{0,48}?)(?:,? (?:and then |and |then |to )?)(?:search for|look up) (.{1,120})""").matchEntire(text)
    if (query != null && !Regex("""(?i)\b(and|then|or|send|run|type|click|execute)\b""").containsMatchIn(query.groupValues[1])) {
        val name = query.groupValues[1]
        val current = Regex("""(?i)(?:this |current )?(?:app|page|website|window)""").matches(name)
        return (if (current) "" else "Open $name then ") + "fill Search with " + query.groupValues[2]
    }
    val match = Regex("""(?i)^(?:in|on|open|launch|start) (?:the )?([\p{L}\d][\p{L}\d .+&'()-]{0,59}?)(?:,? +(?:and then |then |and |to )?|: +)(tap|click|scroll|find|circle|underline|fill|put|type|enter|write) (.+)$""")
        .matchEntire(text) ?: return text
    val (name, verb, tail) = match.destructured
    if (Regex("""(?i)\b(?:and|then|type|tap|click|run|execute|or)\b""").containsMatchIn(name)) return text
    val action = if (verb.equals("click", true)) "tap" else verb.lowercase()
    val prefix = if (Regex("""(?i)(?:this |current )?(?:app|page|website|window)""").matches(name)) "" else "Open $name then "
    val step = "$action $tail"
    if (action in setOf("put", "type", "enter", "write")) {
        val draft = placeDraft.matchEntire(step) ?: return text
        val candidate = "fill " + draft.groupValues[2] + " with " + draft.groupValues[1]
        return if (namedDraft(candidate) != null) prefix + candidate else text
    }
    return prefix + if (action == "fill") step else
        step.replace(Regex("""(?i) and (?=(?:tap|click|scroll|find|circle|underline|fill) )"""), " then ")
}
