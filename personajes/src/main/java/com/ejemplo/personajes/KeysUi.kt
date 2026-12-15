package com.ejemplo.personajes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private fun adultBadge(a: String) = when (a) { "yes" -> "🔞 +18: lo permite"; "maybe" -> "🔞 +18: depende del modelo"; else -> "🔞 +18: lo restringe" }

/** Administrador de claves: varias por IA, links para sacarlas, probarlas, y fila automática (si una se gasta, sigue la otra). */
@Composable
fun KeysScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val keys = remember(version) { Keys.load(ctx) }
    var adding by remember { mutableStateOf<Provider?>(null) }
    var adult by remember { mutableStateOf(Settings.adult(ctx)) }
    var testing by remember { mutableStateOf(setOf<Long>()) }

    fun test(k: KeyEntry) {
        testing = testing + k.id
        scope.launch {
            Gemini.testKey(k)
            Keys.update(ctx, k.id) { it.status = k.status; it.model = k.model; it.cooldownUntil = k.cooldownUntil }
            testing = testing - k.id
            version++
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("‹ Volver") }
                Text("Claves de IA 🔑", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text(
                "Podés poner varias claves de cada IA: se usan en fila y, si una se queda sin tokens o falla, sigue la siguiente sin cortar la charla. " +
                    "Las que marques 🔞 se guardan solo para las escenas calientes.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
            )
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${keys.count { it.enabled }} claves activas · ${keys.count { it.enabled && it.adult }} para +18 · " +
                        "${keys.count { it.cooldownUntil > System.currentTimeMillis() }} en pausa", fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("🔞 Contenido +18", fontWeight = FontWeight.SemiBold)
                            Text("Solo con personajes marcados como adultos. Nunca contenido sexual con menores.", fontSize = 12.sp)
                        }
                        Switch(adult, { adult = it; Settings.setAdult(ctx, it) })
                    }
                    var grokApp by remember { mutableStateOf(Settings.grokApp(ctx)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("📱 Escenas +18 con mi app de Grok", fontWeight = FontWeight.SemiBold)
                            Text("Sin clave: la escena se abre en tu app de Grok (con tu cuenta gratis) y su respuesta vuelve al chat.", fontSize = 12.sp)
                        }
                        Switch(grokApp, { grokApp = it; Settings.setGrokApp(ctx, it) })
                    }
                    if (keys.isNotEmpty()) TextButton(onClick = { keys.forEach { test(it) } }) { Text("🧪 Probar todas") }
                }
            }
        }
        items(Keys.PROVIDERS, key = { it.id }) { p ->
            val mine = keys.filter { it.provider == p.id }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Text(if (p.free) "🆓 Gratis" else "💲 Pago", fontSize = 12.sp)
                    }
                    Text(adultBadge(p.adult), fontSize = 12.sp, color = if (p.adult == "no") Color(0xFFB9AEDB) else Color(0xFFFF8A70))
                    Text(p.note, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { uri.openUri(p.keysUrl) }) { Text("Sacar clave ↗") }
                        Button(onClick = { adding = p }) { Text("＋ Agregar") }
                    }
                    mine.forEach { k ->
                        Surface(color = Color(0xFF2A2245), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(Keys.mask(k.key) + if (k.adult) "  🔞" else "", fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
                                    Switch(k.enabled, { on -> Keys.update(ctx, k.id) { it.enabled = on }; version++ })
                                }
                                if (k.model.isNotBlank()) Text("Modelo: ${k.model}", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
                                Text(if (k.id in testing) "Probando…" else k.status.ifBlank { "Sin probar" }, fontSize = 12.sp, color = Color(0xFFFFD27A))
                                Row {
                                    TextButton(onClick = { test(k) }) { Text("🧪 Probar") }
                                    TextButton(onClick = { Keys.update(ctx, k.id) { it.adult = !it.adult }; version++ }) { Text(if (k.adult) "Usar para todo" else "Solo +18") }
                                    TextButton(onClick = { Keys.save(ctx, keys.filter { it.id != k.id }); version++ }) { Text("🗑", color = Color(0xFFFF8A70)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    adding?.let { p ->
        var key by remember(p.id) { mutableStateOf("") }
        var url by remember(p.id) { mutableStateOf(p.baseUrl) }
        var model by remember(p.id) { mutableStateOf(p.model) }
        var forAdult by remember(p.id) { mutableStateOf(p.adult == "yes") }
        AlertDialog(
            onDismissRequest = { adding = null },
            title = { Text("Clave de ${p.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { uri.openUri(p.keysUrl) }) { Text("¿No tenés? Sacala acá ↗") }
                    OutlinedTextField(key, { key = it.trim() }, label = { Text("Clave") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    if (p.id == "custom") OutlinedTextField(url, { url = it.trim() }, label = { Text("Dirección (termina en /v1)") }, singleLine = true)
                    if (p.id != "gemini") OutlinedTextField(model, { model = it.trim() }, label = { Text("Modelo (se elige solo al probar)") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(forAdult, { forAdult = it })
                        Text("Usar solo para escenas +18" + if (p.adult == "no") " (esta IA lo restringe)" else "", fontSize = 14.sp)
                    }
                }
            },
            confirmButton = {
                Button(enabled = key.isNotBlank() || p.id == "custom", onClick = {
                    val k = KeyEntry(System.currentTimeMillis(), p.id, key, if (p.id == "gemini") "" else model, if (p.id == "custom") url else "", adult = forAdult)
                    Keys.save(ctx, keys + k)
                    adding = null
                    version++
                    test(k) // probarla apenas se agrega
                }) { Text("Guardar y probar") }
            },
            dismissButton = { TextButton(onClick = { adding = null }) { Text("Cancelar") } },
        )
    }
}
