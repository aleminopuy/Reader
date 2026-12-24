package app.olauncher.helper

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser
import androidx.core.graphics.withTranslation
import app.olauncher.R
import app.olauncher.data.LibraryIcon
import app.olauncher.data.QuickIcon
import app.olauncher.data.parseIcons

object IconLibrary {
    private var icons: List<LibraryIcon>? = null

    /** Read once, the first time an icon from the library is needed. */
    fun all(context: Context): List<LibraryIcon> =
        icons ?: context.assets.open("icons.txt").bufferedReader().useLines { parseIcons(it) }.also { icons = it }

    fun drawable(context: Context, icon: LibraryIcon, sizeDp: Int = 22): Drawable =
        LineIconDrawable(icon.paths, sizeDp.dpToPx(), context.getColorFromAttr(R.attr.primaryColor))
}

/** The icon picked from the library, or else the one that belongs to the slot's type. */
fun QuickIcon.drawable(context: Context): Drawable? =
    (if (icon.isEmpty()) null else IconLibrary.all(context).find { it.name == icon })
        ?.let { IconLibrary.drawable(context, it) }
        ?: context.getDrawable(type.icon)

/** Draws [LibraryIcon.paths] the way a vector drawable would, which can't be made from data. */
private class LineIconDrawable(paths: List<String>, private val size: Int, color: Int) : Drawable() {
    private val path = Path().apply { paths.forEach { addPath(PathParser.createPathFromPathData(it)) } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size

    override fun draw(canvas: Canvas) = canvas.withTranslation(bounds.left.toFloat(), bounds.top.toFloat()) {
        scale(bounds.width() / 24f, bounds.height() / 24f)
        drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
