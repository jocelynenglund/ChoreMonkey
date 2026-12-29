package se.itsybit.choremonkey.home.core

import kotlinx.serialization.Serializable

/**
 * Who is signed in. Ids only: the PIN stays in the web app. isAdmin says what to show a parent; it is not
 * a safeguard, since the API asks nothing of whoever reads these.
 */
@Serializable
data class Session(val householdId: String, val memberId: String, val isAdmin: Boolean = false) {
    fun sameMember(other: Session?) = other != null && other.householdId == householdId && other.memberId == memberId
}

/** In the order the widget lists them. */
@Serializable
enum class Kind { OVERDUE, TODO, DONE }

@Serializable
data class Row(val choreId: String, val title: String, val kind: Kind, val period: String? = null, val due: String? = null) {
    /** A chore can be both missed last time and due now, so the id alone does not name a row. */
    val key: String get() = (if (kind == Kind.OVERDUE) "late:" else "now:") + choreId
}

/** A tap that has not been settled yet. Saved, so it outlives the app's process. */
@Serializable
data class PendingTap(val choreId: String, val tappedAt: Long, val sending: Boolean = false)

@Serializable
enum class Problem { NO_INTERNET, FAILED, SIGN_IN }

@Serializable
data class WidgetState(
    val session: Session? = null,
    val name: String? = null,
    val rows: List<Row> = emptyList(),
    /** The server's (UTC) date of the last successful read, null before the first. */
    val fetchedDay: String? = null,
    val pending: List<PendingTap> = emptyList(),
    /** By chore id: why a tap did not stick. */
    val problems: Map<String, Problem> = emptyMap(),
    val refreshProblem: Problem? = null,
    val lastTapAt: Long = 0,
    /** The payday last heard of (yyyy-MM-dd). The only thing about pay that is ever saved. */
    val payday: String? = null,
    /** What the Family widget shows, for parents. */
    val family: FamilyData? = null,
)

// The API's my-chores answer. isOptional has no default on purpose: an API that does not say
// which chores are bonus chores must not get one of them ticked.
@Serializable
data class ApiChore(val choreId: String, val displayName: String, val isOptional: Boolean, val dueDescription: String? = null)

@Serializable
data class ApiOverdue(val choreId: String, val displayName: String, val overduePeriod: String)

@Serializable
data class MyChores(
    val pending: List<ApiChore>,
    val overdue: List<ApiOverdue>,
    val completed: List<ApiChore>,
)
