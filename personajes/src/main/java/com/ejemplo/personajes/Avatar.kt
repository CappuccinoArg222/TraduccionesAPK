package com.ejemplo.personajes

import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.sin
import kotlin.random.Random

/** Una imagen del personaje lista para dibujar; [cut] = sin fondo (se puede animar por partes). */
class Sprite(val image: ImageBitmap, val cut: Boolean)

fun loadSprite(f: File?, max: Int): Sprite? = f?.let { decodeSampled(it, max)?.asImageBitmap()?.let { img -> Sprite(img, it.name.endsWith(CUT)) } }

/** Pose del muñeco en un momento: movimientos del cuerpo y de la cabeza por separado. */
class Pose(
    val x: Float = 0f, val y: Float = 0f, val rot: Float = 0f, val scaleX: Float = 1f, val scaleY: Float = 1f,
    val headRot: Float = 0f, val headY: Float = 0f, val flip: Boolean = false, val tint: Color = Color.Transparent,
)

/**
 * Dibuja al personaje como un títere con un esqueleto simple: el cuerpo y la cabeza (parte de arriba)
 * se mueven por separado, la cabeza gira sobre el cuello. [bottom] = punto entre los pies.
 */
fun DrawScope.drawPuppet(s: Sprite, bottom: Offset, height: Float, p: Pose) {
    val iw = s.image.width; val ih = s.image.height
    val k = height / ih
    val w = iw * k
    val left = bottom.x - w / 2
    val top = bottom.y - height
    val filter = if (p.tint.alpha > 0.01f) ColorFilter.tint(p.tint, BlendMode.SrcAtop) else null
    // Sombra en el piso.
    drawOval(Color.Black.copy(alpha = 0.28f), Offset(bottom.x - w * 0.32f, bottom.y - height * 0.025f), Size(w * 0.64f, height * 0.05f))
    withTransform({
        translate(p.x, p.y)
        rotate(p.rot, bottom)
        scale(if (p.flip) -p.scaleX else p.scaleX, p.scaleY, bottom)
    }) {
        if (!s.cut) {
            drawImage(s.image, IntOffset.Zero, IntSize(iw, ih), IntOffset(left.toInt(), top.toInt()), IntSize(w.toInt(), height.toInt()), colorFilter = filter)
        } else {
        val split = (ih * 0.33f).toInt() // la cabeza suele estar en el tercio de arriba
        val overlap = (ih * 0.03f).toInt()
        val splitY = top + split * k
        drawImage(s.image, IntOffset(0, split - overlap), IntSize(iw, ih - split + overlap),
            IntOffset(left.toInt(), (splitY - overlap * k).toInt()), IntSize(w.toInt(), ((ih - split + overlap) * k).toInt()), colorFilter = filter)
        translate(0f, p.headY) {
            rotate(p.headRot, Offset(bottom.x, splitY)) {
                drawImage(s.image, IntOffset.Zero, IntSize(iw, split), IntOffset(left.toInt(), top.toInt()), IntSize(w.toInt(), (split * k).toInt()), colorFilter = filter)
            }
        }
        }
    }
}

private class Particle(val text: String, var x: Float, var y: Float, val vx: Float, val vy: Float, val size: Float, val life: Float, val gravity: Float) {
    var age = 0f
}

private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

