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
import app.olauncher.helper.clock
import app.olauncher.helper.MyAccessibilityService
import app.olauncher.MainViewModel
import app.olauncher.helper.NotificationDots
import app.olauncher.data.QuickIcon
import app.olauncher.data.AppModel
import app.olauncher.data.AppFolder
import app.olauncher.data.Constants
import app.olauncher.data.HomeWidget
import app.olauncher.data.Prefs
import app.olauncher.data.QuickIconType
import app.olauncher.data.appFolderKey
import app.olauncher.helper.AppFont
import app.olauncher.helper.IconLibrary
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
    private val realFetch = AppFont.fetch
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
        AppFont.use(app, "")
        NotificationDots.update(emptySet())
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

    /** Left open, a screen would bring its own theme into the next test. */
    @org.junit.After
    fun closeScreen() {
        if (::controller.isInitialized && !activity.isDestroyed) controller.close()
    }

    @org.junit.After
    fun restoreFonts() {
        AppFont.fetch = realFetch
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
        closeScreen()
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
        assertEquals(listOf("Apple Music", "Maps", "Photos", "Pocket Casts", "Search the web for “p”"), drawerRows())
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
    fun `a quick icon's menu shows every choice and leads to the icon library`() {
        launch()
        assertTrue(find<ViewGroup>(R.id.quickIconsLayout).getChildAt(5).performLongClick())
        settle()
        val menu = ShadowDialog.getLatestDialog().window!!.decorView
        save("icon-menu", menu)
        assertEquals(listOf("All apps", "Choose app", "Change icon", "Remove"), texts(menu))
        textView("Change icon", menu).performClick()
        settle()
        assertEquals(R.id.iconPickerFragment, screen)
        save("icons")

        val search = find<androidx.appcompat.widget.SearchView>(R.id.pickerSearch)
        search.setQuery("coffee", false)
        settle()
        save("icons-search")
        find<RecyclerView>(R.id.pickerList).children.first().let(::tap)
        assertEquals(R.id.mainFragment, screen)
        assertEquals("coffee", prefs.getQuickIcon(6).icon)
        assertEquals("the icon doesn't change what it opens", QuickIconType.APPS, prefs.getQuickIcon(6).type)
        save("home-library-icon")
    }

    @Test
    fun `every icon in the library draws inside its square`() {
        val icons = IconLibrary.all(app)
        assertTrue(icons.size > 2000)
        QuickIconType.entries.forEach { type -> assertTrue(type.name, icons.any { it.name == type.libraryName }) }
        val bounds = android.graphics.RectF()
        val bad = icons.filter { icon ->
            val path = android.graphics.Path()
            icon.paths.forEach { path.addPath(androidx.core.graphics.PathParser.createPathFromPathData(it)) }
            path.computeBounds(bounds, true)
            path.isEmpty || !android.graphics.RectF(-0.5f, -0.5f, 24.5f, 24.5f).contains(bounds)
        }
        assertEquals(emptyList<String>(), bad.map { it.name })
    }

    @Test
    fun `the app icon draws`() {
        val icon = app.getDrawable(R.mipmap.ic_launcher) as android.graphics.drawable.AdaptiveIconDrawable
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 512, 512)
        icon.draw(Canvas(bitmap))
        System.getenv("SCREENSHOT_DIR")?.let { dir ->
            File(dir, "icon.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertEquals("ink", android.graphics.Color.WHITE, bitmap.getPixel(256, 420))
        assertEquals("the hole in the nib", android.graphics.Color.BLACK, bitmap.getPixel(256, 313))
    }

    @Test
    fun `settings open`() {
        launch()
        activity.findNavController(R.id.nav_host_fragment).navigate(R.id.settingsFragment)
        settle()
        save("settings")
        assertEquals("6", find<TextView>(R.id.quickIconsNum).text)
    }

    private fun openFonts() {
        activity.findNavController(R.id.nav_host_fragment).navigate(R.id.settingsFragment)
        settle()
        find<View>(R.id.fontName).performClick()
        settle()
    }

    private fun fontRows() = (find<RecyclerView>(R.id.pickerList).adapter as FontAdapter).rows

    private fun tapFont(name: String) {
        find<androidx.appcompat.widget.SearchView>(R.id.pickerSearch).setQuery(name, false)
        settle()
        assertEquals(name, (fontRows()[0] as FontRow.Google).font.name)
        find<RecyclerView>(R.id.pickerList).findViewHolderForAdapterPosition(0)!!.itemView.performClick()
        settle()
    }

    /** Serves the bundled Poppins Medium as every font. */
    private fun fakeGoogleFonts(asked: MutableList<String> = mutableListOf()) {
        val font = app.resources.openRawResource(R.font.poppins_medium).use { it.readBytes() }
        AppFont.fetch = { url ->
            synchronized(asked) { asked += url }
            if ("googleapis" in url) "src: url(https://fonts.gstatic.com/s/x.ttf) format('truetype');".toByteArray() else font
        }
    }

    @Test
    fun `a picked font is saved and used everywhere`() {
        val asked = mutableListOf<String>()
        fakeGoogleFonts(asked)
        launch()
        openFonts()
        tapFont("Space Grotesk")
        assertEquals("Space Grotesk", prefs.fontName)
        assertTrue(asked.toString(), "https://fonts.googleapis.com/css2?family=Space+Grotesk:wght@400" in asked)
        assertTrue(asked.toString(), "https://fonts.googleapis.com/css2?family=Space+Grotesk:wght@500" in asked)

        // Everything from here on works offline
        AppFont.fetch = { throw java.io.IOException("offline") }
        launch()
        val font = AppFont.picked(app)!!
        for (id in listOf(R.id.homeApp1, R.id.clock, R.id.date))
            assertEquals(font, find<TextView>(id).typeface)
        openDrawer()
        assertEquals(font, find<TextView>(R.id.search_src_text).typeface)
    }

    @Test
    fun `without a connection the font stays as it was`() {
        AppFont.fetch = { throw java.io.IOException("offline") }
        launch()
        openFonts()
        tapFont("Lora")
        assertEquals("", prefs.fontName)
        assertEquals(app.getString(R.string.font_failed), org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    /** Uses the network, so it only runs when pictures are wanted. */
    @Test
    fun `real fonts from Google`() {
        org.junit.Assume.assumeTrue(System.getenv("SCREENSHOT_DIR") != null)
        allowCalendar()
        launch()
        openFonts()
        repeat(12) { settle() }
        save("fonts")
        for (name in listOf("Lora", "JetBrains Mono", "Caveat", "Playfair Display")) {
            kotlinx.coroutines.runBlocking { AppFont.pick(app, AppFont.allFonts(app).first { it.name == name }) }
            launch()
            save("font-" + name.lowercase().replace(" ", "-"))
            val icons = find<ViewGroup>(R.id.quickIconsLayout)
            val apps = find<ViewGroup>(R.id.homeAppsLayout).children.filter { it.isVisible }.toList()
            apps.forEachIndexed { i, row ->
                val icon = icons.getChildAt(i)
                assertTrue(name, abs(centerY(row) - centerY(icon)) <= 4)
            }
        }
        openDrawer()
        save("font-drawer")
        controller.get().findNavController(R.id.nav_host_fragment).navigate(R.id.settingsFragment)
        settle()
        save("font-settings")
    }

    private fun centerY(view: View) = IntArray(2).also(view::getLocationOnScreen)[1] + view.height / 2

    private fun installWidget(name: String, width: Int, height: Int, setup: Boolean = false) {
        val widgetLabel = "$name widget"
        shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).addInstalledProvidersForProfile(
            user,
            android.appwidget.AppWidgetProviderInfo().apply {
                provider = android.content.ComponentName(packageOf(name), "Widget")
                label = "$name widget"
                minWidth = width * 2
                minHeight = height * 2
                initialLayout = android.R.layout.simple_list_item_1
                widgetCategory = android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
                if (setup) configure = android.content.ComponentName(packageOf(name), "Setup")
                ReflectionHelpers.setField(this, "providerInfo", ActivityInfo().apply {
                    packageName = packageOf(name)
                    this.name = "Widget"
                    nonLocalizedLabel = widgetLabel
                    applicationInfo = ApplicationInfo().also { it.packageName = packageName; it.uid = Process.myUid() }
                })
            }
        )
    }

    private fun swipe(fromX: Float, toX: Float) {
        val root = activity.window.decorView
        val start = android.os.SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, at: Long) = android.view.MotionEvent.obtain(start, start + at, action, x, 700f, 0)
            .also { root.dispatchTouchEvent(it) }.recycle()
        send(android.view.MotionEvent.ACTION_DOWN, fromX, 0)
        for (i in 1..5) send(android.view.MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * i / 5, i * 12L)
        send(android.view.MotionEvent.ACTION_UP, toX, 64)
        settle()
    }

    private fun textView(text: String, root: View = activity.window.decorView): TextView {
        fun search(view: View): TextView? = when {
            view is TextView && view.text.toString() == text -> view
            view is ViewGroup -> view.children.firstNotNullOfOrNull(::search)
            else -> null
        }
        return search(root) ?: throw AssertionError("No $text in ${texts(root)}")
    }

    /** Touches the screen at the middle of [view], rather than telling the view it was clicked. */
    private fun tap(view: View) {
        val at = IntArray(2).also(view::getLocationInWindow)
        val time = android.os.SystemClock.uptimeMillis()
        for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            android.view.MotionEvent.obtain(time, time + 50L * action, action, at[0] + view.width / 2f, at[1] + view.height / 2f, 0)
                .also { activity.window.decorView.dispatchTouchEvent(it) }.recycle()
        }
        settle()
    }

    private val screen get() = activity.findNavController(R.id.nav_host_fragment).currentDestination?.id

    private class Rows(private val rows: (List<String>) -> List<Array<Any?>>) : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<String>?, w: String?, a: Array<String>?, o: String?): Cursor =
            MatrixCursor(columns!!).apply { rows(uri.pathSegments).forEach(::addRow) }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    }

    private fun addPeople() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val people = Rows { path ->
            when {
                "filter" !in path -> listOf(arrayOf("+44 20 7946 0001", 2, null), arrayOf("020 7946 0001", 1, null), arrayOf("555 0102", 3, null))
                path.last().startsWith("gma") -> listOf(arrayOf(8L, "g", "Gma"))
                path.last().startsWith("ro") -> listOf(arrayOf(7L, "r", "Rosa Diaz"), arrayOf(7L, "r", "Rosa Diaz"))
                else -> emptyList()
            }
        }
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("com.android.contacts", people)
    }

    private fun search(text: String) {
        find<androidx.appcompat.widget.SearchView>(R.id.search).setQuery(text, false)
        settle()
    }

    private fun openAppList() {
        activity.findNavController(R.id.nav_host_fragment).navigate(
            R.id.action_mainFragment_to_appListFragment, androidx.core.os.bundleOf(Constants.Key.FLAG to Constants.FLAG_LAUNCH_APP)
        )
        settle()
    }

    private fun appRows() = find<RecyclerView>(R.id.recyclerView).children.flatMap { texts(it) }.toList()
    private val dialogView get() = ShadowDialog.getLatestDialog().window!!.decorView

    private fun openSettings() {
        activity.findNavController(R.id.nav_host_fragment).navigate(R.id.action_mainFragment_to_settingsFragment)
        settle()
    }

    @Test
    fun `a call that's on now can be joined`() {
        allowCalendar()
        launch()
        save("join")
        val joins = find<ViewGroup>(R.id.eventsLayout).children.map { it.findViewById<View>(R.id.join) }.toList()
        assertEquals("only the one that's on", listOf(true, false, false), joins.map { it.isVisible })
        tap(joins[0])
        assertEquals("https://meet.google.com/abc-defg-hij", shadowOf(app).nextStartedActivity.dataString)
    }

    @Test
    fun `a paused app waits before it opens`() {
        prefs.pausedApps = setOf(keyOf("Claude"))
        launch()
        var opened = 0
        ViewModelProvider(activity)[MainViewModel::class.java].let { model ->
            val claude = AppModel.App("Claude", null, packageOf("Claude"), null, false, user)
            model.afterPause(claude) { opened++ }
            settle()
            assertEquals(0, opened)
            val open = dialogView.findViewById<TextView>(R.id.tvAction)
            save("pause", dialogView)
            assertFalse(open.isEnabled)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(6))
            assertTrue(open.isEnabled)
            assertEquals("Open", open.text)
            open.performClick()
            assertEquals(1, opened)
            model.afterPause(claude.copy(appPackage = packageOf("Gmail"))) { opened++ }
            assertEquals("others open straight away", 2, opened)
        }
        // The real way in
        ShadowDialog.reset()
        find<View>(R.id.homeApp1).performClick()
        settle()
        assertTrue("Claude" in texts(dialogView))
    }

    @Test
    fun `chosen apps get a dot when something is waiting`() {
        prefs.dotApps = setOf(keyOf("Claude"), keyOf("Signal"))
        prefs.folders = listOf(AppFolder("f", "Chat", listOf(keyOf("Signal"))))
        launch()
        NotificationDots.update(setOf(keyOf("Claude"), keyOf("Gmail"), keyOf("Signal")))
        settle()
        assertEquals("Claude •", find<TextView>(R.id.homeApp1).text.toString())
        assertEquals("not chosen", "Gmail", find<TextView>(R.id.homeApp3).text.toString())
        save("dots")
        openAppList()
        assertTrue(appRows().toString(), "Claude •" in appRows() && "Chat •" in appRows() && "Gmail" in appRows())
        save("dots-list")
        activity.onBackPressedDispatcher.onBackPressed()
        NotificationDots.update(emptySet())
        settle()
        assertEquals("Claude", find<TextView>(R.id.homeApp1).text.toString())
        assertEquals("the saved name is untouched", "Claude", prefs.appName1)
    }

    @Test
    fun `search does sums and finds people and the web`() {
        addPeople()
        launch()
        openAppList()
        search("15% of 80")
        assertEquals(listOf("= 12", "Search the web for “15% of 80”"), appRows())
        tap(textView("= 12"))
        val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
        assertEquals("12", clipboard.primaryClip!!.getItemAt(0).text)

        search("ro")
        assertEquals(listOf("Chrome", "Rosa Diaz", "Search the web for “ro”"), appRows().sorted())
        assertEquals("a person might be who was meant", R.id.appListFragment, screen)
        save("search")
        tap(textView("Rosa Diaz"))
        save("contact", dialogView)
        assertEquals(
            listOf("Rosa Diaz", "Call Mobile, +44 20 7946 0001", "Call Work, 555 0102", "Text Mobile, +44 20 7946 0001", "Text Work, 555 0102", "Open contact"),
            texts(dialogView)
        )
        textView("Text Work, 555 0102", dialogView).performClick()
        assertEquals("smsto:555%200102", shadowOf(app).nextStartedActivity.dataString)
    }

    @Test
    fun `the last app left still opens by itself`() {
        launch()
        openAppList()
        search("yna")
        assertEquals("the offers of contacts and the web don't count", R.id.mainFragment, screen)
    }

    @Test
    fun `turning contacts down stops the offer`() {
        launch()
        openAppList()
        search("zz")
        assertEquals(listOf("Search contacts too", "Search the web for “zz”"), appRows())
        prefs.searchContacts = false
        search("zzz")
        assertEquals(listOf("Search the web for “zzz”"), appRows())
        tap(textView("Search the web for “zzz”"))
        assertEquals(Intent.ACTION_WEB_SEARCH, shadowOf(app).nextStartedActivity.action)
    }

    @Test
    fun `a quick note is kept until it's sent`() {
        val keep = android.content.ComponentName("test.keep", "Note")
        val takesText = android.content.IntentFilter(Intent.ACTION_SEND).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataType("text/plain") }
        shadowOf(app.packageManager).apply {
            addOrUpdateActivity(ActivityInfo().apply {
                packageName = "test.keep"; name = "Note"; exported = true; nonLocalizedLabel = "Keep"
                applicationInfo = ApplicationInfo().also { it.packageName = "test.keep"; it.nonLocalizedLabel = "Keep" }
            })
            addIntentFilterForActivity(keep, takesText)
        }
        prefs.noteGesture = Constants.NoteGesture.SWIPE_LEFT
        launch()
        swipe(600f, 100f)
        dialogView.findViewById<TextView>(R.id.note).text = "Buy ink"
        controller.pause().resume()
        settle()
        swipe(600f, 100f)
        assertEquals("Buy ink", dialogView.findViewById<TextView>(R.id.note).text.toString())
        dialogView.findViewById<View>(R.id.tvAction).performClick()
        settle()
        textView("Keep", dialogView).performClick()
        settle()
        val sent = shadowOf(app).nextStartedActivity
        assertEquals(keep, sent.component)
        assertEquals("Buy ink", sent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("", prefs.noteDraft)
        swipe(600f, 100f)
        assertTrue("To Keep" in texts(dialogView))
        save("note", dialogView)
    }

    @Test
    fun `double tap takes a note unless it locks the phone`() {
        assertEquals(Constants.NoteGesture.DOUBLE_TAP, prefs.noteGesture)
        launch()
        val start = android.os.SystemClock.uptimeMillis()
        listOf(0L to 0, 40L to 1, 140L to 0, 180L to 1).forEach { (at, action) ->
            android.view.MotionEvent.obtain(start, start + at, action, 400f, 900f, 0)
                .also { activity.window.decorView.dispatchTouchEvent(it) }.recycle()
        }
        settle()
        assertTrue("Quick note" in texts(dialogView))
        prefs.lockModeOn = true
        assertEquals(Constants.NoteGesture.OFF, prefs.noteGesture)
    }

    @Test
    fun `settings go to a file and back`() {
        prefs.quickIconsNum = 3
        prefs.pausedApps = setOf(keyOf("Chrome"))
        prefs.setQuickIcon(1, QuickIcon(QuickIconType.MAIL, icon = "coffee"))
        prefs.textSizeScale = 1.2f
        prefs.hiddenCalendars = setOf("1")
        val backup = prefs.backup()
        assertFalse("calendar numbers differ between phones", "HIDDEN_CALENDARS" in backup)
        prefs.quickIconsNum = 8
        prefs.pausedApps = emptySet()
        prefs.dotApps = setOf("x|y")
        prefs.textSizeScale = 1f
        prefs.hiddenCalendars = setOf("2")
        assertTrue(prefs.restore(backup))
        assertEquals(3, prefs.quickIconsNum)
        assertEquals(setOf(keyOf("Chrome")), prefs.pausedApps)
        assertEquals("coffee", prefs.getQuickIcon(1).icon)
        assertEquals(1.2f, prefs.textSizeScale)
        assertEquals("set after the backup", emptySet<String>(), prefs.dotApps)
        assertEquals("not in the backup", setOf("2"), prefs.hiddenCalendars)
        assertEquals("Claude", prefs.appName1)

        for (bad in listOf("", "{}", "[]", backup.replace("Inkling", "Other"), backup.replace("\"version\": 1", "\"version\": 2"), backup.replace("\"int\"", "\"text\"")))
            assertFalse(bad.take(60), prefs.restore(bad))
        assertEquals("a bad file changes nothing", 3, prefs.quickIconsNum)
    }

    @Test
    fun `apps are picked in settings`() {
        launch()
        openSettings()
        find<View>(R.id.dotApps).performClick()
        settle()
        assertTrue("needs access first", "Notification dots" in texts(dialogView))
        save("dots-access", dialogView)
        find<View>(R.id.quickNote).performClick()
        settle()
        save("note-gesture", dialogView)
        textView("Swipe left", dialogView).performClick()
        assertEquals("Swipe left", find<TextView>(R.id.quickNote).text)
        val scroll = find<android.widget.ScrollView>(R.id.scrollView)
        scroll.scrollTo(0, 100_000)
        settle()
        save("settings-apps")
        find<View>(R.id.pausedApps).performClick()
        settle()
        assertEquals(R.id.appPickerFragment, screen)
        tap(textView("Chrome"))
        assertEquals(setOf(keyOf("Chrome")), prefs.pausedApps)
        save("pick-apps")
        activity.onBackPressedDispatcher.onBackPressed()
        settle()
        assertEquals("1", find<TextView>(R.id.pausedApps).text)
    }

    @Test
    fun `choosing a file comes back to settings`() {
        launch()
        openSettings()
        find<View>(R.id.backUp).performClick()
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, shadowOf(activity).nextStartedActivityForResult.intent.action)
        controller.pause().stop()
        assertEquals(R.id.settingsFragment, screen)
        controller.restart().resume()
        controller.pause().stop()
        assertEquals("leaving afterwards goes home as usual", R.id.mainFragment, screen)
    }

    private val zone = java.util.TimeZone.getDefault()

    @org.junit.After
    fun restoreZone() = java.util.TimeZone.setDefault(zone)

    /** Lets Inkling see app use, with these apps having been used for so many minutes today. */
    private fun used(vararg minutes: Pair<String, Int>, stillOpen: String? = null) {
        // Around noon, so that all of it is today
        val hour = (System.currentTimeMillis() / 3_600_000 % 24).toInt()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("GMT%+03d:00".format(12 - hour)))
        allowUse(android.app.AppOpsManager.MODE_ALLOWED)
        val log = shadowOf(app.getSystemService(android.app.usage.UsageStatsManager::class.java))
        fun add(name: String, time: Long, type: Int) = log.addEvent(
            org.robolectric.shadows.ShadowUsageStatsManager.EventBuilder.buildEvent()
                .setPackage(packageOf(name)).setClass("Main").setTimeStamp(time).setEventType(type).build()
        )
        var time = System.currentTimeMillis() - minutes.sumOf { it.second } * 60_000L - 1000
        for ((name, length) in minutes) {
            add(name, time, 1)
            time += length * 60_000L
            if (name != stillOpen) add(name, time, 2)
        }
    }

    private fun allowUse(mode: Int) = shadowOf(app.getSystemService(android.app.AppOpsManager::class.java))
        .setMode("android:get_usage_stats", android.os.Process.myUid(), app.packageName, mode)

    private fun dialogTexts() = texts(dialogView)
    private fun model() = ViewModelProvider(activity)[MainViewModel::class.java]
    private fun appNamed(name: String) = AppModel.App(name, null, packageOf(name), null, false, user)

    @Test
    fun `an app past its limit stays closed, with five more minutes once`() {
        used("Claude" to 31, "Gmail" to 10)
        prefs.appLimits = mapOf(keyOf("Claude") to 30, keyOf("Gmail") to 30)
        launch()
        var opened = 0
        model().afterPause(appNamed("Gmail")) { opened++ }
        settle()
        assertEquals("time left", 1, opened)
        find<View>(R.id.homeApp1).performClick()
        settle()
        assertTrue(dialogTexts().toString(), "You’ve used your 30m for today." in dialogTexts())
        ShadowDialog.getLatestDialog().dismiss()
        model().afterPause(appNamed("Claude")) { opened++ }
        settle()
        save("time-up", dialogView)
        assertEquals(1, opened)
        textView("5 more minutes", dialogView).performClick()
        settle()
        assertEquals(2, opened)
        model().afterPause(appNamed("Claude")) { opened++ }
        settle()
        assertEquals("within the extra time", 3, opened)

        prefs.extraTime = mapOf(keyOf("Claude") to 60_000L)
        model().afterPause(appNamed("Claude")) { opened++ }
        settle()
        assertEquals(3, opened)
        assertFalse("only once a day", "5 more minutes" in dialogTexts())
    }

    @Test
    fun `an app with a limit and a pause does both`() {
        used("Claude" to 5)
        prefs.appLimits = mapOf(keyOf("Claude") to 30)
        prefs.pausedApps = setOf(keyOf("Claude"))
        launch()
        find<View>(R.id.homeApp1).performClick()
        settle()
        assertTrue("You’ve spent 5m here today." in dialogTexts())
    }

    /** From here on the time of day follows the main thread's clock. */
    private fun service() = System.currentTimeMillis().minus(android.os.SystemClock.uptimeMillis()).let { start ->
        clock = { start + android.os.SystemClock.uptimeMillis() }
        createService()
    }

    private fun createService() = Robolectric.buildService(MyAccessibilityService::class.java).create().get().also {
        ReflectionHelpers.callInstanceMethod<Unit>(it, "onServiceConnected")
    }

    private fun seen(name: String) = android.view.accessibility.AccessibilityEvent
        .obtain(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = packageOf(name) }

    @Test
    fun `an app is closed when its time runs out while it's open`() {
        used("Gmail" to 10, "Claude" to 31, stillOpen = "Claude")
        prefs.appLimits = mapOf(keyOf("Claude") to 45, keyOf("Gmail") to 5)
        val service = service()
        service.onAccessibilityEvent(seen("Claude"))
        service.onAccessibilityEvent(seen("Gmail"))
        repeat(3) { settle() }
        assertEquals("one has time left, the other was left already", null, shadowOf(app).nextStartedActivity)

        prefs.appLimits = mapOf(keyOf("Claude") to 30)
        val other = service()
        other.onAccessibilityEvent(seen("Claude"))
        settle()
        settle()
        val back = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, back.component!!.className)
        launch()
        controller.newIntent(back)
        settle()
        assertTrue(dialogTexts().toString(), "You’ve used your 30m for today." in dialogTexts())
        repeat(3) { settle() }
        assertTrue("home is the fallback", shadowOf(other).globalActionsPerformed.contains(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME))
        service.onDestroy()
        other.onDestroy()
    }

    @org.junit.After
    fun restoreClock() {
        clock = System::currentTimeMillis
    }

    private fun letPass(seconds: Long) {
        repeat(seconds.toInt()) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
            Thread.sleep(8)
        }
        repeat(2) { settle() }
    }

    @Test
    fun `after a while in an app a message offers to stop, go on or ignore it`() {
        used("Claude" to 4, stillOpen = "Claude")
        prefs.visitLimits = mapOf(keyOf("Claude") to 5)
        val service = service()
        service.onAccessibilityEvent(seen("Claude"))
        settle()
        settle()
        assertEquals("a minute left", null, service.message)
        letPass(60)
        fun shown() = service.message!!
        shown().run {
            measure(View.MeasureSpec.makeMeasureSpec(822, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1826, View.MeasureSpec.EXACTLY))
            layout(0, 0, 822, 1826)
        }
        save("visit", shown())
        assertTrue(texts(shown()).toString(), "You’ve been here for 5m." in texts(shown()))
        val ignore = shown().findViewById<View>(R.id.visitIgnore)
        assertFalse(ignore.isEnabled)

        textView("1 more minute", shown()).performClick()
        letPass(30)
        assertEquals(null, service.message)
        letPass(35)
        assertTrue("again after a minute", texts(shown()).any { "You’ve been here for 6m." == it })
        letPass(6)
        textView("Ignore this time", shown()).performClick()
        letPass(300)
        assertEquals("ignored for the rest of the visit", null, service.message)
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())

        // A new service knows nothing of that
        service.onDestroy()
        val other = createService()
        other.onAccessibilityEvent(seen("Claude"))
        repeat(2) { settle() }
        MyAccessibilityService.onHome()
        settle()
        assertEquals("gone with the app", null, other.message)
        letPass(3)
        textView("Close", other.message!!).performClick()
        settle()
        assertEquals(listOf(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME), shadowOf(other).globalActionsPerformed)
        assertEquals(null, other.message)
        other.onDestroy()
    }

    @Test
    fun `the day's limit wins from ignoring the other one`() {
        used("Claude" to 9, stillOpen = "Claude")
        prefs.visitLimits = mapOf(keyOf("Claude") to 5)
        prefs.appLimits = mapOf(keyOf("Claude") to 10)
        val service = service()
        service.onAccessibilityEvent(seen("Claude"))
        repeat(2) { settle() }
        assertTrue(service.message != null)
        assertEquals(null, shadowOf(app).nextStartedActivity)
        letPass(60)
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        assertEquals(null, service.message)
        service.onDestroy()
    }

    @Test
    fun `allowing the service for limits leaves double tap alone`() {
        prefs.noteGesture = Constants.NoteGesture.DOUBLE_TAP
        service().onDestroy()
        assertFalse(prefs.lockModeOn)
        assertEquals(Constants.NoteGesture.DOUBLE_TAP, prefs.noteGesture)
        prefs.lockWhenAllowed = true
        service().onDestroy()
        assertTrue(prefs.lockModeOn)
        assertEquals(Constants.NoteGesture.OFF, prefs.noteGesture)
    }

    @Test
    fun `Android sends the lock's taps to this app`() {
        val parser = app.resources.getXml(R.xml.accessibility_service_config)
        while (parser.name != "accessibility-service") parser.next()
        val packages = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "packageNames")
        assertTrue(packages, app.packageName in packages.split(", "))
    }

    @Test
    fun `distracting time shows under the total when turned on`() {
        used("Claude" to 65, "Gmail" to 20, "Maps" to 30)
        prefs.pausedApps = setOf(keyOf("Claude"))
        prefs.appLimits = mapOf(keyOf("Gmail") to 45, keyOf("Claude") to 90)
        launch()
        assertEquals("1h 55m", find<TextView>(R.id.tvScreenTime).text.toString())
        openSettings()
        find<View>(R.id.distractingTime).performClick()
        assertEquals("On", find<TextView>(R.id.distractingTime).text)
        activity.onBackPressedDispatcher.onBackPressed()
        settle()
        assertEquals("1h 55m\n1h 25m distracting", find<TextView>(R.id.tvScreenTime).text.toString())
        allowCalendar()
        prefs.calendarEventsNum = 3
        controller.pause().stop().restart().resume()
        settle()
        save("distracting")
        prefs.homeAlignment = android.view.Gravity.END
        controller.recreate()
        settle()
        save("distracting-right")
    }

    @Test
    fun `limits are set in settings`() {
        allowUse(android.app.AppOpsManager.MODE_IGNORED)
        launch()
        openSettings()
        find<View>(R.id.appLimits).performClick()
        settle()
        assertTrue("needs access first", dialogTexts().any { "usage access" in it })
        save("use-access", dialogView)
        used()
        find<View>(R.id.appLimits).performClick()
        settle()
        assertEquals(R.id.appPickerFragment, screen)
        tap(textView("Chrome"))
        assertEquals(listOf("Chrome", "Per day: No limit", "At a time: No limit"), dialogTexts())
        textView("Per day: No limit", dialogView).performClick()
        settle()
        save("limit-choices", dialogView)
        textView("1h 30m", dialogView).performClick()
        settle()
        assertEquals(mapOf(keyOf("Chrome") to 90), prefs.appLimits)
        assertTrue("offers to close apps too", dialogTexts().any { "accessibility access" in it })
        save("limit-access", dialogView)
        ShadowDialog.getLatestDialog().dismiss()
        settle()
        tap(textView("Chrome   1h 30m a day"))
        textView("At a time: No limit", dialogView).performClick()
        settle()
        textView("5m", dialogView).performClick()
        settle()
        assertEquals(mapOf(keyOf("Chrome") to 5), prefs.visitLimits)
        assertTrue("needed for this kind of limit", dialogTexts().any { "accessibility access" in it })
        ShadowDialog.getLatestDialog().dismiss()
        settle()
        save("limits")
        tap(textView("Chrome   1h 30m a day, 5m at a time"))
        save("limit-kinds", dialogView)
        textView("Per day: 1h 30m", dialogView).performClick()
        settle()
        textView("No limit", dialogView).performClick()
        settle()
        assertEquals("back to both kinds", listOf("Chrome", "Per day: No limit", "At a time: 5m"), dialogTexts())
        assertTrue(prefs.appLimits.isEmpty())
        assertEquals(setOf(keyOf("Chrome")), prefs.distractingApps)
        prefs.appLimits = mapOf(keyOf("Gmail") to 15)
        val backup = prefs.backup()
        prefs.appLimits = emptyMap()
        assertTrue(prefs.restore(backup))
        assertEquals(mapOf(keyOf("Gmail") to 15), prefs.appLimits)
        activity.onBackPressedDispatcher.onBackPressed()
        settle()
        val scroll = find<android.widget.ScrollView>(R.id.scrollView)
        scroll.scrollTo(0, 100_000)
        settle()
        save("settings-limits")
    }

    /** Holds [view] until it's picked up, moves the finger by [rows] of its height and lets go. */
    private fun holdAndDrag(view: View, rows: Float, end: Int = android.view.MotionEvent.ACTION_UP, whileHeld: () -> Unit = {}) {
        val root = activity.window.decorView
        val at = IntArray(2).also(view::getLocationInWindow)
        val x = at[0] + view.width / 2f
        val y = at[1] + view.height / 2f
        val distance = view.height * rows
        val start = android.os.SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) = android.view.MotionEvent
            .obtain(start, android.os.SystemClock.uptimeMillis(), action, x, y, 0).also { root.dispatchTouchEvent(it) }.recycle()
        send(android.view.MotionEvent.ACTION_DOWN, y)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))
        if (rows != 0f) for (i in 1..10) {
            send(android.view.MotionEvent.ACTION_MOVE, y + distance * i / 10)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
        }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
        whileHeld()
        send(end, y + distance)
        settle()
    }

    private fun homeApps() = find<ViewGroup>(R.id.homeAppsLayout).children.filter { it.visibility == View.VISIBLE }.map { (it as TextView).text.toString() }.toList()
    private fun iconNames() = find<ViewGroup>(R.id.quickIconsLayout).children.map { it.contentDescription.toString() }.toList()
    private fun destination() = activity.findNavController(R.id.nav_host_fragment).currentDestination?.id

    @Test
    fun `holding and dragging a home app moves it, and the others make room`() {
        prefs.appName2 = "My own name"
        val listening = AppFolder("f", "Listening", listOf(keyOf("Apple Music"), keyOf("Pocket Casts")))
        prefs.folders = listOf(listening)
        prefs.setHomeFolder(5, AppModel.Folder(listening.id, listening.name))
        launch()
        val before = homeApps()
        val icons = iconNames()
        val package2 = prefs.appPackage2
        val folder = (1..prefs.homeAppsNum).first { AppFolder.isSlotKey(prefs.getAppPackage(it)) }
        val folderKey = prefs.getAppPackage(folder)

        holdAndDrag(find(R.id.homeApp2), 2f) { save("40-dragging-an-app") }
        assertEquals(before.toMutableList().apply { add(3, removeAt(1)) }, homeApps())
        assertEquals("My own name", prefs.appName4)
        assertEquals(package2, prefs.appPackage4)
        assertEquals("icons stay", icons, iconNames())
        assertEquals("nothing opens", R.id.mainFragment, destination())
        for (row in find<ViewGroup>(R.id.homeAppsLayout).children) {
            assertEquals(0f, row.translationY)
            assertEquals(1f, row.alpha)
        }

        holdAndDrag(find(R.id.homeApp4), -2f)
        assertEquals("and back", before, homeApps())

        holdAndDrag(textView(before[folder - 1]), -20f)
        assertEquals("to the top, no further", folderKey, prefs.appPackage1)
        assertEquals(before.toMutableList().apply { add(0, removeAt(folder - 1)) }, homeApps())
        find<View>(R.id.homeApp1).performClick()
        settle()
        assertTrue("the folder still opens", dialogTexts().contains(before[folder - 1]))
    }

    @Test
    fun `holding a home app without dragging still changes it`() {
        launch()
        val before = homeApps()
        ShadowDialog.reset()
        holdAndDrag(find(R.id.homeApp2), 0f) { assertEquals("not until it's let go", null, ShadowDialog.getLatestDialog()) }
        assertTrue(dialogTexts().contains(before[1]))
        save("42-home-app-menu", dialogView)
        textView(activity.getString(R.string.choose_app), dialogView).performClick()
        settle()
        assertEquals(R.id.appListFragment, destination())
        assertEquals(before, (1..prefs.homeAppsNum).map(prefs::getAppName))
    }

    @Test
    fun `removing a home app closes the gap`() {
        fun remove(id: Int) {
            holdAndDrag(find(id), 0f)
            textView(activity.getString(R.string.remove), dialogView).performClick()
            settle()
        }
        launch()
        val before = homeApps()
        val icons = iconNames()
        val bottom = find<View>(R.id.homeApp6).bottom
        remove(R.id.homeApp2)
        assertEquals(before - before[1], homeApps())
        assertEquals(5, prefs.homeAppsNum)
        assertEquals(packageOf(before[2]), prefs.appPackage2)
        assertEquals("icons stay", icons, iconNames())
        assertEquals("the list moves down", bottom, find<View>(R.id.homeApp5).bottom)
        assertEquals("nothing left behind", "", prefs.appName6 + prefs.appPackage6)
        save("43-home-app-removed")

        remove(R.id.homeApp5)
        assertEquals("the last one too", before - before[1] - before[5], homeApps())
        repeat(4) { remove(R.id.homeApp1) }
        assertEquals(emptyList<String>(), homeApps())
        assertEquals(0, prefs.homeAppsNum)
    }

    @Test
    fun `removing an empty spot`() {
        prefs.homeAppsNum = 7
        launch()
        val before = homeApps()
        assertEquals("", before.last())
        holdAndDrag(find(R.id.homeApp7), 0f)
        textView(activity.getString(R.string.remove), dialogView).performClick()
        settle()
        assertEquals(before.dropLast(1), homeApps())
    }

    @Test
    fun `an interrupted drag changes nothing`() {
        launch()
        val before = homeApps()
        holdAndDrag(find(R.id.homeApp1), 3f, end = android.view.MotionEvent.ACTION_CANCEL)
        assertEquals(before, homeApps())
        assertEquals(R.id.mainFragment, destination())
        assertTrue(find<ViewGroup>(R.id.homeAppsLayout).children.all { it.translationY == 0f && it.alpha == 1f })
    }

    @Test
    fun `quick icons are dragged the same way`() {
        launch()
        val before = iconNames()
        val apps = homeApps()
        val icons = find<ViewGroup>(R.id.quickIconsLayout)
        holdAndDrag(icons.getChildAt(4), -3f) { save("41-dragging-an-icon") }
        assertEquals(before.toMutableList().apply { add(1, removeAt(4)) }, iconNames())
        assertEquals("apps stay", apps, homeApps())
        holdAndDrag(icons.getChildAt(0), 0f)
        assertTrue(dialogTexts().contains(activity.getString(R.string.change_icon)))
    }

    /** What Android does when something about the phone changes, such as its font size or language. */
    private fun refreshResources() {
        val manager = ReflectionHelpers.callStaticMethod<Any>(Class.forName("android.app.ResourcesManager"), "getInstance")
        val config = android.content.res.Configuration(app.resources.configuration).apply { fontScale += 0.1f }
        ReflectionHelpers.callInstanceMethod<Any>(
            manager, "applyConfigurationToResourcesLocked",
            ClassParameter.from(android.content.res.Configuration::class.java, config),
            ClassParameter.from(Class.forName("android.content.res.CompatibilityInfo"), null),
        )
    }

    private fun textColor() = android.util.TypedValue().also { activity.theme.resolveAttribute(R.attr.primaryColor, it, true) }.data

    @Test
    fun `the dark theme stays when Android refreshes the app on a phone in light mode`() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+notnight")
        launch()
        assertEquals("dark to begin with", android.graphics.Color.WHITE, textColor())
        refreshResources()
        assertEquals(android.graphics.Color.WHITE, textColor())
        assertEquals(android.graphics.Color.BLACK, activity.getColor(R.color.home_background))
    }

    @Test
    fun `the light theme stays on a phone in dark mode`() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+night")
        prefs.appTheme = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO
        launch()
        refreshResources()
        assertEquals(android.graphics.Color.BLACK, textColor())
        assertEquals(0xFFFAFAFA.toInt(), activity.getColor(R.color.home_background))
    }

    @Test
    fun `the phone's theme is followed when that's the choice`() {
        prefs.appTheme = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        org.robolectric.RuntimeEnvironment.setQualifiers("+notnight")
        launch()
        assertEquals(android.graphics.Color.BLACK, textColor())
        controller.pause().stop().destroy()
        org.robolectric.RuntimeEnvironment.setQualifiers("+night")
        launch()
        refreshResources()
        assertEquals(android.graphics.Color.WHITE, textColor())
    }

    @Test
    fun `swiping goes to the widgets page and back`() {
        launch()
        swipe(100f, 600f)
        assertEquals(R.id.widgetsFragment, screen)
        assertTrue(find<View>(R.id.widgetsEmpty).isVisible)
        save("widgets-empty")
        swipe(100f, 600f)
        assertEquals("the page is the last one that way", R.id.widgetsFragment, screen)
        swipe(600f, 100f)
        assertEquals(R.id.mainFragment, screen)
    }

    @Test
    fun `with the widgets page off a swipe opens the chosen app`() {
        prefs.widgetsPage = false
        launch()
        swipe(100f, 600f)
        assertEquals(R.id.mainFragment, screen)
        assertEquals(Intent.ACTION_DIAL, shadowOf(app).nextStartedActivity?.action)
    }

    @Test
    fun `adding a widget asks for permission, then shows it`() {
        installWidget("Weather", 110, 110)
        installWidget("Agenda", 250, 180)
        shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).setAllowedToBindAppWidgets(false)
        launch()
        swipe(100f, 600f)
        find<View>(R.id.addWidget).performClick()
        settle()
        assertEquals(R.id.widgetPickerFragment, screen)
        save("widgets-add")
        tap(textView("Agenda widget"))
        val ask = shadowOf(activity).nextStartedActivityForResult
        assertEquals(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND, ask.intent.action)

        // Android's question covers the launcher, which mustn't lose its place
        controller.pause().stop()
        assertEquals(R.id.widgetsFragment, screen)
        // The simulated Android numbers widgets from 0, the real one from 1
        val id = 7
        prefs.pendingWidgetId = id
        val manager = android.appwidget.AppWidgetManager.getInstance(app)
        val agenda = manager.getInstalledProvidersForProfile(user).first { it.provider.packageName == packageOf("Agenda") }
        shadowOf(manager).addBoundWidget(id, agenda)
        controller.restart()
        shadowOf(activity).receiveResult(ask.intent, android.app.Activity.RESULT_OK, null)
        controller.resume()
        settle()
        assertEquals(listOf(HomeWidget(id, 180, false)), prefs.widgets)
        assertEquals(1, find<ViewGroup>(R.id.widgetsLayout).childCount)
        assertEquals(0, prefs.pendingWidgetId)
        controller.pause().stop()
        assertEquals("leaving afterwards goes home as usual", R.id.mainFragment, screen)
    }

    @Test
    fun `turning a widget down leaves nothing behind`() {
        installWidget("Weather", 110, 110)
        shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).setAllowedToBindAppWidgets(false)
        launch()
        activity.widgetSetup.add(android.appwidget.AppWidgetManager.getInstance(app).getInstalledProvidersForProfile(user).first())
        val ask = shadowOf(activity).nextStartedActivityForResult
        shadowOf(activity).receiveResult(ask.intent, android.app.Activity.RESULT_CANCELED, null)
        assertEquals(emptyList<Any>(), prefs.widgets)
        assertEquals(0, prefs.pendingWidgetId)
        assertFalse(activity.widgetSetup.isWaiting)
    }

    @Test
    fun `small widgets share a line`() {
        installWidget("Weather", 110, 110)
        launch()
        val info = android.appwidget.AppWidgetManager.getInstance(app).getInstalledProvidersForProfile(user).first()
        for (id in 1..3) {
            // The simulated Android never allows adding without asking
            activity.widgetSetup.add(info)
            val ask = shadowOf(activity).nextStartedActivityForResult
            prefs.pendingWidgetId = id
            shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).addBoundWidget(id, info)
            shadowOf(activity).receiveResult(ask.intent, android.app.Activity.RESULT_OK, null)
        }
        settle()
        assertEquals(R.id.widgetsFragment, screen)
        val lines = find<ViewGroup>(R.id.widgetsLayout)
        assertEquals(2, lines.childCount)
        val (left, right) = (lines.getChildAt(0) as ViewGroup).children.toList()
        assertEquals(left.width, right.width)
        assertEquals("a lone one keeps its size", left.width, (lines.getChildAt(1) as ViewGroup).getChildAt(0).width)
        save("widgets")

        val at = IntArray(2).also(right::getLocationOnScreen)
        assertTrue(find<app.olauncher.listener.PageGestureLayout>(R.id.widgetsPageRoot).onLongPress(at[0] + 20, at[1] + 20))
        settle()
        val menu = ShadowDialog.getLatestDialog().window!!.decorView
        save("widget-menu", menu)
        assertEquals(listOf("Weather widget", "Height", "Full width", "Move up", "Move down", "Remove"), texts(menu))
        textView("Remove", menu).performClick()
        settle()
        assertEquals(listOf(1, 3), prefs.widgets.map { it.id })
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
            if (uri.path == "/extendedproperties") {
                cursor.addRow(arrayOf<Any?>(6, "{\"uri\":\"https://meet.google.com/abc-defg-hij\"}"))
                return cursor
            }
            val now = System.currentTimeMillis()
            val minute = 60_000L
            val today = java.time.LocalDate.now().atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
            val day = Constants.ONE_DAY_IN_MILLIS
            cursor.addRow(arrayOf<Any?>(1, "Design review", now + 25 * minute, now + 55 * minute, 0, "Room 4, Level 2", "1", null, 1, null, null))
            cursor.addRow(arrayOf<Any?>(2, "Declined", now + 5 * minute, now + 55 * minute, 0, null, "1", 1, 2, null, null))
            cursor.addRow(arrayOf<Any?>(3, "Focused mode", today, today + day, 1, null, "2", null, 0, null, null))
            cursor.addRow(arrayOf<Any?>(4, "Call with a very long name that cannot possibly fit on one line", now + 90 * minute, now + 120 * minute, 0, "https://meet.google.com/x", "2", 1, 1, null, null))
            cursor.addRow(arrayOf<Any?>(5, "Christmas", today + day, today + 2 * day, 1, null, "2", 1, 0, null, null))
            cursor.addRow(arrayOf<Any?>(6, "Standup", now - 5 * minute, now + 10 * minute, 0, null, "3", 1, 1, null, null))
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    }
}
