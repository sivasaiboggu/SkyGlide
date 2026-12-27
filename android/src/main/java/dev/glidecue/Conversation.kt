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

private val wakePrefix = Regex("""^(?:hey +)?sky ?glide[,! ]+""")
fun endConversation(text: String) = text.lowercase().trim().trimEnd('.', '!', '?', '।')
    .replaceFirst(wakePrefix, "") in setOf(
    "stop", "रुक जाओ", "ఆపండి", "aapu", "aagu", "ruko", "stop listening", "end conversation", "stop talking", "please stop", "stop now", "that’s enough", "cancel", "सुनना बंद करो", "వినడం ఆపు", "रुको", "बंद करो", "ఆపు", "ఆగు"
)
