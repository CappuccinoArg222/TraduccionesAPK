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

/**
 * Junta los bloques de texto que pertenecen al mismo globo: se superponen en horizontal y
 * están separados en vertical por menos de una línea. boxes = [left, top, right, bottom].
 * Devuelve grupos de índices, cada uno ordenado de arriba hacia abajo.
 */
fun groupBubbles(boxes: List<IntArray>, lineHeights: IntArray): List<List<Int>> {
    val parent = IntArray(boxes.size) { it }
    fun root(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; return r }
    for (i in boxes.indices) for (j in i + 1 until boxes.size) {
        val a = boxes[i]; val b = boxes[j]
        val overlapX = a[0] < b[2] && b[0] < a[2]
        val gapY = max(a[1], b[1]) - minOf(a[3], b[3])
        if (overlapX && gapY <= minOf(lineHeights[i], lineHeights[j])) parent[root(i)] = root(j)
    }
    return boxes.indices.groupBy { root(it) }.values.map { g -> g.sortedBy { boxes[it][1] } }
}

private val hyphenBreak = Regex("-\\s*\\n\\s*")
private val spaces = Regex("\\s+")
private val stretched = Regex("(\\p{L})\\1{2,}")
private val sentenceStart = Regex("(^|[.!?…]\\s+)(\\p{Ll})")
private val pronounI = Regex("\\bi\\b")

/**
 * Prepara el texto de un globo para el traductor: une las líneas, acorta letras estiradas
 * ("LOOOK" → "LOOK") y pasa las MAYÚSCULAS de cómic a minúsculas normales, que el traductor entiende mucho mejor.
 */
fun prepareForTranslation(text: String): String {
    var t = text.replace(hyphenBreak, "-").replace(spaces, " ").trim().replace(stretched, "$1$1")
    val letters = t.filter { it.isLetter() }
    if (letters.any { it.isUpperCase() } && letters.none { it.isLowerCase() }) {
        t = t.lowercase().replace(sentenceStart) { it.groupValues[1] + it.groupValues[2].uppercase() }.replace(pronounI, "I")
    }
    return t
}
