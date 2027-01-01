package dev.glidecue

// Compile only the user's own words. Neither a model answer nor screen content
// can add a second instruction. A literal note or draft consumes its whole tail.
internal data class PhonePlan(val app: String?, val actions: List<Command>)
internal const val MAX_PHONE_STEPS = 64
// Applied only to final recognizer output after Stop, wake and confidence
// checks. Never split or rewrite the user's literal draft or search terms.
private val mixedLaunch = Regex("""(?:please )?(calculator|chrome|notes|notes app|कैलकुलेटर|క్యాలిక్యులేటర్) (?:ko |को |ని )?(?:kholo|khol do|खोलो|खोल दो|open (?:karo|करो|cheyi|chey|చేయి|చేయండి)|తెరువు)""")
private val mixedScroll = Regex("""(?:(?:please|कृपया|దయచేసి) )?(?:((?:upar|oopar|paiki|pai ki|ऊपर|పైకి|పై కి))|(?:neeche|niche|neechey|kinda|kindaki|kindaku|kinda ki|krindaki|नीचे|కిందకి|కిందకు|క్రిందకి|క్రిందకు)) (?:scroll|स्क्रॉल|स्क्रोल|స్క్రోల్) (?:karo|kijiye|karein|cheyi|chey|cheyyi|cheyandi|करो|करें|कीजिए|చేయి|చెయ్యి|చేయండి)""")
private val mixedDirection = Regex("""(?:(?:please|कृपया|దయచేసి) )?(?:scroll|स्क्रॉल|स्क्रोल|స్క్రోల్) (up|down|अप|डाउन|అప్|డౌన్) (?:karo|kijiye|karein|cheyi|chey|cheyyi|cheyandi|करो|करें|कीजिए|చేయి|చెయ్యి|చేయండి)""")

// Match only a named public field. The captured value is consumed once by
// namedDraft, which checks sensitivity and never emits an Enter action.
private val fieldIntent = Regex("""(?i)(?:click|tap|select|focus)(?: on)? (?:the )?(city|title|first name|last name|company|country|subject|search|filter)(?: box| field| bar)?,? (?:and then|then|and) (?:type|enter|write) (.{1,120})""")
private val fieldTail = Regex("""(?i)(?:put|type|write|enter) (.{1,120}?) (?:in|into) (?:the )?(city|title|first name|last name|company|country|subject|search|filter)(?: field| box| bar)?[.!?]?""")
private val appAndStep = Regex("""(?i)(?:open|launch|start|in) (?:the )?(chrome|firefox|edge|brave|youtube|spotify|settings|maps|clock|calculator)(?: app)?,? (?:and then |and |then )?((?:scroll |tap |click |select |focus |fill |put |type |enter |write |new tab\b|open a new tab\b).*)""")
private val mixedNote = Regex("""(?i)(?:notes(?: app)?|नोटपैड|నోట్స్) (?:kholo|खोलो|open (?:karo|cheyi|చేయి)|తెరువు) (?:aur|और|phir|tarvata|తర్వాత|and) (?:type|write|लिखो|టైప్ చేయి) (.+)""")
private val browserPrefix = Regex("""(?i)(chrome|edge|firefox|brave|क्रोम|క్రోమ్) (?:mein|में|lo|లో|kholo aur|खोलो और|open cheyi tarvata|తెరువు తర్వాత) (.+)""")
private val mixedWeb = Regex("""(?i)(youtube|google|github|wikipedia|यूट्यूब|गूगल|గూగుల్|యూట్యూబ్|गिटहब|గిట్‌హబ్|विकिपीडिया|వికీపీడియా) (?:pe|par|पर|lo|లో) (.+)""")
private val verbFirst = Regex("""(?i)(?:search (?:karo|करो|cheyi|చేయి)|ढूंढो|खोजो|खोजें|सर्च कीजिए|వెతుకు|వెతకండి|సెర్చ్ చేయండి) (.+)""")
private val verbLast = Regex("""(?i)(.+?) (?:search (?:karo|करो|cheyi|చేయి)|सर्च करो|खोजो|खोजें|వెతుకు|వెతకండి|సెర్చ్ చేయి)""")
private val unsupportedQuery = Regex("""(?i)\b(?:then|never|don't|do not|mat|nahi|vaddu|kaadu|password|otp|token|pin|send|pay|delete|submit|install|click|tap|open|type|approve|allow|go to|scroll|switch|zoom|in a new tab)\b|मत |नहीं|भेजो|हटाओ|पासवर्ड|क्लिक|చేయకు|వద్దు|పంపు|తొలగించు|పాస్‌వర్డ్|క్లిక్|@|://|\d{5}|[\u202a-\u202e\u2066-\u2069]""")

