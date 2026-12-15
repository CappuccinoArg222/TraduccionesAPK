package com.ejemplo.personajes

import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Avatar vivo estilo novela visual: muestra la imagen de la emoción actual y la anima.
 * Siempre "respira"; además saluda balanceándose, salta de alegría, tiembla de enojo, se hunde de tristeza…
 * [tick] cambia en cada respuesta nueva, para repetir la animación aunque la emoción sea la misma.
 */
@Composable
fun Avatar(c: Character, emotion: String, tick: Int, modifier: Modifier = Modifier) {
    val file = c.imageFor(emotion)
    val image by produceState<ImageBitmap?>(null, file?.path) {
        value = file?.let { withContext(Dispatchers.IO) { decodeSampled(it, 1024)?.asImageBitmap() } }
    }
    val px = LocalDensity.current.density
    val y = remember { Animatable(0f) }
    val x = remember { Animatable(0f) }
    val rot = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val tint = remember { Animatable(0f) }
    val tintColor = when (emotion) { "enojado" -> Color(0xFFE53935); "sonrojado" -> Color(0xFFFF6F91); "triste" -> Color(0xFF5C6BC0); else -> Color.Transparent }

    LaunchedEffect(emotion, tick) {
        launch { tint.animateTo(if (emotion in listOf("enojado", "sonrojado", "triste")) 0.18f else 0f, tween(400)) }
        // Volver a la postura normal antes de la animación nueva.
        listOf(launch { y.animateTo(0f, tween(150)) }, launch { x.animateTo(0f, tween(150)) },
            launch { rot.animateTo(0f, tween(150)) }, launch { scale.animateTo(1f, tween(150)) }).forEach { it.join() }
        when (emotion) {
            "saluda" -> repeat(3) { rot.animateTo(9f, tween(160)); rot.animateTo(-9f, tween(160)) }.also { rot.animateTo(0f, tween(160)) }
            "feliz" -> repeat(2) { y.animateTo(-22 * px, tween(170)); y.animateTo(0f, tween(170)) }
            "riendo" -> repeat(4) { y.animateTo(-10 * px, tween(90)); rot.animateTo(if (it % 2 == 0) 3f else -3f, tween(1)); y.animateTo(0f, tween(90)) }
                .also { rot.animateTo(0f, tween(100)) }
            "sorprendido" -> { launch { scale.animateTo(1.12f, tween(140)); scale.animateTo(1f, tween(300)) }; y.animateTo(-28 * px, tween(140)); y.animateTo(0f, tween(300)) }
            "enojado" -> repeat(5) { x.animateTo(10 * px, tween(45)); x.animateTo(-10 * px, tween(45)) }.also { x.animateTo(0f, tween(45)) }
            "asustado" -> { launch { scale.animateTo(0.94f, tween(200)) }; repeat(10) { x.animateTo(4 * px, tween(35)); x.animateTo(-4 * px, tween(35)) }; x.animateTo(0f, tween(35)) }
            "triste" -> { launch { scale.animateTo(0.97f, tween(700)) }; y.animateTo(14 * px, tween(700)) } // se queda abatido
            "pensativo" -> rot.animateTo(-5f, tween(600)) // cabeza inclinada
            "sonrojado" -> { scale.animateTo(0.97f, tween(250)); scale.animateTo(1f, tween(250)) }
        }
    }

    // Respiración y vaivén suave todo el tiempo, para que se vea vivo.
    val idle = rememberInfiniteTransition(label = "idle")
    val breath by idle.animateFloat(0.985f, 1.015f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "breath")
    val sway by idle.animateFloat(-1.2f, 1.2f, infiniteRepeatable(tween(3200), RepeatMode.Reverse), label = "sway")

    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        Crossfade(targetState = image, label = "img") { img ->
            if (img != null) Image(
                img, c.name,
                Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 1f) // se mueve desde los pies, como una persona
                    translationX = x.value
                    translationY = y.value
                    rotationZ = rot.value + sway
                    scaleX = scale.value * breath
                    scaleY = scale.value * breath
                },
                contentScale = ContentScale.Fit,
                colorFilter = if (tint.value > 0.01f) ColorFilter.tint(tintColor.copy(alpha = tint.value), BlendMode.SrcAtop) else null,
            ) else Text(EMOTION_EMOJI[emotion] ?: "🙂", fontSize = 96.sp, modifier = Modifier.graphicsLayer { translationY = y.value; rotationZ = rot.value })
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
