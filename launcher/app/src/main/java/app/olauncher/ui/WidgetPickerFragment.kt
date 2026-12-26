package app.olauncher.ui

import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.MainActivity
import app.olauncher.R
import app.olauncher.databinding.ItemWidgetChoiceBinding
import app.olauncher.helper.WidgetHelper

/** Every widget on the phone, under the name of its app. */
class WidgetPickerFragment : PickerFragment(R.string.search_widgets) {
    private val widgets by lazy { WidgetHelper(requireContext()) }
    private val available by lazy {
        widgets.available().map { (app, infos) -> app to infos.map { WidgetChoice(it, widgets.nameOf(it), widgets.sizeOf(it)) } }
    }
    private val adapter = WidgetChoiceAdapter(::pick)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.pickerList.layoutManager = LinearLayoutManager(requireContext())
        binding.pickerList.adapter = adapter
        onSearch("")
    }

    /** Finds apps by name, with all their widgets, and single widgets by theirs. */
    override fun onSearch(text: String) {
        adapter.rows = available.flatMap { (app, choices) ->
            val found = if (app.contains(text, ignoreCase = true)) choices else choices.filter { it.name.contains(text, ignoreCase = true) }
            if (found.isEmpty()) emptyList() else listOf(app) + found
        }.ifEmpty { listOf(getString(R.string.no_widgets)) }
    }

    private fun pick(choice: WidgetChoice) {
        val activity = requireActivity() as MainActivity
        findNavController().popBackStack()
        activity.widgetSetup.add(choice.info)
    }
}

class WidgetChoice(val info: AppWidgetProviderInfo, val name: String, val size: String)

/** [rows] holds [WidgetChoice]s, and app names as headings. */
class WidgetChoiceAdapter(private val onPick: (WidgetChoice) -> Unit) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    var rows: List<Any> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) =
        if (rows[position] is String) R.layout.item_picker_header else R.layout.item_widget_choice

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        object : RecyclerView.ViewHolder(LayoutInflater.from(parent.context).inflate(viewType, parent, false)) {}

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        if (row !is WidgetChoice) {
            (holder.itemView as TextView).text = row as String
            return
        }
        with(ItemWidgetChoiceBinding.bind(holder.itemView)) {
            widgetName.text = row.name
            widgetSize.text = row.size
            root.setOnClickListener { onPick(row) }
        }
    }
}
