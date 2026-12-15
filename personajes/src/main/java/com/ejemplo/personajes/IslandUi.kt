package com.ejemplo.personajes

import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Un habitante caminando por la isla. Posiciones en fracciones (0..1) del terreno de la isla. */
private class Actor(val c: Character, var x: Float, var y: Float) {
    var tx = x
    var ty = y
    var sprite: Sprite? = null
    var bubble: String? = null
    var emotion = "neutral"
    var activity: String? = null
    var sleeping = false
    var flip = false
    var phase = 0f
    var particle: String? = null
    var particleAge = 9f
    val arrived get() = hypot(tx - x, ty - y) < 0.01f
}

private fun islandRect(w: Float, h: Float) = Rect(w * 0.04f, h * 0.17f, w * 0.96f, h * 0.84f)

private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textAlign = Paint.Align.CENTER }
private val bubblePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2B2440.toInt() }

/** Colores del pasto y la arena según la paleta elegida. */
private fun grassOf(p: String) = when (p) { "otoño" -> Color(0xFFD9A35F); "nieve" -> Color(0xFFE9F2FA); else -> Color(0xFF7BC96F) }
private fun sandOf(p: String) = when (p) { "otoño" -> Color(0xFFE8C9A0); "nieve" -> Color(0xFFCFDDEB); else -> Color(0xFFF3DFA2) }