private fun spokenSearch(phrase: String): String? {
    val clean = phrase.trimEnd('।', '.', '!', '?')
    Regex("""(?i)(?:open(?: up)?|launch|start|using|in) (?:the )?(google chrome|chrome|firefox|microsoft edge|edge|brave)(?: browser)?[,.]? (?:and then |then |and |to )?(?:look up|find|search for) (.{1,140}?) (?:on|in) (you ?tube|google|git ?hub|reddit)[.!?]?""").matchEntire(clean)?.let {
        val (app, words, provider) = it.destructured
        val query = words.trim()
        if (query.isBlank() || unsupportedQuery.containsMatchIn(query) || privateText(query)) return null
        val browser = app.substringAfter(' ')
        val request = "In $browser, Search " + provider.replace(" ", "") + " for $query"
        return request.takeIf { siteSearch(it) != null }
    }
    val scope = browserPrefix.matchEntire(clean)
    val target = mixedWeb.matchEntire(scope?.groupValues?.get(2) ?: clean) ?: return null
    val (provider, body) = target.destructured
    val query = (verbFirst.matchEntire(body) ?: verbLast.matchEntire(body))?.groupValues?.get(1)?.trim() ?: return null
    if (query.length !in 1..140 || unsupportedQuery.containsMatchIn(query) || privateText(query)) return null
    val site = when (provider) {
        "यूट्यूब", "యూట్యూబ్" -> "YouTube"
        "गूगल", "గూగుల్" -> "Google"
        "गिटहब", "గిట్‌హబ్" -> "GitHub"
        "विकिपीडिया", "వికీపీడియా" -> "Wikipedia"
        else -> provider
    }
    val browser = when (val app = scope?.groupValues?.get(1)) {
        "क्रोम", "క్రోమ్" -> "Chrome"
        else -> app
    }
    val request = (if (browser == null) "" else "In $browser, ") + "Search $site for $query"
    return request.takeIf { siteSearch(it) != null }
}

private fun namedFieldIntent(request: String): String? {
    fieldIntent.matchEntire(request)?.let { return "fill " + it.groupValues[1] + " with " + it.groupValues[2] }
    fieldTail.matchEntire(request)?.let { return "fill " + it.groupValues[2] + " with " + it.groupValues[1] }
    return null
}

