package com.ejemplo.traductorpantalla

import android.app.Activity
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// Paleta acogedora: crema, durazno y lavanda.
private val Cream = Color(0xFFFFF7EF)
private val Coral = Color(0xFFE07A5F)
private val Peach = Color(0xFFFFE3D8)
private val Lavender = Color(0xFF9D8DF1)
private val Lilac = Color(0xFFECE8FF)
private val Ink = Color(0xFF3D3550)

@Composable
fun CozyTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(
        primary = Coral, onPrimary = Color.White, primaryContainer = Peach, onPrimaryContainer = Ink,
        secondary = Lavender, onSecondary = Color.White, secondaryContainer = Lilac, onSecondaryContainer = Ink,
        background = Cream, onBackground = Ink, surface = Color.White, onSurface = Ink, surfaceVariant = Lilac,
    ),
    shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)),
    content = content,
)

class UiState {
    var tab by mutableIntStateOf(0)
    var openFolder by mutableStateOf<Library.Folder?>(null)
    var askName by mutableStateOf(false)
}

@Composable
fun App(state: UiState, onOpenBubble: () -> Unit) {
    val folder = state.openFolder
    if (folder != null) {
        Reader(folder) { state.openFolder = null }
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(
                    selected = state.tab == 0, onClick = { state.tab = 0 },
                    icon = { Text("🫧", fontSize = 22.sp) }, label = { Text("Abrir globo") },
                )
                NavigationBarItem(
                    selected = state.tab == 1, onClick = { state.tab = 1 },
                    icon = { Text("📚", fontSize = 22.sp) }, label = { Text("Biblioteca") },
                )
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            if (state.tab == 0) BubbleTab(onOpenBubble) else LibraryTab(state)
        }
    }
    if (state.askName) NameDialog(state)
}

