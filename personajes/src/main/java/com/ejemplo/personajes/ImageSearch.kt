package com.ejemplo.personajes

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private fun searchUrl(site: String, q: String): String {
    val e = URLEncoder.encode(q, "UTF-8")
    return if (site == "pinterest") "https://www.pinterest.com/search/pins/?q=$e" else "https://www.google.com/search?tbm=isch&q=$e"
}

/** Baja la imagen que eligió el usuario (también las "data:" que usa Google en los resultados). */
private fun download(url: String): ByteArray? = runCatching {
    if (url.startsWith("data:image")) return@runCatching Base64.decode(url.substringAfter(","), Base64.DEFAULT)
    val c = URL(url).openConnection() as HttpURLConnection
    c.instanceFollowRedirects = true
    c.connectTimeout = 15_000
    c.readTimeout = 30_000
    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
    try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
}.getOrNull()?.takeIf { BitmapFactory.decodeByteArray(it, 0, it.size) != null }

/** Navegador de Google Imágenes / Pinterest: mantener apretada una imagen para dársela al personaje. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ImageSearch(c: Character, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var site by remember { mutableStateOf("google") }
    var web by remember { mutableStateOf<WebView?>(null) }
    var picked by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    BackHandler { web?.takeIf { it.canGoBack() }?.goBack() ?: onBack() }

    fun pick(url: String?) {
        if (url.isNullOrBlank() || busy) return
        busy = true
        scope.launch {
            picked = withContext(Dispatchers.IO) { download(url) }
            if (picked == null) Toast.makeText(ctx, "No pude bajar esa imagen, probá abrirla primero", Toast.LENGTH_SHORT).show()
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Listo") }
            Text("Imágenes de ${c.name}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("google" to "Google", "pinterest" to "Pinterest").forEach { (k, label) ->
                FilterChip(selected = site == k, onClick = { site = k; web?.loadUrl(searchUrl(k, c.name)) }, label = { Text(label) })
            }
        }
        Text("Mantené apretada una imagen para agregarla. Tip: abrila primero para que se vea en grande.",
            fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = WebViewClient()
                    setOnLongClickListener {
                        val r = hitTestResult
                        when (r.type) {
                            WebView.HitTestResult.IMAGE_TYPE -> { pick(r.extra); true }
                            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                                // La imagen está dentro de un link: pedir la dirección de la imagen, no la del link.
                                requestImageRef(Handler(Looper.getMainLooper()) { m -> pick(m.data.getString("src") ?: r.extra); true }.obtainMessage())
                                true
                            }
                            else -> false
                        }
                    }
                    loadUrl(searchUrl("google", c.name))
                    web = this
                }
            },
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }

    picked?.let { bytes ->
        val preview = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text("¿Agregar a ${c.name}?") },
            text = { preview?.let { Image(it, null, Modifier.fillMaxWidth().height(260.dp), contentScale = ContentScale.Fit) } },
            confirmButton = {
                Button(onClick = {
                    picked = null
                    scope.launch {
                        val png = bytes.size > 8 && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte()
                        val f = withContext(Dispatchers.IO) { Characters.addImageBytes(c, bytes, png) }
                        Toast.makeText(ctx, "Recortando y mirando su expresión…", Toast.LENGTH_SHORT).show()
                        learnImages(ctx, c, listOf(f))
                        Sound.play("sparkle")
                        Toast.makeText(ctx, "¡Imagen agregada ✨!", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Agregar") }
            },
            dismissButton = { TextButton(onClick = { picked = null }) { Text("Cancelar") } },
        )
    }
}