// Match a whole user command only. Keep unknown phrases and literal content untouched.
internal fun mixedLocalCommand(raw: String): String {
    if (raw.length > 200 || raw.any { it.isISOControl() }) return raw
    val phrase = raw.trim().replaceFirst(Regex("""(?i)^(?:(?:can|could|would) you )?(?:please )?"""), "")
    // Existing "open Notes. Then, type …" turns already preserve the
    // user's spelling and the entire literal via englishVoiceTurn.
    if (Regex("""(?i)^(?:open|launch) (?:the )?notes(?: app)?[,.]? (?:and then|then|after that),? (?:type|write) """).containsMatchIn(phrase)) return raw
    Regex("""(?i)(?:(?:take|make|create|write) (?:a )?(?:new )?note(?: in (?:the )?notes app)?(?: (?:saying|that says|that reads)|[:,])|(?:open(?: up)?|launch|start|in) (?:the )?notes(?: app)?(?:[,.]? (?:and then|and|then|after that)[,]?|[:,.]) (?:please )?(?:type|write|enter|draft)[:,]?|(?:नोट्स|नोटपैड) में (?:लिखो|लिखें|लिखिए)|నోట్స్ లో (?:రాయి|రాయండి|టైప్ చేయండి)) (.{1,120})""").matchEntire(phrase)?.let {
        val value = it.groupValues[1]
        if (!Regex("पासवर्ड|पिन कोड|ओटीपी|పాస్‌వర్డ్|ఓటీపీ|పిన్ కోడ్").containsMatchIn(value) && noteDraft(value) != null) return "Open notes then type $value"
        return raw
    }
    val localizedField = Regex("""(शहर|देश|शीर्षक|सर्च बॉक्स) में (.{1,100}) (?:लिखो|लिखिए|टाइप करो)""").matchEntire(phrase)
        ?: Regex("""(నగరం|దేశం|శీర్షిక|సెర్చ్ బాక్స్) ?లో (.{1,100}) (?:రాయి|రాయండి|టైప్ చేయి|టైప్ చేయండి)""").matchEntire(phrase)
    localizedField?.let {
        val (name,value) = it.destructured
        val field = when (name) {
            "शहर","నగరం" -> "City"
            "देश","దేశం" -> "Country"
            "शीर्षक","శీర్షిక" -> "Title"
            else -> "Search"
        }
        val draft = "fill $field with $value"
        return if (!Regex("""(?i)पासवर्ड|पिन|ओटीपी|भेजो|పాస్‌వర్డ్|ఓటీపీ|పిన్|పంపు|\b(then|click|tap)\b""").containsMatchIn(value) && namedDraft(draft) != null) draft else raw
    }
    mixedNote.matchEntire(phrase)?.let { return "Open notes then type " + it.groupValues[1] }
    spokenSearch(phrase)?.let { return it }
    namedFieldIntent(phrase)?.let { return it }
    appAndStep.matchEntire(phrase)?.let {
        val (app, tail) = it.destructured
        val step = namedFieldIntent(tail) ?: tail
        return "Open $app then $step"
    }
    val words = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFC)
        .trim().trimEnd('.', '!', '?', '।').lowercase().replace(Regex(" +"), " ")
    when (words) {
        "नीचे स्क्रॉल करें", "नीचे स्क्रोल करो", "नीचे स्क्रॉल करो", "కిందకు స్క్రోల్ చేయండి", "కిందకి స్క్రోల్ చేయండి", "కిందకి స్క్రోల్ చేయి" -> return "scroll down"
        "ऊपर स्क्रॉल करें", "ऊपर स्क्रोल करो", "ऊपर स्क्रॉल करो", "పైకి స్క్రోల్ చేయండి", "పైకి స్క్రోల్ చేయి" -> return "scroll up"
        "क्रोम खोलें", "क्रोम खोलो", "క్రోమ్ తెరవండి", "క్రోమ్ తెరువు" -> return "open chrome"
        "कैलकुलेटर खोलें", "క్యాలిక్యులేటర్ తెరవండి" -> return "open calculator"
        "नया टैब खोलें", "కొత్త ట్యాబ్ తెరవండి" -> return "new tab"
    }
    mixedLaunch.matchEntire(words)?.let {
        return when (it.groupValues[1]) {
            "chrome" -> "open chrome"
            "notes", "notes app" -> "open notes"
            else -> "open calculator"
        }
    }
    mixedScroll.matchEntire(words)?.let {
        return if (it.groupValues[1].isNotEmpty()) "scroll up" else "scroll down"
    }
    mixedDirection.matchEntire(words)?.let {
        return if (it.groupValues[1] in setOf("up","अप","అప్")) "scroll up" else "scroll down"
    }
    return raw
}

