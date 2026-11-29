package com.haseen.guard.monitor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import com.haseen.guard.R

/**
 * Covers just the parts of the screen that show an image not to be looked at (غض البصر), so the app
 * can still be used: a feed scrolls on, the cover is cleared and the next picture is checked.
 * Touches pass straight through, so it never gets in the way.
 */
class GazeMasks(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private var view: MaskView? = null

    val isShowing get() = view?.rects?.isNotEmpty() == true

    /** Shows [rects] (screen pixels). [replace] drops covers that are no longer found. */
    fun show(rects: List<RectF>, replace: Boolean) {
        if (rects.isEmpty() && (replace || view == null)) return clear()
        val v = view ?: add(MaskView(service)) ?: return
        v.rects = if (replace) rects else merge(v.rects + rects)
        v.invalidate()
    }

    fun clear() {
        view?.let { runCatching { wm.removeViewImmediate(it) } }
        view = null
    }

    private fun add(v: MaskView): MaskView? {
        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return runCatching { wm.addView(v, params) }.map { view = v; v }.getOrNull()
    }

    private fun merge(rects: List<RectF>): List<RectF> {
        val out = rects.map { RectF(it) }.toMutableList()
        var changed = true
        while (changed) {
            changed = false
            loop@ for (i in out.indices) for (j in i + 1 until out.size) {
                if (RectF.intersects(out[i], out[j])) {
                    out[i].union(out[j]); out.removeAt(j); changed = true; break@loop
                }
            }
        }
        return out
    }

    private class MaskView(context: Context) : View(context) {
        var rects: List<RectF> = emptyList()
        private val loc = IntArray(2)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.gaze_mask) }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.gaze_text)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = 15 * context.resources.displayMetrics.scaledDensity
        }
        private val label = context.getString(R.string.gaze_label)
        private val radius = 14 * context.resources.displayMetrics.density

        override fun onDraw(canvas: Canvas) {
            getLocationOnScreen(loc)
            for (r in rects) {
                val local = RectF(r).apply { offset(-loc[0].toFloat(), -loc[1].toFloat()) }
                canvas.drawRoundRect(local, radius, radius, fill)
                if (local.height() > text.textSize * 2 && local.width() > text.textSize * 4) {
                    canvas.drawText(label, local.centerX(), local.centerY() + text.textSize / 3, text)
                }
            }
        }
    }
}
