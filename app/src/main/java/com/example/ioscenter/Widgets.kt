package com.example.ioscenter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.TextView

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

/** زر دائري (واي فاي، بلوتوث...) يتلوّن عند التفعيل. */
class Tile(ctx: Context, icon: String, private val onColor: Int, onTap: () -> Unit) : TextView(ctx) {
    private var active = false

    init {
        text = icon
        textSize = 24f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setOnClickListener { onTap() }
        paintBg()
    }

    fun setOn(v: Boolean) {
        active = v
        paintBg()
    }

    private fun paintBg() {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(if (active) onColor else Color.argb(70, 255, 255, 255))
        background = d
    }
}

/** شريط عمودي بأسلوب iOS (للسطوع والصوت). */
class IosSlider(ctx: Context, private val icon: String, private val onChanged: (Int) -> Unit) : View(ctx) {

    var value: Int = 50
        set(v) {
            field = v.coerceIn(0, 100)
            invalidate()
        }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 255, 255, 255) }
    private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = ctx.dpf(24f)
    }
    private val clip = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = context.dpf(28f)
        clip.reset()
        clip.addRoundRect(0f, 0f, w, h, r, r, Path.Direction.CW)
        c.save()
        c.clipPath(clip)
        c.drawRect(0f, 0f, w, h, bgPaint)
        c.drawRect(0f, h * (1f - value / 100f), w, h, fgPaint)
        c.restore()
        c.drawText(icon, w / 2f, h - context.dpf(18f), txtPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val v = ((1f - e.y / height) * 100f).toInt().coerceIn(0, 100)
                value = v
                onChanged(v)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}
