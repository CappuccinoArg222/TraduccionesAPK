package com.ejemplo.personajes

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private val Pixel = FontFamily.Monospace

// ===================== Lista de islas =====================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IslandsScreen(onBack: () -> Unit, onOpen: () -> Unit) {
    BackHandler(onBack = onBack)
    var version by remember { mutableIntStateOf(0) }
    val islands = remember(version) { Islands.all() }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<IslandData?>(null) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }, text = { Text("Nueva isla") }, icon = { Text("🏝️") }) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text("‹") }
                    Text("Mis islas 🏝️", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                }
                Text("Cada isla tiene sus habitantes, su reloj y su propia historia. Mantené apretada una para borrarla.", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
            }
            items(islands, key = { it.id }) { isl ->
                Card(
                    Modifier.fillMaxWidth().combinedClickable(onClick = { Islands.open(isl); onOpen() }, onLongClick = { deleting = isl }),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E3A5F)),
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Text("🏝️ ${isl.name}", fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.White)
                        Text("${isl.clock()} · ${isl.residents.size} habitantes · 💰 ${isl.treasury}", fontFamily = Pixel, fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
                        isl.log.lastOrNull()?.let { Text(it, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1) }
                    }
                }
            }
        }
    }
    if (creating) {
        var name by remember { mutableStateOf("Isla ${islands.size + 1}") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("Nueva isla 🏝️") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true) },
            confirmButton = { Button(onClick = { Islands.open(Islands.create(name.trim().ifEmpty { "Isla" })); creating = false; onOpen() }) { Text("Crear") } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancelar") } },
        )
    }
    deleting?.let { isl ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar ${isl.name}?") },
            text = { Text("Se pierde toda su historia, relaciones, dinero y construcciones. Los personajes no se borran.") },
            confirmButton = { Button(onClick = { Islands.delete(isl); deleting = null; version++ }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
}

// ===================== La isla =====================

/** Un habitante caminando. Posiciones en fracciones (0..1) del terreno. */
private class Actor(val c: Character, var x: Float, var y: Float) {
    var tx = x
    var ty = y
    var frames: Pair<Bitmap, Bitmap>? = null
    var talking = false
    var activity: String? = null
    var sleeping = false
    var leaving = false
    var flip = false
    var phase = 0f
    val arrived get() = hypot(tx - x, ty - y) < 0.01f
}

/** Llegada o salida pedida por el jugador. */
private class Event(val arrive: Boolean, val c: Character, val how: String, val good: Boolean)

private class Talk(val c: Character, val text: String, val emotion: String)

private val namePaint = Paint().apply { color = android.graphics.Color.WHITE; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); textAlign = Paint.Align.CENTER }
private val nameShadow = Paint(namePaint).apply { color = 0xFF1A1426.toInt() }
private val rectPaint = Paint().apply { isAntiAlias = false }
private val sleepPaint = Paint(pixelPaint).apply { colorFilter = android.graphics.PorterDuffColorFilter(0x88101830.toInt(), android.graphics.PorterDuff.Mode.SRC_ATOP) }

/** Del terreno (fracciones) a la grilla de pixel art. */
private fun gx(x: Float) = (0.04f + x * 0.92f) * PIXEL_W
private fun gy(y: Float, gh: Int) = (0.16f + y * 0.68f) * gh

@Composable
fun IslandScreen(onBack: () -> Unit, onChat: (String) -> Unit, onFish: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val isl = remember { Island }
    val all = remember { Characters.all(ctx) }
    val actors = remember { mutableStateListOf<Actor>() }
    val events = remember { mutableStateListOf<Event>() }
    val queue = remember { ArrayDeque<Scene>() }
    var frame by remember { mutableLongStateOf(0L) }
    var night by remember { mutableStateOf(isl.isNight()) }
    var thinking by remember { mutableStateOf(false) }
    var headline by remember { mutableStateOf<String?>(null) }
    var talk by remember { mutableStateOf<Talk?>(null) }
    var selected by remember { mutableStateOf<Actor?>(null) }
    var editing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Place?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) } // news, settings, residents
    var order by remember { mutableStateOf("") }
    var ordersVersion by remember { mutableIntStateOf(0) } // cambia cuando una orden cambia de estado
    var nowDoing by remember { mutableStateOf<String?>(null) }
    var cancelRunning by remember { mutableStateOf(false) }
    var skipLine by remember { mutableStateOf(false) }
    val whoPick = remember { mutableStateListOf<String>() }
    var speed by remember { mutableIntStateOf(isl.speed) }
    val sprites = remember { HashMap<String, Bitmap>() }
    var ground by remember { mutableStateOf<Bitmap?>(null) }

    suspend fun spawn(c: Character, atDock: Boolean) {
        val start = if (atDock) isl.places.first { it.key == "muelle" } else isl.house(c.id, c.name)
        val a = Actor(c, start.x, if (atDock) 0.98f else start.y)
        a.frames = withContext(Dispatchers.Default) { pixelSpriteOf(c)?.let { it to walkFrame(it) } }
        actors += a
    }

    LaunchedEffect(Unit) {
        all.filter { it.id in isl.residents }.forEach { spawn(it, atDock = false) }
        isl.save()
    }
    LaunchedEffect(night) { Sound.startMusic(night) }

    // Reloj de la isla y movimiento.
    LaunchedEffect(Unit) {
        var last = 0L
        var sinceSave = 0f
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            isl.tick(dt)
            sinceSave += dt
            if (sinceSave > 10f) { sinceSave = 0f; isl.save() }
            actors.forEach { a ->
                val dx = a.tx - a.x; val dy = a.ty - a.y
                val d = hypot(dx, dy)
                if (d > 0.005f) {
                    val step = minOf(d, 0.07f * dt)
                    a.x += dx / d * step; a.y += dy / d * step
                    a.phase += dt * 8f
                    if (abs(dx) > 0.002f) a.flip = dx < 0
                } else a.phase = 0f
            }
            frame = now
        }
    }

    fun actorNamed(n: String) = actors.firstOrNull { it.c.name.equals(n.trim(), true) }

    fun placeOf(key: String): Place = when {
        key.startsWith("casa:") -> actorNamed(key.removePrefix("casa:"))?.let { isl.house(it.c.id, it.c.name) }
        else -> isl.places.firstOrNull { it.key == key.lowercase() || it.label.equals(key, true) }
    } ?: isl.places.first()

    fun wander(a: Actor) {
        if (a.leaving) return
        if (isl.isNight()) { val h = isl.house(a.c.id, a.c.name); a.tx = h.x; a.ty = h.y + 0.05f; a.sleeping = true; return }
        a.sleeping = false
        val p = isl.places.random()
        a.tx = (p.x + Random.nextFloat() * 0.12f - 0.06f).coerceIn(0.08f, 0.92f)
        a.ty = (p.y + 0.06f + Random.nextFloat() * 0.05f).coerceIn(0.1f, 0.92f)
    }

    /** Actúa una escena: van al lugar, hablan (con su imagen real en el cuadro de diálogo) y la isla cambia. */
    suspend fun play(scene: Scene) {
        val cast = scene.who.mapNotNull { actorNamed(it) }
        if (cast.isEmpty()) return
        val place = placeOf(scene.place)
        cast.forEachIndexed { i, a ->
            val ang = i * 2.1f + 0.5f
            a.sleeping = false
            a.tx = (place.x + 0.08f * kotlin.math.cos(ang)).coerceIn(0.06f, 0.94f)
            a.ty = (place.y + 0.07f + 0.035f * sin(ang)).coerceIn(0.08f, 0.94f)
        }
        actors.filter { it !in cast }.forEach(::wander)
        var waited = 0
        while (cast.any { !it.arrived } && waited < 80) { delay(100); waited++ }
        nowDoing = "${scene.activity} · ${scene.who.joinToString(", ")} (${place.label})"
        cast.forEach { it.activity = scene.activity.take(2).trim() }
        for (line in scene.lines) {
            if (cancelRunning) break
            val a = actorNamed(line.speaker) ?: continue
            a.talking = true
            talk = Talk(a.c, line.text, line.emotion)
            Sound.play(Sound.forEmotion(line.emotion))
            // Tocar el cuadro de diálogo pasa a la siguiente línea.
            var ms = 1800L + line.text.length * 35L
            while (ms > 0 && !skipLine && !cancelRunning) { delay(100); ms -= 100 }
            skipLine = false
            a.talking = false
        }
        talk = null
        if (cancelRunning) { cast.forEach { it.activity = null }; nowDoing = null; return } // cancelada: no cambia nada
        for (ch in scene.changes) {
            val a = actorNamed(ch.a) ?: continue
            val b = actorNamed(ch.b) ?: continue
            val r = isl.rel(a.c.id, b.c.id)
            if (r.change(ch.delta, ch.label.ifBlank { null })) {
                // Algo importante: que ambos lo recuerden también en el chat.
                listOf(a to b, b to a).forEach { (x, y) ->
                    val fresh = Characters.get(ctx, x.c.id)
                    fresh.memories += "En ${isl.name}, ${y.c.name} y yo ahora somos: ${r.label}."
                    fresh.save()
                }
                Sound.play(if (r.label in listOf("pareja", "amigos", "mejores amigos", "familia")) "heart" else "sad")
            }
        }
        val before = isl.places.size
        isl.applyEconomy(scene) { n -> actorNamed(n)?.c?.id }
        if (isl.places.size != before) Sound.play("sparkle")
        if (scene.news.isNotBlank()) { isl.addNews(scene.news); headline = scene.news }
        cast.forEach { it.activity = null }
        isl.save()
        nowDoing = null
        delay(800)
        headline = null
    }

    /** Ejecuta una orden de la fila: la IA (o el modo sin conexión) arma la escena, se actúa y queda registrado cómo salió. */
    suspend fun runOrder(o: Order) {
        cancelRunning = false
        o.status = Order.RUNNING; o.detail = "Pensando la escena…"; ordersVersion++; isl.save()
        val residents = actors.map { it.c }
        val cast = o.who.ifEmpty { Offline.mentioned(o.text, residents).map { it.name } }
        val special = "THE PLAYER ORDERS THIS TO HAPPEN NOW, show it clearly in scene 1: \"${o.text}\"." +
            (if (cast.isNotEmpty()) " It is done by: ${cast.joinToString()}." else "") + " Use the residents' names exactly as written."
        thinking = true
        var usedAi = false
        val scenes = (if (!Settings.hasAi(ctx)) null else runCatching { Gemini.islandScenes(Settings.key(ctx), residents, night, isl.hour(), special, Settings.adult(ctx) && Keys.isSpicy(o.text)) }
            .onFailure { o.detail = "La IA falló (${it.message}); sigo sin conexión" }.getOrNull()?.take(2)?.takeIf { it.isNotEmpty() }?.also { usedAi = true })
            ?: runCatching { listOf(Offline.orderScene(o.text, o.who, residents)) }.getOrNull()
        thinking = false
        if (scenes == null) { o.status = Order.FAILED; o.detail = "No se pudo armar la escena"; ordersVersion++; isl.save(); return }
        if (!cancelRunning) { o.detail = "Actuando…"; ordersVersion++ }
        for (sc in scenes) { if (cancelRunning) break; play(sc) }
        o.status = if (cancelRunning) Order.CANCELLED else Order.DONE
        o.detail = when { cancelRunning -> "Cancelada por vos"; usedAi -> "Hecha con IA"; else -> "Hecha (modo sin conexión)" }
        cancelRunning = false
        ordersVersion++
        isl.save()
    }

    // El director: llegadas/salidas primero, después la vida diaria (con IA o sin conexión).
    LaunchedEffect(Unit) {
        while (true) {
            night = isl.isNight()
            val key = Settings.key(ctx)
            val ev = events.firstOrNull()?.also { events.removeAt(0) }
            if (ev != null) {
                queue.clear()
                if (ev.arrive) {
                    isl.residents += ev.c.id
                    isl.house(ev.c.id, ev.c.name)
                    spawn(ev.c, atDock = true)
                }
                val residents = actors.map { it.c }
                val special = if (ev.arrive)
                    "SPECIAL EVENT (scene 1): ${ev.c.name} arrives on the island right now: \"${ev.how}\". Show the arrival and how each resident reacts according to their history with ${ev.c.name} (canon or island). Residents who don't know ${ev.c.name} introduce themselves. Use changes to set the initial relationship label between ${ev.c.name} and each resident (from canon if they know each other)."
                else
                    "SPECIAL EVENT (scene 1): ${ev.c.name} leaves the island right now, ${if (ev.good) "on good terms" else "on bad terms, angry"}: \"${ev.how}\". Show the farewell at the muelle; each resident reacts according to their relationship (friends sad or hurt, rivals glad) and apply the relationship changes. Only write this one scene."
                thinking = true
                val scenes = (if (!Settings.hasAi(ctx)) null else runCatching { Gemini.islandScenes(key, residents, night, isl.hour(), special) }.getOrNull()?.take(if (ev.arrive) 2 else 1))
                    ?.takeIf { it.isNotEmpty() }
                    ?: if (ev.arrive) Offline.arrival(ev.c, ev.how, residents) else Offline.departure(ev.c, ev.how, ev.good, residents)
                thinking = false
                scenes.forEach { play(it) }
                if (!ev.arrive) {
                    actorNamed(ev.c.name)?.let { a ->
                        a.leaving = true
                        a.tx = isl.places.first { it.key == "muelle" }.x; a.ty = 0.99f
                        delay(2500)
                        actors.remove(a)
                    }
                    isl.residents.remove(ev.c.id)
                    isl.places.removeAll { it.key == "casa:${ev.c.id}" }
                    isl.save()
                }
                continue
            }
            if (actors.isEmpty()) { delay(800); continue }
            // Las órdenes van de a una y en orden de llegada, nunca una encima de otra.
            val next = isl.orders.firstOrNull { it.status == Order.QUEUED }
            if (next != null) { runOrder(next); continue }
            if (queue.isEmpty()) {
                actors.forEach(::wander)
                var waitMs = if (Settings.hasAi(ctx)) 1500 else 6000 // dejarlos pasear un rato
                fun interrupted() = events.isNotEmpty() || isl.orders.any { it.status == Order.QUEUED }
                while (waitMs > 0 && !interrupted()) { delay(250); if (speed != 0) waitMs -= 250 }
                if (interrupted()) continue
                thinking = true
                val scenes = (if (!Settings.hasAi(ctx)) null else runCatching { Gemini.islandScenes(key, actors.map { it.c }, night, isl.hour()) }.getOrNull())
                    ?.takeIf { it.isNotEmpty() } ?: Offline.scenes(actors.map { it.c }, night)
                thinking = false
                queue.addAll(scenes)
            }
            queue.removeFirstOrNull()?.let { play(it); cancelRunning = false }
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0B1730))) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(editing) {
                val scale = size.width / PIXEL_W.toFloat()
                val gh = (size.height / scale).toInt()
                fun screenOf(x: Float, y: Float) = Offset(gx(x) * scale, gy(y, gh) * scale)
                if (editing) detectDragGestures(
                    onDragStart = { pos -> dragging = isl.places.minByOrNull { (screenOf(it.x, it.y) - pos).getDistance() }?.takeIf { (screenOf(it.x, it.y) - pos).getDistance() < 24 * scale } },
                    onDragEnd = { dragging = null; isl.save() },
                ) { _, d ->
                    dragging?.let { it.x = (it.x + d.x / (0.92f * size.width)).coerceIn(0.06f, 0.94f); it.y = (it.y + d.y / (0.68f * gh * scale)).coerceIn(0.08f, 0.92f) }
                } else detectTapGestures { pos ->
                    val hit = actors.minByOrNull { (screenOf(it.x, it.y) - Offset(0f, 12 * scale) - pos).getDistance() }
                    val dist = hit?.let { (screenOf(it.x, it.y) - Offset(0f, 12 * scale) - pos).getDistance() } ?: Float.MAX_VALUE
                    val dock = isl.places.first { it.key == "muelle" }
                    when {
                        dist < 16 * scale -> { selected = hit; Sound.play("pop") }
                        (screenOf(dock.x, dock.y) - Offset(0f, 4 * scale) - pos).getDistance() < 14 * scale -> onFish()
                        else -> selected = null
                    }
                }
            },
        ) {
            val t = frame / 1e9f
            val scale = size.width / PIXEL_W
            val gh = (size.height / scale).toInt()
            val nc = drawContext.canvas.nativeCanvas
            val hour = isl.hour()
            val sunset = !night && hour in 17.5f..20f
            // Agua con olitas de pixel art.
            nc.drawColor(when { night -> 0xFF0E2547.toInt(); sunset -> 0xFF4A6FB5.toInt(); else -> 0xFF3BA7E0.toInt() })
            rectPaint.color = if (night) 0x33FFFFFF else 0x66FFFFFF
            repeat(26) { i ->
                val wy = ((i * 37) % gh).toFloat()
                val wx = (((t * (3 + i % 4) + i * 23) % (PIXEL_W + 10)) - 5).toInt().toFloat()
                nc.drawRect(wx * scale, wy * scale, (wx + 3 + i % 3) * scale, (wy + 1) * scale, rectPaint)
            }
            if (night) {
                rectPaint.color = 0xCCFFFFFF.toInt()
                repeat(40) { i -> if (((t * 2 + i) % 3) > 0.6f) { val sx = (i * 53 % PIXEL_W).toFloat(); val sy = (i * 29 % (gh / 6)).toFloat(); nc.drawRect(sx * scale, sy * scale, (sx + 1) * scale, (sy + 1) * scale, rectPaint) } }
            }
            // Terreno (se genera una vez por tamaño y estilo).
            val g = ground?.takeIf { it.width == PIXEL_W && it.height == gh } ?: islandGround(PIXEL_W, gh, isl.palette).also { ground = it }
            nc.drawPixelBitmap(g, 0f, 0f, scale)
            // Árboles y flores.
            listOf(0.08f to 0.2f, 0.92f to 0.22f, 0.04f to 0.52f, 0.96f to 0.55f, 0.3f to 0.95f, 0.7f to 0.93f, 0.5f to 0.08f).forEachIndexed { i, (x, y) ->
                val b = sprites.getOrPut(if (i % 3 == 2) "flower" else "tree") { pixelArt(if (i % 3 == 2) FLOWER else TREE) }
                nc.drawPixelBitmap(b, (gx(x) - b.width / 2f).toInt() * scale, (gy(y, gh) - b.height).toInt() * scale, scale)
            }
            // Lugares y personajes, de atrás hacia adelante.
            val drawList = mutableListOf<Pair<Float, () -> Unit>>()
            isl.places.forEach { p ->
                val b = sprites.getOrPut(p.key) { spriteFor(p) }
                drawList += gy(p.y, gh) to {
                    val x = gx(p.x); val y = gy(p.y, gh)
                    if (night) { rectPaint.color = 0x44FFD27A; nc.drawCircle(x * scale, (y - b.height / 2f) * scale, 14 * scale, rectPaint) }
                    nc.drawPixelBitmap(b, (x - b.width / 2f).toInt() * scale, (y - b.height).toInt() * scale, scale)
                    val label = (if (editing) "✥ " else "") + if (p.key.startsWith("casa:") || p.key.startsWith("build:")) "${p.emoji} ${p.label}" else p.label
                    namePaint.textSize = 4f * scale; nameShadow.textSize = namePaint.textSize
                    nc.drawText(label, x * scale + scale * 0.5f, (y + 5) * scale + scale * 0.5f, nameShadow)
                    nc.drawText(label, x * scale, (y + 5) * scale, namePaint)
                }
            }
            actors.forEach { a ->
                drawList += (gy(a.y, gh) + 0.1f) to {
                    val walking = a.phase > 0f
                    val bmp = a.frames?.let { if (walking && sin(a.phase) > 0) it.second else it.first }
                    val bob = when { walking -> if (sin(a.phase * 2) > 0) 1 else 0; a.talking -> if (sin(t * 10) > 0) 1 else 0; else -> 0 }
                    val fx = gx(a.x); val fy = gy(a.y, gh)
                    rectPaint.color = 0x55000000
                    nc.drawOval((fx - 5) * scale, (fy - 1) * scale, (fx + 5) * scale, (fy + 1) * scale, rectPaint)
                    if (bmp != null) nc.drawPixelBitmap(bmp, (fx - bmp.width / 2f).toInt() * scale, (fy - bmp.height - bob).toInt() * scale, scale, a.flip, if (a.sleeping) sleepPaint else pixelPaint)
                    else drawParticleText("🙂", fx * scale, fy * scale, 14 * scale, 1f)
                    val top = fy - (bmp?.height ?: 20) - bob
                    namePaint.textSize = 4f * scale; nameShadow.textSize = namePaint.textSize
                    nc.drawText(a.c.name, fx * scale + scale * 0.5f, (fy + 5) * scale + scale * 0.5f, nameShadow)
                    nc.drawText(a.c.name, fx * scale, (fy + 5) * scale, namePaint)
                    val icon = when { a.sleeping -> "💤"; a.talking -> "💬"; else -> a.activity }
                    icon?.let { drawParticleText(it, (fx + 7) * scale, (top - if (a.sleeping) t * 2 % 3 else 0f) * scale, 7 * scale, 1f) }
                    if (a == selected) {
                        rectPaint.color = android.graphics.Color.WHITE; rectPaint.style = Paint.Style.STROKE; rectPaint.strokeWidth = scale
                        nc.drawRect((fx - 8) * scale, (top - 2) * scale, (fx + 8) * scale, (fy + 2) * scale, rectPaint)
                        rectPaint.style = Paint.Style.FILL
                    }
                }
            }
            drawList.sortedBy { it.first }.forEach { it.second() }
            if (sunset) nc.drawColor(0x33FF7A45)
            if (night) nc.drawColor(0x550A1030)
        }

        // Barra de arriba: nombre, reloj y control del tiempo.
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("‹", color = Color.White, fontSize = 22.sp) }
                Column(Modifier.weight(1f)) {
                    Text("🏝️ ${isl.name}", color = Color.White, fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text((if (night) "🌙 " else "☀️ ") + isl.clock() + "  💰${isl.treasury}" + if (thinking) "  🎬…" else "",
                        color = Color.White.copy(alpha = 0.85f), fontFamily = Pixel, fontSize = 12.sp)
                }
                val active = ordersVersion.let { isl.orders.count { it.active } }
                TextButton(onClick = { dialog = "orders" }) { Text(if (active > 0) "📋$active" else "📋", fontSize = 18.sp, color = Color.White) }
                TextButton(onClick = { dialog = "residents" }) { Text("👥", fontSize = 20.sp) }
                TextButton(onClick = { dialog = "news" }) { Text("📰", fontSize = 20.sp) }
                TextButton(onClick = { dialog = "settings" }) { Text("⚙️", fontSize = 20.sp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 12.dp)) {
                listOf(0 to "⏸", 1 to "▶", 6 to "⏩", -1 to "🕐 real").forEach { (v, l) ->
                    PixelChip(l, speed == v) { speed = v; isl.speed = v; isl.save() }
                }
                PixelChip("+1h", false) { isl.minutes += 60; night = isl.isNight(); isl.save() }
            }
        }
        headline?.let {
            Surface(color = Color(0xEE1B1730), shape = RoundedCornerShape(4.dp),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 96.dp, start = 16.dp, end = 16.dp).border(2.dp, Color.White, RoundedCornerShape(4.dp))) {
                Text(it, color = Color.White, fontFamily = Pixel, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), fontSize = 13.sp)
            }
        }
        if (editing) Button(onClick = { editing = false; isl.save() }, modifier = Modifier.align(Alignment.Center)) { Text("✓ Listo (arrastrá los lugares)") }
        if (actors.isEmpty() && events.isEmpty()) {
            Surface(color = Color(0xEE1B1730), shape = RoundedCornerShape(8.dp), modifier = Modifier.align(Alignment.Center).padding(32.dp).clickable { dialog = "residents" }) {
                Text("La isla está vacía 🏝️\n\nTocá 👥 para traer a tus personajes y contar cómo llegan.", color = Color.White, fontFamily = Pixel,
                    modifier = Modifier.padding(20.dp), fontSize = 14.sp)
            }
        }

        // Abajo: cuadro de diálogo con la imagen real, personaje elegido y órdenes.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().navigationBarsPadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            talk?.let { DialogBox(it) { skipLine = true } }
            selected?.let { a -> ResidentCard(isl, a.c, actors.map { it.c }, onChat = { onChat(a.c.id) }, onClose = { selected = null }) }
            if (whoPick.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Lo hacen:", color = Color.White, fontFamily = Pixel, fontSize = 12.sp)
                whoPick.toList().forEach { n -> PixelChip("$n ✕", true) { whoPick.remove(n) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = Color(0xDD1B1730), shape = RoundedCornerShape(8.dp), modifier = Modifier.clickable { dialog = "who" }) {
                    Text("👥", fontSize = 18.sp, modifier = Modifier.padding(10.dp))
                }
                Spacer(Modifier.size(6.dp))
                OutlinedTextField(
                    value = order, onValueChange = { order = it }, singleLine = true,
                    placeholder = { Text("📣 Ordená qué pasa…", fontFamily = Pixel) }, shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).background(Color(0xDD1B1730), RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.size(6.dp))
                Button(onClick = {
                    if (order.isNotBlank()) {
                        isl.orders += Order(System.currentTimeMillis(), order.trim(), whoPick.toList())
                        order = ""; whoPick.clear(); ordersVersion++; isl.save()
                        Sound.play("send")
                        Toast.makeText(ctx, "📋 En la fila (#${isl.orders.count { it.active }}). Tocá 📋 para ver cómo va.", Toast.LENGTH_SHORT).show()
                    }
                }, shape = RoundedCornerShape(8.dp)) { Text("➤") }
            }
        }
    }

    when (dialog) {
        "news" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("📰 Historia de ${isl.name}") },
            text = {
                LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isl.log.isEmpty()) item { Text("Todavía no pasó nada…") }
                    items(isl.log.reversed()) { Text(it, fontSize = 14.sp) }
                    if (isl.fish.isNotEmpty()) item { Text("\n🎣 Tu pesca: " + isl.fish.entries.joinToString("  ") { "${it.key}×${it.value}" }) }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Cerrar") } },
        )
        "orders" -> OrdersDialog(
            isl, ordersVersion, nowDoing, queue.toList(),
            onCancel = { o ->
                if (o.status == Order.RUNNING) cancelRunning = true else { o.status = Order.CANCELLED; o.detail = "Cancelada por vos" }
                ordersVersion++; isl.save()
            },
            onRetry = { o -> isl.orders += Order(System.currentTimeMillis(), o.text, o.who); ordersVersion++; isl.save() },
            onSkip = { cancelRunning = true },
            onClear = { isl.orders.removeAll { !it.active }; ordersVersion++; isl.save() },
            onClose = { dialog = null },
        )
        "who" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("👥 ¿Quiénes lo hacen?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (actors.isEmpty()) Text("Todavía no hay nadie en la isla.")
                    actors.forEach { a ->
                        val n = a.c.name
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { if (n in whoPick) whoPick.remove(n) else whoPick += n }) {
                            androidx.compose.material3.Checkbox(n in whoPick, { if (it) whoPick += n else whoPick.remove(n) })
                            Text(n)
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { dialog = null }) { Text("Listo") } },
            dismissButton = { TextButton(onClick = { whoPick.clear(); dialog = null }) { Text("Que decida la isla") } },
        )
        "residents" -> ResidentsDialog(all, actors.map { it.c.id } + events.filter { it.arrive }.map { it.c.id }, onClose = { dialog = null }) { events += it }
        "settings" -> IslandSettings(isl, night, onEditPlaces = { dialog = null; editing = true; selected = null }) {
            dialog = null; night = isl.isNight(); ground = null
        }
    }
}

