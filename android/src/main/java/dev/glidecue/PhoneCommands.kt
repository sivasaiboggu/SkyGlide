package dev.glidecue

import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** No arbitrary intents, code evaluation, URL handlers or model-generated actions. */
internal sealed interface PhoneResult {
    data class Answer(val text: String) : PhoneResult
    data class Preview(val target: Destination, val value: String, val description: String, val provider: String = "") : PhoneResult
    data class Practice(val name: String, val open: Boolean) : PhoneResult
    data object Unknown : PhoneResult
}
internal enum class Destination { CAMERA, WIFI, SETTINGS, TIMER, PLACE, SEARCH, SITE, CALENDAR, APP, EMAIL, CONTACT, MUSIC }

// Match package identity after a unique launcher label match. A lookalike
// label, an unknown app or a private destination always goes through review.
internal fun quickDestination(target: Destination, packageName: String = "") = when (target) {
    Destination.SETTINGS, Destination.WIFI, Destination.TIMER -> true
    Destination.APP -> packageName in setOf("com.android.chrome", "org.mozilla.firefox",
        "com.brave.browser", "com.microsoft.emmx", "com.google.android.youtube",
        "com.spotify.music", "com.google.android.apps.youtube.music", "org.videolan.vlc",
        "com.google.android.apps.maps", "com.sec.android.app.clockpackage", "com.google.android.calculator", "com.android.calculator2",
        "com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.popupcalculator")
    else -> false
}

internal object PhoneCommands {
    private val arithmetic = Regex("""(-?\d{1,12}(?:\.\d{1,6})?)\s*(plus|minus|times|multiplied by|divided by|[+*/×÷x-])\s*(-?\d{1,12}(?:\.\d{1,6})?)""")
    private val timer = Regex("""(?:(?:set|start) (?:a )?)?(?:timer (?:for )?)?(\d{1,5}) (second|minute|hour)s?(?: timer)?""")
    private val numbers = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split(" ")
    private val numberWord = Regex("""\b(${numbers.joinToString("|")}|thirty|forty|fifty|sixty)\b""")
    private val tens = "zero ten twenty thirty forty fifty sixty seventy eighty ninety".split(" ")
    private val compound = Regex("""\b(twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)(?:[ -](one|two|three|four|five|six|seven|eight|nine))?\b""")
    private fun digits(text: String) = numberWord.replace(compound.replace(text) { match ->
        val (ten, unit) = match.destructured
        (10 * tens.indexOf(ten) + if (unit.isEmpty()) 0 else numbers.indexOf(unit)).toString()
    }) {
        when (it.value) {
            "thirty" -> "30"
            "forty" -> "40"
            "fifty" -> "50"
            "sixty" -> "60"
            else -> numbers.indexOf(it.value).toString()
        }
    }

