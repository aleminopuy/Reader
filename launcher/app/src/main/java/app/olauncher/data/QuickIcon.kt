package app.olauncher.data

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.olauncher.R
import org.json.JSONObject

/**
 * The icons a quick launch slot can show. Until the user picks an app for the slot,
 * tapping it opens whatever the phone uses for that kind of thing.
 */
enum class QuickIconType(@param:DrawableRes val icon: Int, @param:StringRes val label: Int) {
    SEARCH(R.drawable.ic_quick_search, R.string.quick_search),
    GALLERY(R.drawable.ic_quick_gallery, R.string.quick_gallery),
    CAMERA(R.drawable.ic_quick_camera, R.string.quick_camera),
    MESSAGES(R.drawable.ic_quick_messages, R.string.quick_messages),
    PHONE(R.drawable.ic_quick_phone, R.string.quick_phone),
    APPS(R.drawable.ic_quick_apps, R.string.quick_apps),
    MAIL(R.drawable.ic_quick_mail, R.string.quick_mail),
    MAPS(R.drawable.ic_quick_maps, R.string.quick_maps),
    MUSIC(R.drawable.ic_quick_music, R.string.quick_music),
    BROWSER(R.drawable.ic_quick_browser, R.string.quick_browser),
    CALENDAR(R.drawable.ic_quick_calendar, R.string.quick_calendar),
    CLOCK(R.drawable.ic_quick_clock, R.string.quick_clock),
    SETTINGS(R.drawable.ic_quick_settings, R.string.quick_settings),

    // No default app for these on Android, so they only do something once an app is picked
    PODCAST(R.drawable.ic_quick_podcast, R.string.quick_podcast),
    NOTES(R.drawable.ic_quick_notes, R.string.quick_notes),
    TASKS(R.drawable.ic_quick_tasks, R.string.quick_tasks),
    WALLET(R.drawable.ic_quick_wallet, R.string.quick_wallet),
    HOME(R.drawable.ic_quick_home, R.string.quick_home),
    SPARKLES(R.drawable.ic_quick_sparkles, R.string.quick_sparkles),
    STAR(R.drawable.ic_quick_star, R.string.quick_star),
    HEART(R.drawable.ic_quick_heart, R.string.quick_heart),
}

/** One slot in the quick launch column. An empty [appPackage] means "use the icon's default action". */
data class QuickIcon(
    val type: QuickIconType,
    val appName: String = "",
    val appPackage: String = "",
    val appClassName: String = "",
    val appUser: String = "",
    val shortcutId: String = "",
) {
    val hasApp: Boolean get() = appPackage.isNotEmpty()

    fun encode(): String = JSONObject()
        .put("type", type.name)
        .put("name", appName)
        .put("package", appPackage)
        .put("class", appClassName)
        .put("user", appUser)
        .put("shortcut", shortcutId)
        .toString()

    companion object {
        const val MAX_SLOTS = 8

        /** [slot] is 1-based, like the home app slots. */
        fun default(slot: Int) = QuickIcon(QuickIconType.entries[(slot - 1).coerceIn(0, MAX_SLOTS - 1)])

        fun decode(json: String, slot: Int): QuickIcon = try {
            val item = JSONObject(json)
            QuickIcon(
                type = QuickIconType.valueOf(item.getString("type")),
                appName = item.optString("name"),
                appPackage = item.optString("package"),
                appClassName = item.optString("class"),
                appUser = item.optString("user"),
                shortcutId = item.optString("shortcut"),
            )
        } catch (_: Exception) {
            default(slot)
        }
    }
}
