package dev.glidecue

// Only explicit, locally recognised navigation can skip the preview.
// Unknown labels and potentially private drafts still need review.
internal fun Command.canNavigate() = when (verb) {
    "up", "down", "home", "back", "recent", "find", "circle", "underline", "note", "headings" -> true
    "type" -> !privateText(label)
    "tap" -> label.lowercase() in setOf("search", "home", "back", "next page", "previous page", "help",
        "view", "library", "sort", "edit", "file", "new", "new tab", "show tabs", "downloads", "history", "photos", "browse", "next", "previous", "filter", "filters", "zoom in", "zoom out", "refresh", "settings", "menu")
    else -> false
}

internal fun Command.previewLabel(): String = when (verb) {
    "type" -> "Insert into the empty field: $label"
    "tap" -> "Tap “$label”"
    "watchLabel" -> "Watch this window for “$label” for up to one minute. Highlight only."
    "follow" -> "Show visible headings for one minute"
    "notifications" -> "Open notifications"
    "note" -> "Show note: $label"
    else -> (verb + " " + label).trim().replaceFirstChar { it.uppercase() }
}

internal fun safeToInvoke(label: String): Boolean {
    // Authorization belongs to the user in the destination app. Never use
    // Accessibility to approve payments, device access or a destructive operation.
    if (Regex("भेजें|भेजो|भुगतान|खरीदें|अनुमति दें|हटाएँ|हटाएं|पासवर्ड|పంపు|పంపండి|చెల్లించు|చెల్లింపు|కొనండి|అనుమతించు|తొలగించు|పాస్‌వర్డ్").containsMatchIn(label)) return false
    return !Regex("""(?i)\b(pay\w*|buy|purchase|transfer|checkout|send money|allow|grant|authorize|approve|install|delete|erase|uninstall|password|unlock|sign in|log in)\b""")
        .containsMatchIn(label)
}

internal fun speechRoute(phone: Boolean, local: Boolean, system: Boolean): GuideSpeech? = when {
    phone && system -> GuideSpeech.SYSTEM
    local -> GuideSpeech.LOCAL
    else -> null
}

// Insertion is available only from the foreground bar, never the hands-free parser.
internal fun panelCommand(words: String, now: Long): Command? {
    if (words.length > 120 || draftFrame(words) == null) return null
    Regex("""(?i)swipe (left|right|up|down)""").matchEntire(words.trim())?.let {
        return Command("swipe", it.groupValues[1].lowercase())
    }
    val watch = watchLabel(words)
    if (watch != null) return watch
    val insert = Regex("""^(?:type|dictate|insert text) +(.+)$""", RegexOption.IGNORE_CASE).matchEntire(words)
    if (insert != null) return Command("type", insert.groupValues[1].trim())
    return Natural().resolve(words, now)
}

// Never carry a field insertion, app switch or approval into a listening service.
internal fun Command.windowRoutine() = verb in setOf("seekUp", "seekDown", "up", "down", "note", "find", "circle", "underline", "headings") ||
    (verb == "tap" && canNavigate() && safeToInvoke(label))

internal fun quickVoiceTap(options: List<String>, confidence: Float?): Command? {
    if (needsRepeat(confidence) || options.isEmpty()) return null
    val first = parseCommand(options.first()) ?: return null
    if (first.verb != "tap" || !first.windowRoutine()) return null
    return first.takeIf { options.drop(1).all { it.equals(options.first(), true) } }
}

// Available only through the visible command panel. A background recognizer,
// model proposal or saved action cannot authorize a monitoring session.
private val watchStart = Regex("""(?i)^(?:(?:watch|wait) for|(?:tell|let) me (?:know )?when)\b""")
internal fun wantsWatch(words: String) = watchStart.containsMatchIn(words.trim())
private val watchRequest = Regex("""(?i)(?:(?:watch|wait) for|(?:tell|let) me (?:know )?when) +(.+?)(?: (?:appears|shows up|is visible))?[.!?]*""")
internal fun watchLabel(words: String): Command? {
    val label = watchRequest.matchEntire(words.trim())?.groupValues?.get(1)?.trim() ?: return null
    if (label.isBlank() || label.length > 70 || privateText(label) || draftFrame(label) == null ||
        !safeToInvoke(label) || Regex("""(?i)\b(then|code|private|wallet|incognito)\b""").containsMatchIn(label)) return null
    return Command("watchLabel", label)
}

// A new sequence must be explicit. A single step can replace a paused plan only
// with a correction prefix. Never let a partial transcript authorize a tap.
internal fun liveTurn(options: List<String>, confidence: Float?): String? {
    if (options.isEmpty() || confidence == null || !confidence.isFinite() ||
        confidence !in .8f..1f || needsRepeat(confidence)) return null
    return options.map { it.trim().trimEnd('.', '!', '?').lowercase() }.distinct().singleOrNull()
        ?.takeIf { it.length in 1..200 }
}

internal fun Command.liveStep() = verb in setOf("up", "down") ||
    (verb == "tap" && windowRoutine() && label.lowercase() in setOf("home", "library", "browse",
        "search", "filter", "filters", "sort", "next page", "previous page", "photos", "help", "menu"))

internal fun liveNavigation(turn: String): List<Command>? {
    val words = turn.replaceFirst(Regex("^(?:actually|instead)[, ]+"), "")
    val parts = words.split(" then ")
    if (parts.size !in 1..6 || (parts.size == 1 && words == turn)) return null
    return parts.map {
        val step = when {
            it == "scroll down" -> Command("down")
            it == "scroll up" -> Command("up")
            it.startsWith("tap ") || it.startsWith("click ") -> Command("tap", it.substringAfter(' '))
            else -> return null
        }
        if (!step.liveStep()) return null
        step
    }
}
