package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = android.app.Application::class)
class AppFolderTest {
    private val audio = AppFolder("1", "Audio", listOf("music|0", "podcasts|0"))
    private val work = AppFolder("2", "Work", listOf("mail|0"))
    private val folders = listOf(audio, work)

    @Test
    fun `moving an app takes it out of its old folder`() {
        val moved = folders.withAppIn("music|0", "2")
        assertEquals(listOf("podcasts|0"), moved[0].apps)
        assertEquals(listOf("mail|0", "music|0"), moved[1].apps)
    }

    @Test
    fun `a folder goes away with its last app`() =
        assertEquals(listOf(audio), folders.withAppIn("mail|0", null))

    @Test
    fun `adding an app twice changes nothing`() =
        assertEquals(folders, folders.withAppIn("mail|0", "2"))

    @Test
    fun `the same package in another profile is a different app`() =
        assertNull(folders.folderOf(appFolderKey("mail", "10")))

    @Test
    fun `folders survive being saved`() {
        val odd = listOf(AppFolder("3", "Kids' \"stuff\" 🎈", listOf("a|b")))
        assertEquals(odd, decodeFolders(encodeFolders(odd)))
        assertEquals(emptyList<AppFolder>(), decodeFolders("not json"))
    }

    @Test
    fun `quick icons survive being saved and fall back to the slot default`() {
        val icon = QuickIcon(QuickIconType.STAR, "Labora", "app.labora", "Main", "UserHandle{0}")
        assertEquals(icon, QuickIcon.decode(icon.encode(), 1))
        assertEquals(QuickIconType.CAMERA, QuickIcon.decode("""{"type":"GONE"}""", 3).type)
    }
}
