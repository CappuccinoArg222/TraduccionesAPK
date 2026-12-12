package com.ejemplo.traductorpantalla

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import kotlin.math.max

/** Dibuja cada traducción encima del texto original, en la misma posición. */
class ResultView(context: Context, private val items: List<Pair<Rect, String>>) : View(context) {

    private val bg = Paint().apply { color = 0xF5FFFFFF.toInt() }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val minSize = 11 * resources.displayMetrics.scaledDensity
    private val loc = IntArray(2)

    init { contentDescription = items.joinToString("\n") { it.second } }

    override fun onDraw(canvas: Canvas) {
        // Las cajas vienen en coordenadas de pantalla; compensamos si la vista no empieza en (0,0).
        getLocationOnScreen(loc)
        canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
        for ((box, text) in items) {
            val width = max(box.width(), 1)
            var size = box.height().toFloat()
            var layout: StaticLayout
            // Achicar la letra hasta que entre en la caja (o llegue al mínimo legible).
            do {
                textPaint.textSize = max(size, minSize)
                layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width).build()
                size *= 0.9f
            } while (layout.height > box.height() && size > minSize)
            val bottom = box.top + max(box.height(), layout.height)
            canvas.drawRect(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), bottom.toFloat(), bg)
            canvas.save()
            canvas.translate(box.left.toFloat(), box.top.toFloat())
            layout.draw(canvas)
            canvas.restore()
        }
    }
}
