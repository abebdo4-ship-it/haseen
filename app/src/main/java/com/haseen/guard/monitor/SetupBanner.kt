package com.haseen.guard.monitor

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.haseen.guard.R
import com.haseen.guard.adb.FortressSetup

/**
 * A small banner at the top of the screen while fortress mode is being set up without a computer. It shows
 * what is happening and, if the pairing code can't be read off the screen, takes it typed in, so the
 * pairing dialog never has to be left (leaving it cancels the code).
 */
class SetupBanner(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private lateinit var message: TextView
    private lateinit var input: EditText
    private lateinit var params: WindowManager.LayoutParams

    val isShowing get() = root != null

    fun show(status: FortressSetup.Status) {
        if (root == null) create()
        message.text = buildString {
            append(status.message)
            status.items.forEach { append("\n• ").append(it) }
            if (status.detail.isNotBlank() && status.phase != FortressSetup.Phase.DONE) append("\n").append(status.detail.take(300))
        }
        val waiting = status.phase == FortressSetup.Phase.WAITING_FOR_CODE
        input.visibility = if (waiting) View.VISIBLE else View.GONE
        root?.findViewWithTag<View>(PAIR)?.visibility = if (waiting) View.VISIBLE else View.GONE
    }

    fun hide() {
        root?.let { runCatching { wm.removeViewImmediate(it) } }
        root = null
    }

    private fun create() {
        val d = service.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val gold = service.getColor(R.color.banner_accent)
        message = TextView(service).apply {
            setTextColor(service.getColor(R.color.banner_text))
            textSize = 14f
            textDirection = View.TEXT_DIRECTION_RTL
            setLineSpacing(0f, 1.2f)
        }
        input = EditText(service).apply {
            hint = "أو اكتب رمز الإقران هنا"
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(service.getColor(R.color.banner_text))
            setHintTextColor(service.getColor(R.color.banner_muted))
            textDirection = View.TEXT_DIRECTION_LTR
            // The banner only takes the keyboard while the code is being typed, so Back keeps working in Settings.
            setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_DOWN) focusable(true); false }
            setOnEditorActionListener { _, _, _ -> submit(); true }
        }
        fun button(label: String, tag: String?, onClick: () -> Unit) = Button(service).apply {
            text = label
            this.tag = tag
            isAllCaps = false
            setTextColor(service.getColor(R.color.banner_on_accent))
            background = GradientDrawable().apply { cornerRadius = px(18).toFloat(); setColor(gold) }
            setOnClickListener { onClick() }
        }
        val buttons = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(button("إقران", PAIR) { submit() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = px(8) })
            addView(button("إغلاق", null) { FortressSetup.stop(); hide() }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val title = TextView(service).apply {
            text = "حَصين: تفعيل وضع الحصن"
            setTextColor(gold)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        val box = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(px(16), px(12), px(16), px(12))
            background = GradientDrawable().apply { cornerRadius = px(18).toFloat(); setColor(service.getColor(R.color.banner_bg)) }
            addView(title)
            addView(message, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(4) })
            addView(input, LinearLayout.LayoutParams(-1, -2))
            addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(6) })
        }
        params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            x = 0
            y = px(36)
            horizontalMargin = 0.03f
        }
        runCatching { wm.addView(box, params) }.onSuccess { root = box }
    }

    private fun focusable(on: Boolean) {
        val r = root ?: return
        params.flags = if (on) params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        runCatching { wm.updateViewLayout(r, params) }
    }

    private fun submit() {
        val code = input.text?.toString().orEmpty()
        focusable(false)
        input.setText("")
        FortressSetup.pairWithTypedCode(service, code)
    }

    private companion object {
        const val PAIR = "pair"
    }
}
