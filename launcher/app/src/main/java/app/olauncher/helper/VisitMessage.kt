package app.olauncher.helper

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.data.limitLabel
import app.olauncher.databinding.DialogVisitBinding
import kotlinx.coroutines.delay

enum class VisitAnswer { CLOSE, MORE, IGNORE }

/** Only an accessibility service can add this window. It covers the app without closing it. */
fun visitMessageWindow() = WindowManager.LayoutParams(
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
    PixelFormat.TRANSLUCENT,
)

/** Going back closes the app, like the first choice. */
@SuppressLint("ViewConstructor")
private class BackFrame(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) onBack()
        return true
    }
}

/** Says that [app] has been used for [minutes], and what can be done about it. */
fun Context.createVisitMessage(prefs: Prefs, app: String, minutes: Int, onAnswer: (VisitAnswer) -> Unit): View {
    // A service has none of the looks that the launcher's own screens get
    val themed = ContextThemeWrapper(this, R.style.AppTheme)
    themed.applyOverrideConfiguration(Configuration(resources.configuration).apply {
        fontScale = prefs.textSizeScale
        val night = when (prefs.appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> Configuration.UI_MODE_NIGHT_YES
            AppCompatDelegate.MODE_NIGHT_NO -> Configuration.UI_MODE_NIGHT_NO
            else -> uiMode and Configuration.UI_MODE_NIGHT_MASK
        }
        uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
    })
    if (prefs.boldFont) themed.theme.applyStyle(R.style.BoldFontOverlay, true)

    val frame = BackFrame(themed) { onAnswer(VisitAnswer.CLOSE) }
    val binding = DialogVisitBinding.inflate(LayoutInflater.from(themed), frame, true)
    binding.visitApp.text = app
    binding.visitTime.text = getString(R.string.visit_time, limitLabel(minutes))
    binding.visitClose.setOnClickListener { onAnswer(VisitAnswer.CLOSE) }
    binding.visitMore.setOnClickListener { onAnswer(VisitAnswer.MORE) }
    binding.visitIgnore.setOnClickListener { onAnswer(VisitAnswer.IGNORE) }
    binding.visitIgnore.isEnabled = false
    binding.visitIgnore.alpha = 0.5f
    binding.visitIgnore.text = getString(R.string.ignore_in, PAUSE_SECONDS)
    frame.usePickedFont()
    return frame
}

/** Ignoring a limit takes a moment, so that it doesn't become a habit. */
suspend fun View.countDownToIgnore() {
    val ignore = findViewById<TextView>(R.id.visitIgnore)
    for (seconds in PAUSE_SECONDS downTo 1) {
        ignore.text = context.getString(R.string.ignore_in, seconds)
        delay(1000)
    }
    ignore.setText(R.string.ignore_this_time)
    ignore.isEnabled = true
    ignore.alpha = 1f
}
