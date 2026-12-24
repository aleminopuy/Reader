package app.olauncher.ui

import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.core.text.scale
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import app.olauncher.data.limitLabel
import app.olauncher.helper.DialogRow
import app.olauncher.helper.MyAccessibilityService
import app.olauncher.helper.OlDialog
import app.olauncher.helper.appLabelMatches
import app.olauncher.helper.createAccessDialog
import app.olauncher.helper.createListDialog
import app.olauncher.helper.folderKey
import app.olauncher.helper.getAppsList
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.isAccessServiceEnabled
import app.olauncher.helper.myAppKey
import kotlinx.coroutines.launch

/** Switches something on for any number of apps. */
class AppPickerFragment : PickerFragment(R.string.search_apps) {
    enum class Purpose(val title: Int, val get: (Prefs) -> Set<String>, val set: (Prefs, Set<String>) -> Unit) {
        PAUSE(R.string.pause_explained, { it.pausedApps }, { prefs, apps -> prefs.pausedApps = apps }),
        DOTS(R.string.dots_explained, { it.dotApps }, { prefs, apps -> prefs.dotApps = apps }),
        LIMIT(R.string.limits_explained, { it.limitedApps }, { _, _ -> }),
    }

    private val prefs by lazy { Prefs(requireContext()) }
    private val purpose by lazy { Purpose.valueOf(requireArguments().getString(PURPOSE)!!) }
    private val adapter = AppChoiceAdapter(::toggle)
    private var apps = emptyList<AppChoice>()
    private var dialog: OlDialog? = null

    /** Limits work without the accessibility service, but only when an app is opened from here. */
    private val canClose get() = purpose != Purpose.LIMIT || isAccessServiceEnabled(requireContext())

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        showChosen()
        binding.pickerList.layoutManager = LinearLayoutManager(requireContext())
        binding.pickerList.itemAnimator = null
        binding.pickerList.adapter = adapter
        viewLifecycleOwner.lifecycleScope.launch {
            apps = getAppsList(requireContext(), prefs, includeHiddenApps = true)
                .filterIsInstance<AppModel.App>()
                .distinctBy { it.folderKey }
                // Android doesn't tell how long work apps are used
                .filter { purpose != Purpose.LIMIT || it.folderKey == myAppKey(it.appPackage) }
                .map { AppChoice(it.folderKey!!, it.appLabel) }
                // The ones already on come first
                .sortedByDescending { it.key in adapter.chosen }
            onSearch(binding.pickerSearch.query.toString())
        }
    }

    override fun onSearch(text: String) {
        adapter.rows = if (text.isEmpty()) listOf(getString(if (canClose) purpose.title else R.string.limits_from_here)) + apps
        else apps.filter { appLabelMatches(it.name, text) }
    }

    override fun onResume() {
        super.onResume()
        adapter.onHeader = if (canClose) null else ::askToCloseApps
        if (apps.isNotEmpty()) onSearch(binding.pickerSearch.query.toString())
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        super.onDestroyView()
    }

    private fun showDialog(new: OlDialog) {
        dialog?.dismiss()
        dialog = new
        new.showRespectingStatusBar()
    }

    private fun askToCloseApps() = showDialog(
        requireActivity().createAccessDialog(R.string.time_limits, R.string.limits_access_message, Settings.ACTION_ACCESSIBILITY_SETTINGS) {
            // Allowing this isn't a choice to lock the phone with a double tap
            prefs.lockWhenAllowed = false
        }
    )

    private fun showLimits(app: AppChoice) {
        fun row(label: Int, limits: Map<String, Int>, pick: () -> Unit) =
            DialogRow(getString(label, limits[app.key]?.let(::limitLabel) ?: getString(R.string.no_limit))) {
                pick()
                false
            }
        showDialog(
            requireContext().createListDialog(
                app.name,
                listOf(
                    row(R.string.limit_per_day, prefs.appLimits) {
                        pickMinutes(app, R.string.per_day, listOf(5, 15, 30, 45, 60, 90, 120), prefs.appLimits) { prefs.appLimits = it }
                    },
                    row(R.string.limit_at_a_time, prefs.visitLimits) {
                        pickMinutes(app, R.string.at_a_time, listOf(1, 2, 5, 10, 15, 20, 30), prefs.visitLimits) { prefs.visitLimits = it }
                    },
                )
            )
        )
    }

    private fun pickMinutes(app: AppChoice, title: Int, choices: List<Int>, limits: Map<String, Int>, save: (Map<String, Int>) -> Unit) {
        fun row(label: String, minutes: Int?) = DialogRow(label, checked = { limits[app.key] == minutes }) {
            val first = prefs.limitedApps.isEmpty()
            save(if (minutes == null) limits - app.key else limits + (app.key to minutes))
            MyAccessibilityService.limitsChanged()
            showChosen()
            // A limit at a time does nothing without the accessibility service
            if (minutes != null && !canClose && (first || title == R.string.at_a_time)) askToCloseApps() else showLimits(app)
            false
        }
        showDialog(
            requireContext().createListDialog(getString(title), choices.map { row(limitLabel(it), it) } + row(getString(R.string.no_limit), null))
        )
    }

    private fun showChosen() {
        val day = prefs.appLimits
        val visit = prefs.visitLimits
        adapter.details = if (purpose == Purpose.LIMIT) prefs.limitedApps.associateWith { app ->
            listOfNotNull(
                day[app]?.let { getString(R.string.limit_a_day, limitLabel(it)) },
                visit[app]?.let { getString(R.string.limit_a_time, limitLabel(it)) },
            ).joinToString(", ")
        } else emptyMap()
        adapter.chosen = purpose.get(prefs)
    }

    private fun toggle(app: AppChoice) {
        if (purpose == Purpose.LIMIT) return showLimits(app)
        val chosen = purpose.get(prefs)
        purpose.set(prefs, if (app.key in chosen) chosen - app.key else chosen + app.key)
        showChosen()
    }

    companion object {
        private const val PURPOSE = "purpose"
        fun arguments(purpose: Purpose) = bundleOf(PURPOSE to purpose.name)
    }
}

class AppChoice(val key: String, val name: String)

/** [rows] holds [AppChoice]s, and text for the explanation at the top. */
class AppChoiceAdapter(private val onPick: (AppChoice) -> Unit) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    var rows: List<Any> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    /** Text shown after the names of some apps. */
    var details: Map<String, String> = emptyMap()
    var onHeader: (() -> Unit)? = null
    var chosen: Set<String> = emptySet()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) =
        if (rows[position] is String) R.layout.item_picker_header else R.layout.item_app_choice

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        object : RecyclerView.ViewHolder(LayoutInflater.from(parent.context).inflate(viewType, parent, false)) {}

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val view = holder.itemView as TextView
        val row = rows[position]
        if (row !is AppChoice) {
            view.text = row as String
            view.setOnClickListener(onHeader?.let { open -> View.OnClickListener { open() } })
            view.isClickable = onHeader != null
            return
        }
        view.text = buildSpannedString {
            append(row.name)
            details[row.key]?.let { scale(0.8f) { color(view.context.getColorFromAttr(R.attr.primaryColorTrans50)) { append("   $it") } } }
        }
        view.isSelected = row.key in chosen
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (row.key in chosen) R.drawable.ic_check else 0, 0)
        view.setOnClickListener { onPick(row) }
    }
}
