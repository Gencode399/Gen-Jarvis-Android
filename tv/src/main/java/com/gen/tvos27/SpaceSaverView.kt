package com.gen.tvos27

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random

class SpaceSaverView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private val stars = List(150) { Random(it * 31L + 27).nextFloat() to Random(it * 97L + 11).nextFloat() }
    private val tick = object : Runnable { override fun run() { invalidate(); handler.postDelayed(this, 1000) } }

    init { isFocusable = true; isFocusableInTouchMode = true; handler.post(tick) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val night = hour >= 22 || hour < 6
        val top = if (night) Color.rgb(3, 6, 14) else Color.rgb(11, 20, 37)
        val bottom = if (night) Color.rgb(13, 18, 31) else Color.rgb(47, 49, 60)
        paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        stars.forEachIndexed { index, star ->
            val alpha = 85 + (index % 8) * 18
            paint.color = Color.argb(alpha.coerceAtMost(220), 227, 204, 153)
            val radius = if (index % 12 == 0) 2f else 1f
            canvas.drawCircle(star.first * width, star.second * height * .68f, radius, paint)
        }
        paint.color = Color.argb(if (night) 180 else 125, 8, 10, 17)
        val mountain = Path().apply {
            moveTo(0f, height * .74f); lineTo(width * .12f, height * .63f); lineTo(width * .25f, height * .71f)
            lineTo(width * .43f, height * .56f); lineTo(width * .62f, height * .70f); lineTo(width * .81f, height * .59f)
            lineTo(width.toFloat(), height * .68f); lineTo(width.toFloat(), height.toFloat()); lineTo(0f, height.toFloat()); close()
        }
        canvas.drawPath(mountain, paint)
        paint.color = Color.argb(225, 231, 195, 117)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = (height * .075f).coerceAtMost(68f)
        paint.typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL)
        canvas.drawText(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()), width / 2f, height * .48f, paint)
        paint.color = Color.argb(155, 230, 224, 209)
        paint.textSize = 18f
        paint.typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        canvas.drawText(SimpleDateFormat("EEEE · d MMMM", Locale.getDefault()).format(Date()), width / 2f, height * .48f + 34f, paint)
        paint.color = Color.argb(140, 220, 184, 101)
        paint.textSize = 11f
        canvas.drawText("GEN TV OS 27", width / 2f, height * .88f, paint)
    }

    override fun onDetachedFromWindow() { handler.removeCallbacks(tick); super.onDetachedFromWindow() }
}
