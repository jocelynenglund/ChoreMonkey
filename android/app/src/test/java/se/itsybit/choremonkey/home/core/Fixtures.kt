package se.itsybit.choremonkey.home.core

/** Invented family: Juno, in The Treehouse. */
object Fixtures {
    val juno = Session("11111111-1111-1111-1111-111111111111", "a0000000-0000-0000-0000-000000000001")
    val bo = Session("11111111-1111-1111-1111-111111111111", "a0000000-0000-0000-0000-000000000002")

    /** 2027-01-04 10:00:00 UTC */
    const val NOW = 1_799_056_800_000L

    fun chore(id: String, title: String = id, bonus: Boolean = false, due: String? = null) = ApiChore(id, title, bonus, due)
    fun late(id: String, title: String = id, period: String = "yesterday") = ApiOverdue(id, title, period)

    fun chores(
        pending: List<ApiChore> = emptyList(),
        overdue: List<ApiOverdue> = emptyList(),
        completed: List<ApiChore> = emptyList(),
    ) = MyChores(pending, overdue, completed)

    val morning = chores(
        pending = listOf(chore("cat", "Feed the cat"), chore("table", "Set the table")),
        overdue = listOf(late("dog", "Walk the dog")),
        completed = listOf(chore("bed", "Make the bed")),
    )

    fun loaded(data: MyChores = morning) =
        Decisions.refreshed(WidgetState(session = juno), data, "Juno", NOW)
}
