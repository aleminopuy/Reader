package app.olauncher.helper

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import androidx.core.widget.doAfterTextChanged
import app.olauncher.BuildConfig
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.databinding.DialogNoteBinding

/** A blank note that's handed to an app of the user's choice. What's typed is kept until it has been sent. */
class QuickNote(private val context: Context, private val show: (OlDialog) -> Unit) {
    private val prefs = Prefs(context)

    fun open() {
        lateinit var field: DialogNoteBinding
        val appName = chosenApp()?.let(::nameOf)
        val dialog = context.createDialog(
            title = R.string.quick_note,
            action = R.string.send,
            neutral = R.string.choose_app,
            neutralText = appName?.let { context.getString(R.string.send_to, it) },
            onNeutral = { chooseApp(::open) },
            onAction = ::send,
        ) { container ->
            DialogNoteBinding.inflate(LayoutInflater.from(container.context), container, false).also { field = it }.root
        }
        field.note.setText(prefs.noteDraft)
        field.note.setSelection(field.note.length())
        field.note.doAfterTextChanged { prefs.noteDraft = it.toString() }
        dialog.setOnShowListener { field.note.showKeyboard() }
        show(dialog)
    }

    private fun send() {
        val text = prefs.noteDraft.trim()
        if (text.isEmpty()) return
        val app = chosenApp() ?: return chooseApp(::send)
        try {
            context.startActivity(textIntent().putExtra(Intent.EXTRA_TEXT, text).setComponent(app))
            prefs.noteDraft = ""
        } catch (_: RuntimeException) {
            context.showToast(R.string.unable_to_open_app)
        }
    }

    private fun chooseApp(then: () -> Unit) {
        val chosen = chosenApp()
        val apps = context.packageManager.queryIntentActivities(textIntent(), 0)
            .map { it.activityInfo }
            .filter { it.exported && it.packageName != BuildConfig.APPLICATION_ID }
            .map { ComponentName(it.packageName, it.name) }
        show(context.createListDialog(
            context.getString(R.string.send_notes_to),
            apps.map { it to nameOf(it) }.sortedBy { (_, name) -> name.lowercase() }.map { (app, name) ->
                DialogRow(name, checked = { app == chosen }) {
                    prefs.noteApp = app.flattenToString()
                    then()
                    true
                }
            }
        ))
    }

    /** Null when none was picked, or it's gone. */
    private fun chosenApp(): ComponentName? = ComponentName.unflattenFromString(prefs.noteApp)?.takeIf { app ->
        context.packageManager.queryIntentActivities(textIntent().setComponent(app), 0).isNotEmpty()
    }

    /** "Keep", or "Messages (Send to group)" for a screen with a name of its own. */
    private fun nameOf(app: ComponentName): String = with(context.packageManager) {
        val info = getActivityInfo(app, 0)
        val appName = info.applicationInfo.loadLabel(this).toString()
        val screen = info.loadLabel(this).toString()
        if (screen.isEmpty() || screen == appName) appName else "$appName ($screen)"
    }

    private fun textIntent() = Intent(Intent.ACTION_SEND).setType("text/plain")
}
