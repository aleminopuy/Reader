package app.olauncher.ui

import android.appwidget.AppWidgetHostView
import android.graphics.Rect
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.HomeWidget
import app.olauncher.data.Prefs
import app.olauncher.data.moved
import app.olauncher.data.toRows
import app.olauncher.databinding.DialogTextSizeBinding
import app.olauncher.databinding.FragmentWidgetsBinding
import app.olauncher.helper.DialogRow
import app.olauncher.helper.OlDialog
import app.olauncher.helper.WidgetHelper
import app.olauncher.helper.canReconfigure
import app.olauncher.helper.createDialog
import app.olauncher.helper.createListDialog
import app.olauncher.helper.dpToPx

/** The page to the left of the home screen: a scrolling column of widgets. */
class WidgetsFragment : BaseFragment() {
    private val viewModel: MainViewModel by activityViewModels()
    private lateinit var prefs: Prefs
    private lateinit var widgets: WidgetHelper
    private var _binding: FragmentWidgetsBinding? = null
    private val binding get() = _binding!!
    private var dialog: OlDialog? = null

    /** Kept while the page is open, so moving or resizing a widget doesn't make the others reload. */
    private val views = mutableMapOf<Int, AppWidgetHostView>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentWidgetsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        widgets = WidgetHelper(requireContext())
        binding.root.onSwipeLeft = { goHome() }
        binding.root.onLongPress = ::onLongPress
        binding.addWidget.setOnClickListener {
            findNavController().navigate(R.id.action_widgetsFragment_to_widgetPickerFragment)
        }
        viewModel.widgetsChanged.observe(viewLifecycleOwner) { showWidgets() }
        widgets.removeUninstalled()
        showWidgets()
    }

    override fun onStart() {
        super.onStart()
        // Fails when a widget's saved content is too large to send; the others still show what they had
        runCatching { widgets.host.startListening() }
    }

    override fun onStop() {
        runCatching { widgets.host.stopListening() }
        super.onStop()
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        views.clear()
        _binding = null
        super.onDestroyView()
    }

    private fun goHome() {
        if (findNavController().currentDestination?.id == R.id.widgetsFragment) findNavController().popBackStack()
    }

    private fun showWidgets() {
        val list = prefs.widgets
        views.keys.retainAll(list.map { it.id }.toSet())
        binding.widgetsLayout.removeAllViews()
        list.toRows().forEach { row ->
            val line = LinearLayout(requireContext())
            row.forEach { widget ->
                val view = views[widget.id] ?: widgets.createView(widget)?.also { views[widget.id] = it } ?: return@forEach
                (view.parent as? ViewGroup)?.removeView(view)
                line.addView(view, LinearLayout.LayoutParams(0, widget.height.dpToPx(), 1f))
                tellSize(view)
            }
            if (row.size == 1 && row[0].halfWidth) line.addView(Space(requireContext()), LinearLayout.LayoutParams(0, 1, 1f))
            binding.widgetsLayout.addView(line)
        }
        binding.widgetsEmpty.isVisible = list.isEmpty()
    }

    /** Widgets choose their layout by the size they're told. */
    private fun tellSize(view: AppWidgetHostView) {
        view.removeOnLayoutChangeListener(sizeListener)
        view.addOnLayoutChangeListener(sizeListener)
    }

    private val sizeListener = View.OnLayoutChangeListener { view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        if (right - left == oldRight - oldLeft && bottom - top == oldBottom - oldTop) return@OnLayoutChangeListener
        val density = view.resources.displayMetrics.density
        val width = ((right - left) / density).toInt()
        val height = ((bottom - top) / density).toInt()
        @Suppress("DEPRECATION")
        (view as AppWidgetHostView).updateAppWidgetSize(null, width, height, width, height)
    }

    private fun onLongPress(x: Int, y: Int): Boolean {
        val bounds = Rect()
        val id = views.entries.find { (_, view) -> view.getGlobalVisibleRect(bounds) && bounds.contains(x, y) }
            ?.key ?: return false
        showWidgetMenu(prefs.widgets.find { it.id == id } ?: return false)
        return true
    }

    private fun showWidgetMenu(widget: HomeWidget) {
        val index = prefs.widgets.indexOf(widget)
        val info = widgets.manager.getAppWidgetInfo(widget.id) ?: return
        fun row(@StringRes label: Int, closes: Boolean = true, action: () -> Unit) = DialogRow(getString(label)) {
            action()
            closes
        }
        showDialog(
            requireContext().createListDialog(
                widgets.nameOf(info),
                listOfNotNull(
                    // Opens another dialog, which closes this one
                    row(R.string.widget_height, closes = false) { showHeightDialog(widget.id) },
                    row(if (widget.halfWidth) R.string.widget_full_width else R.string.widget_half_width) {
                        update(widget.id) { it.copy(halfWidth = !it.halfWidth) }
                    },
                    if (index > 0) row(R.string.move_up) { save(prefs.widgets.moved(widget.id, -1)) } else null,
                    if (index < prefs.widgets.lastIndex) row(R.string.move_down) { save(prefs.widgets.moved(widget.id, 1)) } else null,
                    if (info.canReconfigure()) row(R.string.widget_settings) {
                        (requireActivity() as MainActivity).widgetSetup.reconfigure(widget.id)
                    } else null,
                    row(R.string.remove) {
                        widgets.remove(widget.id)
                        showWidgets()
                    },
                )
            )
        )
    }

    private fun update(id: Int, change: (HomeWidget) -> HomeWidget) =
        save(prefs.widgets.map { if (it.id == id) change(it) else it })

    private fun save(list: List<HomeWidget>) {
        prefs.widgets = list
        showWidgets()
    }

    private fun showHeightDialog(id: Int) {
        fun height() = prefs.widgets.find { it.id == id }?.height ?: 0
        showDialog(requireContext().createDialog(R.string.widget_height, R.string.okay) { container ->
            DialogTextSizeBinding.inflate(layoutInflater, container, false).apply {
                fun change(by: Int) {
                    update(id) { it.copy(height = (it.height + by).coerceIn(HomeWidget.MIN_HEIGHT, HomeWidget.MAX_HEIGHT)) }
                    textSizeCurrent.text = height().toString()
                }
                textSizeCurrent.text = height().toString()
                textSizeMinus.setOnClickListener { change(-HomeWidget.HEIGHT_STEP) }
                textSizePlus.setOnClickListener { change(HomeWidget.HEIGHT_STEP) }
            }.root
        })
    }

    private fun showDialog(newDialog: OlDialog) {
        dialog?.dismiss()
        dialog = newDialog
        newDialog.showRespectingStatusBar()
    }
}
