package dev.glidecue

import java.io.IOException
import kotlin.math.roundToInt

internal class AccountFailure(val notice: String) : IOException(notice)

internal object GeminiConfig {
    const val live = "gemini-4-live"
    const val flash = "gemini-3.5-flash-lite"
    const val backup = "gemini-3.1-flash-lite"
    const val manual = "gemini-helium"
    const val thinking = "MINIMAL"
    const val spacing = 4000L
    const val maxSteps = 10
    const val maxBytes = 131072L
    val models = listOf(live,flash,backup,manual)
    fun route(model: String, screen: Boolean) = when(model) {
        manual, backup -> listOf(model)
        flash -> listOf(flash,backup)
        live -> if (screen) listOf(live,flash,backup) else listOf(flash,backup)
        else -> throw AccountFailure("Choose a Gemini model.")
    }
}

internal fun pixel(value: Int, size: Int): Int {
    require(value in 0..1000 && size > 0)
    return (value / 1000.0 * (size-1)).roundToInt()
}

internal class GeminiHistory {
    private val previous = mutableListOf<String>()
    val total get() = previous.size
    val results = mutableListOf<String>()
    fun allow(signature: String): Boolean {
        if (previous.size >= GeminiConfig.maxSteps || previous.count { it == signature } >= 2) return false
        previous += signature
        return true
    }
    fun record(value: String) {
        if (results.size >= 5) results.removeAt(0)
        results += value
    }
}

internal fun reviewRequired(command: String, target: String, model: Boolean): Boolean {
    val context = "$command $target"
    return model || Risk.entries.any { it.matches(context) } ||
        Regex("""(?i)\b(confirm|approve|allow|accept|agree|change|reset|log out|apply|continue|ok|book|unsubscribe|cancel order)\b""").containsMatchIn(context)
}