@Composable
private fun PixelChip(text: String, on: Boolean, onClick: () -> Unit) =
    Surface(color = if (on) Color(0xFFFF8A70) else Color(0x991B1730), shape = RoundedCornerShape(4.dp), modifier = Modifier.clickable(onClick = onClick)) {
        Text(text, color = Color.White, fontFamily = Pixel, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }

/** Cuadro de diálogo estilo RPG: imagen real del personaje con su emoción + texto que se va escribiendo. */
@Composable
private fun DialogBox(t: Talk, onTap: () -> Unit) {
    val img by produceState<ImageBitmap?>(null, t.c.id, t.emotion) {
        value = withContext(Dispatchers.IO) { t.c.imageFor(t.emotion)?.let { decodeSampled(it, 400)?.asImageBitmap() } }
    }
    var shown by remember(t) { mutableIntStateOf(0) }
    LaunchedEffect(t) { while (shown < t.text.length) { delay(22); shown++ } }
    Row(
        Modifier.fillMaxWidth().background(Color(0xF01B1730), RoundedCornerShape(6.dp)).border(3.dp, Color.White, RoundedCornerShape(6.dp))
            .clickable { if (shown < t.text.length) shown = t.text.length else onTap() }.padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(84.dp, 104.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF2A2245))) {
            img?.let { Image(it, t.c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
        }
        Spacer(Modifier.size(10.dp))
        Column {
            Text("${t.c.name} ${EMOTION_EMOJI[t.emotion].orEmpty()}", color = Color(0xFFFFD27A), fontFamily = Pixel, fontWeight = FontWeight.Bold)
            val styled = androidx.compose.ui.text.buildAnnotatedString {
                splitActions(t.text.take(shown)).forEach { (part, act) ->
                    if (act) withStyle(androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, color = Color(0xFFB9AEDB))) { append(part) }
                    else append(part)
                }
            }
            Text(styled, color = Color.White, fontFamily = Pixel, fontSize = 14.sp, modifier = Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState()))
        }
    }
}

