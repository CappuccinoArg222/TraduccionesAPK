package com.ejemplo.personajes

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import java.io.File

/** Paso de pixel art: cuántos píxeles "grandes" de ancho tiene la isla. */
const val PIXEL_W = 180

/**
 * Convierte la imagen recortada del personaje en un sprite de pixel art: la achica a [height] píxeles,
 * reduce los colores y le pone un contorno oscuro, como un personaje de juego retro.
 */
fun pixelate(src: Bitmap, height: Int = 26): Bitmap {
    val w = (src.width * height / src.height.toFloat()).toInt().coerceAtLeast(4)
    val small = Bitmap.createScaledBitmap(src, w, height, true)
    val px = IntArray(w * height).also { small.getPixels(it, 0, w, 0, 0, w, height) }
    val out = posterize(px, w, height)
    return Bitmap.createBitmap(out, w + 2, height + 2, Bitmap.Config.ARGB_8888)
}

/** Píxeles ARGB → pixel art: colores reducidos, transparencia dura y contorno de 1 px (devuelve (w+2)×(h+2)). */
fun posterize(px: IntArray, w: Int, h: Int): IntArray {
    val W = w + 2; val H = h + 2
    val out = IntArray(W * H)
    val solid = BooleanArray(W * H)
    for (y in 0 until h) for (x in 0 until w) {
        val c = px[y * w + x]
        if ((c ushr 24) < 128) continue
        fun q(v: Int) = (v / 40 * 40 + 20).coerceAtMost(255) // pocos tonos por canal
        out[(y + 1) * W + x + 1] = (0xFF shl 24) or (q(c shr 16 and 0xFF) shl 16) or (q(c shr 8 and 0xFF) shl 8) or q(c and 0xFF)
        solid[(y + 1) * W + x + 1] = true
    }
    val outline = 0xFF1A1426.toInt()
    for (y in 0 until H) for (x in 0 until W) {
        if (solid[y * W + x]) continue
        val near = (x > 0 && solid[y * W + x - 1]) || (x < W - 1 && solid[y * W + x + 1]) || (y > 0 && solid[(y - 1) * W + x]) || (y < H - 1 && solid[(y + 1) * W + x])
        if (near) out[y * W + x] = outline
    }
    return out
}

/** Segundo cuadro de caminata: mueve las "piernas" (último cuarto) un píxel a cada lado. */
fun walkFrame(sprite: Bitmap): Bitmap {
    val w = sprite.width; val h = sprite.height
    val px = IntArray(w * h).also { sprite.getPixels(it, 0, w, 0, 0, w, h) }
    val out = px.copyOf()
    val legs = h * 3 / 4
    for (y in legs until h) for (x in 0 until w) {
        val left = x < w / 2
        val sx = if (left) x + 1 else x - 1
        out[y * w + x] = if (sx in 0 until w) px[y * w + sx] else 0
    }
    return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
}

/** Sprite pixelado del personaje, guardado para no recalcularlo cada vez. */
fun pixelSpriteOf(c: Character): Bitmap? {
    val cache = File(c.dir, "pixel.png")
    val src = c.imageFor("neutral") ?: return null
    if (cache.exists() && cache.lastModified() >= src.lastModified()) return android.graphics.BitmapFactory.decodeFile(cache.path)
    val bmp = decodeSampled(src, 400) ?: return null
    return pixelate(bmp).also { p -> cache.outputStream().use { p.compress(Bitmap.CompressFormat.PNG, 100, it) } }
}

/** Dibujitos de pixel art hechos con letras: cada letra es un color de la paleta. */
private val PALETTE = mapOf(
    'k' to 0xFF1A1426, 'w' to 0xFFF4EBDD, 'W' to 0xFFD8C7AE, 'r' to 0xFFD9534F, 'R' to 0xFF9E2B2B, 'b' to 0xFF7EC8E3, 'B' to 0xFF3A7CA5,
    'd' to 0xFF8B5A2B, 'D' to 0xFF5C3A1A, 'g' to 0xFF5DBB63, 'G' to 0xFF2E7D32, 'y' to 0xFFF7D046, 'o' to 0xFFF28C28, 'p' to 0xFFF48FB1,
    's' to 0xFFBDBDBD, 'S' to 0xFF757575, 'v' to 0xFF9C6ADE, 'c' to 0xFFE6F4FF,
).mapValues { it.value.toInt() }

fun pixelArt(rows: List<String>, swap: Map<Char, Int> = emptyMap()): Bitmap {
    val w = rows.maxOf { it.length }; val h = rows.size
    val px = IntArray(w * h)
    rows.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> (swap[ch] ?: PALETTE[ch])?.let { px[y * w + x] = it } } }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}

