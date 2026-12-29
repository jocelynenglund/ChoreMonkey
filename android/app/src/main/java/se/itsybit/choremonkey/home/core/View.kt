package se.itsybit.choremonkey.home.core

enum class Look { LATE, TODO, UNDOABLE, SENDING, DONE }

data class RowView(
    val key: String,
    val choreId: String,
    val title: String,
    val look: Look,
    val period: String? = null,
    val note: Problem? = null,
    /** When it is due, only while it is still to do. */
    val due: String? = null,
)

/** What the widget shows. */
sealed interface WidgetView {
    data object SignedOut : WidgetView
    data class Waiting(val problem: Problem?) : WidgetView
    data class Nothing(val name: String?) : WidgetView
    data class AllDone(val name: String?) : WidgetView
    data class Chores(val name: String?, val toDo: Int, val rows: List<RowView>) : WidgetView
}

fun view(state: WidgetState, now: Long): WidgetView {
    if (state.session == null || state.refreshProblem == Problem.SIGN_IN) return WidgetView.SignedOut
    val day = state.fetchedDay ?: return WidgetView.Waiting(state.refreshProblem)
    // Yesterday's ticks must not pass for today's.
    if (state.refreshProblem != null && day != Decisions.day(now)) return WidgetView.Waiting(state.refreshProblem)
    if (state.rows.isEmpty()) return WidgetView.Nothing(state.name)
    if (state.pending.isEmpty() && state.rows.all { it.kind == Kind.DONE }) return WidgetView.AllDone(state.name)

    val pending = state.pending.associateBy { it.choreId }
    val rows = state.rows.map { row ->
        val tap = if (row.kind == Kind.TODO) pending[row.choreId] else null
        val look = when {
            row.kind == Kind.OVERDUE -> Look.LATE
            row.kind == Kind.DONE -> Look.DONE
            tap == null -> Look.TODO
            tap.sending -> Look.SENDING
            else -> Look.UNDOABLE
        }
        val note = if (look == Look.TODO) state.problems[row.choreId] else null
        RowView(row.key, row.choreId, row.title, look, row.period, note, if (look == Look.TODO) due(row.due, now) else null)
    }
    return WidgetView.Chores(state.name, rows.count { it.look == Look.LATE || it.look == Look.TODO }, rows)
}