@Composable
private fun BubbleTab(onOpenBubble: () -> Unit) {
    val ctx = LocalContext.current
    var script by remember { mutableStateOf(Settings.script(ctx)) }
    var key by remember { mutableStateOf(Settings.key(ctx)) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Hola ✨", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Capturá las páginas de tu manga con el globo y leelas traducidas en tu biblioteca.",
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        )
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Cómo se usa", fontWeight = FontWeight.Bold)
                Tip("👆", "1 toque", "saca una captura (se numeran en orden)")
                Tip("👆👆👆", "3 toques", "se pone amarillo y guarda todo en tu biblioteca")
                Tip("✋", "Arrastrar a la ✕", "cierra el globo")
            }
        }
        Text("Idioma del manga", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("latin" to "Inglés", "ja" to "Japonés", "ko" to "Coreano").forEach { (k, label) ->
                FilterChip(selected = script == k, onClick = { script = k; Settings.setScript(ctx, k) }, label = { Text(label) })
            }
        }
        Text("Clave de Google (opcional)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = key,
            onValueChange = { key = it; Settings.setKey(ctx, it) },
            placeholder = { Text("Pegala acá para traducir con Gemini") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            supportingText = { Text("Gratis en aistudio.google.com. Sin clave se usa el traductor del celular.") },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onOpenBubble,
            modifier = Modifier.fillMaxWidth().height(58.dp),
            shape = RoundedCornerShape(29.dp),
        ) { Text("🫧  Abrir globo", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun Tip(emoji: String, title: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 20.sp, modifier = Modifier.width(64.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun LibraryTab(state: UiState) {
    val ctx = LocalContext.current
    val version by Library.version.collectAsState()
    val folders = remember(version) { Library.folders(ctx) }
    val pending = remember(version) { Library.pending(ctx).size }
    var menuFor by remember { mutableStateOf<Library.Folder?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Biblioteca 📚", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        if (pending > 0) item(span = { GridItemSpan(maxLineSpan) }) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("📸 $pending capturas nuevas", fontWeight = FontWeight.Bold)
                        Text("Guardalas en una carpeta para traducirlas", fontSize = 14.sp)
                    }
                    Button(onClick = { state.askName = true }, colors = ButtonDefaults.buttonColors(containerColor = Lavender)) {
                        Text("Guardar")
                    }
                }
            }
        }
        if (folders.isEmpty() && pending == 0) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("🌙", fontSize = 56.sp)
                Text("Tu biblioteca está vacía", fontWeight = FontWeight.Bold)
                Text(
                    "Abrí el globo, tocalo en cada página de tu manga y después tocalo 3 veces para guardarlas acá.",
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                )
            }
        }
        items(folders, key = { it.id }) { f ->
            FolderCard(f, version, onOpen = {
                Library.translateMissing(ctx, f)
                state.openFolder = f
            }, onLongPress = { menuFor = f })
        }
    }
    menuFor?.let { FolderMenu(it) { menuFor = null } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCard(f: Library.Folder, version: Int, onOpen: () -> Unit, onLongPress: () -> Unit) {
    val pages = remember(version) { f.originals }
    val done = remember(version) { f.translatedCount() }
    val cover = pages.firstOrNull()?.let { f.translated(it).takeIf(File::exists) ?: it }
    val thumb by produceState<ImageBitmap?>(null, cover?.path, version) {
        value = cover?.let { file ->
            withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
            }
        }
    }
    Card(
        modifier = Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongPress),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(20.dp)).background(Peach)) {
            thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                ?: Text("📁", fontSize = 40.sp, modifier = Modifier.align(Alignment.Center))
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(f.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (done < pages.size) {
                Text(
                    if (Library.isTranslating(f)) "Traduciendo $done/${pages.size}…" else "$done/${pages.size} traducidas",
                    fontSize = 13.sp, color = Coral,
                )
                LinearProgressIndicator(
                    progress = { if (pages.isEmpty()) 0f else done.toFloat() / pages.size },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                    color = Coral, trackColor = Peach,
                )
            } else {
                Text("${pages.size} páginas ✓", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun NameDialog(state: UiState) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("Capítulo ${Library.folders(ctx).size + 1}") }
    AlertDialog(
        onDismissRequest = { state.askName = false },
        title = { Text("Nueva carpeta 📁") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${Library.pending(ctx).size} capturas se van a traducir en orden.")
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nombre") }, shape = RoundedCornerShape(16.dp))
            }
        },
        confirmButton = {
            Button(onClick = {
                val f = Library.createFromPending(ctx, name.trim().ifEmpty { "Sin nombre" })
                Library.translateMissing(ctx, f)
                state.askName = false
            }) { Text("Guardar y traducir") }
        },
        dismissButton = { TextButton(onClick = { state.askName = false }) { Text("Más tarde") } },
    )
}

@Composable
private fun FolderMenu(f: Library.Folder, onClose: () -> Unit) {
    var name by remember { mutableStateOf(f.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("¿Eliminar \"${f.name}\"?") },
            text = { Text("Se borran las capturas y sus traducciones. No se puede deshacer.") },
            confirmButton = {
                Button(onClick = { Library.delete(f); onClose() }, colors = ButtonDefaults.buttonColors(containerColor = Coral)) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Carpeta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nombre") }, shape = RoundedCornerShape(16.dp))
                TextButton(onClick = { confirmDelete = true }) { Text("🗑  Eliminar carpeta", color = Coral) }
            }
        },
        confirmButton = { Button(onClick = { Library.rename(f, name.trim().ifEmpty { f.name }); onClose() }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
    )
}

/** Lector de manga: tocar el lado derecho = página siguiente, izquierdo = anterior, centro = mostrar/ocultar barra. */
@Composable
private fun Reader(f: Library.Folder, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val version by Library.version.collectAsState()
    val pages = remember(version) { f.originals }
    var page by rememberSaveable(f.id) { mutableIntStateOf(0) }
    var showBar by remember { mutableStateOf(true) }
    val view = LocalView.current

    // Pantalla completa y sin apagarse mientras leés.
    DisposableEffect(Unit) {
        val window = (view.context as Activity).window
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = false
        }
    }

    if (pages.isEmpty()) { LaunchedEffect(Unit) { onBack() }; return }
    val current = pages[page.coerceIn(0, pages.lastIndex)]
    val tr = f.translated(current)
    val ready = remember(version, current) { tr.exists() }
    val image by produceState<ImageBitmap?>(null, current.path, ready) {
        val file = if (ready) tr else current
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(pages.size) {
            detectTapGestures { pos ->
                when {
                    pos.x > size.width * 0.65f -> page = (page + 1).coerceAtMost(pages.lastIndex)
                    pos.x < size.width * 0.35f -> page = (page - 1).coerceAtLeast(0)
                    else -> showBar = !showBar
                }
            }
        },
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        if (!ready) {
            Surface(
                color = Coral.copy(alpha = 0.92f), shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
            ) {
                Text(
                    if (Library.isTranslating(f)) "Traduciendo esta página…" else "Sin traducir",
                    color = Color.White, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }
        AnimatedVisibility(showBar, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack) { Text("‹ Volver", color = Color.White, fontSize = 16.sp) }
                Text(f.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${page + 1} / ${pages.size}", color = Color.White, modifier = Modifier.padding(end = 12.dp))
            }
        }
    }
}
