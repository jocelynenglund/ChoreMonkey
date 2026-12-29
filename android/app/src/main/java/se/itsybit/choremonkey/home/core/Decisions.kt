package se.itsybit.choremonkey.home.core

const val UNDO_MS = 5_000L
/** A tap that could not be sent for this long is given up rather than recorded late. */
const val GIVE_UP_MS = 10 * 60_000L
/** Rows keep their places this long after a tap, so a second tap cannot hit another chore. */
const val KEEP_ORDER_MS = 60_000L

object Decisions {
    /** Another member, or nobody: nothing of the previous one is kept. */
    fun sessionChanged(state: WidgetState, session: Session?): WidgetState = when {
        session == state.session -> state
        session != null && session.sameMember(state.session) ->
            state.copy(session = session, family = state.family.takeIf { session.isAdmin })
        else -> WidgetState(session = session)
    }

    fun tap(state: WidgetState, choreId: String, now: Long): WidgetState {
        val tappable = state.session != null && state.rows.any { it.choreId == choreId && it.kind == Kind.TODO }
        if (!tappable || state.pending.any { it.choreId == choreId }) return state
        return state.copy(
            pending = state.pending + PendingTap(choreId, now),
            problems = state.problems - choreId,
            lastTapAt = now,
        )
    }

    fun undo(state: WidgetState, choreId: String, now: Long): WidgetState {
        if (state.pending.none { it.choreId == choreId && !it.sending }) return state
        return state.copy(pending = state.pending.filterNot { it.choreId == choreId }, lastTapAt = now)
    }

    /** The next tap to send. One found already sending was cut off by the process dying. */
    fun nextDue(state: WidgetState, now: Long): PendingTap? =
        state.pending.firstOrNull { it.sending || now - it.tappedAt !in 0 until UNDO_MS }

    fun claim(state: WidgetState, choreId: String): WidgetState =
        state.copy(pending = state.pending.map { if (it.choreId == choreId) it.copy(sending = true) else it })

    /** Too old to record: it would count for a moment the child did not mean. */
    fun isStale(tap: PendingTap, now: Long): Boolean =
        now - tap.tappedAt > GIVE_UP_MS || day(now) != day(tap.tappedAt)

    fun refreshed(state: WidgetState, chores: MyChores, name: String?, now: Long): WidgetState {
        val fresh = chores.overdue.map { Row(it.choreId, it.displayName, Kind.OVERDUE, it.overduePeriod) } +
            chores.pending.filterNot { it.isOptional }.map { Row(it.choreId, it.displayName, Kind.TODO, due = it.dueDescription) } +
            chores.completed.filterNot { it.isOptional }.map { Row(it.choreId, it.displayName, Kind.DONE) }
        val inUse = state.pending.isNotEmpty() || now - state.lastTapAt < KEEP_ORDER_MS
        val rows = if (inUse) inPlace(state.rows, fresh) else fresh
        return state.copy(
            name = name ?: state.name,
            rows = rows,
            fetchedDay = day(now),
            pending = state.pending.filter { tap ->
                tap.sending || rows.any { it.choreId == tap.choreId && it.kind == Kind.TODO }
            },
            problems = emptyMap(),
            refreshProblem = null,
        )
    }

    /** The fresh rows, with those already shown staying in the order they had. */
    private fun inPlace(shown: List<Row>, fresh: List<Row>): List<Row> {
        val byKey = fresh.associateBy { it.key }
        val kept = shown.mapNotNull { byKey[it.key] }
        val keptKeys = kept.mapTo(HashSet()) { it.key }
        return kept + fresh.filterNot { it.key in keptKeys }
    }

    fun refreshFailed(state: WidgetState, problem: Problem): WidgetState = state.copy(refreshProblem = problem)

    fun done(state: WidgetState, choreId: String): WidgetState = state.copy(
        rows = state.rows.map { if (it.choreId == choreId && it.kind == Kind.TODO) it.copy(kind = Kind.DONE) else it },
        pending = state.pending.filterNot { it.choreId == choreId },
        problems = state.problems - choreId,
    )

    fun failed(state: WidgetState, choreId: String, problem: Problem): WidgetState = state.copy(
        pending = state.pending.filterNot { it.choreId == choreId },
        problems = state.problems + (choreId to problem),
    )

    /** The API counts days in UTC, so the widget does too. */
    fun day(now: Long): String =
        java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()
}
