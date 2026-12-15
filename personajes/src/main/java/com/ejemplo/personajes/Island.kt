package com.ejemplo.personajes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar

/** Relación entre dos personajes: puntaje de -100 (se odian) a 100 (inseparables) y una etiqueta. */
class Rel(var score: Int = 0, var label: String = "conocidos")

val REL_LABELS = listOf("desconocidos", "conocidos", "amigos", "mejores amigos", "pareja", "ex", "rivales", "enemigos")

val REL_EMOJI = mapOf(
    "desconocidos" to "❔", "conocidos" to "🙂", "amigos" to "😊", "mejores amigos" to "💛",
    "pareja" to "💞", "ex" to "💔", "rivales" to "⚡", "enemigos" to "😾",
)

/** Aplica un cambio de relación. Devuelve true si cambió la etiqueta (algo importante: se hicieron pareja, se pelearon…). */
fun Rel.change(delta: Int, newLabel: String?): Boolean {
    score = (score + delta).coerceIn(-100, 100)
    val l = newLabel?.trim()?.lowercase()
    if (l != null && l in REL_LABELS && l != label) { label = l; return true }
    return false
}

class Place(val key: String, val emoji: String, val label: String, var x: Float, var y: Float)

class Scene(val place: String, val who: List<String>, val activity: String, val lines: List<Line>, val changes: List<Change>, val news: String)
class Line(val speaker: String, val text: String, val emotion: String)
class Change(val a: String, val b: String, val delta: Int, val label: String)

/** La isla: quiénes viven, sus relaciones, los lugares, las noticias y lo que pescaste. Se guarda en island.json. */
object Island {
    var name = "Isla Globo"
    var residents = mutableListOf<String>()
    val rels = mutableMapOf<String, Rel>()
    var places = defaultPlaces()
    val log = mutableListOf<String>()
    val orders = mutableListOf<String>()
    var timeMode = "auto" // auto, day, night
    var palette = "tropical" // tropical, otoño, nieve
    val fish = mutableMapOf<String, Int>()
    private var loaded = false

    private fun defaultPlaces() = mutableListOf(
        Place("plaza", "⛲", "Plaza", 0.5f, 0.5f),
        Place("bar", "🍹", "Bar", 0.25f, 0.3f),
        Place("cafe", "🍳", "Café", 0.72f, 0.28f),
        Place("muelle", "🎣", "Muelle", 0.88f, 0.72f),
        Place("pista", "🏁", "Pista", 0.18f, 0.74f),
    )

    private fun file(ctx: Context) = File(ctx.filesDir, "island.json")

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = file(ctx)
        if (!f.exists()) return
        val o = JSONObject(f.readText())
        name = o.optString("name", name)
        timeMode = o.optString("timeMode", timeMode)
        palette = o.optString("palette", palette)
        o.optJSONArray("residents")?.let { a -> residents = MutableList(a.length()) { a.getString(it) } }
        o.optJSONObject("rels")?.let { r -> r.keys().forEach { k -> r.getJSONObject(k).let { rels[k] = Rel(it.getInt("s"), it.getString("l")) } } }
        o.optJSONArray("places")?.let { a ->
            places = MutableList(a.length()) { a.getJSONObject(it).let { p -> Place(p.getString("k"), p.getString("e"), p.getString("n"), p.getDouble("x").toFloat(), p.getDouble("y").toFloat()) } }
        }
        o.optJSONArray("log")?.let { a -> repeat(a.length()) { log += a.getString(it) } }
        o.optJSONObject("fish")?.let { m -> m.keys().forEach { fish[it] = m.getInt(it) } }
    }

    fun save(ctx: Context) {
        file(ctx).writeText(JSONObject()
            .put("name", name).put("timeMode", timeMode).put("palette", palette)
            .put("residents", JSONArray(residents))
            .put("rels", JSONObject().apply { rels.forEach { (k, r) -> put(k, JSONObject().put("s", r.score).put("l", r.label)) } })
            .put("places", JSONArray(places.map { JSONObject().put("k", it.key).put("e", it.emoji).put("n", it.label).put("x", it.x.toDouble()).put("y", it.y.toDouble()) }))
            .put("log", JSONArray(log.takeLast(80)))
            .put("fish", JSONObject(fish as Map<*, *>))
            .toString())
    }

    fun rel(a: String, b: String) = rels.getOrPut(listOf(a, b).sorted().joinToString("|")) { Rel() }

    /** Cada habitante tiene su casa; se crean alrededor de la plaza la primera vez. */
    fun house(id: String, name: String): Place = places.firstOrNull { it.key == "casa:$id" } ?: run {
        val n = places.count { it.key.startsWith("casa:") }
        val angle = n * 1.1 + 0.4
        Place("casa:$id", "🏠", "Casa de $name", (0.5 + 0.3 * Math.cos(angle)).toFloat().coerceIn(0.1f, 0.9f), (0.5 + 0.28 * Math.sin(angle)).toFloat().coerceIn(0.12f, 0.88f))
            .also { places += it }
    }

    fun hour(): Float = Calendar.getInstance().run { get(Calendar.HOUR_OF_DAY) + get(Calendar.MINUTE) / 60f }

    fun isNight() = when (timeMode) { "day" -> false; "night" -> true; else -> hour().let { it < 7f || it >= 20f } }

    fun addNews(ctx: Context, text: String) {
        log += text
        while (log.size > 80) log.removeAt(0)
        save(ctx)
    }
}
