package dev.glidecue

private val robotCheck = Regex("""(?i)\b((re|h)?captcha|robot check|i('m| am|’m) not a robot|verify (that )?you( are|'re|’re) (a )?human|human verification)\b""")
private val veto = Regex("""(?i)\b(do\s+not|don['’]?t|never|without|avoid|no)\s+((ever|please|press|click|tap|actually|automatically)\s+)*(send(ing)?|submit(ting)?|post(ing)?|publish(ing)?)\b""")

internal fun voiceStopReason(text: String): String? = when {
    robotCheck.containsMatchIn(text) -> "Robot check detected. Complete it yourself."
    veto.containsMatchIn(text) -> "Nothing sent or submitted. Request a draft separately."
    else -> null
}
