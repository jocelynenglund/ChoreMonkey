package se.itsybit.choremonkey.home.core

import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import se.itsybit.choremonkey.home.core.Fixtures.NOW
import se.itsybit.choremonkey.home.core.Fixtures.chore
import se.itsybit.choremonkey.home.core.Fixtures.chores
import se.itsybit.choremonkey.home.core.Fixtures.juno
import se.itsybit.choremonkey.home.core.Fixtures.loaded

class EngineTest {
    /** A household with one chore, "cat". */
    private class FakeApi : ChoreService {
        val completions = mutableListOf<String>()
        var offline = false
        var reads = 0
        /** What a send does: the failure it throws, and whether the server recorded it first. */
        var sendFails: IOException? = null
        var recordsBeforeFailing = false
        var onSend: () -> Unit = {}

        override suspend fun myChores(session: Session): MyChores {
            if (offline) throw IOException("offline")
            reads++
            val cat = listOf(chore("cat"))
            return if ("cat" in completions) chores(completed = cat) else chores(pending = cat)
        }

        override suspend fun memberName(session: Session) = "Juno"

        override suspend fun complete(session: Session, choreId: String) {
            onSend()
            sendFails?.let {
                if (recordsBeforeFailing) completions += choreId
                throw it
            }
            completions += choreId
        }
    }

    private class FakeStore(var state: WidgetState) : StateStore {
        override fun read() = state
        override fun update(change: (WidgetState) -> WidgetState) = change(state).also { state = it }
    }

    private var time = NOW
    private val api = FakeApi()
    private val store = FakeStore(loaded(chores(pending = listOf(chore("cat")))))
    private val engine = Engine(store, api) { time }

    private fun row() = store.state.rows.single()

    private suspend fun tapAndWait() {
        engine.tap("cat")
        time += UNDO_MS
        engine.flush()
    }

    @Test fun `nothing is sent during the five seconds`() = runTest {
        assertTrue(engine.tap("cat"))
        time += 4_000
        engine.flush()
        assertTrue(api.completions.isEmpty())
    }

    @Test fun `after five seconds it is sent once`() = runTest {
        tapAndWait()
        engine.flush()
        assertEquals(listOf("cat"), api.completions)
        assertEquals(Kind.DONE, row().kind)
        assertTrue(store.state.pending.isEmpty())
    }

    @Test fun `the chores are read again after a send`() = runTest {
        tapAndWait()
        assertEquals(2, api.reads)
    }

    @Test fun `a double tap is sent once`() = runTest {
        assertTrue(engine.tap("cat"))
        assertEquals(false, engine.tap("cat"))
        time += UNDO_MS
        engine.flush()
        assertEquals(1, api.completions.size)
    }

    @Test fun `undone is never sent`() = runTest {
        engine.tap("cat")
        time += 2_000
        engine.undo("cat")
        time += UNDO_MS
        engine.flush()
        assertTrue(api.completions.isEmpty())
    }

    @Test fun `already done for this period sends nothing and shows done`() = runTest {
        engine.tap("cat")
        api.completions += "cat" // done from the web meanwhile
        time += UNDO_MS
        engine.flush()
        assertEquals(1, api.completions.size)
        assertEquals(Kind.DONE, row().kind)
    }

    @Test fun `without internet the row goes back`() = runTest {
        api.offline = true
        tapAndWait()
        assertEquals(Kind.TODO, row().kind)
        assertEquals(mapOf("cat" to Problem.NO_INTERNET), store.state.problems)
        assertTrue(store.state.pending.isEmpty())
    }

    @Test fun `an error from the server says it did not work`() = runTest {
        api.sendFails = ApiException(500)
        tapAndWait()
        assertEquals(Kind.TODO, row().kind)
        assertEquals(mapOf("cat" to Problem.FAILED), store.state.problems)
    }

    @Test fun `a timeout the server did record shows done`() = runTest {
        api.sendFails = SocketTimeoutException()
        api.recordsBeforeFailing = true
        tapAndWait()
        assertEquals(Kind.DONE, row().kind)
        assertTrue(store.state.problems.isEmpty())
    }

    @Test fun `a timeout followed by a retry records once`() = runTest {
        api.sendFails = SocketTimeoutException()
        api.recordsBeforeFailing = true
        api.onSend = { api.offline = true } // the answer and the re-read are both lost
        tapAndWait()
        assertEquals(Kind.TODO, row().kind)

        api.offline = false
        api.onSend = {}
        api.sendFails = null
        tapAndWait()
        assertEquals(1, api.completions.size)
        assertEquals(Kind.DONE, row().kind)
    }

    @Test fun `a send the process died in is not sent twice`() = runTest {
        engine.tap("cat")
        store.update { Decisions.claim(it, "cat") }
        api.completions += "cat"
        time += 30_000
        engine.flush()
        assertEquals(1, api.completions.size)
        assertEquals(Kind.DONE, row().kind)
    }

    @Test fun `a tap waiting since long ago is dropped, not sent`() = runTest {
        engine.tap("cat")
        time += GIVE_UP_MS + 1
        engine.flush()
        assertTrue(api.completions.isEmpty())
        assertEquals(mapOf("cat" to Problem.FAILED), store.state.problems)
    }

    @Test fun `signing out during a send leaves the widget signed out`() = runTest {
        api.onSend = { engine.signedIn(null) }
        tapAndWait()
        assertEquals(WidgetState(), store.state)
    }

    @Test fun `refresh reads the name and the chores`() = runTest {
        store.state = WidgetState(session = juno)
        engine.refresh()
        assertEquals("Juno", store.state.name)
        assertEquals("cat", row().choreId)
    }

    @Test fun `a failed refresh keeps what was there`() = runTest {
        api.offline = true
        engine.refresh()
        assertEquals("cat", row().choreId)
        assertEquals(Problem.NO_INTERNET, store.state.refreshProblem)
    }

    @Test fun `an answer still counts when only the parent flag changed meanwhile`() = runTest {
        api.onSend = { engine.signedIn(juno.copy(isAdmin = true)) }
        tapAndWait()
        assertEquals(Kind.DONE, row().kind)
    }
}
