package com.ejemplo.personajes

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object Settings {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    fun key(ctx: Context) = prefs(ctx).getString("google_key", "").orEmpty().trim()
    fun setKey(ctx: Context, v: String) = prefs(ctx).edit().putString("google_key", v.trim()).apply()

    /** Contenido +18 permitido (solo con personajes marcados como adultos). */
    fun adult(ctx: Context) = prefs(ctx).getBoolean("adult", false)
    fun setAdult(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("adult", v).apply()

    /** Otra IA compatible con OpenAI (OpenRouter, LM Studio, etc.). Si hay dirección, se usa en vez de Gemini. */
    fun otherUrl(ctx: Context) = prefs(ctx).getString("other_url", "").orEmpty().trim()
    fun otherModel(ctx: Context) = prefs(ctx).getString("other_model", "").orEmpty().trim()
    fun otherKey(ctx: Context) = prefs(ctx).getString("other_key", "").orEmpty().trim()
    fun setOther(ctx: Context, url: String, model: String, key: String) =
        prefs(ctx).edit().putString("other_url", url.trim()).putString("other_model", model.trim()).putString("other_key", key.trim()).apply()
    /** Usar la otra IA (por ejemplo Grok) para todo, no solo para el rol +18. */
    fun otherForAll(ctx: Context) = prefs(ctx).getBoolean("other_all", false)
    fun setOtherForAll(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("other_all", v).apply()
    fun otherReady(ctx: Context) = otherUrl(ctx).isNotEmpty() && otherModel(ctx).isNotEmpty()

    /** ¿Hay alguna IA configurada? (si no, todo funciona en modo sin conexión). */
    fun hasAi(ctx: Context) = key(ctx).isNotEmpty() || otherReady(ctx)
}

/** Emociones que puede mostrar el avatar (Gemini elige una en cada respuesta). */
val EMOTIONS = listOf("neutral", "saluda", "feliz", "riendo", "sonrojado", "sorprendido", "pensativo", "triste", "enojado", "asustado")

val EMOTION_EMOJI = mapOf(
    "neutral" to "🙂", "saluda" to "👋", "feliz" to "😊", "riendo" to "😆", "sonrojado" to "😳",
    "sorprendido" to "😮", "pensativo" to "🤔", "triste" to "😢", "enojado" to "😠", "asustado" to "😨",
)

fun normalizeEmotion(s: String?): String = s?.trim()?.lowercase()?.takeIf { it in EMOTIONS } ?: "neutral"

const val CUT = ".cut.png"

data class Message(val fromUser: Boolean, val text: String, val emotion: String = "neutral")

/**
 * Un personaje guardado en el celular:
 *   characters/<id>/character.json   ficha, memoria e imagen elegida para cada emoción
 *   characters/<id>/images/…         imágenes del personaje
 *   characters/<id>/chat.json        la conversación
 */
class Character(val dir: File) {
    var name = ""
    var tagline = ""
    var personality = ""
    var speech = ""
    var background = ""
    var relationship = ""
    var likes = ""
    var greeting = ""
    var userName = ""
    var adult = false // solo los personajes adultos pueden tener contenido +18
    var memories = mutableListOf<String>()
    var emotionImages = mutableMapOf<String, String>() // emoción → nombre de archivo en images/

    val id: String get() = dir.name
    val imagesDir get() = File(dir, "images").apply { mkdirs() }
    private val sheet get() = File(dir, "character.json")
    private val chatFile get() = File(dir, "chat.json")

    init {
        if (sheet.exists()) {
            val o = JSONObject(sheet.readText())
            name = o.optString("name"); tagline = o.optString("tagline"); personality = o.optString("personality")
            speech = o.optString("speech"); background = o.optString("background"); relationship = o.optString("relationship")
            likes = o.optString("likes"); greeting = o.optString("greeting"); userName = o.optString("userName"); adult = o.optBoolean("adult")
            o.optJSONArray("memories")?.let { a -> memories = MutableList(a.length()) { a.getString(it) } }
            o.optJSONObject("emotionImages")?.let { m -> m.keys().forEach { emotionImages[it] = m.getString(it) } }
        }
    }

    fun save() {
        dir.mkdirs()
        sheet.writeText(JSONObject()
            .put("name", name).put("tagline", tagline).put("personality", personality).put("speech", speech)
            .put("background", background).put("relationship", relationship).put("likes", likes)
            .put("greeting", greeting).put("userName", userName).put("adult", adult)
            .put("memories", JSONArray(memories))
            .put("emotionImages", JSONObject(emotionImages as Map<*, *>))
            .toString(2))
        Characters.version.value++
    }

    /** Imágenes originales (sin las versiones recortadas). */
    fun images(): List<File> = imagesDir.listFiles()?.filter { it.isFile && !it.name.endsWith(CUT) }?.sortedBy { it.name }.orEmpty()

    /** Versión con el fondo quitado, si ya se hizo. */
    fun cutOf(f: File): File? = File(f.parentFile, f.nameWithoutExtension + CUT).takeIf(File::exists)

    /** Imagen para una emoción (recortada si se puede); si no tiene una propia, la neutral o la primera. */
    fun imageFor(emotion: String): File? =
        (listOf(emotion, "neutral").firstNotNullOfOrNull { e -> emotionImages[e]?.let { File(imagesDir, it) }?.takeIf(File::exists) }
            ?: images().firstOrNull())?.let { cutOf(it) ?: it }

    fun chat(): List<Message> = if (!chatFile.exists()) emptyList() else JSONArray(chatFile.readText()).let { a ->
        List(a.length()) { i -> a.getJSONObject(i).let { Message(it.getBoolean("u"), it.getString("t"), it.optString("e", "neutral")) } }
    }

    fun saveChat(messages: List<Message>) {
        chatFile.writeText(JSONArray(messages.map { JSONObject().put("u", it.fromUser).put("t", it.text).put("e", it.emotion) }).toString())
    }

    fun clearChat() = chatFile.delete()
}

object Characters {
    /** Cambia cada vez que algo cambia: la pantalla se actualiza sola. */
    val version = MutableStateFlow(0)

    private fun root(ctx: Context) = File(ctx.filesDir, "characters").apply { mkdirs() }

    fun all(ctx: Context): List<Character> =
        root(ctx).listFiles()?.filter { File(it, "character.json").exists() }?.sortedByDescending { it.name }?.map(::Character).orEmpty()

    fun get(ctx: Context, id: String) = Character(File(root(ctx), id))

    fun newDir(ctx: Context) = File(root(ctx), System.currentTimeMillis().toString())

    /** Copia imágenes elegidas por el usuario dentro del personaje. Devuelve los archivos nuevos. */
    fun addImages(ctx: Context, c: Character, uris: List<Uri>): List<File> = uris.mapNotNull { uri ->
        ctx.contentResolver.openInputStream(uri)?.use { addImageBytes(c, it.readBytes(), ctx.contentResolver.getType(uri) == "image/png") }
    }

    /** Guarda una imagen (por ejemplo, bajada de Google o Pinterest) con el número que sigue. */
    fun addImageBytes(c: Character, bytes: ByteArray, png: Boolean): File {
        val n = (c.images().maxOfOrNull { it.nameWithoutExtension.toIntOrNull() ?: 0 } ?: 0) + 1
        val f = File(c.imagesDir, "%03d.%s".format(n, if (png) "png" else "jpg"))
        f.writeBytes(bytes)
        version.value++
        return f
    }

    fun delete(c: Character) { c.dir.deleteRecursively(); version.value++ }
}
