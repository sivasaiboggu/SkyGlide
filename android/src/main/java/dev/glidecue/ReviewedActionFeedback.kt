package dev.glidecue

// Android's "accepted" result does not verify what a different app did.
internal fun reviewedActionFeedback(verb: String, accepted: Boolean): String? {
    if (!accepted) return "No unique, available target. Try the exact label."
    return when (verb) {
        "type" -> "Text inserted. Check the field before sending."
        "tap" -> "Tap sent. The result isn’t verified."
        "swipe" -> "Swipe requested. Check the app."
        "down", "up" -> "Scroll sent. The result isn’t verified."
        "find", "circle", "underline" -> "Marker shown. Nothing tapped."
        else -> null
    }
}
