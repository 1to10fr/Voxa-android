package com.voxa.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.max

/** Live level bars shown while recording, like the waveform in the Windows app. */
class WaveView(context: Context) : View(context) {

    private val levels = FloatArray(26)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#ff2e93")
        strokeCap = Paint.Cap.ROUND
    }

    fun push(level: Float) {
        System.arraycopy(levels, 1, levels, 0, levels.size - 1)
        levels[levels.size - 1] = level.coerceIn(0f, 1f)
        invalidate()
    }

    fun clear() {
        levels.fill(0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val n = levels.size
        val step = width.toFloat() / n
        val stroke = step * 0.5f
        paint.strokeWidth = stroke
        val cy = height / 2f
        for (i in 0 until n) {
            val h = max(stroke, levels[i] * height)
            val len = max(0f, h - stroke)
            val x = step * i + step / 2f
            canvas.drawLine(x, cy - len / 2f, x, cy + len / 2f, paint)
        }
    }
}
