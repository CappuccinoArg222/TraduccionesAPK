package com.ejemplo.personajes

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Tema oscuro acogedor: noche violeta con acentos coral y lavanda.
private val Cream = Color(0xFF14111F)    // fondo
private val Coral = Color(0xFFFF8A70)
private val Peach = Color(0xFF3A2E4D)    // contenedores
private val Lavender = Color(0xFFA99BFF)
private val Lilac = Color(0xFF251F38)
private val Ink = Color(0xFFEEE8FF)      // texto
private val CardBg = Color(0xFF211C33)

@Composable
fun CozyTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Coral, onPrimary = Color(0xFF2A1410), primaryContainer = Peach, onPrimaryContainer = Ink,
        secondary = Lavender, onSecondary = Color(0xFF1A1433), secondaryContainer = Lilac, onSecondaryContainer = Ink,
        background = Cream, onBackground = Ink, surface = CardBg, onSurface = Ink, surfaceVariant = Lilac, onSurfaceVariant = Ink.copy(alpha = 0.75f),
    ),
    shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)),
    content = content,
)

private sealed interface Screen {
    data object Library : Screen
    data object Create : Screen
    data class Chat(val id: String) : Screen
    data class Edit(val id: String) : Screen
    data class Images(val id: String) : Screen
    data object Islands : Screen
    data object Island : Screen
    data object Fishing : Screen
}

@Composable
fun App() {
    var screen by remember { mutableStateOf<Screen>(Screen.Library) }
    when (val s = screen) {
        Screen.Library -> Library(onCreate = { screen = Screen.Create }, onOpen = { screen = Screen.Chat(it) }, onIsland = { screen = Screen.Islands })
        Screen.Create -> Create(onBack = { screen = Screen.Library }, onDone = { screen = Screen.Chat(it) })
        is Screen.Chat -> Chat(s.id, onBack = { screen = Screen.Library }, onEdit = { screen = Screen.Edit(s.id) })
        is Screen.Edit -> Edit(s.id, onBack = { screen = Screen.Chat(s.id) }, onDeleted = { screen = Screen.Library }, onSearch = { screen = Screen.Images(s.id) })
        is Screen.Images -> ImageSearch(Characters.get(LocalContext.current, s.id), onBack = { screen = Screen.Edit(s.id) })
        Screen.Islands -> IslandsScreen(onBack = { screen = Screen.Library }, onOpen = { screen = Screen.Island })
        Screen.Island -> IslandScreen(onBack = { screen = Screen.Islands }, onChat = { screen = Screen.Chat(it) }, onFish = { screen = Screen.Fishing })
        Screen.Fishing -> FishingGame(onBack = { screen = Screen.Island })
    }
}

@Composable
private fun Thumb(file: File?, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val img by produceState<ImageBitmap?>(null, file?.path) {
        value = file?.let { withContext(Dispatchers.IO) { decodeSampled(it, 512)?.asImageBitmap() } }
    }
    Box(modifier.background(Peach), contentAlignment = Alignment.Center) {
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = contentScale, alignment = Alignment.TopCenter) } ?: Text("🎭", fontSize = 32.sp)
    }
}

// ---------- Biblioteca ----------

