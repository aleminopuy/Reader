package app.olauncher.data

/** A Google Fonts family, with the weights to use for normal text and for the "Bold font" setting. */
data class GoogleFont(val name: String, val regular: Int, val bold: Int) {
    val fileName: String get() = name.lowercase().replace(Regex("[^a-z0-9]+"), "_")

    companion object {
        /** Shown first in the picker, as nearly two thousand names is a lot to start from. */
        val POPULAR = listOf(
            "Inter", "Roboto", "Open Sans", "Lato", "Montserrat", "DM Sans", "Work Sans", "Nunito", "Manrope",
            "Outfit", "Figtree", "Space Grotesk", "IBM Plex Sans", "Raleway", "Quicksand", "Lora", "Merriweather",
            "Playfair Display", "EB Garamond", "Source Serif 4", "JetBrains Mono", "Space Mono", "Caveat",
        )
    }
}

/** Reads lines like `Lora|400|500`. */
fun parseGoogleFonts(lines: Sequence<String>): List<GoogleFont> = lines.mapNotNull { line ->
    val parts = line.trim().split("|")
    if (parts.size != 3) return@mapNotNull null
    GoogleFont(parts[0], parts[1].toIntOrNull() ?: return@mapNotNull null, parts[2].toIntOrNull() ?: return@mapNotNull null)
}.toList()

/** Fonts whose name contains [query], those starting with it first. */
fun List<GoogleFont>.matching(query: String): List<GoogleFont> {
    val words = query.trim()
    return filter { it.name.contains(words, ignoreCase = true) }
        .sortedBy { !it.name.startsWith(words, ignoreCase = true) }
}

private val FONT_URL = Regex("""url\((https://fonts\.gstatic\.com/[^)\s]+)\)""")

/** The font file that a Google Fonts stylesheet points at. */
fun fontUrlIn(css: String): String? = FONT_URL.find(css)?.groupValues?.get(1)
