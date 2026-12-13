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
    val bg = borderColor(px, w, h)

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
 * Junta los bloques de texto que pertenecen al mismo globo: se tocan en un eje y están
 * separados en el otro por menos de una línea (sirve para texto horizontal y para columnas
 * verticales en japonés). boxes = [left, top, right, bottom]. Devuelve grupos de índices.
 */
fun groupBubbles(boxes: List<IntArray>, thickness: IntArray): List<List<Int>> {
    val parent = IntArray(boxes.size) { it }
    fun root(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; return r }
    for (i in boxes.indices) for (j in i + 1 until boxes.size) {
        val a = boxes[i]; val b = boxes[j]
        val gapX = max(a[0], b[0]) - minOf(a[2], b[2]) // negativo = se superponen
        val gapY = max(a[1], b[1]) - minOf(a[3], b[3])
        val line = minOf(thickness[i], thickness[j])
        if ((gapX < 0 && gapY <= line) || (gapY < 0 && gapX <= line)) parent[root(i)] = root(j)
    }
    return boxes.indices.groupBy { root(it) }.values.toList()
}

/**
 * Busca hasta dónde llega el globo alrededor del texto: avanza desde la caja del texto mientras
 * el color sea el del fondo del globo y se frena en el borde. Así el español horizontal puede usar
 * todo el ancho del globo aunque el japonés original fuera una columna angosta.
 * px = captura completa (w × h). Devuelve [left, top, right, bottom].
 */
fun bubbleArea(px: IntArray, w: Int, h: Int, box: IntArray, bg: Int): IntArray {
    val (l, t, r, b) = box.toList()
    fun clear(x: Int, y: Int) = x in 0 until w && y in 0 until h && dist(px[y * w + x], bg) <= 60
    val growX = max(r - l, b - t)
    val growY = (b - t) / 4
    // El globo es ovalado: medir en tres filas/columnas y quedarse con lo más angosto.
    val rows = listOf(t + (b - t) / 5, (t + b) / 2, b - (b - t) / 5)
    val cols = listOf(l + (r - l) / 5, (l + r) / 2, r - (r - l) / 5)
    val left = rows.maxOf { y -> var x = l; while (l - x < growX && clear(x - 1, y)) x--; x }
    val right = rows.minOf { y -> var x = r; while (x - r < growX && clear(x + 1, y)) x++; x }
    val top = cols.maxOf { x -> var y = t; while (t - y < growY && clear(x, y - 1)) y--; y }
    val bottom = cols.minOf { x -> var y = b; while (y - b < growY && clear(x, y + 1)) y++; y }
    val pad = 4 // no pegar el texto al borde del globo
    return intArrayOf(minOf(l, left + pad), minOf(t, top + pad), max(r, right - pad), max(b, bottom - pad))
}

/** Color de fondo alrededor de una zona: la mediana del borde. */
fun borderColor(px: IntArray, w: Int, h: Int): Int {
    val border = ArrayList<Int>(2 * (w + h))
    for (x in 0 until w) { border += px[x]; border += px[(h - 1) * w + x] }
    for (y in 0 until h) { border += px[y * w]; border += px[y * w + w - 1] }
    return median(border)
}

private val hyphenBreak = Regex("-\\s*\\n\\s*")
private val spaces = Regex("\\s+")
private val stretched = Regex("(\\p{L})\\1{2,}")
private val sentenceStart = Regex("(^|[.!?…]\\s+)(\\p{Ll})")
private val pronounI = Regex("\\bi\\b")
private const val CJK = "\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー…・、。！？"
private val cjkBreak = Regex("(?<=[$CJK])\\s+(?=[$CJK])")

/**
 * Prepara el texto de un globo para el traductor: une las líneas, acorta letras estiradas
 * ("LOOOK" → "LOOK") y pasa las MAYÚSCULAS de cómic a minúsculas normales, que el traductor entiende mucho mejor.
 */
fun prepareForTranslation(text: String): String {
    // En japonés las líneas se unen sin espacio.
    var t = text.replace(cjkBreak, "").replace(hyphenBreak, "-").replace(spaces, " ").trim().replace(stretched, "$1$1")
    val letters = t.filter { it.isLetter() }
    if (letters.any { it.isUpperCase() } && letters.none { it.isLowerCase() }) {
        t = t.lowercase().replace(sentenceStart) { it.groupValues[1] + it.groupValues[2].uppercase() }.replace(pronounI, "I")
    }
    return t
}

/** Dos muestras de pantalla son "distintas" si más del 1,5 % de los puntos cambió de brillo de verdad. */
fun screenChanged(a: IntArray, b: IntArray): Boolean {
    var changed = 0
    for (i in a.indices) if (abs(a[i] - b[i]) > 24) changed++
    return changed * 1000 > a.size * 15
}
