package app.olauncher.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.SearchView
import app.olauncher.databinding.FragmentPickerBinding
import app.olauncher.helper.hideKeyboard

/** A full screen list with a search field above it. */
abstract class PickerFragment(private val hint: Int) : BaseFragment() {
    private var _binding: FragmentPickerBinding? = null
    protected val binding get() = _binding!!

    /** Called with an empty text when the search is cleared. */
    protected abstract fun onSearch(text: String)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPickerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.pickerSearch.queryHint = getString(hint)
        binding.pickerSearch.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                binding.pickerSearch.hideKeyboard()
                return true
            }

            override fun onQueryTextChange(text: String): Boolean {
                onSearch(text.trim())
                binding.pickerList.scrollToPosition(0)
                return true
            }
        })
    }

    override fun onDestroyView() {
        binding.pickerSearch.hideKeyboard()
        super.onDestroyView()
        _binding = null
    }
}
