package dev.nudge.app

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/** What the bubble says. [reels] is null where they aren't counted. */
fun bubbleText(sitting: Long, today: Long, reels: Int?) = "${spent(sitting)} now · ${spent(today)} today" + if (reels == null) "" else "\n${count(reels, "reel")} today"

/** The time and the reels, on top of the app I'm in. Taps go through it to the app. Only for the main thread. */
class Bubble(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: TextView? = null

    /** Hides it when there's nothing to say. */
    fun show(text: String?) {
        if (text == null) { view?.let(windows::removeView); view = null; return }
        val v = view ?: make().also { windows.addView(it, place()); view = it }
        if (v.text.toString() != text) v.text = text
    }

    private fun make() = TextView(context).apply {
        val dp = resources.displayMetrics.density
        setTextColor(0xFFF3EAFB.toInt()); textSize = 13f; gravity = Gravity.CENTER; setPadding((12 * dp).toInt(), (6 * dp).toInt(), (12 * dp).toInt(), (6 * dp).toInt())
        background = GradientDrawable().apply { setColor(0xFF3B2A55.toInt()); cornerRadius = 16 * dp }
    }
    private fun place() = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; title = "Nudge bubble"
        alpha = context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch // any more solid, and Android blocks the taps
    }
}
