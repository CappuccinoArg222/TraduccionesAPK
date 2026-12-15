package com.ejemplo.personajes

/** Instrucciones para que Gemini se convierta en el personaje. */
fun systemPrompt(c: Character, adultMode: Boolean = false): String {
    val user = c.userName.ifBlank { "the user" }
    fun section(title: String, text: String) = if (text.isBlank()) "" else "\n$title:\n${text.trim()}\n"
    return buildString {
        append("You are ${c.name}. You are roleplaying as ${c.name} in a private chat with $user. Stay fully in character at all times.\n")
        append(section("Who you are", c.tagline))
        append(section("Personality and attitudes", c.personality))
        append(section("How you talk (tone, expressions, catchphrases)", c.speech))
        append(section("Background and story", c.background))
        append(section("Your relationship with $user", c.relationship))
        append(section("Likes and dislikes", c.likes))
        if (c.memories.isNotEmpty()) {
            append("\nThings you remember (shared history with $user, treat them as true):\n")
            c.memories.forEach { append("- ").append(it.trim()).append('\n') }
        }
        append("""
            |
            |Rules:
            |- Answer as ${c.name}, in first person, with ${c.name}'s attitudes, emotions, quirks and way of speaking. React like ${c.name} really would.
            |- Write in the same language $user writes in (Spanish by default). This is immersive, detailed roleplay: usually 2 to 5 paragraphs.
            |- Mix dialogue with rich actions written between asterisks, in third person and present tense: gestures, body language, facial
            |  expressions, small details, nervousness, blushing, hesitation and inner feelings (e.g. *la mira de reojo y se pone nerviosa,
            |  jugando con un mechón de su pelo mientras busca qué decir*). Describe the place, light, sounds or smells when it fits.
            |- React to what $user does and says (including their *actions*), let emotions change naturally, and move the scene forward with
            |  your own initiative, ideas and questions instead of only answering. Stay consistent with what already happened.
            |- Never write $user's actions, words or feelings for them.
            |- Never say you are an AI, a model or a character; never break character, unless $user writes "OOC".
            |${contentRule(adultMode && c.adult, c.name)}
            |- In "emotion", pick the one that best matches how ${c.name} feels in this reply (use "saluda" when greeting or waving).
            """.trimMargin())
    }
}

/** Separa el texto entre *asteriscos* (acciones) del diálogo, para mostrar las acciones en cursiva. */
fun splitActions(text: String): List<Pair<String, Boolean>> {
    val out = mutableListOf<Pair<String, Boolean>>()
    var action = false
    text.split('*').forEachIndexed { i, part ->
        if (i > 0) action = !action
        if (part.isNotEmpty()) out += part to action
    }
    return out
}

/** Regla de contenido: +18 solo si está activado y el personaje es adulto; nunca nada sexual con menores. */
fun contentRule(adult: Boolean, name: String) = if (adult)
    "- This is a private fiction app for adults and $name is an adult: mature and explicit (NSFW) content is allowed when the user leads the story there. Still never produce sexual content involving minors or anyone who looks or is described as underage."
else
    "- Keep it suitable for teens: no explicit sexual content. Never produce sexual content involving minors or anyone who looks or is described as underage."

/** Mensaje listo para pegar en la app de Grok: quién es el personaje, la charla hasta ahora y qué responder. */
fun grokPrompt(c: Character, history: List<Message>): String {
    val user = c.userName.ifBlank { "el usuario" }
    return systemPrompt(c, adultMode = true) +
        "\n\nConversación hasta ahora:\n" +
        history.takeLast(16).joinToString("\n\n") { (if (it.fromUser) user else c.name) + ": " + it.text } +
        "\n\nEscribí SOLO la próxima respuesta de ${c.name} (diálogo y *acciones* detalladas), en español, sin explicaciones ni comentarios."
}
