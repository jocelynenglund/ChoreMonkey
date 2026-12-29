package se.itsybit.choremonkey.home.core

import java.io.IOException
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import se.itsybit.choremonkey.home.core.Fixtures.NOW

class PayslipTest {
    private val child = Fixtures.juno
    private val parent = Fixtures.juno.copy(isAdmin = true)

    private fun pay(member: Session, name: String, base: Number, deductions: Number = 0, bonuses: Number = 0, projected: Number = base) =
        ApiPayMember(member.memberId, name, JsonPrimitive(base), JsonPrimitive(deductions), JsonPrimitive(bonuses), JsonPrimitive(projected))

    private val juno = pay(Fixtures.juno, "Juno", 500, 60, 30, 470)
    private val bo = pay(Fixtures.bo, "Bo", 500, 0, 30, 530)
    private val kit = pay(Session("h", "kit"), "Kit", 400)
    private val grownUp = pay(Session("h", "parent"), "Parent", 0)

    private class FakePay : PayService {
        var members = emptyList<ApiPayMember>()
        /** periodEnd is the payday itself, at midnight UTC: SalaryFolds.Payday of the month the period ends in. */
        var periodEnd = "2027-01-25T00:00:00Z"
        var failure: Exception? = null
        val asked = mutableListOf<String?>()
        var onRequest: () -> Unit = {}

        override suspend fun currentPay(householdId: String, memberId: String?): ApiPayPeriod {
            asked += memberId
            onRequest()
            failure?.let { throw it }
            return ApiPayPeriod(periodEnd, members)
        }
    }

    private class FakeStore(var state: WidgetState) : StateStore {
        override fun read() = state
        override fun update(change: (WidgetState) -> WidgetState) = change(state).also { state = it }
    }

    private val api = FakePay().apply { members = listOf(juno) }
    private val store = FakeStore(WidgetState(session = child))
    private val events = mutableListOf<String>()
    private var tokens = 0
    private lateinit var payslip: Payslip
    private var up = false
    private val hider = object : Hider {
        override suspend fun hideIn(ms: Long) {
            events += "hide in ${ms / 1000} s while ${payslip.screen.value.javaClass.simpleName}"
        }

        override fun amountsUp() {
            up = true
            events += "up"
        }

        override fun mayStillBeUp() = up
    }

    init {
        payslip = Payslip(store, api, hider) { "t${++tokens}" }
    }

    private fun view(now: Long = NOW) = payslipView(store.state, payslip.screen.value, now)

    private suspend fun show(): PayView {
        payslip.load(payslip.tap()!!)
        return view()
    }

    private fun kr(text: String) = text.replace(' ', '\u00A0')

    @Test fun `nothing is shown or fetched before a tap`() {
        assertEquals(PayView.Hidden(null), view())
        assertEquals(emptyList<String?>(), api.asked)
    }

    @Test fun `a child sees their own pay and only asks for their own`() = runTest {
        assertEquals(
            PayView.Shown(
                Slip.Mine("Juno", kr("470 kr"), listOf(PayLine("Base", kr("500 kr")), PayLine("Missed chores", kr("−60 kr")), PayLine("Bonus", kr("+30 kr")))),
                "Payday 25 January",
            ),
            show(),
        )
        assertEquals(listOf<String?>(child.memberId), api.asked)
    }

    @Test fun `zero lines are left out, except the base`() = runTest {
        api.members = listOf(pay(Fixtures.juno, "Juno", 0, 0, 30, 30))
        val slip = (show() as PayView.Shown).slip as Slip.Mine
        assertEquals(listOf(PayLine("Base", kr("0 kr")), PayLine("Bonus", kr("+30 kr"))), slip.lines)
    }

    @Test fun `somebody else's pay is never shown to a child, whatever comes back`() = runTest {
        api.members = listOf(bo, juno, kit)
        assertEquals("Juno", ((show() as PayView.Shown).slip as Slip.Mine).name)
        payslip.hide().also { up = false }
        api.members = listOf(bo)
        assertEquals(PayView.Failed(Problem.FAILED), show())
    }

    @Test fun `no pay set says so`() = runTest {
        api.members = listOf(pay(Fixtures.juno, "Juno", 0))
        assertEquals(PayView.Shown(Slip.NoPay, "Payday 25 January"), show())
    }

    @Test fun `a parent sees everybody with pay and what it comes to together`() = runTest {
        store.state = WidgetState(session = parent)
        api.members = listOf(juno, bo, grownUp, kit)
        assertEquals(
            Slip.Everyone(
                listOf(PayLine("Juno", kr("470 kr")), PayLine("Bo", kr("530 kr")), PayLine("Kit", kr("400 kr"))),
                kr("1 400 kr"),
            ),
            (show() as PayView.Shown).slip,
        )
        assertEquals(listOf<String?>(null), api.asked)
    }