internal fun englishVoiceTurn(raw: String): String {
    val mixed = mixedLocalCommand(raw)
    if (mixed != raw) return mixed
    val start = Regex("""(?i)^(?:(?:could|can|would) you[, ]+)?(?:please[, ]+)?(?=(?:open|launch|scroll|show|tap|click|circle|underline|zoom) )""")
    if (raw.length > 200 || !start.containsMatchIn(raw)) return raw
    val words = raw.replaceFirst(start, "")
    val tail = Regex("""(?i)\b(?:type|enter|write|note|search|map|fill|draft|label|find) """).find(words)?.range?.first ?: words.length
    return words.take(tail).replace(Regex("""(?i)[,.!?]? +(?:(?:and +)?then|after that)[, ]+"""), " then ") + words.drop(tail)
}
private val separator = Regex("""(?i),? +(?:and +)?then +""")
private val literal = Regex("""(?i)^(type|write|note|search for|map|fill) +""")
private val fill = Regex("""(?i)fill (?:the )?(city|title|first name|last name|company|country|subject|search(?: box)?|find|filter)(?: field)? with (.{1,120})""")
private val unsafeDraft = Regex("""(?i)\b(send|share|submit|post|confirm|remove|discard|delete|grant|purchase|pay|install|sign out|logout|reset|security|cvv|card|terminal|shell)\b""")

internal fun namedDraft(text: String): Command? {
    val (name, value) = fill.matchEntire(text)?.destructured ?: return null
    if (draftFrame(value) == null || privateText(value) || unsafeDraft.containsMatchIn(value) ||
        !safeToInvoke(value)) return null
    return Command("fill", value, name.lowercase())
}

// Separate syntax from single-field dictation. A value never becomes a tap.
internal fun formDrafts(raw: String): List<Command>? {
    val body = Regex("""(?i)fill (?:in )?(?:(?:the|this) )?form[,: ]+(.{1,200})""")
        .matchEntire(raw)?.groupValues?.get(1) ?: return null
    val items = body.replace(Regex("""(?i)[, ]+(?:do not|don['’]t) submit[.!]?$"""), "")
        .split(Regex("""(?i)\s*[,;]\s*| +(?:and |then )(?=(?:city|title|first name|last name|company|country|subject)\b)"""))
    if (items.size !in 1..6) return null
    val pair = Regex("""(?i)(?:and )?(city|title|first name|last name|company|country|subject)(?: *[:=] *| +(?:is |with )?)(.{1,80})""")
    val values = items.map {
        val (name, value) = pair.matchEntire(it.trim())?.destructured ?: return null
        if (Regex("""(?i)\b(then|click|tap|agree|consent|execute|upload)\b""").containsMatchIn(value)) return null
        namedDraft("fill $name with " + value.trim()) ?: return null
    }
    return values.takeIf { rows -> rows.distinctBy { it.field }.size == rows.size }
}

// Only the visible local runner may request a named draft. Stored shortcuts,
// model replies and the background speech service cannot grant this ability.
internal fun Command.planStep() = windowRoutine() ||
    (verb == "await" && label.lowercase() in setOf("library","filter","filters","browse","home","menu","view","edit","search")
        && Command("tap", label).windowRoutine()) ||
    (verb == "fill" && field == "note body" && noteDraft(label) == this) ||
    (verb == "fill" && namedDraft("fill $field with $label") == this)

internal fun sameControl(wanted: String, raw: String): Boolean {
    if (browserLabel(wanted, raw)) return true
    if (wanted.equals(raw, true)) return true
    if (!Command("tap", wanted).windowRoutine()) return false
    val name = raw.trim().lowercase().removeSuffix(" button")
    return name == wanted.lowercase() || (wanted.equals("search", true) && name in setOf("search box","search field","search bar"))
}

