package dev.glidecue

import android.content.Context
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.withTimeoutOrNull

// Local selection is independent of sign-in. Never retry an offline prompt with a remote service.
internal const val nanoName = "Gemini Nano"
internal fun Context.activeModel() = if (
    getSharedPreferences("account", Context.MODE_PRIVATE).getBoolean("nano", false)
) nanoName else planModel()

internal fun Context.chooseNano() {
    getSharedPreferences("account", Context.MODE_PRIVATE).edit()
        .remove("selectedModel").putBoolean("nano", true).apply()
}

internal suspend fun nanoStatus(download: Boolean): Int {
    val client = Generation.getClient()
    try {
        val status = client.checkStatus()
        if (status != FeatureStatus.DOWNLOADABLE || !download) return status
        client.download().collect { }
        return client.checkStatus()
    } finally { client.close() }
}

internal suspend fun Context.askSelected(model: String, goal: String): PhoneResult {
    require(model.isNotEmpty() && model == activeModel())
    if (model != nanoName) return ChatAccount(applicationContext).propose(model, goal)
    if (goal.length !in 1..300 || privateText(goal) || goal.any { it.isISOControl() })
        return PhoneResult.Answer("Use one short request without private details.")
    val unavailable = PhoneResult.Answer("Gemini Nano is unavailable. Try a phone command or check your model.")
    return withTimeoutOrNull(30000L) {
        val client = Generation.getClient()
        try {
            if (client.checkStatus() != FeatureStatus.AVAILABLE) return@withTimeoutOrNull unavailable
            val response = client.generateContent("$phonePolicy\nUser request\n$goal")
            val answer = response.candidates.firstOrNull()?.text?.trim().orEmpty()
            if (answer.isBlank()) unavailable else parseProposal(answer.removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
        } finally { client.close() }
    } ?: unavailable
}
