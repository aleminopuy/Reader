package app.olauncher.helper

import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import androidx.core.view.children
import android.view.ViewGroup
import android.widget.TextClock
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.SearchView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.forEach
import app.olauncher.R
import app.olauncher.data.GoogleFont
import app.olauncher.data.Prefs
import app.olauncher.data.fontUrlIn
import app.olauncher.data.parseGoogleFonts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.ceil

/**
 * The font picked in settings. Poppins comes with the app and is applied by the theme. Any other font is
 * downloaded once, kept in the app's files and put on each view as it is created.
 */
object AppFont {
    /** Value of [Prefs.fontName] for the phone's own font. An empty name means Poppins. */
    const val SYSTEM = "system"

    private var loaded: Pair<String, Typeface?>? = null

    /** Replaced in tests. */
    internal var fetch: (String) -> ByteArray = ::download

    /** The picked font, or null for Poppins, and also when the font's file is missing or broken. */
    fun picked(context: Context): Typeface? {
        val prefs = Prefs(context)
        val key = "${prefs.fontName}|${prefs.boldFont}"
        loaded?.let { (loadedKey, typeface) -> if (loadedKey == key) return typeface }
        val typeface = when (prefs.fontName) {
            "" -> null
            SYSTEM -> Typeface.create(if (prefs.boldFont) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
            else -> {
                val regular = fontFile(context, prefs.fontName, bold = false)
                val bold = fontFile(context, prefs.fontName, bold = true)
                (if (prefs.boldFont) load(bold) else null) ?: load(regular)
            }
        }
        loaded = key to typeface
        return typeface
    }

    fun poppins(context: Context): Typeface? = ResourcesCompat.getFont(context, R.font.poppins_regular)

    fun allFonts(context: Context): List<GoogleFont> =
        context.assets.open("google_fonts.txt").bufferedReader().useLines(::parseGoogleFonts)

    /** Downloads [font] and makes it the app's font. The caller restarts the activity to show it. */
    suspend fun pick(context: Context, font: GoogleFont) = withContext(Dispatchers.IO) {
        val regular = fontFile(context, font.name, bold = false)
        val bold = fontFile(context, font.name, bold = true)
        save(regular, fetchFont(font.name, font.regular))
        // Fetched now so that switching to bold later works offline
        if (font.bold != font.regular) save(bold, fetchFont(font.name, font.bold))
        regular.parentFile?.listFiles()?.forEach { if (it != regular && it != bold) it.delete() }
        use(context, font.name)
    }

    fun use(context: Context, name: String) {
        loaded = null
        Prefs(context).fontName = name
    }

    /** [font] with only the letters of its own name, which is a few kilobytes. */
    suspend fun preview(context: Context, font: GoogleFont): Typeface? = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "font_previews/${font.fileName}.ttf")
        load(file) ?: try {
            save(file, fetchFont(font.name, font.regular, letters = font.name))
            load(file)
        } catch (_: IOException) {
            null
        }
    }

    private fun fontFile(context: Context, name: String, bold: Boolean) =
        File(context.filesDir, "fonts/${GoogleFont(name, 0, 0).fileName}${if (bold) "-bold" else ""}.ttf")

    private fun load(file: File): Typeface? =
        if (file.exists()) runCatching { Typeface.Builder(file).build() }.getOrNull() else null

    /** Written next to its final place and moved there, so a cut off download is never used. */
    private fun save(file: File, bytes: ByteArray) {
        val folder = file.parentFile!!.apply { mkdirs() }
        val temp = File.createTempFile("font", null, folder)
        try {
            temp.writeBytes(bytes)
            if (load(temp) == null) throw IOException("Not a font")
            if (!temp.renameTo(file)) throw IOException("Can't save font")
        } finally {
            temp.delete()
        }
    }

    private fun fetchFont(name: String, weight: Int, letters: String? = null): ByteArray {
        val query = "family=${encode(name)}:wght@$weight" + letters?.let { "&text=${encode(it)}" }.orEmpty()
        val css = fetch("https://fonts.googleapis.com/css2?$query").decodeToString()
        return fetch(fontUrlIn(css) ?: throw IOException("No font for $name"))
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun download(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            // Google picks the file format by browser, and gives plain .ttf files to ones it doesn't know.
            // Android's default would also name the phone's model.
            connection.setRequestProperty("User-Agent", "Inkling")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            return ByteArrayOutputStream().also { out -> connection.inputStream.use { it.copyTo(out) } }.toByteArray()
        } finally {
            connection.disconnect()
        }
    }
}

/** Puts the picked font on every text view this activity inflates. Call before `super.onCreate`. */
fun AppCompatActivity.installPickedFont() {
    val font = AppFont.picked(this) ?: return
    val overhang = font.overhang()
    layoutInflater.factory2 = object : LayoutInflater.Factory2 {
        override fun onCreateView(parent: View?, name: String, context: Context, attrs: AttributeSet): View? {
            val view = delegate.createView(parent, name, context, attrs) ?: when (name) {
                // The text views that AppCompat leaves to the system
                "TextClock" -> TextClock(context, attrs)
                AppCompatEditText::class.java.name -> AppCompatEditText(context, attrs)
                SearchView.SearchAutoComplete::class.java.name -> SearchView.SearchAutoComplete(context, attrs)
                else -> null
            }
            if (view is TextView) {
                view.setTypeface(font, view.typeface?.style ?: Typeface.NORMAL)
                // Views cut off what sticks out past the last letter
                val room = ceil(view.textSize * overhang).toInt()
                if (view.paddingRight < room) view.setPadding(view.paddingLeft, view.paddingTop, room, view.paddingBottom)
            }
            return view
        }

        override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? =
            onCreateView(null, name, context, attrs)
    }
}

/** For views that aren't inflated by an activity. */
fun View.usePickedFont() {
    val font = AppFont.picked(context) ?: return
    if (this is TextView) setTypeface(font, typeface?.style ?: Typeface.NORMAL)
    if (this is ViewGroup) children.forEach { it.usePickedFont() }
}

/** How far slanted letters lean past their own width, as a part of the text size. */
private fun Typeface.overhang(): Float {
    val paint = Paint().apply {
        typeface = this@overhang
        textSize = 100f
    }
    val bounds = Rect()
    return ('0'..'z').filter(Char::isLetterOrDigit).maxOf {
        paint.getTextBounds(it.toString(), 0, 1, bounds)
        bounds.right - paint.measureText(it.toString())
    }.coerceIn(0f, 40f) / 100f
}

/** Menu rows set their own font after they're inflated, so it has to go on the text. */
fun Menu.usePickedFont(context: Context) {
    val font = AppFont.picked(context) ?: AppFont.poppins(context) ?: return
    forEach { item ->
        item.title = SpannableString(item.title ?: return@forEach).apply {
            setSpan(FontSpan(font), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
    }
}

private class FontSpan(private val font: Typeface) : MetricAffectingSpan() {
    override fun updateDrawState(paint: TextPaint) = updateMeasureState(paint)
    override fun updateMeasureState(paint: TextPaint) {
        paint.typeface = font
    }
}
