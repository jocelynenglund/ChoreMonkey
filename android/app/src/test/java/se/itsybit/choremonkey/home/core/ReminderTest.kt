package se.itsybit.choremonkey.home.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import se.itsybit.choremonkey.home.core.Fixtures.chore
import se.itsybit.choremonkey.home.core.Fixtures.chores
import se.itsybit.choremonkey.home.core.Fixtures.juno
import se.itsybit.choremonkey.home.core.Fixtures.loaded

class ReminderTest {
    private val zone = ZoneId.of("Europe/Stockholm")

    /** A local time in Stockholm. 2027-01-04 is a Monday. */
    private fun at(text: String, inZone: ZoneId = zone) = LocalDateTime.parse(text).atZone(inZone).toInstant().toEpochMilli()

    private val on = Reminder(on = true, setAt = at("2027-01-01T12:00"))

    private fun next(reminder: Reminder, now: String) = ReminderRules.next(reminder, at(now), zone)

    @Test fun `off means no time to wake at`() = assertNull(next(on.copy(on = false), "2027-01-04T11:00"))

    @Test fun `before the time it is today`() = assertEquals(at("2027-01-04T16:00"), next(on, "2027-01-04T11:00"))

    @Test fun `a phone back within three hours still checks today`() =
        assertEquals(at("2027-01-04T16:00"), next(on, "2027-01-04T18:59"))

    @Test fun `later than three hours the day is skipped`() =
        assertEquals(at("2027-01-05T16:00"), next(on, "2027-01-04T19:01"))

    @Test fun `a day already dealt with is not dealt with again`() =
        assertEquals(at("2027-01-05T16:00"), next(on.copy(checked = at("2027-01-04T16:00")), "2027-01-04T16:05"))

    @Test fun `only one is shown a day, even if the time is moved later`() {
        val shown = on.copy(at = 18 * 60, checked = at("2027-01-04T16:00"), shownDay = "2027-01-04")
        assertEquals(at("2027-01-05T18:00"), next(shown, "2027-01-04T17:00"))
    }

    @Test fun `if nothing was shown, a later time the same day is checked`() {
        val quiet = on.copy(at = 18 * 60, checked = at("2027-01-04T16:00"))
        assertEquals(at("2027-01-04T18:00"), next(quiet, "2027-01-04T17:00"))
    }

    @Test fun `turning it on after the time does not fire at once`() =
        assertEquals(at("2027-01-05T16:00"), next(on.copy(setAt = at("2027-01-04T17:00")), "2027-01-04T17:00"))

    @Test fun `a time zone to the west does not give a second one the same day`() {
        val shown = on.copy(checked = at("2027-01-04T16:00"), shownDay = "2027-01-04")
        val london = ZoneId.of("Europe/London")
        assertEquals(at("2027-01-05T16:00", london), ReminderRules.next(shown, at("2027-01-04T16:30"), london))
    }

    @Test fun `a date line crossing back a day gives none for the day already had`() {
        val shown = on.copy(shownDay = "2027-01-05", checked = at("2027-01-05T16:00"))
        assertEquals(at("2027-01-06T16:00"), next(shown, "2027-01-04T17:00"))
    }

    @Test fun `a clock once set far ahead does not block for ever`() {
        val shown = on.copy(shownDay = "2027-06-01", checked = at("2027-06-01T16:00"))
        assertEquals(at("2027-01-04T16:00"), next(shown, "2027-01-04T11:00"))
    }

    @Test fun `turning it on or moving it restarts from now, changing the sound does not`() {
        val off = Reminder()
        assertEquals(50L, ReminderRules.changed(off, true, 960, Sound.MONKEY, 50L).setAt)
        assertEquals(60L, ReminderRules.changed(on, true, 17 * 60, Sound.MONKEY, 60L).setAt)
        val sounded = ReminderRules.changed(on, true, on.at, Sound.DRUM, 70L)
        assertEquals(on.setAt, sounded.setAt)
        assertEquals(Sound.DRUM, sounded.sound)
    }

    @Test fun `turning it off forgets what is on screen`() =
        assertEquals(emptyList<String>(), ReminderRules.changed(on.copy(posted = listOf("cat")), false, 960, Sound.MONKEY, 1).posted)

