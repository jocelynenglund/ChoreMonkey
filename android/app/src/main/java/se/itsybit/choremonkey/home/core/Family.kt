package se.itsybit.choremonkey.home.core

import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.TextStyle
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** How many chores are on the Family widget's list. */
const val FEED = 10

@Serializable
data class ApiMember(val memberId: String, val nickname: String)

@Serializable
data class ApiActivity(val type: String, val description: String, val timestamp: String, val memberId: String? = null)

interface FamilyService {
    suspend fun members(householdId: String): List<ApiMember>
    suspend fun myChores(session: Session): MyChores
    suspend fun activity(householdId: String): List<ApiActivity>
}

/** What the Family widget last read. */
@Serializable
data class FamilyData(
    /** The server's (UTC) date of the last successful read, null before the first. */
    val day: String? = null,
    val members: List<MemberDay> = emptyList(),
    val done: List<Completion> = emptyList(),
    val problem: Problem? = null,
)

/** One member's chores, bonus chores aside. */
@Serializable
data class MemberDay(val memberId: String, val name: String, val done: Int, val total: Int, val missed: Int)

@Serializable
data class Completion(val text: String, val at: Long? = null)

/** Reads the family for a parent. One request at a time, and nothing is ever written. */
class FamilyRefresh(private val store: StateStore, private val api: FamilyService, private val now: () -> Long) {
    private val network = Mutex()

    suspend fun refresh() = network.withLock {
        val session = store.read().session?.takeIf { it.isAdmin } ?: return@withLock
        try {
            val members = api.members(session.householdId)
            val days = members.mapNotNull {
                memberDay(it, api.myChores(Session(session.householdId, it.memberId)))
            }
            val done = completions(api.activity(session.householdId), members)
            settle(session) { FamilyData(Decisions.day(now()), days, done) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val problem = if (e is IOException && e !is ApiException) Problem.NO_INTERNET else Problem.FAILED
            settle(session) { (it ?: FamilyData()).copy(problem = problem) }
        }
    }

    /** Applies an answer only if the same parent is still signed in. */
    private fun settle(session: Session, change: (FamilyData?) -> FamilyData) {
        store.update { if (it.session == session) it.copy(family = change(it.family)) else it }
    }
}

/** Null for a member without chores. */
fun memberDay(member: ApiMember, chores: MyChores): MemberDay? {
    val done = chores.completed.count { !it.isOptional }
    val missed = chores.overdue.size
    val total = done + chores.pending.count { !it.isOptional }
    if (total == 0 && missed == 0) return null
    return MemberDay(member.memberId, member.nickname, done, total, missed)
}

/** The newest completions, each as "Bo · Feed the cat". */
fun completions(activity: List<ApiActivity>, members: List<ApiMember>): List<Completion> {
    val names = members.associate { it.memberId to it.nickname }
    return activity.filter { it.type == "completion" }
        .map { Completion(line(it.description, names[it.memberId]), instant(it.timestamp)) }
        .sortedByDescending { it.at ?: 0 }
        .take(FEED)
}

private const val COMPLETED = " completed "

/** The API's "<nickname> completed <chore>". Left as it came unless there is only one way to split it. */
private fun line(description: String, name: String?): String {
    if (name != null && description.startsWith(name + COMPLETED)) {
        return "$name · ${description.removePrefix(name + COMPLETED)}"
    }
    val parts = description.split(COMPLETED)
    // "Mo completed completed Sweep" hides a second place in the overlapping space.
    val once = parts.size == 2 && description.indexOf(COMPLETED) == description.lastIndexOf(COMPLETED)
    return if (once && parts.all { it.isNotBlank() }) "${parts[0]} · ${parts[1]}" else description
}

private fun instant(timestamp: String): Long? = try {
    OffsetDateTime.parse(timestamp).toInstant().toEpochMilli()
} catch (e: DateTimeParseException) {
    try {
        LocalDateTime.parse(timestamp).toInstant(ZoneOffset.UTC).toEpochMilli()
    } catch (e: DateTimeParseException) {
        null
    }
}

/**
 * When something was done, in words that stay true while the widget is not redrawn: the clock time today
 * rather than "5 min ago", then "yesterday", the weekday, and the date.
 */
fun whenDone(at: Long, now: Long, zone: ZoneId): String {
    val then = Instant.ofEpochMilli(at).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val day: LocalDate = then.toLocalDate()
    return when {
        day >= today -> then.format(DateTimeFormatter.ofPattern("HH:mm"))
        day == today.minusDays(1) -> "yesterday"
        day > today.minusDays(7) -> day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
        else -> day.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
    }
}

enum class Mood { GOING, DONE, MISSED }

data class MemberBox(val memberId: String, val name: String, val status: String, val mood: Mood)

data class ActivityRow(val text: String, val time: String)

/** What the Family widget shows. */
sealed interface FamilyView {
    data object SignedOut : FamilyView
    data object NotParent : FamilyView
    data class Waiting(val problem: Problem?) : FamilyView
    data class Family(val subtitle: String, val boxes: List<MemberBox>, val rows: List<ActivityRow>) : FamilyView
}

fun familyView(state: WidgetState, now: Long, zone: ZoneId): FamilyView {
    val session = state.session ?: return FamilyView.SignedOut
    if (!session.isAdmin) return FamilyView.NotParent
    val data = state.family
    val day = data?.day ?: return FamilyView.Waiting(data?.problem)
    val today = day == Decisions.day(now)
    // Yesterday's ticks must not pass for today's.
    if (!today && data.problem != null) return FamilyView.Waiting(data.problem)
    val boxes = if (!today) emptyList() else data.members.map { member ->
        val (status, mood) = when {
            member.missed > 0 -> "${member.missed} missed" to Mood.MISSED
            member.done == member.total -> "all done" to Mood.DONE
            else -> "${member.done} of ${member.total}" to Mood.GOING
        }
        MemberBox(member.memberId, member.name, status, mood)
    }
    val rows = data.done.map { ActivityRow(it.text, it.at?.let { at -> whenDone(at, now, zone) }.orEmpty()) }
    return FamilyView.Family(if (today) "today" else "not updated today", boxes, rows)
}
