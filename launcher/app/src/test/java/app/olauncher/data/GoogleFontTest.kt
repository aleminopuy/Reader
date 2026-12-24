package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class GoogleFontTest {
    private val fonts = File("src/main/assets/google_fonts.txt").useLines { parseGoogleFonts(it) }

    @Test
    fun `the list reads whole and has the popular fonts`() {
        assertEquals(File("src/main/assets/google_fonts.txt").readLines().size, fonts.size)
        assertEquals(GoogleFont.POPULAR, GoogleFont.POPULAR.filter { name -> fonts.any { it.name == name } })
        assertEquals("fonts must not share a file", fonts.size, fonts.map { it.fileName }.toSet().size)
    }

    @Test
    fun `names starting with the search come first`() {
        assertEquals("Mono", listOf("Space Mono", "Mono", "Lora").map { GoogleFont(it, 400, 500) }.matching(" mono").first().name)
    }

    @Test
    fun `finds the font in a stylesheet and nothing elsewhere`() {
        assertEquals("https://fonts.gstatic.com/s/a.ttf", fontUrlIn("src: url(https://fonts.gstatic.com/s/a.ttf) format('truetype')"))
        assertNull(fontUrlIn("src: url(https://example.com/a.ttf)"))
    }
}
