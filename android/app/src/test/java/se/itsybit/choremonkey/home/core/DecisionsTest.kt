package se.itsybit.choremonkey.home.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import se.itsybit.choremonkey.home.core.Fixtures.NOW
import se.itsybit.choremonkey.home.core.Fixtures.chore
import se.itsybit.choremonkey.home.core.Fixtures.chores
import se.itsybit.choremonkey.home.core.Fixtures.juno
import se.itsybit.choremonkey.home.core.Fixtures.late
import se.itsybit.choremonkey.home.core.Fixtures.loaded
import se.itsybit.choremonkey.home.core.Fixtures.morning

class DecisionsTest {
    private fun list(state: WidgetState, now: Long = NOW) = view(state, now) as WidgetView.Chores
    private fun looks(state: WidgetState) = list(state).rows.map { it.title to it.look }

    @Test fun `overdue first, then to do, then done, with the count to do`() {
        val shown = list(loaded())
        assertEquals("Juno", shown.name)
        assertEquals(3, shown.toDo)
        assertEquals(
            listOf("Walk the dog" to Look.LATE, "Feed the cat" to Look.TODO, "Set the table" to Look.TODO, "Make the bed" to Look.DONE),
            looks(loaded()),
        )
        assertEquals("yesterday", shown.rows.first().period)
    }

    @Test fun `bonus chores are not shown`() {
        val state = loaded(chores(pending = listOf(chore("car", bonus = true), chore("cat")), completed = listOf(chore("lawn", bonus = true))))
        assertEquals(listOf("cat"), list(state).rows.map { it.choreId })
    }

    @Test fun `only bonus chores is nothing today`() {
        assertEquals(WidgetView.Nothing("Juno"), view(loaded(chores(pending = listOf(chore("car", bonus = true)))), NOW))
    }

    @Test fun `everything done is all done`() {
        assertEquals(WidgetView.AllDone("Juno"), view(loaded(chores(completed = listOf(chore("bed")))), NOW))
    }

    @Test fun `something overdue is not all done`() {
        val state = loaded(chores(overdue = listOf(late("dog")), completed = listOf(chore("bed"))))
        assertEquals(1, list(state).toDo)
    }

    @Test fun `no chores at all is nothing today`() {
        assertEquals(WidgetView.Nothing("Juno"), view(loaded(chores()), NOW))
    }

    @Test fun `signed out`() {
        assertEquals(WidgetView.SignedOut, view(WidgetState(), NOW))
    }

    @Test fun `a tap turns the row undoable and takes it off the count`() {
        val state = Decisions.tap(loaded(), "cat", NOW)
        assertEquals(Look.UNDOABLE, list(state).rows[1].look)
        assertEquals(2, list(state).toDo)
        assertEquals(listOf(PendingTap("cat", NOW)), state.pending)
    }

    @Test fun `a second tap on the same chore does nothing`() {
        val once = Decisions.tap(loaded(), "cat", NOW)
        assertEquals(once, Decisions.tap(once, "cat", NOW + 100))
    }

    @Test fun `an overdue or done chore cannot be tapped off`() {
        assertEquals(loaded(), Decisions.tap(loaded(), "dog", NOW))
        assertEquals(loaded(), Decisions.tap(loaded(), "bed", NOW))
    }

    @Test fun `a tap on the last chore keeps the list so it can be undone`() {
        val state = Decisions.tap(loaded(chores(pending = listOf(chore("cat")))), "cat", NOW)
        assertEquals(0, list(state).toDo)
    }

    @Test fun `undo forgets the tap`() {
        val state = Decisions.undo(Decisions.tap(loaded(), "cat", NOW), "cat", NOW + 3_000)
        assertTrue(state.pending.isEmpty())
        assertEquals(Look.TODO, list(state).rows[1].look)
        assertNull(Decisions.nextDue(state, NOW + UNDO_MS))
    }

    @Test fun `a tap is due after five seconds, not before`() {
        val state = Decisions.tap(loaded(), "cat", NOW)
        assertNull(Decisions.nextDue(state, NOW + 4_000))
        assertEquals("cat", Decisions.nextDue(state, NOW + UNDO_MS)?.choreId)
    }

    @Test fun `a clock set back does not strand a tap`() {
        val state = Decisions.tap(loaded(), "cat", NOW)
        assertEquals("cat", Decisions.nextDue(state, NOW - 3_600_000)?.choreId)
    }

    @Test fun `once sending there is no undo`() {
        val sending = Decisions.claim(Decisions.tap(loaded(), "cat", NOW), "cat")
        assertEquals(Look.SENDING, list(sending).rows[1].look)
        assertEquals(sending, Decisions.undo(sending, "cat", NOW + 6_000))
    }