val HOUSE = listOf(
    "....kkkkkk....",
    "...krrrrrrk...",
    "..krrrrrrrrk..",
    ".krrrrrrrrrrk.",
    "kRRRRRRRRRRRRk",
    ".kwwwwwwwwwwk.",
    ".kwbbwwwwbbwk.",
    ".kwbbwwwwbbwk.",
    ".kwwwwddwwwwk.",
    ".kwwwwddwwwwk.",
    ".kWWWWddWWWWk.",
    "..kkkkkkkkkk..",
)
val BAR = listOf(
    "kkkkkkkkkkkkkk",
    "kpwpwpwpwpwpwk",
    "kpwpwpwpwpwpwk",
    ".kkkkkkkkkkkk.",
    ".kddddddddddk.",
    ".kdbbdyydbbdk.",
    ".kdbbdyydbbdk.",
    ".kddddddddddk.",
    ".kDDDDddDDDDk.",
    ".kDDDDddDDDDk.",
    "..kkkkkkkkkk..",
)
val CAFE = listOf(
    "kkkkkkkkkkkkkk",
    "kgwgwgwgwgwgwk",
    "kgwgwgwgwgwgwk",
    ".kkkkkkkkkkkk.",
    ".kwwwwwwwwwwk.",
    ".kwbbbwwbbbwk.",
    ".kwbbbwwbbbwk.",
    ".kwwwwddwwwwk.",
    ".kWWWWddWWWWk.",
    "..kkkkkkkkkk..",
)
val FOUNTAIN = listOf(
    ".....kk.....",
    "....kbbk....",
    ".....kk.....",
    "...kkbbkk...",
    "..kbbbbbbk..",
    ".kssbbbbssk.",
    "kSssssssssSk",
    ".kSSSSSSSSk.",
    "..kkkkkkkk..",
)
val DOCK = listOf(
    "kkkkkkkkkkkk",
    "kddddddddddk",
    "kDDDDDDDDDDk",
    "kddddddddddk",
    "kDDDDDDDDDDk",
    ".kk......kk.",
    ".kD......Dk.",
)
val FLAG = listOf(
    "kkkkkkk.",
    "kwkwkwk.",
    "kkwkwkk.",
    "kwkwkwk.",
    "kkkkkkk.",
    "kd......",
    "kd......",
    "kd......",
    "kd......",
    "kk......",
)
val TREE = listOf(
    "...kkkk...",
    ".kkggggkk.",
    "kggGggGggk",
    "kgGggggGgk",
    "kggggGgggk",
    ".kkGggGkk.",
    "...kddk...",
    "...kddk...",
    "..kkkkkk..",
)
val FLOWER = listOf(".pkp.", "pkykp", ".pkp.", "..g..", ".gg..")
val BUILDING = listOf(
    "..kkkkkkkk..",
    ".kvvvvvvvvk.",
    "kvvvvvvvvvvk",
    "kkkkkkkkkkkk",
    ".kcccccccck.",
    ".kcbbccbbck.",
    ".kcbbccbbck.",
    ".kccddddcck.",
    ".kccddddcck.",
    "..kkkkkkkk..",
)

/** Dibujo para cada lugar de la isla. */
fun spriteFor(place: Place): Bitmap = when {
    place.key.startsWith("casa:") -> pixelArt(HOUSE, mapOf('r' to roofColor(place.key), 'R' to darker(roofColor(place.key))))
    place.key == "bar" -> pixelArt(BAR)
    place.key == "cafe" -> pixelArt(CAFE)
    place.key == "plaza" -> pixelArt(FOUNTAIN)
    place.key == "muelle" -> pixelArt(DOCK)
    place.key == "pista" -> pixelArt(FLAG)
    else -> pixelArt(BUILDING, mapOf('v' to roofColor(place.key)))
}

private fun roofColor(key: String) = listOf(0xFFD9534F, 0xFF5B8DEF, 0xFF9C6ADE, 0xFF2EAD6B, 0xFFF28C28, 0xFFE05AA0)[(key.hashCode() and 0x7fffffff) % 6].toInt()
private fun darker(c: Int) = (0xFF shl 24) or ((c shr 16 and 0xFF) * 2 / 3 shl 16) or ((c shr 8 and 0xFF) * 2 / 3 shl 8) or ((c and 0xFF) * 2 / 3)

/**
 * Terreno de la isla en pixel art (agua, espuma, arena y pasto con textura), a baja resolución
 * para dibujarlo agrandado sin suavizar.
 */
fun islandGround(w: Int, h: Int, palette: String): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val (grass1, grass2) = when (palette) { "otoño" -> 0xFFD9A35F to 0xFFC98F4A; "nieve" -> 0xFFEAF3FB to 0xFFD6E6F3; else -> 0xFF6CC060 to 0xFF5DAE53 }
    val (sand1, sand2) = when (palette) { "otoño" -> 0xFFE8C9A0 to 0xFFDDB98C; "nieve" -> 0xFFCFDDEB to 0xFFC0D0E0; else -> 0xFFF3DFA2 to 0xFFE8D08C }
    val cx = w / 2f; val cy = h * 0.5f
    val rx = w * 0.46f; val ry = h * 0.34f
    for (y in 0 until h) for (x in 0 until w) {
        val d = ((x - cx) / rx).let { it * it } + ((y - cy) / ry).let { it * it }
        val checker = (x + y) % 2 == 0
        bmp.setPixel(x, y, when {
            d < 0.78f -> if (checker && (x * 7 + y * 13) % 5 == 0) grass2.toInt() else grass1.toInt()
            d < 1f -> if (checker && (x * 3 + y * 5) % 4 == 0) sand2.toInt() else sand1.toInt()
            d < 1.06f -> 0xFFFFFFFF.toInt() // espuma
            else -> 0 // agua: se dibuja aparte, animada
        })
    }
    return bmp
}

/** Píxel grande a pantalla: sin suavizado, para que se vea retro. */
val pixelPaint by lazy { Paint().apply { isFilterBitmap = false; isAntiAlias = false } }

fun Canvas.drawPixelBitmap(b: Bitmap, left: Float, top: Float, scale: Float, flip: Boolean = false, paint: Paint = pixelPaint) {
    save()
    translate(left, top)
    if (flip) { translate(b.width * scale, 0f); scale(-scale, scale) } else scale(scale, scale)
    drawBitmap(b, 0f, 0f, paint)
    restore()
}
