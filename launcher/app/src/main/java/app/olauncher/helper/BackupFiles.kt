package app.olauncher.helper

import android.content.Context
import android.net.Uri
import app.olauncher.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** False when the file can't be written. */
suspend fun writeBackup(context: Context, file: Uri): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        // "t" empties a file that's being replaced
        context.contentResolver.openOutputStream(file, "wt")!!.use { it.write(Prefs(context).backup().toByteArray()) }
    }.isSuccess
}

/** False when the file can't be read or isn't a backup. The caller restarts the activity to show the settings. */
suspend fun restoreBackup(context: Context, file: Uri): Boolean = withContext(Dispatchers.IO) {
    val text = runCatching { context.contentResolver.openInputStream(file)!!.use { it.readBytes().decodeToString() } }.getOrNull()
    val prefs = Prefs(context)
    if (text == null || !prefs.restore(text)) return@withContext false
    withContext(Dispatchers.Main) { MyAccessibilityService.limitsChanged() }
    // The backup only has the font's name. Without a connection it's Poppins until it's picked again
    AppFont.use(context, prefs.fontName)
    AppFont.allFonts(context).find { it.name == prefs.fontName }?.let { font ->
        try {
            AppFont.pick(context, font)
        } catch (_: IOException) {
        }
    }
    true
}
