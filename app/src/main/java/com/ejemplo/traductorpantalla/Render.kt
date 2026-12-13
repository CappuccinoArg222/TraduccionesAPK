package com.ejemplo.traductorpantalla

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/** box = zona borrada (donde va el parche), area = espacio libre del globo para escribir. */
class Item(val box: Rect, val area: Rect, val patch: Bitmap, val text: String, val color: Int, val lineSize: Int)

/** Pega cada zona con el texto borrado y escribe encima la traducción, centrada como en un globo de cómic. */
fun drawItems(canvas: Canvas, items: List<Item>, font: Typeface, density: Float) {
    val minSize = 8 * density
    for (item in items) {
        canvas.drawBitmap(item.patch, item.box.left.toFloat(), item.box.top.toFloat(), null)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font; color = item.color }
        val area = item.area
        val width = area.width().coerceAtLeast(1)
        val words = item.text.split(' ')
        // Empezar del tamaño de las letras originales y achicar hasta que entre sin partir palabras.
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
            val fits = layout.height <= area.height() && words.all { paint.measureText(it) <= width }
            if (fits || size <= minSize) break
            size *= 0.92f
        }
        canvas.save()
        canvas.translate(area.exactCenterX() - width / 2f, area.exactCenterY() - layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
    }
}
