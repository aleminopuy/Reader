package app.olauncher.data

private val meetingLink = Regex(
    "https://(?:" + listOf(
        "meet\\.google\\.com/[a-z]",
        "(?:[\\w-]+\\.)*zoom(?:gov)?\\.(?:us|com)/(?:j|my|s|w|wc)/",
        "teams\\.microsoft\\.com/(?:l/meetup-join|meet)/",
        "teams\\.live\\.com/meet/",
        "[\\w-]+\\.webex\\.com/",
        "whereby\\.com/",
        "meet\\.jit\\.si/",
        "facetime\\.apple\\.com/join",
    ).joinToString("|") + ")[^\\s\"'<>\\\\]*",
    RegexOption.IGNORE_CASE
)

/** The first video call link in an event's [texts] (location, description and so on), or empty. */
fun meetingLinkIn(vararg texts: String?): String = texts.firstNotNullOfOrNull { text ->
    // Descriptions are often HTML
    text?.let(meetingLink::find)?.value?.replace("&amp;", "&")?.trimEnd('.', ',', ';', ')', ']')
}.orEmpty()
