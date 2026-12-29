package se.itsybit.choremonkey.home.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The family's short name from what was typed or pasted, or null if it cannot be one. */
fun parseFamily(input: String): String? {
    var text = input.trim().lowercase()
    val link = text.indexOf("/h/")
    if (link >= 0) text = text.substring(link + 3).takeWhile { it != '/' && it != '?' && it != '#' }
    return text.takeIf { SLUG.matches(it) }
}

/** The API's own rule for a short name. */
private val SLUG = Regex("[a-z0-9][a-z0-9-]{1,28}[a-z0-9]")
private val ID = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

/** The web app's message about who is signed in. */
data class SessionNews(val session: Session?)

/** Null for anything that is not such a message. */
fun parseSessionMessage(json: String): SessionNews? {
    val message = try {
        Json.parseToJsonElement(json) as? JsonObject
    } catch (e: SerializationException) {
        null
    } ?: return null
    return when (message.text("signedIn")) {
        "false" -> SessionNews(null)
        "true" -> {
            val household = message.text("householdId")?.takeIf { ID.matches(it) } ?: return null
            val member = message.text("memberId")?.takeIf { ID.matches(it) } ?: return null
            SessionNews(Session(household, member, isAdmin = message.text("isAdmin") == "true"))
        }
        else -> null
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.content
