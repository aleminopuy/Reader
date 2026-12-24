package app.olauncher.helper

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import app.olauncher.R
import app.olauncher.data.QuickIconType

/** Opens the phone's default app for this icon. [QuickIconType.APPS] is the caller's job. */
fun Context.openQuickIconDefault(type: QuickIconType) {
    when (type) {
        QuickIconType.SEARCH -> startOrToast(Intent(Intent.ACTION_WEB_SEARCH))
        QuickIconType.CAMERA -> openCameraApp(this)
        QuickIconType.PHONE -> openDialerApp(this)
        QuickIconType.CALENDAR -> openCalendar(this)
        QuickIconType.CLOCK -> openAlarmApp(this)
        QuickIconType.SETTINGS -> startOrToast(Intent(Settings.ACTION_SETTINGS))
        QuickIconType.GALLERY -> startCategory(Intent.CATEGORY_APP_GALLERY)
        QuickIconType.MESSAGES -> startCategory(Intent.CATEGORY_APP_MESSAGING)
        QuickIconType.MAIL -> startCategory(Intent.CATEGORY_APP_EMAIL)
        QuickIconType.MAPS -> startCategory(Intent.CATEGORY_APP_MAPS)
        QuickIconType.MUSIC -> startCategory(Intent.CATEGORY_APP_MUSIC)
        QuickIconType.BROWSER -> startCategory(Intent.CATEGORY_APP_BROWSER)
        else -> showToast(R.string.long_press_to_choose_app)
    }
}

private fun Context.startCategory(category: String) =
    startOrToast(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category))

private fun Context.startOrToast(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        showToast(R.string.long_press_to_choose_app)
    } catch (_: SecurityException) {
        showToast(R.string.unable_to_open_app)
    }
}
