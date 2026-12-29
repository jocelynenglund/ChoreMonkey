package se.itsybit.choremonkey.home.core

import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import se.itsybit.choremonkey.home.core.Fixtures.NOW
import se.itsybit.choremonkey.home.core.Fixtures.chore
import se.itsybit.choremonkey.home.core.Fixtures.chores
import se.itsybit.choremonkey.home.core.Fixtures.late

class FamilyTest {
    private val parent = Fixtures.juno.copy(isAdmin = true)
    private val juno = ApiMember(Fixtures.juno.memberId, "Juno")
    private val bo = ApiMember(Fixtures.bo.memberId, "Bo")
    private val kit = ApiMember("a0000000-0000-0000-0000-000000000003", "Kit")
    private val zone = ZoneId.of("Europe/Stockholm")

    private class FakeFamily : FamilyService {
        var members = emptyList<ApiMember>()
        val chores = mutableMapOf<String, MyChores>()
        var activity = emptyList<ApiActivity>()
        var failure: Exception? = null
        val requests = mutableListOf<String>()
        var onRequest: () -> Unit = {}

        private fun request(name: String) {
            requests += name
            onRequest()
            failure?.let { throw it }
        }

        override suspend fun members(householdId: String) = members.also { request("members") }
        override suspend fun myChores(session: Session) =
            (chores[session.memberId] ?: Fixtures.chores()).also { request("chores " + session.memberId.takeLast(1)) }
        override suspend fun activity(householdId: String) = activity.also { request("activity") }
    }

    private class FakeStore(var state: WidgetState) : StateStore {
        override fun read() = state
        override fun update(change: (WidgetState) -> WidgetState) = change(state).also { state = it }
    }

    private val api = FakeFamily().apply {
        members = listOf(juno, bo, kit)
        chores[juno.memberId] = chores(
            pending = listOf(chore("a")),
            completed = listOf(chore("b"), chore("c"), chore("d"), chore("bonus", bonus = true)),
        )
        chores[bo.memberId] = chores(completed = listOf(chore("e")), pending = listOf(chore("x", bonus = true)))
        chores[kit.memberId] = chores(pending = listOf(chore("f")), overdue = listOf(late("g")))
    }
    private val store = FakeStore(WidgetState(session = parent))
    private val refresh = FamilyRefresh(store, api) { NOW }

    private fun shown(now: Long = NOW) = familyView(store.state, now, zone) as FamilyView.Family

    private fun done(who: ApiMember, what: String, at: String) =
        ApiActivity("completion", "${who.nickname} completed $what", at, who.memberId)

    @Test fun `each member with chores gets a box`() = runTest {
        refresh.refresh()
        assertEquals(
            listOf(
                MemberBox(juno.memberId, "Juno", "3 of 4", Mood.GOING),
                MemberBox(bo.memberId, "Bo", "all done", Mood.DONE),
                MemberBox(kit.memberId, "Kit", "1 missed", Mood.MISSED),
            ),
            shown().boxes,
        )
        assertEquals("today", shown().subtitle)
    }

    @Test fun `a member with only bonus chores is left out`() = runTest {
        api.chores[bo.memberId] = chores(pending = listOf(chore("x", bonus = true)))
        refresh.refresh()
        assertEquals(listOf("Juno", "Kit"), shown().boxes.map { it.name })
    }

    @Test fun `the requests go one after another and nothing is ticked`() = runTest {
        refresh.refresh()
        assertEquals(listOf("members", "chores 1", "chores 2", "chores 3", "activity"), api.requests)
    }

    @Test fun `the newest completions are listed, at most ten`() = runTest {
        api.activity = (1..12).map { done(bo, "Chore $it", "2027-01-04T%02d:00:00+00:00".format(it - 1)) } +
            ApiActivity("chore_created", "New chore added: Sweep", "2027-01-04T09:59:00+00:00")
        refresh.refresh()
        assertEquals((12 downTo 3).map { "Bo · Chore $it" }, shown().rows.map { it.text })
    }

    @Test fun `times are ones that do not go stale`() = runTest {
        // Now is Monday 4 January 2027, 11:00 in Stockholm.
        api.activity = listOf(
            done(bo, "Feed the cat", "2027-01-04T09:55:00.1234567+00:00"),
            done(juno, "Make the bed", "2027-01-03T23:30:00+00:00"),
            done(juno, "Set the table", "2027-01-03T12:00:00+00:00"),
            done(kit, "Water the plants", "2027-01-01T12:00:00+00:00"),
            done(kit, "Sweep", "2026-12-28T12:00:00+00:00"),
        )
        refresh.refresh()
        assertEquals(listOf("10:55", "00:30", "yesterday", "Fri", "28 Dec"), shown().rows.map { it.time })
    }

    @Test fun `a line that cannot be split safely is shown as it came`() = runTest {
        api.activity = listOf(
            // The nickname is known, so "completed" inside a chore's name does no harm.
            ApiActivity("completion", "Bo completed Put completed forms away", "2027-01-04T09:00:00Z", bo.memberId),
            // Nobody the household lists, and only one place to split.
            ApiActivity("completion", "Unknown completed Sweep", "2027-01-04T08:00:00Z", "gone"),
            ApiActivity("completion", "Mo completed completed Sweep", "2027-01-04T07:00:00Z", "gone"),
            ApiActivity("completion", "Feed the cat was done", "2027-01-04T06:00:00Z"),
        )
        refresh.refresh()
        assertEquals(
            listOf("Bo · Put completed forms away", "Unknown · Sweep", "Mo completed completed Sweep", "Feed the cat was done"),
            shown().rows.map { it.text },
        )
    }

    @Test fun `a child is told it is for parents and nothing is fetched`() = runTest {
        store.state = WidgetState(session = Fixtures.juno)
        refresh.refresh()
        assertEquals(emptyList<String>(), api.requests)
        assertEquals(FamilyView.NotParent, familyView(store.state, NOW, zone))
        assertEquals(FamilyView.SignedOut, familyView(WidgetState(), NOW, zone))
    }

    @Test fun `no internet says so, and yesterday's boxes are not shown as today's`() = runTest {
        api.failure = IOException("offline")
        refresh.refresh()
        assertEquals(FamilyView.Waiting(Problem.NO_INTERNET), familyView(store.state, NOW, zone))
        api.failure = null
        refresh.refresh()
        api.failure = IOException("offline")
        refresh.refresh()
        assertEquals(3, shown().boxes.size)
        assertEquals(FamilyView.Waiting(Problem.NO_INTERNET), familyView(store.state, NOW + 24 * 3_600_000, zone))
    }

    @Test fun `without a refresh since midnight only the dated list is left`() = runTest {
        api.activity = listOf(done(bo, "Feed the cat", "2027-01-04T09:00:00Z"))
        refresh.refresh()
        val next = shown(NOW + 24 * 3_600_000)
        assertEquals(emptyList<MemberBox>(), next.boxes)
        assertEquals("not updated today", next.subtitle)
        assertEquals(listOf("yesterday"), next.rows.map { it.time })
    }

    @Test fun `an answer is dropped when somebody else signed in meanwhile`() = runTest {
        api.onRequest = { store.update { Decisions.sessionChanged(it, Fixtures.bo) } }
        refresh.refresh()
        assertNull(store.state.family)
        assertTrue(api.requests.isNotEmpty())
    }

    @Test fun `what was read is forgotten when the member stops being a parent`() = runTest {
        refresh.refresh()
        assertNull(Decisions.sessionChanged(store.state, Fixtures.juno).family)
    }
}