private fun canonicalTap(text: String): String {
    browserCommand(text)?.let { return "tap $it" }
    val label = Regex("""(?i)(?:tap|click|select) (?:on )?(?:the )?([a-z ]{2,36}?)(?: button)?[.!?]*""")
        .matchEntire(text)?.groupValues?.get(1) ?: return text
    val known = listOf("search","library","downloads","settings","photos","history","browse","filter","refresh")
    if (Command("tap", label).windowRoutine()) return "tap $label"
    val match = known.singleOrNull { launcherRank(label, it) == 1 } ?: return text
    return "tap $match"
}
private val seek = Regex("""(?i)scroll (?:((?:up|down)) )?(?:until (?:you (?:see|find) )?|to )(.{1,70}?)[.!?]*""")
internal fun findByScrolling(text: String): Command? {
    val (direction, label) = seek.matchEntire(text.trim())?.destructured ?: return null
    if (privateText(label) || draftFrame(label) == null || separator.containsMatchIn(label)) return null
    return Command(if (direction.equals("up", true)) "seekUp" else "seekDown", label)
}
// The body is literal, including "then". Never pass it to another parser.
private val openNote = Regex("""(?i)^(?:open|launch|start) (?:the )?(notes(?: app)?|google keep|keep notes|samsung notes),? (?:and then|and|then) (?:type|write) (.+)$""")
internal val notesPackages = setOf("com.google.android.keep", "com.samsung.android.app.notes")
internal fun notePackage(name: String, installed: Collection<String>): String? {
    val candidates = installed.toSet().intersect(notesPackages)
    return when (name.lowercase()) {
        "google keep", "keep notes" -> "com.google.android.keep".takeIf { it in candidates }
        "samsung notes" -> "com.samsung.android.app.notes".takeIf { it in candidates }
        "notes", "notes app" -> candidates.singleOrNull()
        else -> null
    }
}

internal fun noteDraft(value: String): Command? {
    if (value.isBlank() || value.length > 120 || draftFrame(value) == null || privateText(value) ||
        voiceStopReason(value) != null || unsafeDraft.containsMatchIn(value) || !safeToInvoke(value)) return null
    return Command("fill", value, "note body")
}

internal fun isSequence(text: String) = openNote.matches(text.trim()) || text.startsWith("fill ", true) || findByScrolling(text) != null || siteSearch(text) == null &&
    !Regex("""(?i)^(open|launch) (?:the )?(?:calculator|calc) (?:and )?then (?:add|subtract|divide|multiply|calculate) """).containsMatchIn(text) &&
    !literal.containsMatchIn(text.trim()) && separator.containsMatchIn(text)

internal fun phonePlan(text: String): PhonePlan? {
    if (!isSequence(text) || text.length > 200 || draftFrame(text) == null) return null
    var rest = text.trim()
    val parts = mutableListOf<String>()
    while (parts.size < MAX_PHONE_STEPS && !literal.containsMatchIn(rest)) {
        val split = separator.find(rest) ?: break
        parts.add(rest.substring(0, split.range.first).trim())
        rest = rest.substring(split.range.last + 1).trim()
    }
    parts.add(rest)
    if (parts.size > MAX_PHONE_STEPS || parts.any { it.isBlank() }) return null
    val launch = PhoneCommands.parse(parts.first(), emptyList(), null) as? PhoneResult.Preview
    val app = when (launch?.target) {
        Destination.APP -> launch.value
        Destination.SETTINGS -> "Settings"
        null -> null
        else -> return null
    }
    val actions = parts.drop(if (app == null) 0 else 1).flatMap {
        if (it.startsWith("await ", true)) listOf(Command("await", it.substringAfter(' ')))
        else formDrafts(it) ?: listOf(namedDraft(it) ?: findByScrolling(it) ?: panelCommand(canonicalTap(it), 0) ?: return null)
    }
    if (actions.isEmpty() || actions.size > MAX_PHONE_STEPS || actions.any { !it.planStep() }) return null
    if (actions.any { it.verb == "await" } && (actions.size != 2 || actions.first().verb != "await" || actions.last().verb != "fill")) return null
    val taps = actions.filter { it.verb == "tap" }.map { it.label.lowercase() }
    if (taps.size > 4 || taps.distinct().size != taps.size) return null
    val navigation = actions.dropLastWhile { it.verb == "fill" }
    if (actions.last().verb == "fill" && navigation.any { it.verb !in setOf("up","down","tap","await") }) return null
    if (navigation.dropLast(1).any { it.verb !in setOf("up", "down", "find", "circle", "underline", "tap") }) return null
    return PhonePlan(app, actions)
}

internal fun launcherKey(label: String): String = when (val key = label.trim().lowercase().replace(" ", "")) {
    "calc", "calci", "claculator" -> "calculator"
    "googlechrome" -> "chrome"
    "googlemaps" -> "maps"
    "microsoftedge" -> "edge"
    "bravebrowser" -> "brave"
    "vlcforandroid" -> "vlc"
    else -> key
}

