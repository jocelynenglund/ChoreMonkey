package se.itsybit.choremonkey.home.core

import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import se.itsybit.choremonkey.home.core.Fixtures.bo
import se.itsybit.choremonkey.home.core.Fixtures.chore
import se.itsybit.choremonkey.home.core.Fixtures.chores
import se.itsybit.choremonkey.home.core.Fixtures.juno
import se.itsybit.choremonkey.home.core.Fixtures.late

class ReminderCheckTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    /** Monday 2027-01-04, 16:00 in Stockholm. */
    private val due = at("2027-01-04T16:00")
    private val pause = ApiPause("2027-01-04T00:00:00", "2027-01-05T00:00:00")

    private class FakeApi : ReminderService {
        var mine = chores(
            pending = listOf(
                chore("fish", "Feed the fish", due = "today"),
                chore("bed", "Make the bed", due = "on monday"),
                chore("car", "Wash the car", bonus = true, due = "today"),
                chore("plants", "Water the plants", due = "every 3 days"),
                chore("socks", "Sort the socks", due = "this week"),
                chore("lawn", "Rake the leaves", due = "today"),
            ),
            overdue = listOf(late("dog", "Walk the dog")),
            completed = listOf(chore("table", "Set the table")),
        )
        var listed = emptyList<ApiListedChore>()
        var failure: IOException? = null
        var hangs = false
        var onRead: () -> Unit = {}

        override suspend fun myChores(session: Session): MyChores {
            if (hangs) awaitCancellation()
            failure?.let { throw it }
            onRead()
            return mine
        }

        override suspend fun chores(householdId: String): List<ApiListedChore> {
            failure?.let { throw it }
            return listed
        }

        override suspend fun memberName(session: Session) = "Juno"
        override suspend fun complete(session: Session, choreId: String) = Unit
    }

    private class FakeStore(var state: WidgetState, var reminder: Reminder) : StateStore, ReminderStore {
        override fun read() = state
        override fun update(change: (WidgetState) -> WidgetState) = change(state).also { state = it }
        override fun readReminder() = reminder
        override fun updateReminder(change: (Reminder) -> Reminder) = change(reminder).also { reminder = it }
    }

    private var time = due
    private val api = FakeApi().also { it.listed = listOf(ApiListedChore("lawn", listOf(pause))) }
    private val store = FakeStore(WidgetState(session = juno, name = "Juno"), Reminder(on = true, setAt = 0))
    private val check = ReminderCheck(store, store, Engine(store, api) { time }, api, { time }, { zone })

    private val both = Notice("2 chores left today", "Feed the fish, Make the bed")

    @Test fun `what is due and not done is named`() = runTest {
        assertEquals(both, check.check(due))
        assertEquals(listOf("fish", "bed"), store.reminder.posted)
        assertEquals("2027-01-04", store.reminder.shownDay)
        assertEquals(due, store.reminder.checked)
    }

    @Test fun `nothing left says nothing, and that time is dealt with`() = runTest {
        api.mine = chores(completed = listOf(chore("fish")))
        assertNull(check.check(due))
        assertNull(store.reminder.shownDay)
        assertEquals(due, store.reminder.checked)
    }

    @Test fun `a chore ticked in the widget and not sent yet is not named`() = runTest {
        api.onRead = { store.state = store.state.copy(pending = listOf(PendingTap("fish", time))) }
        assertEquals(Notice("1 chore left today", "Make the bed"), check.check(due))
    }

    @Test fun `the same time is not answered twice`() = runTest {
        check.check(due)
        assertNull(check.check(due))
    }

    @Test fun `off or signed out says nothing`() = runTest {
        store.reminder = Reminder()
        assertNull(check.check(due))
        store.reminder = Reminder(on = true)
        store.state = WidgetState()
        assertNull(check.check(due))
    }

    @Test fun `signed out, the time is dealt with all the same, so it is not tried over and over`() = runTest {
        store.state = WidgetState()
        check.check(due)
        assertEquals(due, store.reminder.checked)
    }

    @Test fun `it says nothing about another member who signed in meanwhile`() = runTest {
        api.onRead = { store.state = WidgetState(session = bo) }
        assertNull(check.check(due))
        assertEquals(emptyList<String>(), store.reminder.posted)
    }

    @Test fun `a time when the server is on another day says nothing`() = runTest {
        time = at("2027-01-04T00:30")
        assertNull(check.check(time))
    }

    @Test fun `without internet what was read today is used, pauses too`() = runTest {
        time = at("2027-01-04T09:00")
        store.state = Decisions.refreshed(store.state, api.mine, "Juno", time)
        check.readPauses()
        time = due
        api.failure = IOException("offline")
        assertEquals(both, check.check(due))
    }

    @Test fun `without internet, rows from yesterday are not used`() = runTest {
        time = at("2027-01-03T12:00")
        store.state = Decisions.refreshed(store.state, api.mine, "Juno", time)
        check.readPauses()
        time = due
        api.failure = IOException("offline")
        assertNull(check.check(due))
    }

    @Test fun `without internet and without today's pauses it stays quiet`() = runTest {
        store.state = Decisions.refreshed(store.state, api.mine, "Juno", at("2027-01-04T09:00"))
        api.failure = IOException("offline")
        assertNull(check.check(due))
    }

    @Test fun `a member who is gone gets nothing from the stored rows`() = runTest {
        time = at("2027-01-04T09:00")
        store.state = Decisions.refreshed(store.state, api.mine, "Juno", time)
        check.readPauses()
        time = due
        api.failure = ApiException(404)
        assertNull(check.check(due))
    }

    @Test fun `an API that does not answer falls back to today's rows`() = runTest {
        time = at("2027-01-04T09:00")
        store.state = Decisions.refreshed(store.state, api.mine, "Juno", time)
        check.readPauses()
        time = due
        api.hangs = true
        assertEquals(both, check.check(due))
    }

    @Test fun `a check that comes more than three hours late says nothing`() = runTest {
        time = at("2027-01-04T19:01")
        assertNull(check.check(due))
        assertEquals(due, store.reminder.checked)
    }

    @Test fun `the fresh answer also reaches the widgets`() = runTest {
        check.check(due)
        assertEquals("2027-01-04", store.state.fetchedDay)
    }
}
