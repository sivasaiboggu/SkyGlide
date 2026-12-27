package dev.glidecue

// Keep model output separate from the accessibility command parser.
class Conversation {
    private val turns = ArrayDeque<Pair<String, String>>()
    fun clear() = turns.clear()
    fun remember(question: String, reply: String) {
        if (turns.size >= 3) turns.removeFirst()
        turns.addLast(question.take(400) to reply.take(500))
    }

    fun prompt(question: String, language: String) = buildString {
        appendLine("Reply in $language in two short spoken sentences. You have no tools or device access. Never claim to perform actions.")
        for ((q, a) in turns) {
            appendLine("User: $q")
            appendLine("Assistant: $a")
        }
        append("User: ${question.take(400)}\nAssistant:")
    }
}

private val wakePrefix = Regex("""^(?:hey[, ]+)?sky ?glide(?:[,!. ]+|$)""", RegexOption.IGNORE_CASE)
fun endConversation(text: String) = text.lowercase().trim().trimEnd('.', '!', '?', '।')
    .replaceFirst(wakePrefix, "") in setOf(
    "stop", "रुक जाओ", "ఆపండి", "aapu", "aagu", "ruko", "stop listening", "end conversation", "stop talking", "please stop", "stop now", "that’s enough", "cancel", "सुनना बंद करो", "వినడం ఆపు", "रुको", "बंद करो", "ఆపు", "ఆగు"
)

// Explicit, session-only gate over final transcripts. It never starts the
// microphone. Stop is checked separately and does not require a prefix.
internal class VoiceStandby {
    var required = false
        private set
    val hint get() = if (required) "Mic on · say “Hey SkyGlide” with each request" else "Listening…"

    fun accept(options: List<String>, confidence: Float?): List<String> {
        val first = options.firstOrNull()?.trim() ?: return emptyList()
        if (needsRepeat(confidence)) return emptyList()
        val key = first.replaceFirst(wakePrefix, "").trimEnd('.', '!', '?', '।').lowercase()
        if (key in setOf("go to sleep", "require wake phrase", "require the wake phrase", "go to standby")) {
            required = true
            return emptyList()
        }
        if (!required) return options
        if (!wakePrefix.containsMatchIn(first) || key.isBlank()) return emptyList()
        if (key == "wake up") {
            if (options.all { it.trim().equals(first, true) }) required = false
            return emptyList()
        }
        // A lower-ranked hypothesis cannot add a wake phrase or replace
        // the primary instruction.
        return options.map { it.trim().replaceFirst(wakePrefix, "") }
    }
}
