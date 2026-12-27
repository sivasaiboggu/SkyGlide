package dev.glidecue

data class Command(val verb: String, val label: String = "", val field: String = "")

// Splitting a spoken note must never route its text back into the command parser.
private val nextCard = Regex(""" *; *| +(?:and +)?(?:next +note|अगला +नोट|తర్వాతి +నోట్) +""", RegexOption.IGNORE_CASE)
private val spokenMark = Regex("""^(.+?) +(circle karo|circle cheyi|सर्कल करो|సర్కిల్ చేయి|underline karo|underline cheyi|अंडरलाइन करो|అండర్లైన్ చేయి)$""", RegexOption.IGNORE_CASE)

fun parseCommand(raw: String): Command? {
    if (raw.length > 120 || raw.any { it.isISOControl() || it in '\u2028'..'\u202e' || it in '\u2066'..'\u2069' }) return null
    val note = Regex("""^(?:note|write(?: +on +(?:the +)?screen)?|नोट लिखो|నోట్ రాయి) +(.+)$""", RegexOption.IGNORE_CASE)
        .matchEntire(raw.trim())?.groupValues?.get(1)
    if (note != null) {
        val cards = note.split(nextCard).map { it.trim() }
        if (cards.size > 3 || cards.any { it.isBlank() }) return null
        return Command("note", cards.joinToString(";"))
    }
    val text = raw.trim().trimEnd('.', '।')
    browserCommand(text)?.let { return Command("tap", it) }
    // A leading command takes priority over phrases inside its label.
    if (text.substringBefore(' ').lowercase() !in setOf("tap","click","find","highlight","circle","underline","टैप","ట్యాప్","ढूंढो","చూపించు")) {
        spokenMark.matchEntire(text)?.let { match ->
            val shape = when (match.groupValues[2].substringBefore(' ').lowercase()) {
                "circle", "सर्कल", "సర్కిల్" -> "circle"
                else -> "underline"
            }
            return Command(shape, match.groupValues[1].trim())
        }
    }
    return when (text.lowercase()) {
        "follow headings", "हेडिंग फॉलो करो", "హెడ్డింగ్స్ ఫాలో చేయి" -> Command("follow")
        "show headings", "read headings", "हेडिंग दिखाओ", "హెడ్డింగ్స్ చూపించు" -> Command("headings")
        "scroll down", "नीचे scroll करो", "కిందకి scroll చేయి", "scroll down చేయి", "kinda scroll cheyi", "neeche scroll karo", "नीचे स्क्रॉल करो", "కిందకి స్క్రోల్ చేయి" -> Command("down")
        "scroll up", "ऊपर scroll करो", "పైకి scroll చేయి", "scroll up చేయి", "paiki scroll cheyi", "upar scroll karo", "ऊपर स्क्रॉल करो", "పైకి స్క్రోల్ చేయి" -> Command("up")
        "go home", "home", "होम", "హోమ్" -> Command("home")
        "go back", "back", "वापस", "వెనక్కి" -> Command("back")
        "recent apps" -> Command("recent")
        "notifications", "show notifications" -> Command("notifications")
        else -> {
            val label = text.substringAfter(' ', "").trim()
            if (label.isEmpty()) return null
            when (text.substringBefore(' ').lowercase()) {
                "circle" -> Command("circle", label)
                "underline" -> Command("underline", label)
                "tap", "click", "टैप", "ట్యాప్" -> Command("tap", label)
                "find", "highlight", "ढूंढो", "చూపించు" -> Command("find", label)
                else -> null
            }
        }
    }
}

fun draftFrame(text: String): ByteArray? {
    if (text.isBlank() || text.length > 800 || text.any {
        it.isISOControl() || it in '\u2028'..'\u202e' || it in '\u2066'..'\u2069'
    }) return null
    val bytes = text.toByteArray(Charsets.UTF_8)
    if (bytes.size > 2400) return null
    return byteArrayOf((bytes.size shr 8).toByte(), bytes.size.toByte()) + bytes
}


// No arbitrary command text travels on the approval channel.
data class Placement(val nonce: String, val move: String)
fun placement(text: String): Placement? {
    val parts = text.split('|')
    if (parts.size != 2 || !parts[0].matches(Regex("[0-9a-f]{32}"))) return null
    if (parts[1] !in setOf("snap left", "snap right", "maximize", "center")) return null
    return Placement(parts[0], parts[1])
}