/** Ficha del habitante: dinero (se puede dar o quitar), cosas, relaciones (editables) y chat. */
@Composable
private fun ResidentCard(isl: IslandData, c: Character, residents: List<Character>, onChat: () -> Unit, onClose: () -> Unit) {
    var coins by remember(c.id) { mutableIntStateOf(isl.coins(c.id)) }
    var editRel by remember { mutableStateOf<Character?>(null) }
    var relVersion by remember { mutableIntStateOf(0) }
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xF01B1730)), shape = RoundedCornerShape(6.dp), modifier = Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp))) {
        Column(Modifier.padding(12.dp).heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, fontWeight = FontWeight.Bold, fontFamily = Pixel, fontSize = 18.sp, color = Color.White, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("✕") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("💰 $coins", fontFamily = Pixel, color = Color(0xFFFFD27A), modifier = Modifier.weight(1f))
                listOf(-100, -10, 10, 100).forEach { d ->
                    PixelChip(if (d > 0) "+$d" else "$d", false) { isl.money[c.id] = isl.coins(c.id) + d; coins = isl.coins(c.id); isl.save() }
                }
            }
            isl.items[c.id]?.takeIf { it.isNotEmpty() }?.let { Text("🎒 " + it.joinToString(", "), color = Color.White, fontSize = 13.sp) }
            relVersion.let { }
            residents.filter { it.id != c.id }.forEach { o ->
                val r = isl.rel(c.id, o.id)
                Text("${REL_EMOJI[r.label]} ${o.name}: ${r.label} (${r.score})  ✏️", color = Color.White, fontSize = 14.sp, modifier = Modifier.clickable { editRel = o })
            }
            Button(onClick = onChat, modifier = Modifier.fillMaxWidth()) { Text("💬 Chatear con ${c.name}") }
        }
    }
    editRel?.let { o ->
        val r = isl.rel(c.id, o.id)
        var label by remember(o.id) { mutableStateOf(r.label) }
        var score by remember(o.id) { mutableFloatStateOf(r.score.toFloat()) }
        AlertDialog(
            onDismissRequest = { editRel = null },
            title = { Text("${c.name} y ${o.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Por ejemplo, si en su juego son familia, amigos o rivales.", fontSize = 13.sp)
                    REL_LABELS.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { l -> FilterChip(label == l, { label = l }, { Text("${REL_EMOJI[l]} $l", fontSize = 12.sp) }) } }
                    }
                    Text("Afinidad: ${score.toInt()}")
                    Slider(score, { score = it }, valueRange = -100f..100f)
                }
            },
            confirmButton = { Button(onClick = { r.label = label; r.score = score.toInt(); isl.save(); editRel = null; relVersion++ }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { editRel = null }) { Text("Cancelar") } },
        )
    }
}

