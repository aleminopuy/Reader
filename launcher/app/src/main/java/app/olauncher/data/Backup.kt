package app.olauncher.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val APP = "Inkling"
private const val VERSION = 1

/** Settings as text for a file. Each value is stored with its type, as Android won't read back an Int as a Long. */
fun encodeBackup(settings: Map<String, Any>): String {
    val values = JSONObject()
    settings.toSortedMap().forEach { (key, value) ->
        val (type, stored) = when (value) {
            is String -> "text" to value
            is Boolean -> "yes/no" to value
            is Int -> "int" to value
            is Long -> "long" to value
            is Float -> "float" to value.toString()
            is Set<*> -> "list" to JSONArray(value.map { it.toString() }.sorted())
            else -> return@forEach
        }
        values.put(key, JSONObject().put("type", type).put("value", stored))
    }
    return JSONObject().put("app", APP).put("version", VERSION).put("settings", values).toString(2)
}

/** Null when [text] isn't one of our backups. */
fun decodeBackup(text: String): Map<String, Any>? = try {
    val file = JSONObject(text)
    if (file.getString("app") != APP || file.getInt("version") > VERSION) null
    else {
        val settings = file.getJSONObject("settings")
        settings.keys().asSequence().associateWith { key ->
            val item = settings.getJSONObject(key)
            when (item.getString("type")) {
                "text" -> item.getString("value")
                "yes/no" -> item.getBoolean("value")
                "int" -> item.getInt("value")
                "long" -> item.getLong("value")
                "float" -> item.getString("value").toFloat()
                "list" -> item.getJSONArray("value").let { list -> (0 until list.length()).map(list::getString).toSet() }
                else -> throw JSONException("Unknown type")
            }
        }
    }
} catch (_: JSONException) {
    null
} catch (_: NumberFormatException) {
    null
}
