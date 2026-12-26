package app.olauncher.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.LibraryIcon
import app.olauncher.data.Prefs
import app.olauncher.data.QuickIconType
import app.olauncher.data.matching
import app.olauncher.helper.IconLibrary

/** Picks the picture for a quick launch slot. */
class IconPickerFragment : PickerFragment(R.string.search_icons) {
    private val icons by lazy { IconLibrary.all(requireContext()) }
    private val adapter = IconAdapter(::pick)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val columns = (resources.configuration.screenWidthDp / 72).coerceAtLeast(4)
        binding.pickerList.layoutManager = GridLayoutManager(requireContext(), columns).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) = if (adapter.rows[position] is String) columns else 1
            }
        }
        binding.pickerList.adapter = adapter
        onSearch("")
    }

    override fun onSearch(text: String) {
        adapter.rows = if (text.isEmpty()) {
            val byName = icons.associateBy { it.name }
            listOf(getString(R.string.popular_fonts)) + QuickIconType.entries.mapNotNull { byName[it.libraryName] } +
                    getString(R.string.all_icons) + icons
        } else icons.matching(text).ifEmpty { listOf(getString(R.string.no_icons)) }
    }

    private fun pick(icon: LibraryIcon) {
        val prefs = Prefs(requireContext())
        val slot = requireArguments().getInt(SLOT)
        val type = QuickIconType.entries.find { it.libraryName == icon.name }
        prefs.setQuickIcon(
            slot,
            // The icons the app knows also decide what a slot without its own app opens
            prefs.getQuickIcon(slot).let { if (type != null) it.copy(type = type, icon = "") else it.copy(icon = icon.name) }
        )
        findNavController().popBackStack()
    }

    companion object {
        private const val SLOT = "slot"
        fun arguments(slot: Int) = bundleOf(SLOT to slot)
    }
}

/** [rows] holds [LibraryIcon]s, and text for headings. */
private class IconAdapter(private val onPick: (LibraryIcon) -> Unit) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    var rows: List<Any> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) =
        if (rows[position] is String) R.layout.item_picker_header else R.layout.item_icon

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        object : RecyclerView.ViewHolder(LayoutInflater.from(parent.context).inflate(viewType, parent, false)) {}

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        if (row !is LibraryIcon) {
            (holder.itemView as TextView).text = row as String
            return
        }
        val view = holder.itemView as ImageView
        view.setImageDrawable(IconLibrary.drawable(view.context, row, sizeDp = 28))
        view.contentDescription = row.label
        view.setOnClickListener { onPick(row) }
    }
}