/** Traer o sacar personajes, contando cómo llegan o cómo (y de qué humor) se van. */
@Composable
private fun ResidentsDialog(all: List<Character>, inIsland: List<String>, onClose: () -> Unit, onEvent: (Event) -> Unit) {
    var target by remember { mutableStateOf<Character?>(null) }
    var how by remember { mutableStateOf("") }
    var good by remember { mutableStateOf(true) }
    val t = target
    if (t == null) AlertDialog(
        onDismissRequest = onClose,
        title = { Text("👥 Habitantes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (all.isEmpty()) Text("Primero creá personajes en la biblioteca.")
                all.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name, Modifier.weight(1f))
                        if (c.id in inIsland) TextButton(onClick = { target = c; how = ""; good = true }) { Text("Sacar 👋") }
                        else Button(onClick = { target = c; how = "" }) { Text("Traer 🧳") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
    ) else {
        val arriving = t.id !in inIsland
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text(if (arriving) "¿Cómo llega ${t.name}?" else "¿Cómo se va ${t.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(how, { how = it }, minLines = 2,
                        placeholder = { Text(if (arriving) "Ej: llega en barco buscando a Ganyu" else "Ej: se muda a Liyue para trabajar") })
                    if (!arriving) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(good, { good = true }, { Text("😊 De buenas") })
                        FilterChip(!good, { good = false }, { Text("😠 De malas") })
                    }
                }
            },
            confirmButton = { Button(onClick = { onEvent(Event(arriving, t, how.trim(), good)); target = null; onClose() }) { Text(if (arriving) "Traer" else "Despedir") } },
            dismissButton = { TextButton(onClick = { target = null }) { Text("Volver") } },
        )
    }
}

