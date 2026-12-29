package se.itsybit.choremonkey.home.core

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The API answered, but not with success. */
class ApiException(val status: Int) : IOException("HTTP $status")

interface ChoreService {
    suspend fun myChores(session: Session): MyChores
    suspend fun memberName(session: Session): String?
    suspend fun complete(session: Session, choreId: String)
}

interface StateStore {
    fun read(): WidgetState
    /** Applies the change in one step and saves it before returning. */
    fun update(change: (WidgetState) -> WidgetState): WidgetState
}

/** Runs the decisions against the store and the API. One per process. */
class Engine(private val store: StateStore, private val api: ChoreService, private val now: () -> Long) {
    /** One request to the API at a time, so a tap is never sent twice at once. */
    private val network = Mutex()

    /** Runs [block] while no send or refresh is under way. */
    suspend fun <T> alone(block: suspend () -> T): T = network.withLock { block() }

    /** True when the tap started the five seconds. */
    fun tap(choreId: String): Boolean {
        var started = false
        store.update { state ->
            Decisions.tap(state, choreId, now()).also { started = it.pending.size > state.pending.size }
        }
        return started
    }

    fun undo(choreId: String) {
        store.update { Decisions.undo(it, choreId, now()) }
    }

    /** True when somebody else than before is signed in. */
    fun signedIn(session: Session?): Boolean {
        var changed = false
        store.update { state ->
            changed = state.session != session
            Decisions.sessionChanged(state, session)
        }
        return changed
    }

    /** Sends every tap whose five seconds are over. */
    suspend fun flush(changed: suspend () -> Unit = {}) = network.withLock {
        while (true) {
            var claimed: PendingTap? = null
            val state = store.update { current ->
                val due = Decisions.nextDue(current, now())
                claimed = due
                if (due == null) current else Decisions.claim(current, due.choreId)
            }
            val tap = claimed ?: break
            val session = state.session ?: break
            changed()
            send(session, tap)
            changed()
        }
    }

    private suspend fun send(session: Session, tap: PendingTap) {
        val id = tap.choreId
        if (Decisions.isStale(tap, now())) {
            settle(session) { Decisions.failed(it, id, Problem.FAILED) }
            return
        }
        // Read again just before sending: it may be done already, by an earlier try or from the web.
        val before = attempt { api.myChores(session) }.getOrElse { error ->
            settle(session) { Decisions.failed(it, id, problemOf(error)) }
            return
        }
        if (before.pending.none { it.choreId == id && !it.isOptional }) {
            // Done already, or no longer this child's: send nothing.
            settle(session) { Decisions.done(Decisions.refreshed(it, before, null, now()), id) }
            return
        }
        val error = attempt { api.complete(session, id) }.exceptionOrNull()
        if (error == null) {
            val read = attempt { api.myChores(session) }.getOrNull()
            settle(session) { state ->
                Decisions.done(if (read == null) state else Decisions.refreshed(state, read, null, now()), id)
            }
            return
        }
        // It may have arrived even so. Only the server knows.
        val after = attempt { api.myChores(session) }.getOrNull()
        settle(session) { state ->
            val read = if (after == null) state else Decisions.refreshed(state, after, null, now())
            if (after != null && after.completed.any { it.choreId == id }) Decisions.done(read, id)
            else Decisions.failed(read, id, problemOf(error))
        }
    }

    suspend fun refresh() = network.withLock {
        val session = store.read().session ?: return@withLock
        attempt { api.memberName(session) to api.myChores(session) }.fold(
            onSuccess = { (name, chores) -> settle(session) { Decisions.refreshed(it, chores, name, now()) } },
            onFailure = { error ->
                val gone = error is ApiException && error.status == 404
                settle(session) { Decisions.refreshFailed(it, if (gone) Problem.SIGN_IN else problemOf(error)) }
            },
        )
    }

    /** Applies an answer only if the same child is still signed in. */
    private fun settle(session: Session, change: (WidgetState) -> WidgetState) {
        store.update { if (session.sameMember(it.session)) change(it) else it }
    }

    private fun problemOf(error: Throwable): Problem =
        if (error is IOException && error !is ApiException) Problem.NO_INTERNET else Problem.FAILED

    private inline fun <T> attempt(call: () -> T): Result<T> =
        try {
            Result.success(call())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
}
