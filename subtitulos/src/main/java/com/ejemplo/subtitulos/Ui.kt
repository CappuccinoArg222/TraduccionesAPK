package com.ejemplo.subtitulos

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.net.Uri
import android.util.TypedValue
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Misma paleta acogedora que Globo Manga: crema, durazno y lavanda.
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

@Composable
fun App() {
    var playing by remember { mutableStateOf<Videos.Video?>(null) }
    playing?.let { Player(it) { playing = null }; return }
    Library(onPlay = { playing = it })
}

@Composable
private fun Library(onPlay: (Videos.Video) -> Unit) {
    val ctx = LocalContext.current
    val version by Videos.version.collectAsState()
    val videos = remember(version) { Videos.all(ctx) }
    var key by remember { mutableStateOf(Settings.key(ctx)) }
    var showKey by remember { mutableStateOf(key.isEmpty()) }
    var menuFor by remember { mutableStateOf<Videos.Video?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) Videos.add(ctx, uris)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { pick.launch(arrayOf("video/*")) },
                containerColor = Coral, contentColor = Color.White,
                text = { Text("Agregar videos", fontWeight = FontWeight.SemiBold) },
                icon = { Text("＋", fontSize = 20.sp, color = Color.White) },
            )
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(pad).statusBarsPadding(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mis videos 🎬", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showKey = !showKey }) { Text("🔑 Clave") }
                }
            }
            if (showKey) item(span = { GridItemSpan(maxLineSpan) }) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Clave de Google (Gemini)", fontWeight = FontWeight.Bold)
                        Text("Hace falta para escuchar y traducir el audio. Se saca gratis en aistudio.google.com.", fontSize = 14.sp)
                        OutlinedTextField(
                            value = key, onValueChange = { key = it; Settings.setKey(ctx, it) },
                            placeholder = { Text("Pegala acá") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (videos.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 64.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("🍿", fontSize = 56.sp)
                    Text("Todavía no hay videos", fontWeight = FontWeight.Bold)
                    Text(
                        "Tocá \"Agregar videos\" o compartí un video desde la galería con Globo Subs. Se subtitula al español solo.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    )
                }
            }
            items(videos, key = { it.id }) { v ->
                VideoCard(v, version, onOpen = {
                    when {
                        v.ready -> onPlay(v)
                        Videos.isWorking(v) -> Toast.makeText(ctx, "Todavía se está subtitulando ⏳", Toast.LENGTH_SHORT).show()
                        else -> Videos.subtitle(ctx, v) // reintentar
                    }
                }, onLongPress = { menuFor = v })
            }
        }
    }
    menuFor?.let { VideoMenu(it, onPlayOriginal = { onPlay(it) }) { menuFor = null } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoCard(v: Videos.Video, version: Int, onOpen: () -> Unit, onLongPress: () -> Unit) {
    val thumb by produceState<ImageBitmap?>(null, v.id) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(v.thumb.path)?.asImageBitmap() }
    }
    val status = remember(version) { v.status }
    val working = remember(version) { Videos.isWorking(v) }
    Card(
        modifier = Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongPress),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(20.dp)).background(Peach)) {
            thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                ?: Text("🎞️", fontSize = 36.sp, modifier = Modifier.align(Alignment.Center))
            if (v.ready) Text("▶", color = Color.White, fontSize = 30.sp, modifier = Modifier.align(Alignment.Center))
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(v.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            when {
                v.ready -> Text("Subtitulado ✓", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                working -> {
                    Text(status, fontSize = 13.sp, color = Coral)
                    LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)), color = Coral, trackColor = Peach)
                }
                else -> Text("$status · tocá para reintentar", fontSize = 13.sp, color = Coral, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun VideoMenu(v: Videos.Video, onPlayOriginal: () -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf(v.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("¿Eliminar \"${v.name}\"?") },
            text = { Text("Se borran el video y sus subtítulos de la app. No se puede deshacer.") },
            confirmButton = {
                Button(onClick = { Videos.delete(v); onClose() }, colors = ButtonDefaults.buttonColors(containerColor = Coral)) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Video") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nombre") }, shape = RoundedCornerShape(16.dp))
                if (!v.ready) TextButton(onClick = { onClose(); onPlayOriginal() }) { Text("▶  Ver sin subtítulos") }
                TextButton(onClick = { confirmDelete = true }) { Text("🗑  Eliminar video", color = Coral) }
            }
        },
        confirmButton = { Button(onClick = { Videos.rename(v, name.trim().ifEmpty { v.name }); onClose() }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
    )
}

/** Reproductor a pantalla completa con los subtítulos en español; se puede girar el celular. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun Player(v: Videos.Video, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val view = LocalView.current
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            val item = MediaItem.Builder().setUri(Uri.fromFile(v.file!!))
            if (v.subs.exists()) item.setSubtitleConfigurations(listOf(
                MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(v.subs))
                    .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                    .setLanguage("es")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
            ))
            setMediaItem(item.build())
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(Unit) {
        val activity = view.context as Activity
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        view.keepScreenOn = true
        onDispose {
            player.release()
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            view.keepScreenOn = false
        }
    }
    AndroidView(
        factory = {
            PlayerView(it).apply {
                this.player = player
                setBackgroundColor(AColor.BLACK)
                // Subtítulos grandes, blancos con borde negro: se leen sobre cualquier imagen.
                subtitleView?.setStyle(CaptionStyleCompat(AColor.WHITE, AColor.TRANSPARENT, AColor.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE, AColor.BLACK, null))
                subtitleView?.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            }
        },
        modifier = Modifier.fillMaxSize().background(Color.Black),
    )
}
