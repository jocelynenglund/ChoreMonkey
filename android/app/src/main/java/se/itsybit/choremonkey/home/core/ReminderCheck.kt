package se.itsybit.choremonkey.home.core

import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

interface ReminderService : ChoreService {
    suspend fun chores(householdId: String): List<ApiListedChore>
}

interface ReminderStore {
    fun readReminder(): Reminder
    fun updateReminder(change: (Reminder) -> Reminder): Reminder
}

/** Decides, at the chosen time, what the reminder says, if anything. */
class ReminderCheck(
    private val store: StateStore,
    private val reminders: ReminderStore,
    private val engine: Engine,
    private val api: ReminderService,
    private val now: () -> Long,
    private val zone: () -> ZoneId,
    private val patienceMs: Long = 45_000,
) {
    /** Deals with the time [due] and gives what to show. Null means stay quiet. */
    suspend fun check(due: Long): Notice? = engine.alone {
        val reminder = reminders.readReminder()
        val session = store.read().session
        if (!reminder.on || ReminderRules.dealtWith(reminder, due)) return@alone null
        if (session == null) {
            reminders.updateReminder { it.copy(checked = due) }
            return@alone null
        }
        val started = now()
        val day = ReminderRules.date(started, zone())
        val inTime = started - due <= LATE_MS && ReminderRules.date(due, zone()) == day
        val chores = if (inTime && ReminderRules.sameDayAsServer(started, zone()) && reminder.shownDay != day.toString()) {
            left(session, day)
        } else {
            emptyList()
        }
        // Looked at again after the waiting: somebody else may be signed in, or it may be off now.
        val state = store.read()
        val after = reminders.readReminder()
        if (!session.sameMember(state.session) || !after.on) return@alone null
        val ticked = state.pending.map { it.choreId }.toSet()
        val named = chores.filterNot { it.choreId in ticked || it.choreId in after.paused }
        val notice = ReminderRules.notice(named)
        // Written before anything is shown: at most one a day, whatever happens next.
        reminders.updateReminder {
            if (notice == null) it.copy(checked = due)
            else it.copy(checked = due, shownDay = day.toString(), posted = named.map(Named::choreId))
        }
        notice
    }

    /** What is due and not done: as the API says now, else as it said earlier today. */
    private suspend fun left(session: Session, day: LocalDate): List<Named> {
        val answer = patiently { api.myChores(session) to api.chores(session.householdId) }
        val (mine, listed) = answer.getOrElse { error ->
            if (error is ApiException && error.status == 404) return emptyList()
            return stored(day)
        }
        keepPauses(session, ReminderRules.pausedOn(listed, day), day.toString())
        store.update { if (session.sameMember(it.session)) Decisions.refreshed(it, mine, null, now()) else it }
        return mine.pending
            .filter { !it.isOptional && ReminderRules.isDue(it.dueDescription, day) }
            .map { Named(it.choreId, it.displayName) }
    }

    /** A wrong reminder is worse than none: only rows and pauses that were both read today. */
    private fun stored(day: LocalDate): List<Named> {
        val state = store.read()
        if (state.fetchedDay != day.toString() || reminders.readReminder().pausedDay != day.toString()) return emptyList()
        return state.rows.filter { it.kind == Kind.TODO && ReminderRules.isDue(it.due, day) }
            .map { Named(it.choreId, it.title) }
    }

    /** Gives up after [patienceMs], even on a request that cannot be interrupted. */
    private suspend fun <T> patiently(call: suspend () -> T): Result<T> {
        val apart = CoroutineScope(coroutineContext.minusKey(Job) + Job())
        val request = apart.async {
            try {
                Result.success(call())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        return withTimeoutOrNull(patienceMs) { request.await() }
            ?: Result.failure<T>(java.io.IOException("no answer")).also { request.cancel() }
    }

    /** Reads which chores are paused, so that a later check without internet can trust the stored rows. */
    suspend fun readPauses() {
        val session = store.read().session ?: return
        val today = Decisions.day(now())
        val listed = patiently { api.chores(session.householdId) }.getOrNull() ?: return
        keepPauses(session, ReminderRules.pausedOn(listed, LocalDate.parse(today)), today)
    }

    private fun keepPauses(session: Session, paused: List<String>, day: String) {
        if (session.sameMember(store.read().session)) reminders.updateReminder { it.copy(paused = paused, pausedDay = day) }
    }
}