@Composable
fun IslandScreen(onBack: () -> Unit, onChat: (String) -> Unit, onFish: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    remember { Island.load(ctx); true }
    val all = remember { Characters.all(ctx) }
    val actors = remember { mutableStateListOf<Actor>() }
    var frame by remember { mutableLongStateOf(0L) }
    var night by remember { mutableStateOf(Island.isNight()) }
    var thinking by remember { mutableStateOf(false) }
    var headline by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Actor?>(null) }
    var editing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Place?>(null) }
    var showNews by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var order by remember { mutableStateOf("") }
    var refreshResidents by remember { mutableStateOf(0) }
    val queue = remember { ArrayDeque<Scene>() }

    // Habitantes: la primera vez, todos los personajes viven en la isla.
    LaunchedEffect(refreshResidents) {
        if (Island.residents.isEmpty()) { Island.residents += all.map { it.id }; Island.save(ctx) }
        actors.clear()
        all.filter { it.id in Island.residents }.forEach { c ->
            val home = Island.house(c.id, c.name)
            actors += Actor(c, home.x, home.y).also { a -> a.sprite = withContext(Dispatchers.IO) { loadSprite(c.imageFor("neutral"), 320) } }
        }
        Island.save(ctx)
    }
    LaunchedEffect(night) { Sound.startMusic(night) }

    // Movimiento: caminan hacia su destino con pasitos.
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            actors.forEach { a ->
                val dx = a.tx - a.x; val dy = a.ty - a.y
                val d = hypot(dx, dy)
                if (d > 0.005f) {
                    val step = minOf(d, 0.075f * dt)
                    a.x += dx / d * step; a.y += dy / d * step
                    a.phase += dt * 10f
                    if (abs(dx) > 0.002f) a.flip = dx < 0
                } else a.phase = 0f
                a.particleAge += dt
            }
            frame = now
        }
    }

    fun placeOf(key: String): Place = when {
        key.startsWith("casa:") -> actors.firstOrNull { it.c.name.equals(key.removePrefix("casa:").trim(), true) }?.let { Island.house(it.c.id, it.c.name) }
        else -> Island.places.firstOrNull { it.key == key.lowercase() }
    } ?: Island.places.first()

    fun wander(a: Actor) {
        if (Island.isNight()) { val h = Island.house(a.c.id, a.c.name); a.tx = h.x; a.ty = h.y + 0.04f; a.sleeping = true; return }
        a.sleeping = false
        val p = Island.places.random()
        a.tx = (p.x + Random.nextFloat() * 0.12f - 0.06f).coerceIn(0.06f, 0.94f)
        a.ty = (p.y + 0.05f + Random.nextFloat() * 0.06f).coerceIn(0.08f, 0.94f)
    }

    // El director: pide escenas a Gemini y las actúa (caminan al lugar, hablan con globitos, cambian relaciones).
    LaunchedEffect(Unit) {
        while (true) {
            night = Island.isNight()
            if (actors.isEmpty()) { delay(1000); continue }
            val key = Settings.key(ctx)
            if (queue.isEmpty()) {
                actors.forEach(::wander)
                if (key.isEmpty() || actors.size < 1) { delay(7000); continue }
                thinking = true
                val scenes = runCatching { Gemini.islandScenes(key, actors.map { it.c }, night, Island.hour()) }
                    .onFailure { Toast.makeText(ctx, "El director no pudo pensar: ${it.message}", Toast.LENGTH_SHORT).show() }
                    .getOrDefault(emptyList())
                thinking = false
                if (scenes.isNotEmpty()) Island.orders.clear()
                queue.addAll(scenes)
                if (scenes.isEmpty()) { delay(8000); continue }
            }
            val scene = queue.removeFirst()
            val cast = scene.who.mapNotNull { n -> actors.firstOrNull { it.c.name.equals(n.trim(), true) } }
            if (cast.isEmpty()) continue
            val place = placeOf(scene.place)
            cast.forEachIndexed { i, a ->
                val ang = i * 2.1f + 0.5f
                a.sleeping = false
                a.tx = (place.x + 0.07f * kotlin.math.cos(ang)).coerceIn(0.05f, 0.95f)
                a.ty = (place.y + 0.06f + 0.04f * sin(ang)).coerceIn(0.06f, 0.95f)
            }
            actors.filter { it !in cast }.forEach(::wander)
            var waited = 0
            while (cast.any { !it.arrived } && waited < 70) { delay(100); waited++ }
            cast.forEach { it.activity = scene.activity.take(2).trim() }
            for (line in scene.lines) {
                val a = cast.firstOrNull { it.c.name.equals(line.speaker.trim(), true) } ?: actors.firstOrNull { it.c.name.equals(line.speaker.trim(), true) } ?: continue
                a.bubble = line.text
                a.emotion = line.emotion
                a.particle = EMOTION_EMOJI[line.emotion]
                a.particleAge = 0f
                // Cambiar a la imagen de esa emoción mientras habla.
                a.sprite = withContext(Dispatchers.IO) { loadSprite(a.c.imageFor(line.emotion), 320) } ?: a.sprite
                Sound.play(Sound.forEmotion(line.emotion))
                delay(2200L + line.text.length * 40L)
                a.bubble = null
            }
            for (ch in scene.changes) {
                val a = actors.firstOrNull { it.c.name.equals(ch.a.trim(), true) } ?: continue
                val b = actors.firstOrNull { it.c.name.equals(ch.b.trim(), true) } ?: continue
                val r = Island.rel(a.c.id, b.c.id)
                if (r.change(ch.delta, ch.label.ifBlank { null })) {
                    // Algo importante pasó: que ambos lo recuerden también en el chat.
                    listOf(a to b, b to a).forEach { (x, y) ->
                        val fresh = Characters.get(ctx, x.c.id)
                        fresh.memories += "En la isla, ${y.c.name} y yo ahora somos: ${r.label}."
                        fresh.save()
                    }
                    Sound.play(if (r.label in listOf("pareja", "amigos", "mejores amigos")) "heart" else "sad")
                }
            }
            if (scene.news.isNotBlank()) { Island.addNews(ctx, scene.news); headline = scene.news }
            cast.forEach { it.activity = null }
            Island.save(ctx)
            delay(1500)
            headline = null
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0B1730))) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(editing) {
                    if (editing) detectDragGestures(
                        onDragStart = { pos ->
                            val r = islandRect(size.width.toFloat(), size.height.toFloat())
                            dragging = Island.places.minByOrNull { hypot(r.left + it.x * r.width - pos.x, r.top + it.y * r.height - pos.y) }
                                ?.takeIf { hypot(r.left + it.x * r.width - pos.x, r.top + it.y * r.height - pos.y) < 80 * density }
                        },
                        onDragEnd = { dragging = null; Island.save(ctx) },
                    ) { _, d ->
                        val r = islandRect(size.width.toFloat(), size.height.toFloat())
                        dragging?.let { it.x = (it.x + d.x / r.width).coerceIn(0.06f, 0.94f); it.y = (it.y + d.y / r.height).coerceIn(0.08f, 0.92f) }
                    } else detectTapGestures { pos ->
                        val r = islandRect(size.width.toFloat(), size.height.toFloat())
                        val hit = actors.minByOrNull { hypot(r.left + it.x * r.width - pos.x, r.top + it.y * r.height - pos.y - 30 * density) }
                        val hitDist = hit?.let { hypot(r.left + it.x * r.width - pos.x, r.top + it.y * r.height - pos.y - 30 * density) } ?: Float.MAX_VALUE
                        val dock = Island.places.first { it.key == "muelle" }
                        when {
                            hitDist < 50 * density -> { selected = hit; Sound.play("pop") }
                            hypot(r.left + dock.x * r.width - pos.x, r.top + dock.y * r.height - pos.y) < 45 * density -> onFish()
                            else -> selected = null
                        }
                    }
                },
        ) {
            val t = frame / 1e9f
            drawIsland(t, night)
            val r = islandRect(size.width, size.height)
            // Lugares.
            Island.places.forEach { p ->
                val c = Offset(r.left + p.x * r.width, r.top + p.y * r.height)
                if (night) drawCircle(Brush.radialGradient(listOf(Color(0x66FFD27A), Color.Transparent), c, 70 * density), 70 * density, c)
                drawParticleText(p.emoji, c.x, c.y + 10 * density, 34 * density, 1f)
                labelPaint.textSize = 11 * density
                val label = if (editing) "✥ ${p.label}" else p.label
                val tw = labelPaint.measureText(label)
                drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(c.x - tw / 2 - 6 * density, c.y + 16 * density), Size(tw + 12 * density, 17 * density), CornerRadius(9 * density))
                drawContext.canvas.nativeCanvas.drawText(label, c.x, c.y + 28.5f * density, labelPaint)
            }
            // Personajes, de atrás hacia adelante.
            actors.sortedBy { it.y }.forEach { a ->
                val foot = Offset(r.left + a.x * r.width, r.top + a.y * r.height)
                val h = size.height * 0.12f
                val step = sin(a.phase)
                a.sprite?.let { s ->
                    drawPuppet(s, foot, h, Pose(
                        y = -abs(step) * 5 * density, rot = step * 4f + if (a.sleeping) 0f else 1.5f * sin(t * 1.7f + a.x * 9),
                        scaleY = 1f + 0.015f * sin(t * 3f + a.y * 7), headRot = 3f * sin(t * 1.2f + a.x * 5),
                        flip = a.flip, tint = if (a.sleeping) Color(0x88101830) else Color.Transparent,
                    ))
                } ?: drawParticleText("🙂", foot.x, foot.y, h * 0.5f, 1f)
                labelPaint.textSize = 11 * density
                drawContext.canvas.nativeCanvas.drawText(a.c.name, foot.x, foot.y + 13 * density, labelPaint)
                if (a.sleeping) drawParticleText("💤", foot.x + h * 0.25f, foot.y - h - 4 * density - 6 * density * sin(t * 2), 18 * density, 0.9f)
                a.activity?.let { drawParticleText(it, foot.x - h * 0.35f, foot.y - h * 0.85f, 18 * density, 1f) }
                if (a.particleAge < 1.4f) a.particle?.let {
                    drawParticleText(it, foot.x + h * 0.3f, foot.y - h - a.particleAge * 25 * density, 20 * density, 1f - a.particleAge / 1.4f)
                }
                a.bubble?.let { drawBubble(it, Offset(foot.x, foot.y - h - 8 * density), size.width * 0.46f, density) }
                if (a == selected) drawCircle(Color.White.copy(alpha = 0.6f), h * 0.42f, Offset(foot.x, foot.y - h * 0.5f), style = androidx.compose.ui.graphics.drawscope.Stroke(2 * density))
            }
        }

        // Barra de arriba.
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹", color = Color.White, fontSize = 22.sp) }
            Column(Modifier.weight(1f)) {
                Text("🏝️ ${Island.name}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    (if (night) "🌙 Noche" else "☀️ Día") + "  ·  " + "%02d:%02d".format(Island.hour().toInt(), ((Island.hour() % 1) * 60).toInt()) +
                        if (thinking) "  ·  🎬 pensando…" else "",
                    color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp,
                )
            }
            TextButton(onClick = { showNews = true }) { Text("📰", fontSize = 20.sp) }
            TextButton(onClick = { showSettings = true }) { Text("⚙️", fontSize = 20.sp) }
        }
        headline?.let {
            Surface(color = Color(0xEE2B2545), shape = RoundedCornerShape(16.dp), modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 16.dp, end = 16.dp)) {
                Text(it, color = Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), fontSize = 14.sp)
            }
        }
        if (editing) {
            Button(onClick = { editing = false; Island.save(ctx) }, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp)) {
                Text("✓ Listo (arrastrá los lugares)")
            }
        }

        // Abajo: personaje elegido y órdenes del jugador.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().navigationBarsPadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            selected?.let { a -> ResidentCard(a, actors, onChat = { onChat(a.c.id) }, onClose = { selected = null }) }
            if (Settings.key(ctx).isEmpty()) Text("🔑 Poné tu clave de Gemini en la biblioteca para que la isla cobre vida.", color = Color.White, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = order, onValueChange = { order = it }, singleLine = true,
                    placeholder = { Text("📣 Ordená qué pasa en la isla…") }, shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f).background(Color(0xCC1B1730), RoundedCornerShape(24.dp)),
                )
                Spacer(Modifier.size(8.dp))
                Button(onClick = {
                    if (order.isNotBlank()) {
                        Island.orders += order.trim()
                        queue.clear() // empezar ya con lo que ordenaste
                        order = ""
                        Sound.play("send")
                        Toast.makeText(ctx, "🎬 ¡Entendido! Ya empieza…", Toast.LENGTH_SHORT).show()
                    }
                }, shape = CircleShape) { Text("➤") }
            }
        }
    }

    if (showNews) AlertDialog(
        onDismissRequest = { showNews = false },
        title = { Text("📰 Noticias de ${Island.name}") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Island.log.isEmpty()) item { Text("Todavía no pasó nada…") }
                items(Island.log.reversed()) { Text(it) }
                if (Island.fish.isNotEmpty()) item { Text("\n🎣 Tu pesca: " + Island.fish.entries.joinToString("  ") { "${it.key}×${it.value}" }) }
            }
        },
        confirmButton = { TextButton(onClick = { showNews = false }) { Text("Cerrar") } },
    )

    if (showSettings) IslandSettings(all, night, onEditPlaces = { showSettings = false; editing = true; selected = null }) {
        showSettings = false
        night = Island.isNight()
        refreshResidents++
    }
}

