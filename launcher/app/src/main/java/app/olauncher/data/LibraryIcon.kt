package app.olauncher.data

/** An icon from the Lucide set. [paths] are SVG path data for lines 2 wide on a 24 x 24 grid. */
class LibraryIcon(val name: String, val keywords: List<String>, val paths: List<String>) {
    /** `message-square` reads as "message square". */
    val label: String get() = name.replace('-', ' ')
}

/** Reads lines like `camera|photo,lens|M1 2h3;M4 5v6`. */
fun parseIcons(lines: Sequence<String>): List<LibraryIcon> = lines.mapNotNull { line ->
    val parts = line.split("|")
    if (parts.size != 3) null
    else LibraryIcon(parts[0], parts[1].split(",").filter { it.isNotEmpty() }, parts[2].split(";"))
}.toList()

/** Icons with a word starting with [query] in their name, then those with it in their keywords. */
fun List<LibraryIcon>.matching(query: String): List<LibraryIcon> {
    val words = query.trim()
    fun String.hasWord() = startsWith(words, ignoreCase = true) || contains(" $words", ignoreCase = true)
    val (named, others) = partition { it.label.hasWord() }
    return named.sortedBy { !it.label.equals(words, ignoreCase = true) } + others.filter { icon -> icon.keywords.any { it.hasWord() } }
}
