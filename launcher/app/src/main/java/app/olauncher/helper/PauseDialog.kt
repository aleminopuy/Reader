package app.olauncher.helper

import android.content.Context
import android.os.Build
import android.os.Process
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.olauncher.R
import app.olauncher.databinding.DialogPauseBinding
import app.olauncher.helper.usageStats.EventLogWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

private const val PAUSE_SECONDS = 5

/** An app the user wants a moment to think about. [open] opens it. */
class PausedLaunch(val appName: String, val packageName: String, val user: String, val open: () -> Unit)

/** Says how long the app has been used today, and only offers to open it after a few seconds. */
fun Context.showPauseDialog(owner: LifecycleOwner, paused: PausedLaunch): OlDialog {
    lateinit var content: DialogPauseBinding
    val dialog = createDialog(
        title = 0,
        titleText = paused.appName,
        action = R.string.open_app,
        neutral = R.string.not_now,
        onAction = paused.open,
    ) { container ->
        DialogPauseBinding.inflate(LayoutInflater.from(container.context), container, false).also { content = it }.root
    }
    dialog.showRespectingStatusBar()

    val open = dialog.findViewById<TextView>(R.id.tvAction) ?: return dialog
    open.isEnabled = false
    open.alpha = 0.5f
    val countdown = owner.lifecycleScope.launch {
        for (seconds in PAUSE_SECONDS downTo 1) {
            open.text = getString(R.string.open_in, seconds)
            delay(1000)
        }
        open.setText(R.string.open_app)
        open.isEnabled = true
        open.alpha = 1f
    }
    val timeSpent = owner.lifecycleScope.launch {
        val time = timeSpentToday(paused)
        content.timeSpent.text = when {
            time == null -> ""
            time < 60_000 -> getString(R.string.not_used_today)
            else -> getString(R.string.time_spent_today, formattedTimeSpent(time))
        }
        content.timeSpent.visibility = if (time == null) View.GONE else View.VISIBLE
    }
    dialog.setOnDismissListener {
        countdown.cancel()
        timeSpent.cancel()
    }
    return dialog
}

/** Null without access to screen time, and for work apps, which Android keeps separate. */
private suspend fun Context.timeSpentToday(paused: PausedLaunch): Long? = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !appUsagePermissionGranted()) return@withContext null
    if (paused.user != Process.myUserHandle().toString()) return@withContext null
    val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val log = EventLogWrapper(this@timeSpentToday)
    runCatching {
        log.getTotalForegroundTime(
            log.getForegroundStatsByTimestamps(startOfDay, System.currentTimeMillis()).filter { it.packageName == paused.packageName }
        )
    }.getOrNull()
}