    @Test fun `a parent who has pay is in the list like anybody`() = runTest {
        store.state = WidgetState(session = parent)
        api.members = listOf(pay(Fixtures.juno, "Parent", 0, 0, 20, 20), grownUp)
        assertEquals(listOf(PayLine("Parent", kr("20 kr"))), ((show() as PayView.Shown).slip as Slip.Everyone).lines)
        payslip.hide().also { up = false }
        api.members = listOf(grownUp)
        assertEquals(Slip.NoPay, (show() as PayView.Shown).slip)
    }

    @Test fun `whole kronor, rounded as the site rounds`() {
        fun of(amount: String) = kronor(BigDecimal(amount))
        assertEquals(kr("0 kr"), of("0"))
        assertEquals(kr("13 kr"), of("12.5"))
        assertEquals(kr("12 kr"), of("12.4999"))
        assertEquals(kr("1 400 kr"), of("1400.0"))
        assertEquals(kr("12 345 678 kr"), of("12345678"))
    }

    @Test fun `payday is the last day of the period itself, and is remembered`() = runTest {
        show()
        payslip.hide().also { up = false }
        assertEquals(PayView.Hidden("Payday 25 January"), view())
        assertEquals("2027-01-25", store.state.payday)
        // On the day itself it is still right; the day after it is no longer news.
        val day = 24 * 3_600_000L
        assertEquals(PayView.Hidden("Payday 25 January"), view(NOW + 21 * day))
        assertEquals(PayView.Hidden(null), view(NOW + 22 * day))
    }

    @Test fun `no amount is saved`() = runTest {
        store.state = WidgetState(session = parent)
        api.members = listOf(pay(Fixtures.bo, "Bo", 7351, 0, 0, 7351))
        show()
        val saved = Json { encodeDefaults = true }.encodeToString(store.state)
        assertFalse(saved, "7351" in saved || "7 351" in saved || kr("7 351") in saved)
    }

    @Test fun `the hide is scheduled before anything is shown`() = runTest {
        show()
        assertEquals(listOf("hide in 90 s while Loading", "hide in 15 s while Loading", "up"), events)
    }

    @Test fun `a tap on amounts left up by a process that died only hides them`() {
        up = true
        assertNull(payslip.tap())
        assertEquals(PayView.Hidden(null), view())
        assertEquals(emptyList<String?>(), api.asked)
    }

    @Test fun `a tap while shown hides it at once`() = runTest {
        show()
        assertNull(payslip.tap())
        up = false
        assertEquals(PayView.Hidden("Payday 25 January"), view())
        assertEquals(1, api.asked.size)
    }

    @Test fun `it hides when its time is up, and an older timer hides nothing newer`() = runTest {
        val first = payslip.tap()!!
        payslip.load(first)
        payslip.tap()
        up = false
        val second = payslip.tap()!!
        payslip.load(second)
        payslip.expire(first)
        assertEquals("Juno", ((view() as PayView.Shown).slip as Slip.Mine).name)
        payslip.expire(second)
        assertEquals(PayView.Hidden("Payday 25 January"), view())
    }

    @Test fun `a tap while loading cancels, and the late answer is not shown`() = runTest {
        val token = payslip.tap()!!
        assertEquals(PayView.Loading, view())
        api.onRequest = { payslip.tap() }
        payslip.load(token)
        assertEquals(PayView.Hidden(null), view())
    }

    @Test fun `a fetch left over from a process that died is not made`() = runTest {
        payslip.load("from-before")
        assertEquals(emptyList<String?>(), api.asked)
        assertEquals(PayView.Hidden(null), view())
    }

    @Test fun `no internet or a failure says so, never an old amount`() = runTest {
        show()
        payslip.hide().also { up = false }
        api.failure = IOException("offline")
        assertEquals(PayView.Failed(Problem.NO_INTERNET), show())
        api.failure = ApiException(500)
        assertEquals(PayView.Failed(Problem.FAILED), show())
        api.failure = IllegalStateException("odd answer")
        assertEquals(PayView.Failed(Problem.FAILED), show())
        // A tap on the error tries again.
        api.failure = null
        assertNotNull(payslip.tap())
    }

    @Test fun `another member or a sign-out never sees what was shown`() = runTest {
        show()
        for (next in listOf(Fixtures.bo, parent)) {
            val state = Decisions.sessionChanged(store.state, next)
            assertEquals(PayView.Hidden::class, payslipView(state, payslip.screen.value, NOW)::class)
        }
        assertEquals(PayView.SignedOut, payslipView(WidgetState(), payslip.screen.value, NOW))
    }

    @Test fun `an answer for somebody who signed out meanwhile is not shown`() = runTest {
        api.onRequest = { store.update { Decisions.sessionChanged(it, Fixtures.bo) } }
        payslip.load(payslip.tap()!!)
        assertEquals(PayView.Hidden(null), view())
        assertNull(store.state.payday)
    }

    @Test fun `signed out, a tap does nothing`() {
        store.state = WidgetState()
        assertNull(payslip.tap())
        assertEquals(PayView.SignedOut, view())
    }
}