@Composable
private fun ResidentCard(a: Actor, actors: List<Actor>, onChat: () -> Unit, onClose: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.c.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(if (a.sleeping) "💤 durmiendo" else "${EMOTION_EMOJI[a.emotion]} ${a.activity ?: "paseando"}", fontSize = 13.sp)
                }
                TextButton(onClick = onClose) { Text("✕") }
            }
            actors.filter { it != a }.forEach { o ->
                val r = Island.rel(a.c.id, o.c.id)
                Text("${REL_EMOJI[r.label]} ${o.c.name}: ${r.label} (${r.score})", fontSize = 14.sp)
            }
            Button(onClick = onChat, modifier = Modifier.fillMaxWidth()) { Text("💬 Chatear con ${a.c.name}") }
        }
    }
}

@Composable
private fun IslandSettings(all: List<Character>, night: Boolean, onEditPlaces: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(Island.name) }
    var mode by remember { mutableStateOf(Island.timeMode) }
    var palette by remember { mutableStateOf(Island.palette) }
    val residents = remember { mutableStateListOf<String>().apply { addAll(Island.residents) } }
    var music by remember { mutableStateOf(Sound.musicOn) }
    var sfx by remember { mutableStateOf(Sound.sfxOn) }
    fun save() {
        Island.name = name.trim().ifEmpty { Island.name }; Island.timeMode = mode; Island.palette = palette
        Island.residents = residents.toMutableList()
        Island.save(ctx)
    }
    AlertDialog(
        onDismissRequest = { save(); onClose() },
        title = { Text("⚙️ Personalizar isla") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre de la isla") }, singleLine = true)
                Text("Hora", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("auto" to "Real", "day" to "☀️ Día", "night" to "🌙 Noche").forEach { (k, l) -> FilterChip(mode == k, { mode = k }, { Text(l) }) }
                }
                Text("Estilo", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("tropical" to "🌴", "otoño" to "🍂", "nieve" to "❄️").forEach { (k, l) -> FilterChip(palette == k, { palette = k }, { Text("$l $k") }) }
                }
                Text("Habitantes", fontWeight = FontWeight.SemiBold)
                all.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { if (c.id in residents) residents -= c.id else residents += c.id }) {
                        Checkbox(c.id in residents, { if (it) residents += c.id else residents -= c.id })
                        Text(c.name)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("🎵 Música", Modifier.weight(1f)); Switch(music, { music = it; Sound.setMusic(ctx, it, night) }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("🔊 Sonidos", Modifier.weight(1f)); Switch(sfx, { sfx = it; Sound.setSfx(ctx, it) }) }
                TextButton(onClick = { save(); onEditPlaces() }) { Text("✥ Mover lugares de la isla") }
            }
        },
        confirmButton = { Button(onClick = { save(); onClose() }) { Text("Guardar") } },
    )
}

