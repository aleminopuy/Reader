package app.olauncher.helper

import android.content.Context
import android.content.Intent
import android.provider.Settings
import app.olauncher.R
import app.olauncher.data.QuickIconType

/**
 * Opens the phone's default app for this icon. [QuickIconType.APPS] and [QuickIconType.NOTES] are the caller's job.
 * [open] gets the screens that an app of the user's choice may answer to.
 */
fun Context.openQuickIconDefault(type: QuickIconType, open: (Intent) -> Unit) {
    when (type) {
        QuickIconType.SEARCH -> open(Intent(Intent.ACTION_WEB_SEARCH))
        QuickIconType.CAMERA -> openCameraApp(this)
        QuickIconType.PHONE -> openDialerApp(this)
        QuickIconType.CALENDAR -> openCalendar(this)
        QuickIconType.CLOCK -> openAlarmApp(this)
        QuickIconType.SETTINGS -> open(Intent(Settings.ACTION_SETTINGS))
        QuickIconType.GALLERY -> open(appFor(Intent.CATEGORY_APP_GALLERY))
        QuickIconType.MESSAGES -> open(appFor(Intent.CATEGORY_APP_MESSAGING))
        QuickIconType.MAIL -> open(appFor(Intent.CATEGORY_APP_EMAIL))
        QuickIconType.MAPS -> open(appFor(Intent.CATEGORY_APP_MAPS))
        QuickIconType.MUSIC -> open(appFor(Intent.CATEGORY_APP_MUSIC))
        QuickIconType.BROWSER -> open(appFor(Intent.CATEGORY_APP_BROWSER))
        else -> showToast(R.string.long_press_to_choose_app)
    }
}

private fun appFor(category: String) =
    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
