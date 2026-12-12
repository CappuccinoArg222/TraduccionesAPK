package com.ejemplo.traductorpantalla

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// Kotlin puro (sin android.graphics) para poder probarlo con JUnit.

private fun ch(c: Int, shift: Int) = (c shr shift) and 0xFF
private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
private fun dist(a: Int, b: Int) = max(abs(ch(a, 16) - ch(b, 16)), max(abs(ch(a, 8) - ch(b, 8)), abs(ch(a, 0) - ch(b, 0))))

private fun median(colors: List<Int>): Int {
    fun m(shift: Int) = colors.map { ch(it, shift) }.sorted()[colors.size / 2]
    return rgb(m(16), m(8), m(0))
}

private fun lerp(a: Int, b: Int, t: Float): Int {
    fun l(shift: Int) = (ch(a, shift) + (ch(b, shift) - ch(a, shift)) * t).roundToInt()
    return rgb(l(16), l(8), l(0))
}

/**
 * Borra el texto de una región de la captura (píxeles ARGB, se modifican en el lugar)
 * rellenando cada trazo con los colores del fondo que lo rodea. Devuelve el color del texto.
 */
fun eraseText(px: IntArray, w: Int, h: Int): Int {
    val border = ArrayList<Int>(2 * (w + h))
    for (x in 0 until w) { border += px[x]; border += px[(h - 1) * w + x] }
    for (y in 0 until h) { border += px[y * w]; border += px[y * w + w - 1] }
    val bg = median(border)

    var r = 0L; var g = 0L; var b = 0L; var n = 0
    val mask = BooleanArray(px.size)
    for (i in px.indices) {
        val d = dist(px[i], bg)
        if (d > 60) mask[i] = true
        if (d > 120) { r += ch(px[i], 16); g += ch(px[i], 8); b += ch(px[i], 0); n++ }
    }
    val textColor = when {
        n > 0 -> rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
        ch(bg, 16) + ch(bg, 8) + ch(bg, 0) > 384 -> rgb(0, 0, 0)
        else -> rgb(255, 255, 255)
    }

    // Agrandar 1 px la máscara para llevarse los bordes suavizados de las letras.
    val grown = mask.copyOf()
    for (y in 0 until h) for (x in 0 until w) if (mask[y * w + x]) {
        for (yy in max(0, y - 1)..minOf(h - 1, y + 1)) for (xx in max(0, x - 1)..minOf(w - 1, x + 1)) grown[yy * w + xx] = true
    }

    // Rellenar cada tramo tapado de la fila degradando entre el píxel limpio de la izquierda y el de la derecha.
    for (y in 0 until h) {
        var x = 0
        while (x < w) {
            if (!grown[y * w + x]) { x++; continue }
            val start = x
            while (x < w && grown[y * w + x]) x++
            val left = if (start > 0) px[y * w + start - 1] else bg
            val right = if (x < w) px[y * w + x] else bg
            val len = x - start + 1
            for (i in start until x) px[y * w + i] = lerp(left, right, (i - start + 1).toFloat() / len)
        }
    }
    return textColor
}