    @Test fun `another member keeps the phone's choices but not the other's chores`() {
        val other = ReminderRules.otherMember(
            on.copy(at = 1000, asked = true, shownDay = "2027-01-04", posted = listOf("cat"), paused = listOf("dog"), pausedDay = "2027-01-04"),
        )
        assertEquals(on.copy(at = 1000, asked = true, shownDay = "2027-01-04"), other)
    }

    @Test fun `the question comes once, to somebody signed in who has it off`() {
        assertTrue(ReminderRules.shouldAsk(Reminder(), juno))
        assertFalse(ReminderRules.shouldAsk(Reminder(), null))
        assertFalse(ReminderRules.shouldAsk(Reminder(asked = true), juno))
        assertFalse(ReminderRules.shouldAsk(on, juno))
    }

    @Test fun `just after local midnight the server still counts yesterday`() {
        assertFalse(ReminderRules.sameDayAsServer(at("2027-01-04T00:30"), zone))
        assertTrue(ReminderRules.sameDayAsServer(at("2027-01-04T01:00"), zone))
    }

    @Test fun `daily is due, named days on those days, this week on Sunday only`() {
        val monday = LocalDate.parse("2027-01-04")
        val sunday = LocalDate.parse("2027-01-10")
        assertTrue(ReminderRules.isDue("today", monday))
        assertTrue(ReminderRules.isDue("on monday, thursday", monday))
        assertFalse(ReminderRules.isDue("on monday, thursday", sunday))
        assertFalse(ReminderRules.isDue("this week", monday))
        assertFalse(ReminderRules.isDue("this week", LocalDate.parse("2027-01-09")))
        assertTrue(ReminderRules.isDue("this week", sunday))
    }

    @Test fun `every few days, one-time and unknown are left out`() {
        val monday = LocalDate.parse("2027-01-04")
        listOf("every 3 days", "one-time", "on ", "sometimes", null).forEach {
            assertFalse("$it", ReminderRules.isDue(it, monday))
        }
    }

    @Test fun `a chore is paused from the first day of a window through the last`() {
        val list = listOf(
            ApiListedChore("cat", listOf(ApiPause("2027-01-04T00:00:00Z", "2027-01-06T00:00:00Z"))),
            ApiListedChore("dog", listOf(ApiPause("2027-01-01T00:00:00", "2027-01-03T00:00:00"))),
            ApiListedChore("bed"),
        )
        assertEquals(listOf("cat"), ReminderRules.pausedOn(list, LocalDate.parse("2027-01-04")))
        assertEquals(listOf("cat"), ReminderRules.pausedOn(list, LocalDate.parse("2027-01-06")))
        assertEquals(emptyList<String>(), ReminderRules.pausedOn(list, LocalDate.parse("2027-01-07")))
    }

    @Test fun `the words count the chores and name them`() {
        assertNull(ReminderRules.notice(emptyList()))
        assertEquals(Notice("1 chore left today", "Feed the fish"), ReminderRules.notice(listOf(Named("f", "Feed the fish"))))
        assertEquals(
            Notice("2 chores left today", "Feed the fish, Make the bed"),
            ReminderRules.notice(listOf(Named("f", "Feed the fish"), Named("b", "Make the bed"))),
        )
    }

    private val todo = loaded(chores(pending = listOf(chore("cat", due = "today"), chore("table", due = "today"))))
    private val posted = on.copy(posted = listOf("cat", "table"), shownDay = Decisions.day(Fixtures.NOW))

    @Test fun `it stays while something it named is still to do`() {
        assertFalse(ReminderRules.isOver(posted, todo))
        assertFalse(ReminderRules.isOver(posted, Decisions.done(todo, "cat")))
    }

    @Test fun `it goes when everything named is done, on sign-out, when off and on a new day`() {
        assertTrue(ReminderRules.isOver(posted, Decisions.done(Decisions.done(todo, "cat"), "table")))
        assertTrue(ReminderRules.isOver(posted, WidgetState()))
        assertTrue(ReminderRules.isOver(posted.copy(on = false), todo))
        assertTrue(ReminderRules.isOver(posted, todo.copy(fetchedDay = "2027-01-05")))
        assertFalse(ReminderRules.isOver(on, todo))
    }
}