/** Cielo/mar, la isla con su arena y pasto, palmeras, estrellas de noche y el atardecer. */
private fun DrawScope.drawIsland(t: Float, night: Boolean) {
    val hour = Island.hour()
    val sunset = !night && Island.timeMode == "auto" && hour in 17.5f..20f
    val sea = when {
        night -> listOf(Color(0xFF0B1D3A), Color(0xFF050B18))
        sunset -> listOf(Color(0xFFFF9E6D), Color(0xFF3B5BA9))
        else -> listOf(Color(0xFF7FD3F7), Color(0xFF1E88C9))
    }
    drawRect(Brush.verticalGradient(sea))
    if (night) repeat(60) { i ->
        val sx = ((i * 73 + 11) % 100) / 100f * size.width
        val sy = ((i * 37 + 5) % 100) / 100f * size.height
        drawCircle(Color.White.copy(alpha = 0.3f + 0.4f * abs(sin(t * (0.5f + i % 4 * 0.3f) + i))), 1.2f + i % 3, Offset(sx, sy))
    }
    // Olas.
    repeat(10) { i ->
        val wy = size.height * (0.1f + i * 0.09f)
        val wx = ((t * 18 + i * 140) % (size.width + 120)) - 60
        drawRoundRect(Color.White.copy(alpha = if (night) 0.08f else 0.22f), Offset(wx, wy), Size(50f, 4f), CornerRadius(2f))
    }
    val r = islandRect(size.width, size.height)
    val sand = sandOf(Island.palette)
    val grass = grassOf(Island.palette)
    drawOval(Color.White.copy(alpha = 0.25f + 0.1f * sin(t * 1.5f)), Offset(r.left - 14, r.top - 10), Size(r.width + 28, r.height + 22)) // espuma
    drawOval(sand, r.topLeft, r.size)
    drawOval(grass, Offset(r.left + r.width * 0.05f, r.top + r.height * 0.06f), Size(r.width * 0.9f, r.height * 0.86f))
    val deco = when (Island.palette) { "otoño" -> "🍁"; "nieve" -> "☃️"; else -> "🌴" }
    listOf(0.08f to 0.45f, 0.93f to 0.4f, 0.4f to 0.1f, 0.62f to 0.9f, 0.05f to 0.2f, 0.95f to 0.15f, 0.36f to 0.92f).forEachIndexed { i, (x, y) ->
        drawParticleText(if (i % 3 == 2) "🌸" else deco, r.left + x * r.width, r.top + y * r.height, size.height * 0.04f, 1f)
    }
    if (sunset) drawRect(Color(0x33FF7A45))
    if (night) drawRect(Color(0x660A1030))
}

/** Globito de diálogo encima de un personaje. */
private fun DrawScope.drawBubble(text: String, anchor: Offset, maxWidth: Float, density: Float) {
    bubblePaint.textSize = 13 * density
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, bubblePaint, maxWidth.toInt()).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    val w = (0 until layout.lineCount).maxOf { layout.getLineWidth(it) } + 20 * density
    val h = layout.height + 14 * density
    val left = (anchor.x - w / 2).coerceIn(4f, size.width - w - 4f)
    val top = anchor.y - h - 8 * density
    drawRoundRect(Color.White, Offset(left, top), Size(w, h), CornerRadius(14 * density))
    drawCircle(Color.White, 5 * density, Offset(anchor.x, anchor.y - 6 * density))
    val nc = drawContext.canvas.nativeCanvas
    nc.save()
    nc.translate(left + (w - maxWidth) / 2, top + 7 * density)
    layout.draw(nc)
    nc.restore()
}
