package app.olauncher.helper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Process
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import androidx.annotation.MenuRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import app.olauncher.MainActivity
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.databinding.DialogBaseBinding
import app.olauncher.databinding.DialogNameBinding
import app.olauncher.databinding.ItemDialogRowBinding

/**
 * Shows a popup menu hanging off the end edge of this view.
 * [configure] can add or tweak items before the menu is shown.
 */
fun View.showPopupMenu(
    @MenuRes menuRes: Int = 0,
    showIcons: Boolean = false,
    configure: (Menu) -> Unit = {},
    onItemClick: (MenuItem) -> Unit,
): PopupMenu {
    val popup = PopupMenu(context, this, Gravity.END)
    if (menuRes != 0) popup.menuInflater.inflate(menuRes, popup.menu)
    configure(popup.menu)
    popup.menu.usePickedFont(context)
    if (showIcons) popup.setForceShowIcon(true)
    popup.setOnMenuItemClickListener { item ->
        onItemClick(item)
        true
    }
    popup.show()
    return popup
}

/**
 * App dialog: shows without bringing back a hidden status bar, and blurs the
 * screen behind it on Android 12+, fading blur and dialog out together on dismiss.
 */
class OlDialog(context: Context) : AlertDialog(context) {

    private var blur: WindowBlur? = null

    fun showRespectingStatusBar() {
        val window = window
        if (window == null || Prefs(context).showStatusBar) {
            show()
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            show()
            window.hideStatusBar()
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        }
        blur = window?.let { WindowBlur(it).apply { fadeIn() } }
    }

    override fun dismiss() {
        val blur = blur ?: return super.dismiss()
        this.blur = null
        blur.fadeOut { super.dismiss() }
    }
}

/**
 * Builds a dialog using the app's own layout: a title row with a close icon,
 * an optional [message] or custom [content], and a text [action] at the end.
 * [content] receives the container so the inflated view keeps its XML margins.
 */
fun Context.createDialog(
    @StringRes title: Int,
    @StringRes action: Int,
    @StringRes message: Int = 0,
    titleText: String? = null,
    messageText: String? = null,
    @StringRes neutral: Int = 0,
    neutralText: String? = null,
    onNeutral: () -> Unit = {},
    onAction: () -> Unit = {},
    content: ((ViewGroup) -> View)? = null,
): OlDialog {
    val dialog = OlDialog(this)
    val binding = DialogBaseBinding.inflate(LayoutInflater.from(dialog.context))
    if (titleText != null) binding.tvTitle.text = titleText
    else binding.tvTitle.setText(title)
    if (action != 0) binding.tvAction.setText(action)
    binding.tvAction.isVisible = action != 0
    if (message != 0 || messageText != null) {
        binding.tvMessage.text = messageText ?: getString(message)
        binding.tvMessage.isVisible = true
    }
    if (neutral != 0) {
        binding.tvNeutral.text = neutralText ?: getString(neutral)
        binding.tvNeutral.isVisible = true
    }
    content?.let {
        binding.contentContainer.addView(it(binding.contentContainer))
        binding.contentContainer.isVisible = true
    }
    dialog.setView(binding.root)
    binding.ivClose.setOnClickListener { dialog.dismiss() }
    binding.tvNeutral.setOnClickListener {
        onNeutral()
        dialog.dismiss()
    }
    binding.tvAction.setOnClickListener {
        onAction()
        dialog.dismiss()
    }
    return dialog
}

/** Explains why access is needed and opens Android's [settings] page for it. */
fun Activity.createAccessDialog(@StringRes title: Int, @StringRes message: Int, settings: String, onAccept: () -> Unit = {}): OlDialog {
    fun leaveFor(open: () -> Unit) {
        (this as MainActivity).comingBack = true
        open()
    }
    return createDialog(
        title = title,
        action = R.string.permission,
        messageText = getString(message) + "\n\n" + getString(R.string.restricted_setting),
        neutral = R.string.app_info,
        onNeutral = { leaveFor { openAppInfo(this, Process.myUserHandle(), packageName) } },
        onAction = {
            onAccept()
            leaveFor { startOrToast(Intent(settings)) }
        },
    )
}

/** Title with a close icon, a message and a single action. */
fun Context.showMessageDialog(
    @StringRes title: Int,
    @StringRes message: Int,
    @StringRes action: Int,
    onAction: () -> Unit,
): OlDialog {
    val dialog = createDialog(title, action, message = message, onAction = onAction)
    dialog.showRespectingStatusBar()
    return dialog
}

/** A tappable line in a [createListDialog]. [onClick] returns true to close the dialog. */
class DialogRow(
    val label: String,
    val checked: () -> Boolean = { false },
    val onClick: () -> Boolean,
)

/** Title with a close icon and a list of rows, for picking folders, calendars and the apps in a folder. */
fun Context.createListDialog(title: String, rows: List<DialogRow>): OlDialog {
    lateinit var dialog: OlDialog
    dialog = createDialog(title = 0, titleText = title, action = 0) { container ->
        LinearLayout(container.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 12.dpToPx(), 0, 8.dpToPx())
            val views = rows.map { row ->
                row to ItemDialogRowBinding.inflate(LayoutInflater.from(context), this, true).root
            }
            fun showChecks() = views.forEach { (row, view) ->
                view.isSelected = row.checked()
                view.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    0, 0, if (row.checked()) R.drawable.ic_check else 0, 0
                )
            }
            views.forEach { (row, view) ->
                view.text = row.label
                view.setOnClickListener {
                    if (row.onClick()) dialog.dismiss() else showChecks()
                }
            }
            showChecks()
        }
    }
    return dialog
}

/** Switches calendars on and off for the home screen. */
fun Context.createCalendarPicker(prefs: Prefs, calendars: List<CalendarInfo>, onChange: () -> Unit): OlDialog {
    val sharedNames = calendars.groupingBy { it.name }.eachCount()
    return createListDialog(getString(R.string.calendars), calendars.map { calendar ->
        val id = calendar.id.toString()
        DialogRow(
            // Several accounts can each have a calendar called "Holidays"
            label = if (sharedNames.getValue(calendar.name) > 1) "${calendar.name} (${calendar.account})" else calendar.name,
            checked = { id !in prefs.hiddenCalendars },
        ) {
            val hidden = prefs.hiddenCalendars
            prefs.hiddenCalendars = if (id in hidden) hidden - id else hidden + id
            onChange()
            false
        }
    })
}

/** Asks for a name, e.g. for a new folder. [onName] isn't called when it's left blank. */
fun Context.createNameDialog(@StringRes title: Int, onName: (String) -> Unit): OlDialog {
    lateinit var field: DialogNameBinding
    val dialog = createDialog(
        title = title,
        action = R.string.okay,
        onAction = {
            val name = field.name.text.toString().trim()
            if (name.isNotEmpty()) onName(name)
        }
    ) { container ->
        DialogNameBinding.inflate(LayoutInflater.from(container.context), container, false).also { field = it }.root
    }
    field.name.setOnEditorActionListener { _, actionId, _ ->
        if (actionId != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
        dialog.findViewById<View>(R.id.tvAction)?.performClick()
        true
    }
    dialog.setOnShowListener { field.name.showKeyboard() }
    return dialog
}