@Composable
private fun IslandSettings(isl: IslandData, night: Boolean, onEditPlaces: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(isl.name) }
    var palette by remember { mutableStateOf(isl.palette) }
    var treasury by remember { mutableIntStateOf(isl.treasury) }
    var music by remember { mutableStateOf(Sound.musicOn) }
    var sfx by remember { mutableStateOf(Sound.sfxOn) }
    fun save() { isl.name = name.trim().ifEmpty { isl.name }; isl.palette = palette; isl.treasury = treasury; isl.save() }
    AlertDialog(
        onDismissRequest = { save(); onClose() },
        title = { Text("⚙️ Personalizar isla") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre de la isla") }, singleLine = true)
                Text("Estilo", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("tropical" to "🌴", "otoño" to "🍂", "nieve" to "❄️").forEach { (k, l) -> FilterChip(palette == k, { palette = k }, { Text("$l $k") }) }
                }
                Text("💰 Tesoro de la isla: $treasury", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-500, -100, 100, 500).forEach { d -> FilterChip(false, { treasury += d }, { Text(if (d > 0) "+$d" else "$d") }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("🎵 Música", Modifier.weight(1f)); Switch(music, { music = it; Sound.setMusic(ctx, it, night) }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("🔊 Sonidos", Modifier.weight(1f)); Switch(sfx, { sfx = it; Sound.setSfx(ctx, it) }) }
                TextButton(onClick = { save(); onEditPlaces() }) { Text("✥ Mover lugares y construcciones") }
            }
        },
        confirmButton = { Button(onClick = { save(); onClose() }) { Text("Guardar") } },
    )
}

