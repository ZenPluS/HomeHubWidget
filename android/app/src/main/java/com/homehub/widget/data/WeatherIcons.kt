package com.homehub.widget.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import android.util.LruCache
import com.caverock.androidsvg.SVG

/** Renders the Google weather SVG icons (bundled in assets/wx) to bitmaps for the widget. */
object WeatherIcons {
    private const val TAG = "HomeHubIcons"
    private val svgs = HashMap<String, SVG?>()
    private val bitmaps = LruCache<String, Bitmap>(48)

    @Synchronized
    private fun svg(context: Context, name: String): SVG? = svgs.getOrPut(name) {
        try {
            context.assets.open("wx/$name.svg").use { SVG.getFromInputStream(it) }.apply {
                if (documentViewBox == null) {
                    setDocumentViewBox(0f, 0f, documentWidth, documentHeight)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Missing icon $name", e)
            null
        }
    }

    /** Same bitmap instance for the same icon/size, so RemoteViews can de-duplicate it. */
    @Synchronized
    fun bitmap(context: Context, code: Int, isDay: Boolean, dark: Boolean, sizePx: Int): Bitmap? {
        val name = Wmo.iconName(code, isDay) + if (dark) "_dark" else ""
        val key = "$name@$sizePx"
        bitmaps.get(key)?.let { return it }
        val svg = svg(context, name) ?: return null
        return try {
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            svg.documentWidth = sizePx.toFloat()
            svg.documentHeight = sizePx.toFloat()
            svg.renderToCanvas(Canvas(bmp))
            bitmaps.put(key, bmp)
            bmp
        } catch (e: Exception) {
            Log.w(TAG, "Render failed for $name", e)
            null
        }
    }
}
