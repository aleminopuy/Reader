package app.olauncher.data

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.olauncher.R
import org.json.JSONObject

/**
 * The icons a quick launch slot can show. Until the user picks an app for the slot,
 * tapping it opens whatever the phone uses for that kind of thing.
 */
enum class QuickIconType(@param:DrawableRes val icon: Int, @param:StringRes val label: Int, val libraryName: String) {
    SEARCH(R.drawable.ic_quick_search, R.string.quick_search, "search"),
    GALLERY(R.drawable.ic_quick_gallery, R.string.quick_gallery, "image"),
    CAMERA(R.drawable.ic_quick_camera, R.string.quick_camera, "camera"),
    MESSAGES(R.drawable.ic_quick_messages, R.string.quick_messages, "message-square"),
    PHONE(R.drawable.ic_quick_phone, R.string.quick_phone, "phone"),
    APPS(R.drawable.ic_quick_apps, R.string.quick_apps, "circle-ellipsis"),
    MAIL(R.drawable.ic_quick_mail, R.string.quick_mail, "mail"),
    MAPS(R.drawable.ic_quick_maps, R.string.quick_maps, "map-pin"),
    MUSIC(R.drawable.ic_quick_music, R.string.quick_music, "music"),
    BROWSER(R.drawable.ic_quick_browser, R.string.quick_browser, "globe"),
    CALENDAR(R.drawable.ic_quick_calendar, R.string.quick_calendar, "calendar"),
    CLOCK(R.drawable.ic_quick_clock, R.string.quick_clock, "clock"),
    SETTINGS(R.drawable.ic_quick_settings, R.string.quick_settings, "settings"),

    // No default app for these on Android, so they only do something once an app is picked
    PODCAST(R.drawable.ic_quick_podcast, R.string.quick_podcast, "podcast"),
    NOTES(R.drawable.ic_quick_notes, R.string.quick_notes, "notebook-pen"),
    TASKS(R.drawable.ic_quick_tasks, R.string.quick_tasks, "check"),
    WALLET(R.drawable.ic_quick_wallet, R.string.quick_wallet, "wallet"),
    HOME(R.drawable.ic_quick_home, R.string.quick_home, "house"),
    SPARKLES(R.drawable.ic_quick_sparkles, R.string.quick_sparkles, "sparkles"),
    STAR(R.drawable.ic_quick_star, R.string.quick_star, "star"),
    HEART(R.drawable.ic_quick_heart, R.string.quick_heart, "heart"),
}

/** One slot in the quick launch column. An empty [appPackage] means "use the icon's default action". */
data class QuickIcon(
    val type: QuickIconType,
    val appName: String = "",
    val appPackage: String = "",
    val appClassName: String = "",
    val appUser: String = "",
    val shortcutId: String = "",
    /** A picture from the icon library to show instead of the type's own. */
    val icon: String = "",
) {
    val hasApp: Boolean get() = appPackage.isNotEmpty()

    fun encode(): String = JSONObject()
        .put("type", type.name)
        .put("name", appName)
        .put("package", appPackage)
        .put("class", appClassName)
        .put("user", appUser)
        .put("shortcut", shortcutId)
        .put("icon", icon)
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
                icon = item.optString("icon"),
            )
        } catch (_: Exception) {
            default(slot)
        }
    }
}
