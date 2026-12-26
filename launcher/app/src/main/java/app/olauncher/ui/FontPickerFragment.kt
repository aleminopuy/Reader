package app.olauncher.ui

import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.GoogleFont
import app.olauncher.data.Prefs
import app.olauncher.data.matching
import app.olauncher.helper.AppFont
import app.olauncher.helper.showToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException

/** Lists the fonts on Google Fonts, each name written in its own font. */
class FontPickerFragment : PickerFragment(R.string.search_fonts) {
    private val fonts by lazy { AppFont.allFonts(requireContext()) }
    private lateinit var adapter: FontAdapter
    private var download: Job? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = FontAdapter(viewLifecycleOwner.lifecycleScope, Prefs(requireContext()).fontName, ::pick)
        binding.pickerList.layoutManager = LinearLayoutManager(requireContext())
        binding.pickerList.adapter = adapter
        onSearch("")
    }

    override fun onSearch(text: String) {
        adapter.rows = if (text.isEmpty()) browseRows() else fonts.matching(text).map(FontRow::Google)
    }

    private fun browseRows(): List<FontRow> {
        val byName = fonts.associateBy { it.name }
        return listOf(
            FontRow.BuiltIn("", "Poppins"),
            FontRow.BuiltIn(AppFont.SYSTEM, getString(R.string.system_font)),
            FontRow.Header(getString(R.string.popular_fonts)),
        ) + GoogleFont.POPULAR.mapNotNull(byName::get).map(FontRow::Google) +
                FontRow.Header(getString(R.string.all_fonts)) + fonts.map(FontRow::Google)
    }

    private fun pick(row: FontRow, view: View) {
        if (download?.isActive == true) return
        if (row is FontRow.BuiltIn) {
            AppFont.use(requireContext(), row.key)
            return restart()
        }
        view.alpha = 0.5f
        download = viewLifecycleOwner.lifecycleScope.launch {
            try {
                AppFont.pick(requireContext().applicationContext, (row as FontRow.Google).font)
                restart()
            } catch (_: IOException) {
                view.alpha = 1f
                requireContext().showToast(getString(R.string.font_failed))
            }
        }
    }

    private fun restart() {
        findNavController().popBackStack()
        requireActivity().recreate()
    }
}

sealed class FontRow {
    data class Header(val title: String) : FontRow()
    data class BuiltIn(val key: String, val title: String) : FontRow()
    data class Google(val font: GoogleFont) : FontRow()
}

class FontAdapter(
    private val scope: CoroutineScope,
    private val current: String,
    private val onPick: (FontRow, View) -> Unit,
) : RecyclerView.Adapter<FontAdapter.Holder>() {

    class Holder(val text: TextView) : RecyclerView.ViewHolder(text) {
        val defaultFont: Typeface? = text.typeface
        var preview: Job? = null
    }

    var rows: List<FontRow> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    private val previews = mutableMapOf<String, Typeface>()
    private val slots = Semaphore(6)

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) =
        if (rows[position] is FontRow.Header) R.layout.item_picker_header else R.layout.item_font

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(viewType, parent, false) as TextView)

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        val text = holder.text
        holder.preview?.cancel()
        text.alpha = 1f
        text.typeface = holder.defaultFont
        when (row) {
            is FontRow.Header -> text.text = row.title
            is FontRow.BuiltIn -> {
                text.text = row.title
                text.typeface = if (row.key == AppFont.SYSTEM) Typeface.DEFAULT else AppFont.poppins(text.context)
                showChecked(text, row.key == current)
            }

            is FontRow.Google -> {
                text.text = row.font.name
                showChecked(text, row.font.name == current)
                showPreview(holder, row.font)
            }
        }
        if (row !is FontRow.Header) text.setOnClickListener { onPick(row, text) }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.preview?.cancel()
    }

    private fun showChecked(text: TextView, checked: Boolean) {
        text.isSelected = checked
        text.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (checked) R.drawable.ic_check else 0, 0)
    }

    private fun showPreview(holder: Holder, font: GoogleFont) {
        previews[font.name]?.let {
            holder.text.typeface = it
            return
        }
        holder.preview = scope.launch {
            // Names that fly past while scrolling aren't worth fetching
            delay(120)
            val typeface = slots.withPermit { AppFont.preview(holder.text.context, font) } ?: return@launch
            previews[font.name] = typeface
            holder.text.typeface = typeface
        }
    }
}
