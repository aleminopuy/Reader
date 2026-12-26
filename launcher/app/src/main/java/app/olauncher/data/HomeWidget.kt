package app.olauncher.data

import org.json.JSONArray
import org.json.JSONObject

/** A widget on the widgets page. [id] is the one Android gave it; [height] is in dp. */
data class HomeWidget(val id: Int, val height: Int, val halfWidth: Boolean = false) {
    companion object {
        const val MIN_HEIGHT = 60
        const val MAX_HEIGHT = 700
        const val HEIGHT_STEP = 20
    }
}

/** Two half width widgets in a row share a line. */
fun List<HomeWidget>.toRows(): List<List<HomeWidget>> {
    val rows = mutableListOf<List<HomeWidget>>()
    for (widget in this) {
        val last = rows.lastOrNull()
        if (widget.halfWidth && last?.size == 1 && last[0].halfWidth) rows[rows.lastIndex] = last + widget
        else rows += listOf(widget)
    }
    return rows
}

/** Moves the widget by [offset] places, stopping at either end. */
fun List<HomeWidget>.moved(id: Int, offset: Int): List<HomeWidget> {
    val from = indexOfFirst { it.id == id }
    if (from < 0) return this
    return toMutableList().apply { add((from + offset).coerceIn(0, size - 1), removeAt(from)) }
}

fun encodeWidgets(widgets: List<HomeWidget>): String =
    JSONArray(widgets.map {
        JSONObject().put("id", it.id).put("height", it.height).put("half", it.halfWidth)
    }).toString()

fun decodeWidgets(json: String): List<HomeWidget> = try {
    val array = JSONArray(json)
    (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        HomeWidget(item.getInt("id"), item.getInt("height"), item.getBoolean("half"))
    }
} catch (_: Exception) {
    emptyList()
}
