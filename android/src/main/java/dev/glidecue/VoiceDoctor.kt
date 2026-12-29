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
