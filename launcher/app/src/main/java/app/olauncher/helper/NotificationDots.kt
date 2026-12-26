package app.olauncher.helper

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import app.olauncher.data.Prefs
import app.olauncher.data.appFolderKey

/**
 * Notes which apps have a notification waiting, to mark their names with a dot.
 * It looks at which app a notification is from and never at what it says.
 */
class NotificationDots : NotificationListenerService() {

    override fun onListenerConnected() = refresh()
    override fun onNotificationPosted(notification: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(notification: StatusBarNotification?) = refresh()
    override fun onNotificationRankingUpdate(ranking: RankingMap?) = refresh()
    override fun onListenerDisconnected() = update(emptySet())

    private fun refresh() {
        val apps = try {
            val ranking = Ranking()
            activeNotifications.orEmpty()
                // Music, navigation and downloads are not waiting for anyone
                .filter { it.notification.flags and Notification.FLAG_ONGOING_EVENT == 0 }
                // Follows the phone's own setting for dots on app icons
                .filter { currentRanking?.getRanking(it.key, ranking) != true || ranking.canShowBadge() }
                .map { appFolderKey(it.packageName, it.user.toString()) }
                .toSet()
        } catch (_: RuntimeException) {
            // Android can call before the connection is ready, or just after it's gone
            return
        }
        update(apps)
    }

    companion object {
        private val _waiting = MutableLiveData<Set<String>>(emptySet())

        /** [appFolderKey]s of every app with something waiting. */
        val waiting: LiveData<Set<String>> get() = _waiting

        internal fun update(apps: Set<String>) {
            if (apps != _waiting.value) _waiting.value = apps
        }

        /** The ones the user wants marked. */
        fun marked(prefs: Prefs): Set<String> = _waiting.value.orEmpty() intersect prefs.dotApps

        fun hasAccess(context: Context) = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
    }
}

/** [name] with a dot after it. */
fun withDot(name: String) = "$name •"
