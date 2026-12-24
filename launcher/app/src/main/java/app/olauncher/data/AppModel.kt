package app.olauncher.data

import android.os.UserHandle
import java.text.CollationKey

sealed class AppModel : Comparable<AppModel> {
    abstract val appLabel: String
    abstract val key: CollationKey?
    abstract val appPackage: String
    abstract val user: UserHandle
    abstract val isNew: Boolean

    data class App(
        override val appLabel: String,
        override val key: CollationKey?,
        override val appPackage: String,
        val activityClassName: String?,
        override val isNew: Boolean = false,
        override val user: UserHandle,
        /** Listed under an open folder in the drawer */
        val inFolder: Boolean = false,
    ) : AppModel()

    data class PinnedShortcut(
        override val appLabel: String,
        override val key: CollationKey?,
        override val appPackage: String,
        val shortcutId: String,
        override val isNew: Boolean = false,
        override val user: UserHandle,
        /** Listed under an open folder in the drawer */
        val inFolder: Boolean = false,
    ) : AppModel() {
        val identity: String
            get() = shortcutIdentity(appPackage, shortcutId, user.toString())
    }

    data class Folder(
        val id: String,
        override val appLabel: String,
        val expanded: Boolean = false,
        override val user: UserHandle = android.os.Process.myUserHandle(),
    ) : AppModel() {
        override val key: CollationKey? = null
        override val appPackage: String = AppFolder(id, appLabel).slotKey
        override val isNew: Boolean = false
    }

    data class PrivateSpaceHeader(
        val isLocked: Boolean = true,
        override val user: UserHandle = android.os.Process.myUserHandle(),
    ) : AppModel() {
        override val appLabel: String = ""
        override val key: CollationKey? = null
        override val appPackage: String = ""
        override val isNew: Boolean = false
    }

    /** Something other than an app that a search found. [value] is what the [kind] needs to act on it. */
    data class SearchResult(
        val kind: Kind,
        override val appLabel: String,
        val value: String,
        override val user: UserHandle = android.os.Process.myUserHandle(),
    ) : AppModel() {
        enum class Kind { SUM, CONTACT, ASK_FOR_CONTACTS, WEB }

        override val key: CollationKey? = null
        override val appPackage: String = ""
        override val isNew: Boolean = false
    }

    override fun compareTo(other: AppModel): Int = when {
        key != null && other.key != null -> key!!.compareTo(other.key)
        else -> appLabel.compareTo(other.appLabel, true)
    }
}
