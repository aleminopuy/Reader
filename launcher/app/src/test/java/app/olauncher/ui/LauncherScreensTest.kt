package app.olauncher.ui

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.findNavController
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import app.olauncher.MainActivity
import app.olauncher.R
import app.olauncher.data.AppFolder
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.appFolderKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.io.File
import kotlin.math.abs

/**
 * Runs the real screens against fake apps and a fake calendar.
 * Set SCREENSHOT_DIR to also save what they look like.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h913dp-night-xhdpi")
class LauncherScreensTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = Prefs(app)
    private val user = Process.myUserHandle()
    private val names = listOf(
        "Claude", "Labora", "Gmail", "Maps", "Apple Music", "Pocket Casts", "Chrome", "Drive", "Photos", "Signal", "YNAB"
    )
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()

    private fun packageOf(name: String) = "test." + name.lowercase().replace(" ", "")
    private fun keyOf(name: String) = appFolderKey(packageOf(name), user.toString())

    @Before
    fun setUp() {
        // AndroidX keeps the first test's Application here, and its saved settings along with it
        ReflectionHelpers.setStaticField(ViewModelProvider.AndroidViewModelFactory::class.java, "_instance", null)
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        prefs.firstOpen = false
        prefs.firstSettingsOpen = false
        prefs.hideSetDefaultLauncher = true
        prefs.launcherRestartTimestamp = System.currentTimeMillis()
        // Animations would leave rows half faded in when a screenshot is taken
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        names.forEach(::install)
        names.take(6).forEachIndexed { i, name ->
            app.getSharedPreferences("app.olauncher", 0).edit()
                .putString("APP_NAME_${i + 1}", name)
                .putString("APP_PACKAGE_${i + 1}", packageOf(name))
                .putString("APP_USER_${i + 1}", user.toString())
                .commit()
        }
        Robolectric.buildContentProvider(FakeCalendar::class.java).create("com.android.calendar")
    }

    private fun install(name: String) {
        val info = ActivityInfo().apply {
            packageName = packageOf(name)
            this.name = "$packageName.Main"
            nonLocalizedLabel = name
            applicationInfo = ApplicationInfo().also { it.packageName = packageName }
        }
        shadowOf(app.getSystemService(LauncherApps::class.java)).addActivity(
            user,
            ReflectionHelpers.callConstructor(
                LauncherActivityInfo::class.java,
                ClassParameter.from(Context::class.java, app),
                ClassParameter.from(ActivityInfo::class.java, info),
                ClassParameter.from(UserHandle::class.java, user),
            )
        )
    }

    private fun allowCalendar() = shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)

    private fun launch() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
    }

    /** Runs the main thread while background loading finishes. */
    private fun settle() = repeat(15) {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
        Thread.sleep(20)
    }

    private fun <T : View> find(id: Int): T = activity.findViewById(id)

    private fun texts(view: View): List<String> = when {
        !view.isVisible -> emptyList()
        view is ViewGroup -> view.children.flatMap { texts(it) }.toList()
        view is TextView -> listOf(view.text.toString()).filter { it.isNotEmpty() }
        else -> emptyList()
    }

    private fun save(name: String, view: View = activity.window.decorView) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openDrawer(flag: Int = Constants.FLAG_LAUNCH_APP) {
        activity.findNavController(R.id.nav_host_fragment)
            .navigate(R.id.appListFragment, androidx.core.os.bundleOf(Constants.Key.FLAG to flag))
        settle()
    }

    private fun drawerRows(): List<String> {
        val adapter = find<RecyclerView>(R.id.recyclerView).adapter as AppDrawerAdapter
        return adapter.appFilteredList.map { it.appLabel }.filter { it.isNotEmpty() }
    }

    private fun clickRow(index: Int) {
        find<RecyclerView>(R.id.recyclerView).findViewHolderForAdapterPosition(index)!!
            .itemView.findViewById<View>(R.id.appTitle).performClick()
        settle()
    }

    @Test
    fun `home shows events, apps and an icon level with each app`() {
        allowCalendar()
        prefs.calendarEventsNum = 5
        launch()
        save("home")
        val events = texts(find(R.id.eventsLayout)).joinToString("\n")
        assertTrue(events, "Design review" in events && "Room 4" in events && "Focused mode" in events)
        assertFalse(events, "Declined" in events)
        assertEquals(names.take(6), texts(find(R.id.homeAppsLayout)))

        val icons = find<ViewGroup>(R.id.quickIconsLayout)
        assertEquals(6, icons.childCount)
        val apps = find<ViewGroup>(R.id.homeAppsLayout)
        for (i in 0 until 6) {
            assertTrue("row $i", abs(icons.getChildAt(i).top - apps.getChildAt(i).top) <= 1)
            assertTrue("row $i is on screen", icons.left + icons.getChildAt(i).right <= activity.window.decorView.width)
        }
    }

    @Test
    fun `hidden calendars stay off the home screen`() {
        allowCalendar()
        prefs.hiddenCalendars = setOf("1")
        prefs.calendarEventsNum = 5
        launch()
        val events = texts(find(R.id.eventsLayout)).joinToString("\n")
        assertFalse(events, "Design review" in events)
        assertTrue(events, "Focused mode" in events)
    }

    @Test
    fun `without permission home offers to turn the calendar on`() {
        launch()
        assertEquals(listOf(app.getString(R.string.show_calendar_events)), texts(find(R.id.eventsLayout)))
    }

    @Test
    fun `everything still fits with the most content`() {
        allowCalendar()
        prefs.homeAppsNum = 8
        prefs.quickIconsNum = 8
        prefs.calendarEventsNum = Constants.MAX_CALENDAR_EVENTS
        launch()
        save("home-full")
        val firstApp = find<View>(R.id.homeApp1)
        assertTrue(find<View>(R.id.dateTimeLayout).bottom <= firstApp.top)
    }

    @Test
    fun `folders gather their apps in the drawer and open in place`() {
        prefs.folders = listOf(AppFolder("f", "Listening", listOf(keyOf("Apple Music"), keyOf("Pocket Casts"))))
        launch()
        openDrawer()
        val closed = names.sorted().filter { it != "Apple Music" && it != "Pocket Casts" }.plus("Listening").sorted()
        assertEquals(closed, drawerRows())

        val row = closed.indexOf("Listening")
        clickRow(row)
        save("drawer-folder-open")
        assertEquals(listOf("Listening", "Apple Music", "Pocket Casts"), drawerRows().subList(row, row + 3))
        clickRow(row)
        assertEquals(closed, drawerRows())
    }

    @Test
    fun `search finds apps inside folders`() {
        prefs.folders = listOf(AppFolder("f", "Listening", listOf(keyOf("Apple Music"), keyOf("Pocket Casts"))))
        launch()
        openDrawer()
        val adapter = find<RecyclerView>(R.id.recyclerView).adapter as AppDrawerAdapter
        adapter.filter.filter("p")
        settle()
        assertEquals(listOf("Apple Music", "Maps", "Photos", "Pocket Casts"), drawerRows())
    }

    @Test
    fun `a folder picked for a home slot opens from there`() {
        prefs.folders = listOf(AppFolder("f", "Listening", listOf(keyOf("Apple Music"), keyOf("Pocket Casts"))))
        launch()
        openDrawer(Constants.FLAG_SET_HOME_APP_5)
        assertEquals("Listening", drawerRows().first())
        clickRow(0)
        assertEquals("Listening", find<TextView>(R.id.homeApp5).text.toString())

        find<View>(R.id.homeApp5).performClick()
        settle()
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue(dialog.isShowing)
        save("folder-dialog", dialog.window!!.decorView)
        val shown = texts(dialog.window!!.decorView)
        assertTrue(shown.toString(), shown.containsAll(listOf("Listening", "Apple Music", "Pocket Casts")))
    }

    @Test
    fun `new folder from the app menu`() {
        launch()
        openDrawer()
        val row = drawerRows().indexOf("Gmail")
        val view = find<RecyclerView>(R.id.recyclerView).findViewHolderForAdapterPosition(row)!!.itemView
        view.findViewById<View>(R.id.appTitle).performLongClick()
        settle()
        save("drawer-menu")
        view.findViewById<View>(R.id.appFolder).performClick()
        settle()
        fun row(view: View, text: String): View? = when (view) {
            is ViewGroup -> view.children.firstNotNullOfOrNull { row(it, text) }
            is TextView -> view.takeIf { it.text.toString() == text }
            else -> null
        }
        row(ShadowDialog.getLatestDialog().window!!.decorView, app.getString(R.string.new_folder))!!.performClick()
        settle()
        val dialog = ShadowDialog.getLatestDialog()
        dialog.findViewById<TextView>(R.id.name).text = "Work"
        dialog.findViewById<View>(R.id.tvAction).performClick()
        settle()
        assertEquals(listOf("Work" to listOf(keyOf("Gmail"))), prefs.folders.map { it.name to it.apps })
        assertTrue("Work" in drawerRows() && "Gmail" !in drawerRows())
    }

    @Test
    fun `a quick icon opens the app picked for it`() {
        launch()
        openDrawer(Constants.FLAG_SET_QUICK_ICON_1 + 4)
        clickRow(drawerRows().indexOf("Signal"))
        assertEquals(packageOf("Signal"), prefs.getQuickIcon(5).appPackage)
        assertEquals("Signal", find<ViewGroup>(R.id.quickIconsLayout).getChildAt(4).contentDescription)
    }

    @Test
    fun `quick icons open the phone's own apps by default`() {
        launch()
        find<ViewGroup>(R.id.quickIconsLayout).getChildAt(4).performClick()
        assertEquals(Intent.ACTION_DIAL, shadowOf(app).nextStartedActivity.action)
        find<ViewGroup>(R.id.quickIconsLayout).getChildAt(5).performClick()
        settle()
        assertEquals(names.sorted(), drawerRows())
    }

    @Test
    fun `removing a quick icon closes the gap`() {
        prefs.removeQuickIcon(2)
        assertEquals(5, prefs.quickIconsNum)
        assertEquals(listOf("SEARCH", "CAMERA", "MESSAGES", "PHONE", "APPS"), (1..5).map { prefs.getQuickIcon(it).type.name })
    }

    @Test
    fun `first run tips don't cover the apps`() {
        prefs.firstSettingsOpen = true
        launch()
        save("first-run")
        val tips = find<View>(R.id.firstRunTips)
        assertTrue(tips.isVisible)
        assertTrue(tips.top >= find<View>(R.id.dateTimeLayout).bottom && tips.bottom <= find<View>(R.id.homeApp1).top)
    }

    @Test
    fun `long pressing a quick icon opens its menu`() {
        launch()
        assertTrue(find<ViewGroup>(R.id.quickIconsLayout).getChildAt(0).performLongClick())
        settle()
    }

    @Test
    fun `settings open`() {
        launch()
        activity.findNavController(R.id.nav_host_fragment).navigate(R.id.settingsFragment)
        settle()
        save("settings")
        assertEquals("6", find<TextView>(R.id.quickIconsNum).text)
    }

    @Test
    @Config(qualifiers = "w411dp-h913dp-notnight-xhdpi")
    fun `light theme and right alignment`() {
        allowCalendar()
        prefs.appTheme = AppCompatDelegate.MODE_NIGHT_NO
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        prefs.homeAlignment = android.view.Gravity.END
        launch()
        save("home-light-right")
        assertTrue(find<View>(R.id.quickIconsLayout).left < find<View>(R.id.homeApp1).left)
    }

    @Test
    @Config(qualifiers = "w900dp-h700dp-land-night-mdpi")
    fun `landscape tablet`() {
        allowCalendar()
        launch()
        save("home-tablet")
        assertEquals(6, find<ViewGroup>(R.id.quickIconsLayout).childCount)
    }

    class FakeCalendar : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<String>?, w: String?, a: Array<String>?, o: String?): Cursor {
            val cursor = MatrixCursor(columns!!)
            val now = System.currentTimeMillis()
            val minute = 60_000L
            val today = java.time.LocalDate.now().atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
            val day = Constants.ONE_DAY_IN_MILLIS
            cursor.addRow(arrayOf<Any?>(1, "Design review", now + 25 * minute, now + 55 * minute, 0, "Room 4, Level 2", "1", null, 1))
            cursor.addRow(arrayOf<Any?>(2, "Declined", now + 5 * minute, now + 55 * minute, 0, null, "1", 1, 2))
            cursor.addRow(arrayOf<Any?>(3, "Focused mode", today, today + day, 1, null, "2", null, 0))
            cursor.addRow(arrayOf<Any?>(4, "Call with a very long name that cannot possibly fit on one line", now + 90 * minute, now + 120 * minute, 0, "https://meet.google.com/x", "2", 1, 1))
            cursor.addRow(arrayOf<Any?>(5, "Christmas", today + day, today + 2 * day, 1, null, "2", 1, 0))
            cursor.addRow(arrayOf<Any?>(6, "Standup", now - 5 * minute, now + 10 * minute, 0, null, "3", 1, 1))
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    }
}