/** Qué partículas salen con cada emoción (en fracciones del tamaño del avatar, desde la cabeza). */
private fun spawn(emotion: String, out: MutableList<Particle>) {
    val r = Random
    fun add(t: String, n: Int, vy: Float, spread: Float = 0.25f, size: Float = 0.07f, life: Float = 1.6f, g: Float = 0f, y0: Float = 0.2f) =
        repeat(n) { out += Particle(t, 0.5f + r.nextFloat() * spread * 2 - spread, y0 + r.nextFloat() * 0.08f, (r.nextFloat() - 0.5f) * 0.12f, vy * (0.7f + r.nextFloat() * 0.6f), size * (0.8f + r.nextFloat() * 0.5f), life, g) }
    when (emotion) {
        "feliz" -> { add("✨", 7, -0.18f); add("🎵", 2, -0.12f) }
        "riendo" -> { add("✨", 4, -0.2f); add("💫", 3, -0.15f) }
        "sonrojado" -> add("💗", 9, -0.16f, size = 0.06f, life = 2f)
        "enojado" -> { add("💢", 3, -0.05f, spread = 0.18f, size = 0.09f, life = 1.2f, y0 = 0.12f); add("💨", 2, -0.02f, size = 0.07f) }
        "triste" -> { add("💧", 6, 0.05f, spread = 0.12f, size = 0.05f, life = 1.5f, g = 0.5f, y0 = 0.25f); add("☁️", 1, -0.01f, spread = 0.05f, size = 0.12f, life = 2.2f, y0 = 0.05f) }
        "sorprendido" -> add("❗", 1, -0.06f, spread = 0.02f, size = 0.14f, life = 1.2f, y0 = 0.02f)
        "pensativo" -> { add("💭", 1, -0.04f, spread = 0.05f, size = 0.12f, life = 2.2f, y0 = 0.05f); add("❔", 2, -0.08f, spread = 0.1f) }
        "asustado" -> add("💦", 4, -0.04f, spread = 0.2f, size = 0.06f, life = 1.3f, g = 0.3f)
        "saluda" -> { add("👋", 1, -0.03f, spread = 0.02f, size = 0.12f, life = 1.4f, y0 = 0.3f); add("✨", 4, -0.12f) }
    }
}

fun DrawScope.drawParticleText(text: String, x: Float, y: Float, sizePx: Float, alpha: Float) {
    emojiPaint.textSize = sizePx
    emojiPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
    drawContext.canvas.nativeCanvas.drawText(text, x, y, emojiPaint)
}

/**
 * Avatar cinematográfico: aura de color según la emoción, entrada con zoom, respiración, títere con
 * cabeza móvil, partículas (corazones, brillos, lágrimas…) y sonido en cada gesto.
 * [tick] cambia en cada respuesta, para repetir la animación aunque la emoción sea la misma.
 */
