package dev.retrodesk.plugin.rchat

/** The reactions offered in the message dialog. */
internal val REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "👎")

/** A text message that is really a reaction to another one, as iPhones and Google Messages send them. */
internal class Tapback(val emoji: String, val quote: String, val removed: Boolean)

private val NAMED = mapOf("Liked" to "👍", "Loved" to "❤️", "Disliked" to "👎", "Laughed at" to "😂", "Emphasized" to "‼️", "Questioned" to "❓")
private val REMOVED = mapOf("a like" to "👍", "a heart" to "❤️", "a dislike" to "👎", "a laugh" to "😂", "an exclamation" to "‼️", "a question mark" to "❓")

private const val OPEN = "[“\"]"
private const val CLOSE = "[”\"]"
private val named = Regex("^(${NAMED.keys.joinToString("|")}) $OPEN(.*)$CLOSE$", RegexOption.DOT_MATCHES_ALL)
private val unnamed = Regex("^Removed (${REMOVED.keys.joinToString("|")}) from $OPEN(.*)$CLOSE$", RegexOption.DOT_MATCHES_ALL)
private val custom = Regex("^(?:Reacted )?(\\S{1,12}) to $OPEN(.*)$CLOSE$", RegexOption.DOT_MATCHES_ALL)
private val taken = Regex("^Removed (\\S{1,12}) from $OPEN(.*)$CLOSE$", RegexOption.DOT_MATCHES_ALL)

internal fun tapback(body: String): Tapback? {
    // Some senders wrap the parts in invisible joiners.
    val t = body.replace("\u200A", "").replace("\u200B", "").trim()
    named.find(t)?.let { return Tapback(NAMED.getValue(it.groupValues[1]), it.groupValues[2], false) }
    unnamed.find(t)?.let { return Tapback(REMOVED.getValue(it.groupValues[1]), it.groupValues[2], true) }
    taken.find(t)?.let { if (isEmoji(it.groupValues[1])) return Tapback(it.groupValues[1], it.groupValues[2], true) }
    custom.find(t)?.let { if (isEmoji(it.groupValues[1])) return Tapback(it.groupValues[1], it.groupValues[2], false) }
    return null
}

/** True for a short run of symbols, so ordinary words before "to" aren't taken for a reaction. */
private fun isEmoji(s: String) = s.isNotEmpty() && s.none { it.isLetterOrDigit() } && s.any { it.code > 0x2000 }

/** The part of a message a reaction quotes. Long messages are cut so the reaction stays one text. */
internal fun quoted(body: String): String {
    if (body.length <= 60) return body
    var end = 59
    if (Character.isHighSurrogate(body[end - 1])) end--
    return body.substring(0, end).trimEnd() + "…"
}

internal fun reactionText(emoji: String, body: String, removed: Boolean) =
    if (removed) "Removed $emoji from “${quoted(body)}”" else "$emoji to “${quoted(body)}”"

/** Whether [quote] from a reaction refers to the message [body]. */
internal fun quotes(quote: String, body: String): Boolean {
    val q = quote.trim(); val b = body.trim()
    if (q == b) return true
    val cut = q.removeSuffix("…").removeSuffix("...")
    return cut.length < q.length && cut.length >= 8 && b.startsWith(cut)
}
