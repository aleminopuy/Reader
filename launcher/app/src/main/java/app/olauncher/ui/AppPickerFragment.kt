package app.olauncher.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import app.olauncher.helper.appLabelMatches
import app.olauncher.helper.folderKey
import app.olauncher.helper.getAppsList
import kotlinx.coroutines.launch

/** Switches something on for any number of apps. */
class AppPickerFragment : PickerFragment(R.string.search_apps) {
    enum class Purpose(val title: Int, val get: (Prefs) -> Set<String>, val set: (Prefs, Set<String>) -> Unit) {
        PAUSE(R.string.pause_explained, { it.pausedApps }, { prefs, apps -> prefs.pausedApps = apps }),
        DOTS(R.string.dots_explained, { it.dotApps }, { prefs, apps -> prefs.dotApps = apps }),
    }

    private val prefs by lazy { Prefs(requireContext()) }
    private val purpose by lazy { Purpose.valueOf(requireArguments().getString(PURPOSE)!!) }
    private val adapter = AppChoiceAdapter(::toggle)
    private var apps = emptyList<AppChoice>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter.chosen = purpose.get(prefs)
        binding.pickerList.layoutManager = LinearLayoutManager(requireContext())
        binding.pickerList.itemAnimator = null
        binding.pickerList.adapter = adapter
        viewLifecycleOwner.lifecycleScope.launch {
            apps = getAppsList(requireContext(), prefs, includeHiddenApps = true)
                .filterIsInstance<AppModel.App>()
                .distinctBy { it.folderKey }
                .map { AppChoice(it.folderKey!!, it.appLabel) }
                // The ones already on come first
                .sortedByDescending { it.key in adapter.chosen }
            onSearch(binding.pickerSearch.query.toString())
        }
    }

    override fun onSearch(text: String) {
        adapter.rows = if (text.isEmpty()) listOf(getString(purpose.title)) + apps
        else apps.filter { appLabelMatches(it.name, text) }
    }

    private fun toggle(app: AppChoice) {
        val chosen = purpose.get(prefs)
        purpose.set(prefs, if (app.key in chosen) chosen - app.key else chosen + app.key)
        adapter.chosen = purpose.get(prefs)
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
            return
        }
        view.text = row.name
        view.isSelected = row.key in chosen
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (row.key in chosen) R.drawable.ic_check else 0, 0)
        view.setOnClickListener { onPick(row) }
    }
}