/** Fila de órdenes: qué está pasando ahora, qué escenas vienen, y cada orden con su estado (cancelar o repetir). */
@Composable
private fun OrdersDialog(
    isl: IslandData, version: Int, nowDoing: String?, upcoming: List<Scene>,
    onCancel: (Order) -> Unit, onRetry: (Order) -> Unit, onSkip: () -> Unit, onClear: () -> Unit, onClose: () -> Unit,
) {
    version.let { } // se vuelve a dibujar cuando cambia una orden
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("📋 Órdenes y acciones") },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text("🎬 Ahora", fontWeight = FontWeight.Bold)
                    Text(nowDoing ?: "Paseando por la isla…", fontSize = 14.sp)
                    if (nowDoing != null) TextButton(onClick = onSkip) { Text("⏭ Saltar esta escena") }
                }
                if (upcoming.isNotEmpty()) {
                    item { Text("🔜 Después", fontWeight = FontWeight.Bold) }
                    items(upcoming) { sc -> Text("• ${sc.activity} · ${sc.who.joinToString(", ")}", fontSize = 14.sp) }
                }
                item { Text("📣 Tus órdenes", fontWeight = FontWeight.Bold) }
                if (isl.orders.isEmpty()) item { Text("Todavía no diste ninguna. Escribila abajo; podés elegir quiénes la hacen con 👥.", fontSize = 14.sp) }
                items(isl.orders.reversed(), key = { it.id }) { o ->
                    val icon = when (o.status) { Order.QUEUED -> "⏳"; Order.RUNNING -> "🎬"; Order.DONE -> "✅"; Order.FAILED -> "⚠️"; else -> "🚫" }
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2A2245))) {
                        Column(Modifier.padding(10.dp)) {
                            Text("$icon ${o.text}", fontWeight = FontWeight.SemiBold, color = Color.White)
                            if (o.who.isNotEmpty()) Text("👥 ${o.who.joinToString()}", fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
                            Text(o.status + if (o.detail.isNotBlank()) " · ${o.detail}" else "", fontSize = 12.sp, color = Color(0xFFFFD27A))
                            Row {
                                if (o.active) TextButton(onClick = { onCancel(o) }) { Text("✕ Cancelar") }
                                else TextButton(onClick = { onRetry(o) }) { Text("⟳ Repetir") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        dismissButton = { TextButton(onClick = onClear) { Text("Limpiar terminadas") } },
    )
}
