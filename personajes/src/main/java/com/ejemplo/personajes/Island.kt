package com.ejemplo.personajes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar

/** Relación entre dos personajes: puntaje de -100 (se odian) a 100 (inseparables) y una etiqueta. */
class Rel(var score: Int = 0, var label: String = "desconocidos")

val REL_LABELS = listOf("desconocidos", "conocidos", "amigos", "mejores amigos", "pareja", "ex", "rivales", "enemigos", "familia")

val REL_EMOJI = mapOf(
    "desconocidos" to "❔", "conocidos" to "🙂", "amigos" to "😊", "mejores amigos" to "💛",
    "pareja" to "💞", "ex" to "💔", "rivales" to "⚡", "enemigos" to "😾", "familia" to "🏡",
)

/** Aplica un cambio de relación. Devuelve true si cambió la etiqueta (algo importante: se hicieron pareja, se pelearon…). */
fun Rel.change(delta: Int, newLabel: String?): Boolean {
    score = (score + delta).coerceIn(-100, 100)
    val l = newLabel?.trim()?.lowercase()
    if (l != null && l in REL_LABELS && l != label) { label = l; return true }
    return false
}

class Place(val key: String, val emoji: String, val label: String, var x: Float, var y: Float)

class Line(val speaker: String, val text: String, val emotion: String)
class Change(val a: String, val b: String, val delta: Int, val label: String)
class Money(val who: String, val delta: Int, val reason: String)
class Trade(val seller: String, val buyer: String, val item: String, val price: Int)
class Build(val by: String, val name: String, val emoji: String, val cost: Int)

/** Una orden del jugador en la fila: qué pidió, quiénes la hacen y en qué quedó. */
class Order(val id: Long, val text: String, val who: List<String>, var status: String = Order.QUEUED, var detail: String = "") {
    companion object {
        const val QUEUED = "en cola"
        const val RUNNING = "ejecutando"
        const val DONE = "hecha"
        const val FAILED = "falló"
        const val CANCELLED = "cancelada"
    }
    val active get() = status == QUEUED || status == RUNNING
}

class Scene(
    val place: String, val who: List<String>, val activity: String, val lines: List<Line>, val changes: List<Change>, val news: String,
    val money: List<Money> = emptyList(), val trades: List<Trade> = emptyList(), val builds: List<Build> = emptyList(),
)

/**
 * Una isla, guardada en el teléfono (islands/<id>.json): habitantes, relaciones, lugares y construcciones,
 * dinero de cada uno y del tesoro, inventarios, su propio reloj y todo lo que pasó.
 */
class IslandData(val file: File) {
    val id: String get() = file.nameWithoutExtension
    var name = "Isla Globo"
    var residents = mutableListOf<String>()
    val rels = mutableMapOf<String, Rel>()
    var places = defaultPlaces()
    val log = mutableListOf<String>()
    val orders = mutableListOf<Order>()
    var palette = "tropical" // tropical, otoño, nieve
    val fish = mutableMapOf<String, Int>()
    var treasury = 1000
    val money = mutableMapOf<String, Int>()
    val items = mutableMapOf<String, MutableList<String>>()
    /** Reloj propio: minutos de juego desde el día 1 a las 00:00. */
    var minutes = 8 * 60.0
    /** Minutos de juego por segundo real: 0 = pausa, 1 = normal (un día en 24 min), 6 = rápido, -1 = hora real del teléfono. */
    var speed = 1

    init {
        if (file.exists()) runCatching { read(JSONObject(file.readText())) }
    }

    private fun defaultPlaces() = mutableListOf(
        Place("plaza", "⛲", "Plaza", 0.5f, 0.5f),
        Place("bar", "🍹", "Bar", 0.27f, 0.3f),
        Place("cafe", "🍳", "Café", 0.72f, 0.28f),
        Place("muelle", "🎣", "Muelle", 0.86f, 0.74f),
        Place("pista", "🏁", "Pista", 0.18f, 0.72f),
    )

    private fun read(o: JSONObject) {
        name = o.optString("name", name)
        palette = o.optString("palette", palette)
        treasury = o.optInt("treasury", treasury)
        minutes = o.optDouble("minutes", minutes)
        speed = o.optInt("speed", speed)
        o.optJSONArray("residents")?.let { a -> residents = MutableList(a.length()) { a.getString(it) } }
        o.optJSONObject("rels")?.let { r -> r.keys().forEach { k -> r.getJSONObject(k).let { rels[k] = Rel(it.getInt("s"), it.getString("l")) } } }
        o.optJSONArray("places")?.let { a ->
            places = MutableList(a.length()) { a.getJSONObject(it).let { p -> Place(p.getString("k"), p.getString("e"), p.getString("n"), p.getDouble("x").toFloat(), p.getDouble("y").toFloat()) } }
        }
        o.optJSONArray("log")?.let { a -> repeat(a.length()) { log += a.getString(it) } }
        o.optJSONObject("fish")?.let { m -> m.keys().forEach { fish[it] = m.getInt(it) } }
        o.optJSONObject("money")?.let { m -> m.keys().forEach { money[it] = m.getInt(it) } }
        o.optJSONObject("items")?.let { m -> m.keys().forEach { k -> m.getJSONArray(k).let { a -> items[k] = MutableList(a.length()) { a.getString(it) } } } }
        o.optJSONArray("orders")?.let { a ->
            repeat(a.length()) { i ->
                val j = a.getJSONObject(i)
                val who = j.optJSONArray("who")?.let { w -> List(w.length()) { w.getString(it) } }.orEmpty()
                // Si la app se cerró en medio de una orden, vuelve a la fila.
                val st = j.optString("status").let { if (it == Order.RUNNING) Order.QUEUED else it }
                orders += Order(j.getLong("id"), j.getString("text"), who, st, j.optString("detail"))
            }
        }
    }