@Composable
fun Avatar(c: Character, emotion: String, tick: Int, modifier: Modifier = Modifier) {
    val file = c.imageFor(emotion)
    val sprite by produceState<Sprite?>(null, file?.path) { value = withContext(Dispatchers.IO) { loadSprite(file, 1024) } }
    val x = remember { Animatable(0f) }
    val y = remember { Animatable(0f) }
    val rot = remember { Animatable(0f) }
    val sx = remember { Animatable(1f) }
    val sy = remember { Animatable(1f) }
    val head = remember { Animatable(0f) }
    val headY = remember { Animatable(0f) }
    val tint = remember { Animatable(0f) }
    val intro = remember { Animatable(0f) }
    val particles = remember { mutableListOf<Particle>() }
    var frame by remember { mutableLongStateOf(0L) }
    val px = 1f // las distancias se escalan con el alto del avatar en el dibujo

    LaunchedEffect(Unit) { intro.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow)) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else (now - last) / 1e9f
            last = now
            particles.forEach { it.age += dt; it.x += it.vx * dt; it.y += it.vy * dt + it.gravity * it.age * dt }
            particles.removeAll { it.age > it.life }
            frame = now
        }
    }
    LaunchedEffect(emotion, tick) {
        if (tick > 0) Sound.play(Sound.forEmotion(emotion))
        spawn(emotion, particles)
        launch { tint.animateTo(if (emotion in listOf("enojado", "sonrojado", "triste")) 0.2f else 0f, tween(400)) }
        // Volver a la postura normal y después actuar la emoción.
        listOf(x, y, rot, head, headY).map { launch { it.animateTo(0f, tween(160)) } }.forEach { it.join() }
        listOf(sx, sy).map { launch { it.animateTo(1f, tween(160)) } }.forEach { it.join() }
        val bounce = spring<Float>(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium)
        when (emotion) {
            "saluda" -> { launch { repeat(3) { head.animateTo(8f, tween(170)); head.animateTo(-6f, tween(170)) }; head.animateTo(0f, tween(150)) }
                repeat(3) { rot.animateTo(5f, tween(170)); rot.animateTo(-5f, tween(170)) }; rot.animateTo(0f, tween(150)) }
            "feliz" -> repeat(2) {
                sy.animateTo(0.9f, tween(90)); sx.animateTo(1.05f, tween(1))
                launch { sy.animateTo(1.06f, tween(150)); sy.animateTo(1f, bounce) }; sx.animateTo(1f, tween(150))
                y.animateTo(-0.06f, tween(170)); y.animateTo(0f, bounce)
            }
            "riendo" -> { launch { repeat(6) { head.animateTo(if (it % 2 == 0) 7f else -7f, tween(80)) }; head.animateTo(0f, tween(100)) }
                repeat(5) { y.animateTo(-0.025f, tween(80)); y.animateTo(0f, tween(80)) } }
            "sorprendido" -> { launch { headY.animateTo(-0.03f, tween(120)); headY.animateTo(0f, bounce) }
                launch { sx.animateTo(0.92f, tween(120)); sx.animateTo(1f, bounce) }
                sy.animateTo(1.1f, tween(120)); sy.animateTo(1f, bounce) }
            "enojado" -> { launch { head.animateTo(-4f, tween(100)) }; repeat(6) { x.animateTo(0.025f, tween(40)); x.animateTo(-0.025f, tween(40)) }; x.animateTo(0f, tween(40)) }
            "asustado" -> { launch { sy.animateTo(0.94f, tween(200)) }; repeat(12) { x.animateTo(0.01f, tween(30)); x.animateTo(-0.01f, tween(30)) }; x.animateTo(0f, tween(30)) }
            "triste" -> { launch { head.animateTo(-10f, tween(900)) }; launch { headY.animateTo(0.015f, tween(900)) }; sy.animateTo(0.96f, tween(900)) }
            "pensativo" -> { launch { head.animateTo(-12f, tween(700)) }; rot.animateTo(-2f, tween(700)) }
            "sonrojado" -> { launch { head.animateTo(9f, tween(400)) }; launch { headY.animateTo(0.01f, tween(400)) }; sx.animateTo(0.96f, tween(300)); sx.animateTo(1f, bounce) }
        }
    }

    val aura = when (emotion) {
        "feliz", "riendo" -> Color(0xFFFFC857); "sonrojado" -> Color(0xFFFF6F91); "enojado" -> Color(0xFFFF4D4D)
        "triste" -> Color(0xFF5C7CFA); "asustado" -> Color(0xFF9775FA); "sorprendido" -> Color(0xFF63E6BE)
        "pensativo" -> Color(0xFF74C0FC); else -> Color(0xFFB197FC)
    }
    val tintColor = when (emotion) { "enojado" -> Color(0xFFFF3B3B); "sonrojado" -> Color(0xFFFF6F91); "triste" -> Color(0xFF4C6EF5); else -> Color.Transparent }

    Canvas(modifier) {
        val t = frame / 1e9f
        val h = size.height
        // Aura que late suave detrás del personaje.
        val pulse = 0.85f + 0.15f * sin(t * 2f)
        drawCircle(Brush.radialGradient(listOf(aura.copy(alpha = 0.38f * pulse), Color.Transparent), center = Offset(size.width / 2, h * 0.5f), radius = size.minDimension * 0.6f),
            radius = size.minDimension * 0.6f, center = Offset(size.width / 2, h * 0.5f))
        // Motas de luz flotando.
        repeat(14) { i ->
            val bx = ((i * 97 + 13) % 100) / 100f * size.width
            val by = (h - ((t * (12 + i % 5 * 6) + i * 53) % (h + 40)))
            drawCircle(aura.copy(alpha = 0.18f + 0.1f * sin(t * 3 + i)), radius = 2f + i % 3 * 2f, center = Offset(bx, by))
        }
        sprite?.let { s ->
            val breath = 1f + 0.012f * sin(t * 3.2f)
            val k = intro.value
            val height = h * 0.92f * (0.8f + 0.2f * k)
            drawPuppet(
                s, Offset(size.width / 2, h * 0.98f), height,
                Pose(
                    x = x.value * h * px, y = y.value * h, rot = rot.value + 1.2f * sin(t * 1.9f),
                    scaleX = sx.value * (2f - breath), scaleY = sy.value * breath,
                    headRot = head.value + 2.5f * sin(t * 1.3f), headY = headY.value * h,
                    tint = tintColor.copy(alpha = tint.value),
                ),
            )
        }
        particles.forEach { p ->
            val fade = if (p.age < 0.2f) p.age / 0.2f else 1f - ((p.age - p.life * 0.6f) / (p.life * 0.4f)).coerceIn(0f, 1f)
            drawParticleText(p.text, p.x * size.width, p.y * h, p.size * h, fade)
        }
    }
}

fun decodeSampled(f: File, max: Int): android.graphics.Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, opts)
    var sample = 1
    while (maxOf(opts.outWidth, opts.outHeight) / (sample * 2) >= max) sample *= 2
    return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
}
