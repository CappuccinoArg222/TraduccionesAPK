package com.ejemplo.personajes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

/** Peces posibles: emoji, nombre y qué tan seguido salen. */
val FISH = listOf(
    Triple("🐟", "Pez común", 50), Triple("🐠", "Pez tropical", 24), Triple("🐡", "Pez globo", 12),
    Triple("🦑", "Calamar", 7), Triple("🦀", "Cangrejo", 4), Triple("🦈", "¡Tiburón!", 2), Triple("👢", "Una bota…", 1),
)

fun rollFish(r: Int): Triple<String, String, Int> {
    var acc = 0
    for (f in FISH) { acc += f.third; if (r < acc) return f }
    return FISH.last()
}

/** Minijuego de pesca: esperar a que pique y tocar rápido. */
@Composable
fun FishingGame(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    var state by remember { mutableStateOf("cast") } // cast, wait, bite, caught, missed
    var catchText by remember { mutableStateOf("") }
    var round by remember { mutableIntStateOf(0) }
    var frame by remember { mutableLongStateOf(0L) }
    val night = Island.isNight()

    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it } }
    LaunchedEffect(round) {
        if (round == 0) return@LaunchedEffect
        state = "wait"
        Sound.play("splash")
        delay(Random.nextLong(1800, 6000))
        if (state != "wait") return@LaunchedEffect
        state = "bite"
        Sound.play("bite")
        delay(850)
        if (state == "bite") { state = "missed"; catchText = "Se escapó… 🫧" }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(if (night) listOf(Color(0xFF0B1D3A), Color(0xFF02060F)) else listOf(Color(0xFF8ED8F8), Color(0xFF1565C0))))
            .pointerInput(Unit) {
                detectTapGestures {
                    when (state) {
                        "cast", "caught", "missed" -> round++
                        "wait" -> { state = "missed"; catchText = "¡Muy pronto! El pez se asustó 🐟💨" }
                        "bite" -> {
                            val (emoji, name, _) = rollFish(Random.nextInt(100))
                            Island.fish[emoji] = (Island.fish[emoji] ?: 0) + 1
                            Island.addNews(ctx, "🎣 Pescaste: $emoji $name")
                            catchText = "$emoji\n$name"
                            state = "caught"
                            Sound.play("catch")
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val t = frame / 1e9f
            val water = size.height * 0.45f
            repeat(12) { i ->
                val y = water + i * size.height * 0.045f
                val x = ((t * (20 + i * 4) + i * 90) % (size.width + 100)) - 50
                drawLine(Color.White.copy(alpha = 0.18f), Offset(x, y), Offset(x + 60, y), 3f)
            }
            val bob = Offset(size.width * 0.5f, water + when (state) {
                "bite" -> 22 * density + 10 * density * sin(t * 30)
                "wait" -> 4 * density * sin(t * 2.5f)
                else -> -9999f
            })
            if (bob.y > 0) {
                drawLine(Color.White.copy(alpha = 0.7f), Offset(size.width * 0.85f, size.height * 0.08f), bob, 2f)
                if (state == "bite") drawCircle(Color.White.copy(alpha = 0.5f), 30 * density + 12 * density * sin(t * 12), Offset(bob.x, water + 20 * density), style = Stroke(3f))
                drawCircle(Color(0xFFFF5252), 11 * density, bob)
                drawCircle(Color.White, 11 * density, bob.copy(y = bob.y - 5 * density), alpha = 0.95f)
            }
        }
        Column(Modifier.statusBarsPadding().padding(8.dp)) {
            TextButton(onClick = onBack) { Text("‹ Volver a la isla", color = Color.White) }
        }
        Surface(color = Color(0xCC1B1730), shape = RoundedCornerShape(20.dp), modifier = Modifier.align(Alignment.Center).padding(24.dp)) {
            Text(
                when (state) {
                    "cast" -> "🎣 Tocá para tirar la caña"
                    "wait" -> "Esperá… 🤫"
                    "bite" -> "¡PICA! ¡TOCÁ!"
                    "caught" -> "$catchText\n\nTocá para pescar otra vez"
                    else -> "$catchText\n\nTocá para intentar de nuevo"
                },
                color = Color.White, fontSize = if (state == "caught") 26.sp else 20.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
        }
    }
}