    fun save() {
        file.parentFile?.mkdirs()
        file.writeText(JSONObject()
            .put("name", name).put("palette", palette).put("treasury", treasury).put("minutes", minutes).put("speed", speed)
            .put("residents", JSONArray(residents))
            .put("rels", JSONObject().apply { rels.forEach { (k, r) -> put(k, JSONObject().put("s", r.score).put("l", r.label)) } })
            .put("places", JSONArray(places.map { JSONObject().put("k", it.key).put("e", it.emoji).put("n", it.label).put("x", it.x.toDouble()).put("y", it.y.toDouble()) }))
            .put("log", JSONArray(log.takeLast(300))) // la isla recuerda su historia
            .put("fish", JSONObject(fish as Map<*, *>))
            .put("money", JSONObject(money as Map<*, *>))
            .put("items", JSONObject().apply { items.forEach { (k, v) -> put(k, JSONArray(v)) } })
            .put("orders", JSONArray(orders.takeLast(40).map {
                JSONObject().put("id", it.id).put("text", it.text).put("who", JSONArray(it.who)).put("status", it.status).put("detail", it.detail)
            }))
            .toString())
    }

    fun rel(a: String, b: String) = rels.getOrPut(listOf(a, b).sorted().joinToString("|")) { Rel() }

    fun coins(id: String) = money.getOrPut(id) { 300 }

    /** Cada habitante tiene su casa; se crean alrededor de la plaza. */
    fun house(id: String, name: String): Place = places.firstOrNull { it.key == "casa:$id" } ?: run {
        val n = places.count { it.key.startsWith("casa:") }
        val angle = n * 1.1 + 0.4
        Place("casa:$id", "🏠", "Casa de $name", (0.5 + 0.3 * Math.cos(angle)).toFloat().coerceIn(0.12f, 0.88f), (0.5 + 0.28 * Math.sin(angle)).toFloat().coerceIn(0.14f, 0.86f))
            .also { places += it }
    }

    fun hour(): Float = if (speed == -1) Calendar.getInstance().run { get(Calendar.HOUR_OF_DAY) + get(Calendar.MINUTE) / 60f } else ((minutes / 60) % 24).toFloat()
    fun day(): Int = (minutes / 1440).toInt() + 1
    fun isNight() = hour().let { it < 7f || it >= 20f }
    fun clock() = "Día ${day()} · %02d:%02d".format(hour().toInt(), ((hour() % 1) * 60).toInt())

    fun tick(seconds: Float) { if (speed > 0) minutes += seconds * speed }

    fun addNews(text: String) {
        log += "[${clock()}] $text"
        while (log.size > 300) log.removeAt(0)
        save()
    }

    /** Aplica dinero, ventas y construcciones de una escena. names → id de cada habitante. */
    fun applyEconomy(s: Scene, idOf: (String) -> String?) {
        for (m in s.money) {
            val id = idOf(m.who) ?: continue
            money[id] = coins(id) + m.delta
            treasury -= m.delta // lo que gastan va a los negocios de la isla; lo que ganan sale de ahí
        }
        for (t in s.trades) {
            val seller = idOf(t.seller) ?: continue
            val buyer = idOf(t.buyer) ?: continue
            money[buyer] = coins(buyer) - t.price
            money[seller] = coins(seller) + t.price
            items.getOrPut(seller) { mutableListOf() }.remove(t.item)
            items.getOrPut(buyer) { mutableListOf() } += t.item
        }
        for (b in s.builds) {
            val id = idOf(b.by) ?: continue
            money[id] = coins(id) - b.cost
            val n = places.count { it.key.startsWith("build:") }
            val angle = n * 2.4 + 1.0
            places += Place("build:$n", b.emoji.ifBlank { "🏗️" }, b.name.take(18),
                (0.5 + (0.18 + 0.05 * (n % 3)) * Math.cos(angle)).toFloat().coerceIn(0.12f, 0.88f),
                (0.5 + (0.2 + 0.05 * (n % 3)) * Math.sin(angle)).toFloat().coerceIn(0.14f, 0.86f))
        }
    }
}

/** Todas las islas del teléfono y cuál está abierta. */
object Islands {
    private var dir: File? = null
    private var prefs: android.content.SharedPreferences? = null
    private var cur: IslandData? = null

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "islands").apply { mkdirs() }
        prefs = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    }

    /** Para pruebas: usar una isla puntual. */
    fun use(data: IslandData) { cur = data }

    fun all(): List<IslandData> = dir?.listFiles()?.filter { it.extension == "json" }?.sortedBy { it.name }?.map(::IslandData).orEmpty()

    val current: IslandData
        get() = cur ?: run {
            val id = prefs?.getString("island", null)
            val found = all().firstOrNull { it.id == id } ?: all().firstOrNull() ?: create("Isla Globo")
            found.also { cur = it }
        }

    fun open(data: IslandData) { cur = data; prefs?.edit()?.putString("island", data.id)?.apply() }

    fun create(name: String): IslandData {
        val d = IslandData(File(dir ?: File("islands"), "${System.currentTimeMillis()}.json"))
        d.name = name
        d.save()
        return d
    }

    fun delete(d: IslandData) { d.file.delete(); if (cur?.id == d.id) cur = null }
}

/** La isla abierta. */
val Island: IslandData get() = Islands.current
