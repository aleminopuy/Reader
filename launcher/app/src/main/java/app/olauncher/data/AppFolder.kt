package app.olauncher.data

import org.json.JSONArray
import org.json.JSONObject

/** A named group of apps. [apps] holds [appFolderKey]s, and an app is in at most one folder. */
data class AppFolder(
    val id: String,
    val name: String,
    val apps: List<String> = emptyList(),
) {
    /** What a home screen slot stores in place of a package name when it points at this folder. */
    val slotKey: String get() = SLOT_PREFIX + id

    companion object {
        private const val SLOT_PREFIX = "folder:"

        fun isSlotKey(packageName: String): Boolean = packageName.startsWith(SLOT_PREFIX)

        fun idFromSlotKey(packageName: String): String = packageName.removePrefix(SLOT_PREFIX)
    }
}

/** Same identity that hidden apps use, so an update that renames an activity keeps the app in its folder. */
fun appFolderKey(packageName: String, user: String): String = "$packageName|$user"

fun List<AppFolder>.folderOf(appKey: String): AppFolder? = find { appKey in it.apps }

/** Moves the app into the folder with [folderId], or out of every folder when it's null. Emptied folders go away. */
fun List<AppFolder>.withAppIn(appKey: String, folderId: String?): List<AppFolder> =
    map { folder ->
        when {
            folder.id == folderId -> if (appKey in folder.apps) folder else folder.copy(apps = folder.apps + appKey)
            appKey in folder.apps -> folder.copy(apps = folder.apps - appKey)
            else -> folder
        }
    }.filterIndexed { index, folder -> folder.apps.isNotEmpty() || this[index].apps.isEmpty() }

fun List<AppFolder>.renamed(folderId: String, name: String): List<AppFolder> =
    map { if (it.id == folderId) it.copy(name = name) else it }

fun encodeFolders(folders: List<AppFolder>): String =
    JSONArray(folders.map {
        JSONObject()
            .put("id", it.id)
            .put("name", it.name)
            .put("apps", JSONArray(it.apps))
    }).toString()

fun decodeFolders(json: String): List<AppFolder> = try {
    val array = JSONArray(json)
    (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        val apps = item.getJSONArray("apps")
        AppFolder(
            id = item.getString("id"),
            name = item.getString("name"),
            apps = (0 until apps.length()).map { apps.getString(it) },
        )
    }
} catch (_: Exception) {
    emptyList()
}
