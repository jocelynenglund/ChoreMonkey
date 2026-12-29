package se.itsybit.choremonkey.home.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InputTest {
    @Test fun `the short name is trimmed and lower-cased`() {
        assertEquals("the-treehouse", parseFamily("  The-Treehouse \n"))
    }

    @Test fun `a whole link can be pasted`() {
        assertEquals("the-treehouse", parseFamily("https://choremonkey.itsybit.se/h/The-Treehouse"))
        assertEquals("the-treehouse", parseFamily("choremonkey.itsybit.se/h/the-treehouse/?x=1"))
        assertEquals("the-treehouse", parseFamily("/h/the-treehouse"))
    }

    @Test fun `what cannot be a short name is refused`() {
        for (input in listOf("", "  ", "a", "the treehouse", "../api", "https://choremonkey.itsybit.se/", "-x-", "x".repeat(31)))
            assertNull(input, parseFamily(input))
    }

    @Test fun `the web app says who is signed in`() {
        val json = """{"signedIn":true,"householdId":"${Fixtures.juno.householdId}","memberId":"${Fixtures.juno.memberId}"}"""
        assertEquals(SessionNews(Fixtures.juno), parseSessionMessage(json))
        assertEquals(SessionNews(null), parseSessionMessage("""{"signedIn":false}"""))
    }

    @Test fun `other messages are ignored`() {
        assertNull(parseSessionMessage("hello"))
        assertNull(parseSessionMessage("""{"signedIn":true,"householdId":"../x","memberId":"y"}"""))
    }
}