@Composable
private fun Library(onCreate: () -> Unit, onOpen: (String) -> Unit, onIsland: () -> Unit) {
    val ctx = LocalContext.current
    val version by Characters.version.collectAsState()
    val list = remember(version) { Characters.all(ctx) }
    var key by remember { mutableStateOf(Settings.key(ctx)) }
    var showKey by remember { mutableStateOf(key.isEmpty()) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreate, containerColor = Coral, contentColor = Color.White,
                text = { Text("Nuevo personaje", fontWeight = FontWeight.SemiBold) }, icon = { Text("✨", fontSize = 18.sp) },
            )
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(pad).statusBarsPadding(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mis personajes 🎭", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showKey = !showKey }) { Text("🔑 Clave") }
                }
            }
            if (list.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Card(
                    Modifier.clickable(onClick = onIsland),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                ) {
                    Box(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFF1E88C9), Color(0xFF7BC96F))), RoundedCornerShape(20.dp)).padding(18.dp)) {
                        Column {
                            Text("🏝️ Mis islas", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.White)
                            Text("Llevalos a vivir: se hacen amigos, pelean, se enamoran, trabajan y construyen", fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f))
                        }
                    }
                }
            }
            if (showKey) item(span = { GridItemSpan(maxLineSpan) }) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Clave de Google (opcional)", fontWeight = FontWeight.Bold)
                        Text("Todo funciona sin clave. Con una clave de Gemini (gratis en aistudio.google.com) los personajes hablan mucho más natural.", fontSize = 14.sp)
                        OutlinedTextField(
                            value = key, onValueChange = { key = it; Settings.setKey(ctx, it) },
                            placeholder = { Text("Pegala acá") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                        )
                        var otherUrl by remember { mutableStateOf(Settings.otherUrl(ctx)) }
                        var otherModel by remember { mutableStateOf(Settings.otherModel(ctx)) }
                        var otherKey by remember { mutableStateOf(Settings.otherKey(ctx)) }
                        var otherAll by remember { mutableStateOf(Settings.otherForAll(ctx)) }
                        fun saveOther() = Settings.setOther(ctx, otherUrl, otherModel, otherKey)
                        Text("🤖 Grok u otra IA (compatible con OpenAI)", fontWeight = FontWeight.SemiBold)
                        Text("Se usa para el rol +18 con personajes adultos (y para todo si no hay clave de Gemini).", fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { otherUrl = "https://api.x.ai/v1"; otherModel = "grok-4"; saveOther() }, colors = ButtonDefaults.buttonColors(containerColor = Lavender)) { Text("Usar Grok") }
                            TextButton(onClick = { otherUrl = ""; otherModel = ""; otherKey = ""; saveOther() }) { Text("Quitar") }
                        }
                        OutlinedTextField(otherKey, { otherKey = it; saveOther() }, placeholder = { Text("Clave de Grok (console.x.ai)") },
                            singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(otherUrl, { otherUrl = it; saveOther() }, placeholder = { Text("https://api.x.ai/v1") },
                            singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(otherModel, { otherModel = it; saveOther() }, placeholder = { Text("Modelo (ej: grok-4)") },
                            singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Usar esta IA para todo (chat normal e isla)", fontSize = 14.sp, modifier = Modifier.weight(1f))
                            androidx.compose.material3.Switch(otherAll, { otherAll = it; Settings.setOtherForAll(ctx, it) })
                        }
                        var adult by remember { mutableStateOf(Settings.adult(ctx)) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("🔞 Contenido +18", fontWeight = FontWeight.SemiBold)
                                Text("Solo con personajes marcados como adultos en Personalizar. Nunca contenido sexual con menores.", fontSize = 12.sp)
                            }
                            androidx.compose.material3.Switch(adult, { adult = it; Settings.setAdult(ctx, it) })
                        }
                    }
                }
            }
            if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🌸", fontSize = 56.sp)
                    Text("Todavía no hay personajes", fontWeight = FontWeight.Bold)
                    Text("Tocá \"Nuevo personaje\": subí sus imágenes, pegá el link de su wiki o contame cómo es.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                }
            }
            items(list, key = { it.id }) { c ->
                Card(Modifier.clickable { onOpen(c.id) }, colors = CardDefaults.cardColors(containerColor = CardBg), elevation = CardDefaults.cardElevation(2.dp)) {
                    Thumb(c.imageFor("feliz"), Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(20.dp)))
                    Column(Modifier.padding(12.dp)) {
                        Text(c.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(c.tagline, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                    }
                }
            }
        }
    }
}

// ---------- Crear ----------

