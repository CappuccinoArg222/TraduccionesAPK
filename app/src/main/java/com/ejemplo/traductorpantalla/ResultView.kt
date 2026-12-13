package com.ejemplo.traductorpantalla

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View

/** Pega la región con el texto borrado y escribe encima la traducción, centrada como en un globo de cómic. */
class ResultView(context: Context, private val items: List<Item>, private val font: Typeface) : View(context) {

    /** box = zona borrada (donde va el parche), area = espacio libre del globo para escribir. */
    class Item(val box: Rect, val area: Rect, val patch: Bitmap, val text: String, val color: Int, val lineSize: Int)

    private class Placed(val item: Item, val layout: StaticLayout, val x: Float, val y: Float)

    private val minSize = 8 * resources.displayMetrics.scaledDensity
    private val loc = IntArray(2)
    private val placed = items.map { fit(it) }

    init { contentDescription = items.joinToString("\n") { it.text } }

    private fun fit(item: Item): Placed {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font; color = item.color }
        val area = item.area
        val width = area.width().coerceAtLeast(1)
        val words = item.text.split(' ')
        // Empezar del tamaño de las letras originales y achicar hasta que entre.
        var size = item.lineSize * 0.85f
        var layout: StaticLayout
        while (true) {
            paint.textSize = size
            layout = StaticLayout.Builder.obtain(item.text, 0, item.text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setLineSpacing(0f, 0.9f)
                .setIncludePad(false)
                .build()
            // Que entre en el globo y que ninguna palabra quede partida.
            val fits = layout.height <= area.height() && words.all { paint.measureText(it) <= width }
            if (fits || size <= minSize) break
            size *= 0.92f
        }
        return Placed(item, layout, area.exactCenterX() - width / 2f, area.exactCenterY() - layout.height / 2f)
    }

    override fun onDraw(canvas: Canvas) {
        // Las cajas vienen en coordenadas de pantalla; compensamos si la vista no empieza en (0,0).
        getLocationOnScreen(loc)
        canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
        for (p in placed) {
            canvas.drawBitmap(p.item.patch, p.item.box.left.toFloat(), p.item.box.top.toFloat(), null)
            canvas.save()
            canvas.translate(p.x, p.y)
            p.layout.draw(canvas)
            canvas.restore()
        }
    }

    fun recycle() = items.forEach { it.patch.recycle() }
}
