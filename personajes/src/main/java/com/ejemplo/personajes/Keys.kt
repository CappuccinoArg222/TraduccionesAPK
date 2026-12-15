package com.ejemplo.personajes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Proveedor de IA. [adult]: qué dicen sus reglas sobre contenido +18 (yes = lo permite para adultos,
 * maybe = depende del modelo, no = lo restringe). Las reglas pueden cambiar: es una guía, no una garantía.
 */
class Provider(
    val id: String, val name: String, val baseUrl: String, val model: String, val keysUrl: String,
    val free: Boolean, val adult: String, val note: String,
)

/** Error de la IA con su código HTTP, para saber si la clave se gastó, es inválida o fue un problema pasajero. */
class ApiError(val code: Int, message: String) : IOException(message)

/** Una clave guardada. Varias claves del mismo proveedor se acumulan. */
class KeyEntry(
    val id: Long, val provider: String, val key: String, var model: String, var baseUrl: String,
    var enabled: Boolean = true, var adult: Boolean = false,
    var cooldownUntil: Long = 0, var status: String = "",
)

object Keys {
    val PROVIDERS = listOf(
        Provider("gemini", "Google Gemini", "", "gemini-flash-latest", "https://aistudio.google.com/apikey", true, "no",
            "Muy buena para todo; sus filtros bloquean lo explícito."),
        Provider("groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", "https://console.groq.com/keys", true, "no",
            "Rapidísima. Sin tarjeta."),
        Provider("cerebras", "Cerebras", "https://api.cerebras.ai/v1", "llama-3.3-70b", "https://cloud.cerebras.ai", true, "no",
            "Mucha cantidad por día. Sin tarjeta."),
        Provider("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "meta-llama/llama-3.3-70b-instruct:free", "https://openrouter.ai/keys", true, "maybe",
            "Muchos modelos gratis (los que terminan en :free); algunos sin censura permiten +18."),
        Provider("mistral", "Mistral", "https://api.mistral.ai/v1", "mistral-small-latest", "https://console.mistral.ai/api-keys", true, "maybe",
            "Plan gratis 'Experiment'. Modelos menos filtrados."),
        Provider("github", "GitHub Models", "https://models.github.ai/inference", "openai/gpt-4.1-mini", "https://github.com/settings/tokens", true, "no",
            "Gratis con tu cuenta de GitHub (token con permiso de Models)."),
        Provider("nvidia", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1", "meta/llama-3.3-70b-instruct", "https://build.nvidia.com", true, "no",
            "Créditos gratis para probar muchos modelos."),
        Provider("sambanova", "SambaNova", "https://api.sambanova.ai/v1", "Meta-Llama-3.3-70B-Instruct", "https://cloud.sambanova.ai/apis", true, "no",
            "Gratis con límites por minuto."),
        Provider("huggingface", "Hugging Face", "https://router.huggingface.co/v1", "meta-llama/Llama-3.3-70B-Instruct", "https://huggingface.co/settings/tokens", true, "maybe",
            "Pocos créditos gratis por mes; muchos modelos abiertos."),
        Provider("xai", "xAI Grok", "https://api.x.ai/v1", "grok-4", "https://console.x.ai", false, "yes",
            "De pago (a veces regalan créditos). La más permisiva con +18 para adultos."),
        Provider("custom", "Otra / FreeLLMAPI", "", "", "https://github.com/tashfeenahmed/freellmapi", true, "maybe",
            "Cualquier IA compatible con OpenAI, o tu FreeLLMAPI (ej: http://IP-de-tu-PC:3001/v1)."),
    )

    fun provider(id: String) = PROVIDERS.firstOrNull { it.id == id } ?: PROVIDERS.last()

    fun mask(key: String) = if (key.length <= 10) "•••" else key.take(6) + "…" + key.takeLast(4)

    /**
     * Orden en que se prueban las claves: solo las activas y sin pausa; para escenas +18 las marcadas +18,
     * para lo demás las normales (si no hay del tipo pedido, se usan las otras). [start] reparte el uso entre claves.
     */
    fun candidates(all: List<KeyEntry>, adultScene: Boolean, now: Long, start: Int = 0): List<KeyEntry> {
        val ready = all.filter { it.enabled && it.cooldownUntil <= now }
        val wanted = ready.filter { it.adult == adultScene }.ifEmpty { ready }
        if (wanted.isEmpty()) return emptyList()
        val s = start.mod(wanted.size)
        return wanted.drop(s) + wanted.take(s)
    }

    /** Cuánto pausar una clave según el error: gastada, inválida o pasajero. Devuelve (milisegundos, motivo). */
    fun cooldownFor(code: Int, message: String): Pair<Long, String> {
        val m = message.lowercase()
        return when {
            code == 401 || (code == 403 && "quota" !in m) || "invalid" in m && "key" in m -> 24 * 3600_000L to "clave inválida"
            code == 402 || listOf("quota", "exceeded", "insufficient", "credit", "billing", "exhausted").any { it in m } -> 3600_000L to "sin tokens por ahora"
            code == 429 || "rate" in m -> 60_000L to "límite por minuto"
            else -> 30_000L to "error pasajero"
        }
    }

    private val SPICY = Regex(
        "\\b(sex|desnud|nsfw|excit|calient|lujuri|gem[ií]|pecho|seno|teta|culo|nalg|muslo|lam[eé]|chup|orgasm|follar|cog[eé]r|" +
            "hacer el amor|en la cama|ropa interior|lencer|seduc|bes[aáo]|besar|caricia|acarici)",
        RegexOption.IGNORE_CASE,
    )

    /** ¿Es una escena caliente? (para mandarla a las claves marcadas +18). */
    fun isSpicy(text: String) = SPICY.containsMatchIn(text)

    // ---- guardado ----

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    fun load(ctx: Context): MutableList<KeyEntry> {
        val p = prefs(ctx)
        val raw = p.getString("keys_json", null)
        if (raw == null) {
            // Pasar las claves que ya tenías al formato nuevo.
            val out = mutableListOf<KeyEntry>()
            p.getString("google_key", "").orEmpty().trim().takeIf { it.isNotEmpty() }?.let { out += KeyEntry(1, "gemini", it, "", "") }
            val url = p.getString("other_url", "").orEmpty().trim()
            if (url.isNotEmpty()) {
                val prov = if ("x.ai" in url) "xai" else "custom"
                out += KeyEntry(2, prov, p.getString("other_key", "").orEmpty().trim(), p.getString("other_model", "").orEmpty(), url, adult = true)
            }
            save(ctx, out)
            return out
        }
        val a = JSONArray(raw)
        return MutableList(a.length()) { i ->
            a.getJSONObject(i).let {
                KeyEntry(it.getLong("id"), it.getString("p"), it.getString("k"), it.optString("m"), it.optString("u"),
                    it.optBoolean("on", true), it.optBoolean("adult"), it.optLong("cd"), it.optString("st"))
            }
        }
    }

    fun save(ctx: Context, list: List<KeyEntry>) {
        prefs(ctx).edit().putString("keys_json", JSONArray(list.map {
            JSONObject().put("id", it.id).put("p", it.provider).put("k", it.key).put("m", it.model).put("u", it.baseUrl)
                .put("on", it.enabled).put("adult", it.adult).put("cd", it.cooldownUntil).put("st", it.status)
        }).toString()).apply()
    }

    fun update(ctx: Context, id: Long, change: (KeyEntry) -> Unit) {
        val list = load(ctx)
        list.firstOrNull { it.id == id }?.let(change)
        save(ctx, list)
    }

    fun hasAny(ctx: Context) = load(ctx).any { it.enabled }
}
