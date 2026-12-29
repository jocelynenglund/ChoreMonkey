package se.itsybit.choremonkey.home.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import se.itsybit.choremonkey.home.core.Fixtures.NOW

/** NOW is a Monday. */
class DueTest {
    private val day = 24 * 60 * 60_000L

    @Test fun `a daily chore is due today`() = assertEquals("today", due("today", NOW))

    @Test fun `a weekly chore is due this week`() = assertEquals("this week", due("this week", NOW))

    @Test fun `a chore on a weekday says which one`() {
        assertEquals("Thu", due("on thursday", NOW))
        assertEquals("Thu", due("on Thursday", NOW))
        assertEquals("Thu", due("on Thu", NOW))
    }

    @Test fun `the day before and the day itself are said in words`() {
        assertEquals("tomorrow", due("on thursday", NOW + 2 * day))
        assertEquals("today", due("on thursday", NOW + 3 * day))
    }

    @Test fun `with several days the next one counts`() {
        assertEquals("Wed", due("on saturday, wednesday", NOW))
        assertEquals("Sat", due("on saturday, wednesday", NOW + 3 * day))
    }

    @Test fun `once its day has passed it is still due this week`() = assertEquals("this week", due("on monday", NOW + day))

    @Test fun `every few days is said as it is`() = assertEquals("every 3 days", due("every 3 days", NOW))

    @Test fun `a one-time chore has no date`() = assertNull(due("one-time", NOW))

    @Test fun `nothing, or something new from the server, is left out`() {
        assertNull(due(null, NOW))
        assertNull(due("on Blursday", NOW))
        assertNull(due("whenever", NOW))
    }

    @Test fun `the widget shows it only while the chore is still to do`() {
        val state = Fixtures.loaded(
            Fixtures.chores(
                pending = listOf(Fixtures.chore("cat", due = "today"), Fixtures.chore("bins", due = "on thursday")),
                completed = listOf(Fixtures.chore("bed", due = "today")),
            ),
        )
        fun dues(s: WidgetState) = (view(s, NOW) as WidgetView.Chores).rows.associate { it.choreId to it.due }
        assertEquals(mapOf("cat" to "today", "bins" to "Thu", "bed" to null), dues(state))
        assertEquals(null, dues(Decisions.tap(state, "cat", NOW))["cat"])
    }
}
