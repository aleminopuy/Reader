package app.olauncher.helper

import app.olauncher.data.AppFolder
import app.olauncher.data.AppModel
import app.olauncher.data.appFolderKey
import java.text.Collator

/** Identifies the app in [AppFolder.apps], or null for rows that can't go in a folder. */
val AppModel.folderKey: String?
    get() = when (this) {
        is AppModel.App -> appFolderKey(appPackage, user.toString())
        is AppModel.PinnedShortcut -> identity
        else -> null
    }

/**
 * Swaps the apps that are in a folder for the folder itself, sorted in with everything else.
 * Folders in [expandedIds] are followed by their apps.
 */
fun arrangeIntoFolders(apps: List<AppModel>, folders: List<AppFolder>, expandedIds: Set<String>): List<AppModel> {
    if (folders.isEmpty()) return apps
    val folderIdByApp = folders.flatMap { folder -> folder.apps.map { it to folder.id } }.toMap()
    val byFolder = apps.groupBy { app -> app.folderKey?.let(folderIdByApp::get) }

    val rows = byFolder[null].orEmpty() + folders.map { AppModel.Folder(it.id, it.name, it.id in expandedIds) }
    return rows
        .sortedWith(compareBy(Collator.getInstance()) { it.appLabel })
        .flatMap { row ->
            if (row is AppModel.Folder && row.expanded)
                listOf(row) + byFolder[row.id].orEmpty().map { it.markedInFolder() }
            else listOf(row)
        }
}

private fun AppModel.markedInFolder(): AppModel = when (this) {
    is AppModel.App -> copy(inFolder = true)
    is AppModel.PinnedShortcut -> copy(inFolder = true)
    else -> this
}
