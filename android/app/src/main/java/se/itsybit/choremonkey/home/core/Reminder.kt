package se.itsybit.choremonkey.home.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** A phone that comes back this long after the time still gets the day's reminder. */
const val LATE_MS = 3 * 60 * 60_000L
/** Times and dates further apart than this come from a clock that was wrong, and block nothing. */
private const val TWO_DAYS_MS = 48 * 60 * 60_000L

enum class Sound { MONKEY, BOING, DRUM }

/** The daily reminder on this phone: what was chosen, and what has already happened. */
@Serializable
data class Reminder(
    val on: Boolean = false,
    /** Minutes after local midnight. */
    val at: Int = 16 * 60,
    val sound: Sound = Sound.MONKEY,
    /** When it was turned on or moved. A time already past then does not count. */
    val setAt: Long = 0,
    /** The question after signing in has had its answer. */
    val asked: Boolean = false,
    /** The last time of day that has been dealt with, whether or not it said anything. */
    val checked: Long = 0,
    /** The local date of the last reminder shown. */
    val shownDay: String? = null,
    /** The chores the reminder on screen names. */
    val posted: List<String> = emptyList(),
    /** Paused chores, as read on [pausedDay]. */
    val paused: List<String> = emptyList(),
    val pausedDay: String? = null,
    /** Android said no to notifications; the settings say so. */
    val refused: Boolean = false,
)

@Serializable
data class ApiPause(val start: String, val end: String)

@Serializable
data class ApiListedChore(val choreId: String, val pauses: List<ApiPause>? = null)

data class Named(val choreId: String, val title: String)

data class Notice(val title: String, val text: String)

object ReminderRules {
    /** The next moment to check. One that is not after [now] is to be checked at once. */
    fun next(reminder: Reminder, now: Long, zone: ZoneId): Long? {
        if (!reminder.on) return null
        val today = date(now, zone)
        val shown = reminder.shownDay?.let(LocalDate::parse)
        val time = LocalTime.of(reminder.at / 60, reminder.at % 60)
        return (0L..3L).firstNotNullOfOrNull { ahead ->
            val day = today.plusDays(ahead)
            val due = LocalDateTime.of(day, time).atZone(zone).toInstant().toEpochMilli()
            val beforeItWasSet = reminder.setAt <= now && due < reminder.setAt
            val hadOne = shown != null && day >= shown.minusDays(2) && day <= shown
            due.takeUnless { beforeItWasSet || now - due > LATE_MS || hadOne || dealtWith(reminder, due) }
        }
    }

    fun dealtWith(reminder: Reminder, due: Long): Boolean =
        due <= reminder.checked && reminder.checked - due < TWO_DAYS_MS

    fun changed(reminder: Reminder, on: Boolean, at: Int, sound: Sound, now: Long): Reminder = reminder.copy(
        on = on,
        at = at,
        sound = sound,
        setAt = if ((on && !reminder.on) || at != reminder.at) now else reminder.setAt,
        posted = if (on) reminder.posted else emptyList(),
    )

    fun otherMember(reminder: Reminder): Reminder =
        reminder.copy(posted = emptyList(), paused = emptyList(), pausedDay = null)

    fun shouldAsk(reminder: Reminder, session: Session?): Boolean = session != null && !reminder.asked && !reminder.on

    fun date(moment: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(moment).atZone(zone).toLocalDate()

    /** False for a time when the API, which counts in UTC, is still on another date. */
    fun sameDayAsServer(moment: Long, zone: ZoneId): Boolean = date(moment, zone).toString() == Decisions.day(moment)

    /** "Every 3 days" does not say which day, so it is never due here. */
    fun isDue(description: String?, day: LocalDate): Boolean = when {
        description == null -> false
        description == "today" -> true
        description == "this week" -> day.dayOfWeek == DayOfWeek.SUNDAY // the API's week starts on Monday
        description.startsWith("on ") -> day.dayOfWeek in namedDays(description.removePrefix("on "))
        else -> false
    }

    fun pausedOn(chores: List<ApiListedChore>, day: LocalDate): List<String> = chores.filter { chore ->
        chore.pauses.orEmpty().any {
            day >= LocalDate.parse(it.start.take(10)) && day <= LocalDate.parse(it.end.take(10))
        }
    }.map { it.choreId }

    fun notice(chores: List<Named>): Notice? {
        if (chores.isEmpty()) return null
        val title = if (chores.size == 1) "1 chore left today" else "${chores.size} chores left today"
        return Notice(title, chores.joinToString(", ") { it.title })
    }

    /** The reminder on screen should be taken away. */
    fun isOver(reminder: Reminder, state: WidgetState): Boolean = reminder.posted.isNotEmpty() && (
        !reminder.on || state.session == null || state.fetchedDay != reminder.shownDay ||
            reminder.posted.none { id -> state.rows.any { it.choreId == id && it.kind == Kind.TODO } }
        )
}