    @Test fun `a tap found sending after the process died is due again`() {
        val sending = Decisions.claim(Decisions.tap(loaded(), "cat", NOW), "cat")
        assertEquals("cat", Decisions.nextDue(sending, NOW + 6_000)?.choreId)
    }

    @Test fun `a tap is given up after ten minutes or on another day`() {
        assertEquals(false, Decisions.isStale(PendingTap("cat", NOW), NOW + 60_000))
        assertEquals(true, Decisions.isStale(PendingTap("cat", NOW), NOW + GIVE_UP_MS + 1))
        val justBeforeMidnight = NOW + 14 * 3_600_000 - 1_000
        assertEquals(true, Decisions.isStale(PendingTap("cat", justBeforeMidnight), justBeforeMidnight + 5_000))
    }

    @Test fun `rows keep their places after a tap`() {
        val tapped = Decisions.tap(loaded(), "cat", NOW)
        val after = Decisions.refreshed(
            Decisions.done(tapped, "cat"),
            morning.copy(pending = listOf(chore("table", "Set the table")), completed = listOf(chore("cat", "Feed the cat"), chore("bed", "Make the bed"))),
            "Juno", NOW + 6_000,
        )
        assertEquals(listOf("late:dog", "now:cat", "now:table", "now:bed"), after.rows.map { it.key })
        assertEquals(Look.DONE, list(after).rows[1].look)
    }

    @Test fun `rows are sorted again once nobody has tapped for a while`() {
        val tapped = Decisions.done(Decisions.tap(loaded(), "cat", NOW), "cat")
        val after = Decisions.refreshed(
            tapped,
            morning.copy(pending = listOf(chore("table")), completed = listOf(chore("cat"), chore("bed"))),
            "Juno", NOW + KEEP_ORDER_MS + 1,
        )
        assertEquals(listOf("late:dog", "now:table", "now:cat", "now:bed"), after.rows.map { it.key })
    }

    @Test fun `a chore done elsewhere during the five seconds sends nothing`() {
        val tapped = Decisions.tap(loaded(), "cat", NOW)
        val after = Decisions.refreshed(tapped, morning.copy(pending = emptyList(), completed = listOf(chore("cat"))), "Juno", NOW + 2_000)
        assertTrue(after.pending.isEmpty())
        assertEquals(Look.DONE, list(after).rows.first { it.choreId == "cat" }.look)
    }

    @Test fun `a failed send puts the row back with a note`() {
        val sending = Decisions.claim(Decisions.tap(loaded(), "cat", NOW), "cat")
        val state = Decisions.failed(sending, "cat", Problem.NO_INTERNET)
        val row = list(state).rows[1]
        assertEquals(Look.TODO, row.look)
        assertEquals(Problem.NO_INTERNET, row.note)
        assertEquals(3, list(state).toDo)
        assertNull(list(Decisions.tap(state, "cat", NOW + 8_000)).rows[1].note)
    }

    @Test fun `yesterday's chores are not shown when today's cannot be read`() {
        val tomorrow = NOW + 24 * 3_600_000
        val state = Decisions.refreshFailed(loaded(chores(completed = listOf(chore("bed")))), Problem.NO_INTERNET)
        assertEquals(WidgetView.AllDone("Juno"), view(state, NOW + 60_000))
        assertEquals(WidgetView.Waiting(Problem.NO_INTERNET), view(state, tomorrow))
    }

    @Test fun `signing out clears everything and another child starts empty`() {
        val tapped = Decisions.tap(loaded(), "cat", NOW)
        assertEquals(WidgetState(), Decisions.sessionChanged(tapped, null))
        assertEquals(WidgetState(session = Fixtures.bo), Decisions.sessionChanged(tapped, Fixtures.bo))
        assertEquals(tapped, Decisions.sessionChanged(tapped, juno))
    }

    @Test fun `learning that the member is a parent keeps everything`() {
        val tapped = Decisions.tap(loaded(), "cat", NOW)
        val parent = juno.copy(isAdmin = true)
        assertEquals(tapped.copy(session = parent), Decisions.sessionChanged(tapped, parent))
    }

    @Test fun `what version 1_1 saved still loads`() {
        val saved = """{"session":{"householdId":"${juno.householdId}","memberId":"${juno.memberId}"},"name":"Juno"}"""
        val state = Json.decodeFromString<WidgetState>(saved)
        assertEquals(WidgetState(session = juno, name = "Juno"), state)
        assertEquals(false, state.session?.isAdmin)
    }

    @Test fun `a member the household no longer has is asked to sign in`() {
        assertEquals(WidgetView.SignedOut, view(Decisions.refreshFailed(loaded(), Problem.SIGN_IN), NOW))
    }
}