internal fun PhoneResult.Preview.immediate(pkg: String = "", explicit: Boolean): Boolean {
    if (!explicit) return false // A model may suggest a step, never approve it.
    return when (target) {
        // Resolve against the launcher package, not a fuzzy match or spoken alias.
        Destination.APP -> (quickDestination(target, pkg) || matchesHandoff(value, pkg)) &&
            !Regex("""(?i)\b(install|uninstall|reset|wipe|root)\w*""").containsMatchIn(value)
        Destination.CAMERA -> true
        Destination.PLAY -> provider in setOf("board", "video") && !privateText(value)
        Destination.SITE -> provider in searchSites && !privateText(value)
        Destination.SEARCH -> !privateText(value)
        else -> quickDestination(target, pkg)
    }
}

internal fun speechCaption(words: String): String =
    if (privateText(words) || words.any { it.isISOControl() }) "Private speech hidden" else words.take(70)

internal fun privateText(text: String) = Regex(
    """(?i)@|\d{5}|(?:\d[ -]?){10}|\b(address|phone|password|passcode|bank|pin|otp|secret|token|credentials?|api key|private key|credit card|account number)\b"""
).containsMatchIn(text)

// Resolve every destination before opening anything. A model or accessibility
// label cannot introduce a handoff. Only user-named navigation is composable.
internal fun phoneStages(text: String): List<PhonePlan>? {
    if (text.length > 200 || draftFrame(text) == null || !isSequence(text)) return null
    openNote.matchEntire(text.trim())?.let {
        val draft = noteDraft(it.groupValues[2]) ?: return null
        return listOf(PhonePlan(it.groupValues[1], listOf(draft)))
    }
    if (text.startsWith("fill ", true) || Regex("""(?i) then fill """).containsMatchIn(text))
        return phonePlan(text)?.let { listOf(it) }
    val parts = separator.split(text.trim().trimEnd('.', '!', '?'))
    val opens = Regex("""(?i)(?:open|launch) (?:the )?([a-z0-9][a-z0-9 ]{0,36}?)(?: app)?""")
    if (parts.drop(1).none { opens.matches(it) && browserCommand(it) == null }) return phonePlan(text)?.let { listOf(it) }
    if (parts.size !in 2..MAX_PHONE_STEPS || !opens.matches(parts.first())) return null
    val groups = mutableListOf<MutableList<String>>()
    for (part in parts) {
        if (opens.matches(part)) groups.add(mutableListOf())
        else if (!Regex("""(?i)(?:scroll (?:up|down)(?: (?:twice|three times))?|tap (?:search|home|library|menu|view|filter|help))""").matches(part)) return null
        groups.last().add(part)
    }
    if (groups.size !in 2..3) return null
    val stages = groups.map { group ->
        val name = opens.matchEntire(group.first())!!.groupValues[1]
        if (launcherKey(name) !in setOf("calculator","settings","clock","chrome","youtube","maps","firefox","spotify","edge","brave","vlc","youtubemusic")) return null
        val actions = group.drop(1).map { scopedCommand(it) }
        val stage = if (actions.isEmpty()) PhonePlan(name, emptyList())
            else phonePlan("Open $name then " + actions.joinToString(" then ")) ?: return null
        if (stage.actions.lastOrNull()?.verb == "tap" && group !== groups.last()) return null
        stage
    }
    if (stages.sumOf { it.actions.size + 1 } > MAX_PHONE_STEPS) return null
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
    "brave" -> pkg == "com.brave.browser"
    "edge" -> pkg == "com.microsoft.emmx"
    "vlc" -> pkg == "org.videolan.vlc"
    "youtubemusic" -> pkg == "com.google.android.apps.youtube.music"
    else -> false
}

internal fun noteBodyLabel(labels: List<String>): Boolean = labels.isNotEmpty() &&
    labels.all { it.lowercase() in setOf("note", "note body", "take a note", "start writing", "note text") }
