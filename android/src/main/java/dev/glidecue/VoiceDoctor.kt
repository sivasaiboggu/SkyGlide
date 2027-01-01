package dev.glidecue

// No audio, recognized text, endpoint IDs or keys in diagnostic output.
internal fun englishDoctorResult(words: String?, confidence: Float?): String = when {
    words.isNullOrBlank() -> "No words detected. Check the input meter and try again."
    needsRepeat(confidence) -> "Unclear speech. Move closer and say Open Calculator again."
    words.trim().trimEnd('.', '!', '?').equals("Open Calculator", true) ->
        "English phrase matched. No app was opened."
    else -> "Different phrase detected. Say Open Calculator in English."
}

internal fun doctorReport(permission: Boolean, muted: Boolean, inputs: Int, offline: Boolean,
                          service: Boolean, restricted: Boolean, optimized: Boolean) = listOf(
    "Permission · " + if (permission) "Allowed" else "Tap a test to request access",
    "Input · " + when {
        muted -> "Muted. Check Android microphone privacy."
        inputs == 0 -> "Missing. Reconnect your microphone."
        else -> "Available. Record to verify the signal."
    },
    "Offline speech · " + if (offline) "Service available" else "Unavailable. Use typing or install a supported language service.",
    "Screen control · " + if (service) "Connected" else "Off. Review Accessibility in setup.",
    "Background · " + when {
        restricted -> "Restricted. Review battery settings."
        optimized -> "Battery optimisation enabled. Test while another app is open."
        else -> "No battery restriction reported"
    },
    "External AI · Skipped during local tests"
).joinToString("\n")

// Match the Windows diagnostic. A stuck ADC can have a large peak without
// containing any sound. Keep the samples local and return only a diagnosis.
internal fun signalIssue(samples: ShortArray): String? {
    if (samples.isEmpty()) return "No audio. Reconnect the microphone."
    var sum = 0L
    var squares = 0L
    var clipped = 0
    for (raw in samples) {
        val v = raw.toInt()
        sum += v
        squares += v.toLong() * v
        if (kotlin.math.abs(v) >= 32760) clipped++
    }
    if (clipped > samples.size / 100) return "Clipping detected. Move the microphone farther away and try again."
    val mean = sum.toDouble() / samples.size
    if (squares.toDouble() / samples.size - mean * mean < 32 * 32)
        return "Silent or constant signal. Check mute, Bluetooth and microphone privacy."
    return null
}

internal fun checkPhrase(language: String) = when (language) {
    "hi-IN" -> "नीचे स्क्रॉल करो"
    "te-IN" -> "పైకి స్క్రోల్ చేయి"
    else -> "Open Calculator"
}

internal fun checkPhraseResult(language: String, words: String?, score: Float?): String {
    if (language != "hi-IN" && language != "te-IN") return englishDoctorResult(words, score)
    val sample = checkPhrase(language)
    if (words.isNullOrBlank() || needsRepeat(score)) return "Unclear speech. Try $sample"
    return if (englishVoiceTurn(words) == englishVoiceTurn(sample)) "Phrase matched. No action was run."
        else "Different phrase detected. Try $sample"
}