@Composable
private fun Create(onBack: () -> Unit, onDone: (String) -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var wiki by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var userName by remember { mutableStateOf("") }
    val images = remember { mutableStateListOf<Uri>() }
    var step by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(40)) { images += it }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Volver") }
            Text("Nuevo personaje ✨", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(name, { name = it }, label = { Text("Nombre del personaje") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
        Text("Imágenes", fontWeight = FontWeight.SemiBold)
        Text("Mientras más expresiones distintas (feliz, enojado, saludando…), más vivo se ve el avatar.", fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(images) { u ->
                val bmp by produceState<ImageBitmap?>(null, u) {
                    value = withContext(Dispatchers.IO) {
                        ctx.contentResolver.openInputStream(u)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) }?.asImageBitmap()
                    }
                }
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).background(Peach).clickable { images.remove(u) }) {
                    bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Text("✕", color = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(Color.Black.copy(alpha = 0.4f), CircleShape).padding(horizontal = 6.dp))
                }
            }
            item {
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).border(2.dp, Lavender, RoundedCornerShape(16.dp))
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    contentAlignment = Alignment.Center) { Text("＋", fontSize = 28.sp, color = Lavender) }
            }
        }
        OutlinedTextField(wiki, { wiki = it }, label = { Text("Link de la wiki (opcional)") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(notes, { notes = it }, label = { Text("Contame cómo es (opcional)") },
            placeholder = { Text("Personalidad, cómo habla, su historia, cómo te trata…") },
            minLines = 4, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(userName, { userName = it }, label = { Text("¿Cómo te llama a vos?") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        Button(
            enabled = step == null && name.isNotBlank(),
            onClick = {
                val key = Settings.key(ctx)
                scope.launch {
                    val c = Character(Characters.newDir(ctx))
                    try {
                        c.name = name.trim(); c.userName = userName.trim()
                        withContext(Dispatchers.IO) { Characters.addImages(ctx, c, images.toList()) }
                        var wikiText = ""
                        if (wiki.isNotBlank()) {
                            step = "Leyendo la wiki…"
                            wikiText = runCatching { Gemini.fetchPage(wiki) }.getOrElse {
                                Toast.makeText(ctx, "No pude abrir la wiki, sigo con lo demás", Toast.LENGTH_SHORT).show(); ""
                            }
                        }
                        step = "Conociendo a ${c.name}…"
                        // Con Gemini la ficha sale mucho más completa; sin clave (o si falla) se arma con tus notas y la wiki.
                        val o = runCatching {
                            if (!Settings.hasAi(ctx)) null else Gemini.buildSheet(key, c.name, wikiText, notes, c.userName, c.images())
                                .let { j -> j.keys().asSequence().associateWith { j.getString(it) } }
                        }.getOrNull() ?: Offline.sheet(c.name, wikiText, notes, c.userName)
                        c.tagline = o["tagline"].orEmpty(); c.personality = o["personality"].orEmpty(); c.speech = o["speech"].orEmpty()
                        c.background = o["background"].orEmpty(); c.relationship = o["relationship"].orEmpty()
                        c.likes = o["likes"].orEmpty(); c.greeting = o["greeting"].orEmpty()
                        if (c.images().isNotEmpty()) {
                            step = "Recortando y mirando sus expresiones…"
                            learnImages(ctx, c, c.images())
                        }
                        c.save()
                        Sound.play("sparkle")
                        onDone(c.id)
                    } catch (e: Exception) {
                        c.dir.deleteRecursively()
                        Toast.makeText(ctx, "No pude crear el personaje: ${e.message}", Toast.LENGTH_LONG).show()
                    } finally {
                        step = null
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp),
        ) {
            if (step != null) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                Text("  $step")
            } else Text("✨  Crear personaje", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------- Chat ----------

@Composable
private fun Chat(id: String, onBack: () -> Unit, onEdit: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by Characters.version.collectAsState()
    val c = remember(id, version) { Characters.get(ctx, id) }
    val messages = remember(id) {
        mutableStateListOf<Message>().apply {
            addAll(c.chat().ifEmpty { listOf(Message(false, c.greeting.ifBlank { "*te mira* Hola." }, "saluda")) })
        }
    }
    var emotion by remember(id) { mutableStateOf(messages.lastOrNull { !it.fromUser }?.emotion ?: "neutral") }
    var tick by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(id) { Sound.startMusic(Island.isNight()); Cutout.ensure(c) }
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex) }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || thinking) return
        input = ""
        Sound.play("send")
        messages += Message(true, text)
        c.saveChat(messages)
        thinking = true
        scope.launch {
            try {
                val key = Settings.key(ctx)
                val answer = if (!Settings.hasAi(ctx)) { delay(250L + kotlin.random.Random.nextLong(350)); Offline.reply(c, messages.toList()) }
                    else runCatching { Gemini.reply(key, c, messages.toList()) }.getOrElse {
                        Toast.makeText(ctx, "Gemini no respondió; contesto en modo sin conexión", Toast.LENGTH_SHORT).show()
                        Offline.reply(c, messages.toList())
                    }
                // Recuerdos simples sin Gemini (gustos, edad, nombre).
                Offline.learn(c, text).takeIf { it.isNotEmpty() }?.let { c.memories += it; c.save() }
                messages += answer
                c.saveChat(messages)
                emotion = answer.emotion
                tick++
                // Cada 10 mensajes tuyos, guardar en su memoria lo importante que pasó.
                if (Settings.hasAi(ctx) && messages.count { it.fromUser } % 10 == 0) launch {
                    runCatching { Gemini.newMemories(key, c, messages.takeLast(24)) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let {
                        val fresh = Characters.get(ctx, id)
                        fresh.memories += it
                        fresh.save()
                        Toast.makeText(ctx, "💭 ${c.name} recordará esto", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(ctx, "No pude responder: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                thinking = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A1F4A), Cream))).imePadding()) {
        Row(Modifier.statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹") }
            Column(Modifier.weight(1f)) {
                Text(c.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (thinking) "escribiendo…" else "${EMOTION_EMOJI[emotion]} $emotion", fontSize = 13.sp, color = Coral)
            }
            TextButton(onClick = onEdit) { Text("⚙️ Personalizar") }
        }
        Avatar(c, emotion, tick, Modifier.fillMaxWidth().weight(0.42f).padding(horizontal = 24.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(0.58f).background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(messages) { m -> Bubble(m) }
            if (thinking) item { Text("${c.name} está escribiendo…", fontStyle = FontStyle.Italic, color = Lavender, fontSize = 14.sp) }
        }
        Row(Modifier.background(CardBg).navigationBarsPadding().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, placeholder = { Text("Escribile a ${c.name}… (*acciones* entre asteriscos)") },
                maxLines = 4, shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(8.dp))
            Button(onClick = ::send, enabled = !thinking && input.isNotBlank(), shape = CircleShape, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(52.dp)) {
                Text("➤", fontSize = 20.sp)
            }
        }
    }
}

private val LocalContentColorAlpha = Color(0xFFB9AEDB)

@Composable
private fun Bubble(m: Message) {
    val text = buildAnnotatedString {
        splitActions(m.text).forEach { (part, action) ->
            if (action) withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = LocalContentColorAlpha)) { append(part) } else append(part)
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            color = if (m.fromUser) Coral else CardBg,
            contentColor = if (m.fromUser) Color(0xFF2A1410) else Ink,
            shape = RoundedCornerShape(20.dp, 20.dp, if (m.fromUser) 4.dp else 20.dp, if (m.fromUser) 20.dp else 4.dp),
            shadowElevation = 1.dp,
            modifier = Modifier.widthIn(max = 320.dp),
        ) { Text(text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), fontSize = 15.sp) }
    }
}

// ---------- Personalizar ----------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Edit(id: String, onBack: () -> Unit, onDeleted: () -> Unit, onSearch: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val version by Characters.version.collectAsState()
    val c = remember(id) { Characters.get(ctx, id) }
    var name by remember { mutableStateOf(c.name) }
    var tagline by remember { mutableStateOf(c.tagline) }
    var personality by remember { mutableStateOf(c.personality) }
    var speech by remember { mutableStateOf(c.speech) }
    var background by remember { mutableStateOf(c.background) }
    var relationship by remember { mutableStateOf(c.relationship) }
    var likes by remember { mutableStateOf(c.likes) }
    var greeting by remember { mutableStateOf(c.greeting) }
    var userName by remember { mutableStateOf(c.userName) }
    val memories = remember { mutableStateListOf<String>().apply { addAll(c.memories) } }
    var newMemory by remember { mutableStateOf("") }
    var choosingFor by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) } // "chat", "memory" o "delete"
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(40)) { uris ->
        scope.launch {
            val files = withContext(Dispatchers.IO) { Characters.addImages(ctx, c, uris) }
            Toast.makeText(ctx, "Recortando y mirando sus expresiones…", Toast.LENGTH_SHORT).show()
            learnImages(ctx, c, files)
        }
    }

    val images = remember(version) { c.images() }

    fun save() {
        c.name = name.trim().ifEmpty { c.name }; c.tagline = tagline; c.personality = personality; c.speech = speech
        c.background = background; c.relationship = relationship; c.likes = likes; c.greeting = greeting; c.userName = userName.trim()
        c.memories = memories.toMutableList()
        c.save()
    }

    @Composable
    fun Field(label: String, value: String, onChange: (String) -> Unit, lines: Int = 3) =
        OutlinedTextField(value, onChange, label = { Text(label) }, minLines = lines, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Volver") }
            Text("Personalizar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = { save(); Toast.makeText(ctx, "Guardado ✓", Toast.LENGTH_SHORT).show(); onBack() }) { Text("Guardar") }
        }

        Section("🎭 Imágenes por emoción")
        Text("Tocá una emoción para elegir qué imagen muestra.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        Button(onClick = { save(); onSearch() }, colors = ButtonDefaults.buttonColors(containerColor = Lavender)) { Text("🔎 Buscar imágenes en Google o Pinterest") }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(EMOTIONS) { e ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { choosingFor = e }) {
                    Thumb(remember(version, e) { c.imageFor(e) }, Modifier.size(76.dp, 96.dp).clip(RoundedCornerShape(14.dp)))
                    Text("${EMOTION_EMOJI[e]} $e", fontSize = 12.sp)
                }
            }
            item {
                Box(Modifier.size(76.dp, 96.dp).clip(RoundedCornerShape(14.dp)).border(2.dp, Lavender, RoundedCornerShape(14.dp))
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    contentAlignment = Alignment.Center) { Text("＋\nimagen", textAlign = TextAlign.Center, color = Lavender, fontSize = 13.sp) }
            }
        }

        Section("📝 Ficha")
        Field("Nombre", name, { name = it }, 1)
        Field("Quién es", tagline, { tagline = it }, 1)
        Field("Personalidad y actitudes", personality, { personality = it }, 4)
        Field("Cómo habla", speech, { speech = it })
        Field("Historia", background, { background = it }, 4)
        Field("Relación con vos", relationship, { relationship = it })
        Field("Gustos", likes, { likes = it })
        Field("Saludo inicial", greeting, { greeting = it })
        Field("Cómo te llama a vos", userName, { userName = it }, 1)
        var adult by remember { mutableStateOf(c.adult) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { adult = !adult; c.adult = adult }) {
            androidx.compose.material3.Checkbox(adult, { adult = it; c.adult = it })
            Text("Es una persona adulta (18+). Solo así puede tener contenido +18.", fontSize = 14.sp)
        }

        Section("💭 Memoria")
        Text("Lo que ${c.name} recuerda de ustedes. Se agrega solo mientras charlan; podés editarlo.", fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        memories.forEachIndexed { i, mem ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(mem, { memories[i] = it }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                TextButton(onClick = { memories.removeAt(i) }) { Text("✕", color = Coral) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newMemory, { newMemory = it }, placeholder = { Text("Agregar un recuerdo…") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
            TextButton(onClick = { if (newMemory.isNotBlank()) { memories += newMemory.trim(); newMemory = "" } }) { Text("＋") }
        }

        Section("⚠️ Opciones")
        OutlinedOption("🔄  Empezar la conversación de nuevo") { confirm = "chat" }
        OutlinedOption("🧹  Borrar toda la memoria") { confirm = "memory" }
        OutlinedOption("🗑  Eliminar personaje", Coral) { confirm = "delete" }
        Spacer(Modifier.height(24.dp))
    }

    choosingFor?.let { e ->
        AlertDialog(
            onDismissRequest = { choosingFor = null },
            title = { Text("Imagen para ${EMOTION_EMOJI[e]} $e") },
            text = {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(images) { f ->
                        Thumb(f, Modifier.size(90.dp, 120.dp).clip(RoundedCornerShape(14.dp))
                            .border(if (c.emotionImages[e] == f.name) 3.dp else 0.dp, Coral, RoundedCornerShape(14.dp))
                            .clickable { c.emotionImages[e] = f.name; save(); choosingFor = null })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingFor = null }) { Text("Listo") } },
        )
    }

    confirm?.let { what ->
        val (title, body) = when (what) {
            "chat" -> "¿Empezar de nuevo?" to "Se borra la conversación. La ficha y la memoria se mantienen."
            "memory" -> "¿Borrar la memoria?" to "${c.name} va a olvidar todo lo que recordaba de ustedes."
            else -> "¿Eliminar a ${c.name}?" to "Se borran su ficha, imágenes, memoria y conversación. No se puede deshacer."
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(title) }, text = { Text(body) },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = Coral), onClick = {
                    when (what) {
                        "chat" -> { c.clearChat(); Toast.makeText(ctx, "Conversación reiniciada", Toast.LENGTH_SHORT).show() }
                        "memory" -> { memories.clear(); save() }
                        else -> { Characters.delete(c); onDeleted() }
                    }
                    confirm = null
                }) { Text("Sí") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Section(title: String) = Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun OutlinedOption(text: String, color: Color = Ink, onClick: () -> Unit) =
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = CardBg)) {
        Text(text, color = color, modifier = Modifier.padding(16.dp))
    }
