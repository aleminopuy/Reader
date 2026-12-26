package app.olauncher.helper

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.AppModel.SearchResult.Kind
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.calculate

private const val MAX_CONTACTS = 4

fun Context.hasContactsPermission() =
    checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

/** What a search in the app list finds besides apps. Reads the contacts, so not for the main thread. */
fun Context.searchBeyondApps(query: String, prefs: Prefs): List<AppModel.SearchResult> {
    val text = query.trim()
    if (text.isEmpty()) return emptyList()
    val sum = calculate(text)?.let { AppModel.SearchResult(Kind.SUM, "= $it", it) }
    val people = when {
        sum != null || !prefs.searchContacts || text.length < 2 -> emptyList()
        hasContactsPermission() -> findContacts(text)
        else -> listOf(AppModel.SearchResult(Kind.ASK_FOR_CONTACTS, getString(R.string.search_contacts_too), ""))
    }
    return listOfNotNull(sum) + people + AppModel.SearchResult(Kind.WEB, getString(R.string.search_web_for, text), text)
}

/** People with a phone number whose name or number matches. */
private fun Context.findContacts(text: String): List<AppModel.SearchResult> = try {
    contentResolver.query(
        Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(text)),
        arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME), null, null, null
    )?.use { cursor ->
        val found = LinkedHashMap<Long, AppModel.SearchResult>()
        while (cursor.moveToNext() && found.size < MAX_CONTACTS) {
            val id = cursor.getLong(0)
            // One row per number, so people with several come up more than once
            if (id !in found) found[id] = AppModel.SearchResult(
                Kind.CONTACT, cursor.getString(2).orEmpty(), Contacts.getLookupUri(id, cursor.getString(1)).toString()
            )
        }
        found.values.toList()
    }.orEmpty()
} catch (_: RuntimeException) {
    emptyList()
}

private data class PhoneNumber(val number: String, val type: String)

private fun Context.phoneNumbers(contact: Uri): List<PhoneNumber> = try {
    contentResolver.query(
        Phone.CONTENT_URI, arrayOf(Phone.NUMBER, Phone.TYPE, Phone.LABEL),
        "${Phone.CONTACT_ID} = ?", arrayOf(contact.lastPathSegment), "${Phone.IS_SUPER_PRIMARY} DESC, ${Phone.IS_PRIMARY} DESC"
    )?.use { cursor ->
        val numbers = mutableListOf<PhoneNumber>()
        while (cursor.moveToNext()) {
            val number = cursor.getString(0) ?: continue
            numbers += PhoneNumber(number, Phone.getTypeLabel(resources, cursor.getInt(1), cursor.getString(2).orEmpty()).toString())
        }
        // Messaging apps often add the same number again, written differently
        numbers.distinctBy { it.number.filter(Char::isDigit).takeLast(9) }
    }.orEmpty()
} catch (_: RuntimeException) {
    emptyList()
}

/** Ways to reach someone. Calling opens the dialer with the number filled in. */
fun Context.createContactDialog(contact: AppModel.SearchResult, onDone: () -> Unit): OlDialog {
    val uri = Uri.parse(contact.value)
    fun row(label: String, intent: Intent) = DialogRow(label) {
        startOrToast(intent)
        onDone()
        true
    }
    val numbers = phoneNumbers(uri)
    fun describe(action: Int, number: PhoneNumber) =
        if (numbers.size == 1) getString(action) else "${getString(action)} ${number.type}, ${number.number}"
    return createListDialog(
        contact.appLabel,
        numbers.map { row(describe(R.string.call, it), Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", it.number, null))) } +
                numbers.map { row(describe(R.string.send_text, it), Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", it.number, null))) } +
                row(getString(R.string.open_contact), Intent(Intent.ACTION_VIEW, uri))
    )
}

fun Context.copyText(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))
    showToast(getString(R.string.copied_text, text))
}

fun Context.searchWeb(text: String) = try {
    openSearch(text)
} catch (_: RuntimeException) {
    // No search app
    startOrToast(Intent(Intent.ACTION_VIEW, Uri.parse(Constants.URL_DUCK_SEARCH + Uri.encode(text))))
}

/** Opens another app's screen, or says so when nothing on the phone can. */
fun Context.startOrToast(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: RuntimeException) {
        showToast(R.string.unable_to_open_app)
    }
}