    fun parse(raw: String, choices: List<String>, last: String?): PhoneResult {
        if (raw.length > 200 || raw.any { it.isISOControl() || it in '\u2028'..'\u202e' || it in '\u2066'..'\u2069' }) return PhoneResult.Unknown
        val clean = raw.trim().trimEnd('?', '!', '.').trim().replace(Regex(" +"), " ")
        siteSearch(clean)?.let { return it }
        val launch = Regex("""(?:(?:hey )?skyglide,? )?(?:(?:can|could|would) you )?(?:please )?(?:open|launch|bring up|pull up|start) (?:the )?(.+?)(?: for me| please)?""", RegexOption.IGNORE_CASE).matchEntire(clean)
        val input = if (launch != null && !clean.contains(Regex("""\b(?:timer|seconds?|minutes?|hours?)\b""", RegexOption.IGNORE_CASE)))
            "Open " + launch.groupValues[1].replace(Regex("(?i) app$"), "") else clean
        val q = input.lowercase().removePrefix("please ")
        val numeric = mathWords(digits(clean.lowercase().removePrefix("please ")))
        arithmetic.matchEntire(numeric)?.let {
            val (a, op, b) = it.destructured
            val left = a.toBigDecimal()
            val right = b.toBigDecimal()
            val result = when (op) {
                "plus", "+" -> left + right
                "minus", "-" -> left - right
                "times", "multiplied by", "*", "×", "x" -> left * right
                else -> if (right.signum() == 0) return PhoneResult.Answer("You can’t divide by zero.")
                    else left.divide(right, MathContext.DECIMAL64)
            }
            return PhoneResult.Answer("$a $op $b = ${result.stripTrailingZeros().toPlainString()}")
        }
        Regex("""(\d{1,8}(?:\.\d{1,4})?) (miles?|km) (?:in|to) (km|miles?)""").matchEntire(numeric)?.let {
            val (amount, from, to) = it.destructured
            if ((from == "km") != (to == "km")) {
                val km = BigDecimal("1.609344")
                val value = if (from == "km") amount.toBigDecimal().divide(km, MathContext.DECIMAL64) else amount.toBigDecimal() * km
                return PhoneResult.Answer("$amount $from = ${value.setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()} $to")
            }
        }
        if (q in listOf("what time is it", "time", "current time"))
            return PhoneResult.Answer(LocalTime.now().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)))
        if (q in listOf("date", "today", "what is the date", "what day is it"))
            return PhoneResult.Answer(LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)))
        timer.matchEntire(numeric)?.let {
            val (n, unit) = it.destructured
            val seconds = n.toInt() * when (unit) { "hour" -> 3600; "minute" -> 60; else -> 1 }
            if (seconds !in 1..86400) return PhoneResult.Answer("Choose a timer from 1 second to 24 hours.")
            return PhoneResult.Preview(Destination.TIMER, seconds.toString(), "Set a $n-$unit timer in Clock")
        }
        val item = choices.firstOrNull { q == "where is ${it.lowercase()}" || q == "circle ${it.lowercase()}" || q == "open ${it.lowercase()}" }
        if (item != null) return PhoneResult.Practice(item, q.startsWith("open "))
        if (q == "open it") return if (last != null && last in choices) PhoneResult.Practice(last, true)
            else PhoneResult.Answer("Find a practice card first.")
        when (q) {
            "open camera", "open the camera" -> return PhoneResult.Preview(Destination.CAMERA, "", "Open Camera")
            "open settings", "open phone settings" -> return PhoneResult.Preview(Destination.SETTINGS, "", "Open Android settings")
            "open wifi", "open wi-fi", "open wi-fi settings", "open wifi settings", "open wi fi" ->
                return PhoneResult.Preview(Destination.WIFI, "", "Open Wi-Fi settings")
        }
        // Drafts only: the mail or contacts editor still owns sending or saving.
        val original = input.trim().replaceFirst(Regex("""(?i)^please +"""), "")
        val address = Regex("""[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}""", RegexOption.IGNORE_CASE)
        Regex("""^(?:email|compose an email to|draft an email to) (.+)$""", RegexOption.IGNORE_CASE).matchEntire(original)?.let {
            val value = it.groupValues[1].trim()
            if (value.length > 100 || !address.matches(value))
                return PhoneResult.Unknown
            return PhoneResult.Preview(Destination.EMAIL, value, "Draft an email to $value")
        }
        Regex("""^(?:add|new|create) (?:a )?contact (?:for )?(.+)$""", RegexOption.IGNORE_CASE).matchEntire(original)?.let {
            val value = it.groupValues[1].trim()
            if (value.isEmpty() || value.length > 100 || '@' in value) return PhoneResult.Unknown
            return PhoneResult.Preview(Destination.CONTACT, value, "Draft a contact for “$value”")
        }
        if (Regex("""^play (?:some )?music(?: by .+)?$""").matches(q)) {
            val artist = Regex("""(?i)^play (?:some )?music by (.+)$""").find(input.trim())?.groupValues?.get(1)?.trim().orEmpty()
            if (artist.length > 80) return PhoneResult.Unknown
            return PhoneResult.Preview(Destination.MUSIC, artist, if (artist.isEmpty()) "Open your music player" else "Play music by “$artist”")
        }
        for ((prefix, type) in listOf("find a place " to Destination.PLACE, "map " to Destination.PLACE,
            "search for " to Destination.SEARCH, "open " to Destination.APP)) {
            if (!q.startsWith(prefix)) continue
            val value = input.drop((if (input.startsWith("please ", true)) 7 else 0) + prefix.length).trim()
            if (value.isBlank() || value.length > 100) return PhoneResult.Unknown
            val title = when (type) {
                Destination.PLACE -> "Look up “$value” in a map app"
                Destination.SEARCH -> "Send “$value” to your search app"
                else -> "Open the app “$value”"
            }
            return PhoneResult.Preview(type, value, title)
        }
        return PhoneResult.Unknown
    }
}

internal fun silenceDelay(misses: Int) = when {
    misses <= 0 -> 300L
    misses <= 2 -> 600L
    else -> 1_500L
}
