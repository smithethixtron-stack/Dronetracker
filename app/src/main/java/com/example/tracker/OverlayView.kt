package com.example.tracker

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

class OverlayView @JvmOverloads constructor(
    ctx: Context, attrs: AttributeSet? = null
) : View(ctx, attrs) {

    var box: RectF? = null

    private val accent = Color.parseColor("#00E5A0")
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent; style = Paint.Style.STROKE; strokeWidth = 5f
    }
    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 255, 255, 255); strokeWidth = 2f
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawLine(w / 2, 0f, w / 2, h, crossPaint)
        c.drawLine(0f, h / 2, w, h / 2, crossPaint)

        box?.let { b ->
            val r = RectF(b.left * w, b.top * h, b.right * w, b.bottom * h)
            val len = 28f
            val x1 = r.left; val y1 = r.top; val x2 = r.right; val y2 = r.bottom
            c.drawLine(x1, y1, x1 + len, y1, boxPaint); c.drawLine(x1, y1, x1, y1 + len, boxPaint)
            c.drawLine(x2, y1, x2 - len, y1, boxPaint); c.drawLine(x2, y1, x2, y1 + len, boxPaint)
            c.drawLine(x1, y2, x1 + len, y2, boxPaint); c.drawLine(x1, y2, x1, y2 - len, boxPaint)
            c.drawLine(x2, y2, x2 - len, y2, boxPaint); c.drawLine(x2, y2, x2, y2 - len, boxPaint)
            c.drawCircle(r.centerX(), r.centerY(), 6f, boxPaint)
        }
    }
}