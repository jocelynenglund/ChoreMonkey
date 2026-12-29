package se.itsybit.choremonkey.home.core

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * When a chore is due, in a word or two. The API describes how often ("on monday, thursday"); a child
 * wants to know when, so named days become the next of them this week. Null when there is nothing to say.
 */
fun due(description: String?, now: Long): String? = when {
    description == null -> null
    description == "today" || description == "this week" || description.startsWith("every ") -> description
    description.startsWith("on ") -> nextDay(description.removePrefix("on ").split(","), LocalDate.parse(Decisions.day(now)).dayOfWeek)
    else -> null
}

private fun nextDay(names: List<String>, today: DayOfWeek): String? {
    val days = names.mapNotNull { name ->
        val start = name.trim().take(3)
        DayOfWeek.entries.firstOrNull { start.length == 3 && it.name.startsWith(start, ignoreCase = true) }
    }
    if (days.isEmpty()) return null
    // A weekly chore can still be done after its day, until the week is over.
    val next = days.filter { it >= today }.minOrNull() ?: return "this week"
    return when (next.value - today.value) {
        0 -> "today"
        1 -> "tomorrow"
        else -> next.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    }
}
