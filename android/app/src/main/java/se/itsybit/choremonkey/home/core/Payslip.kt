package se.itsybit.choremonkey.home.core

import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/** How long the amounts stay up. */
const val SHOWN_MS = 15_000L
/** Should a fetch never come back, "Loading…" goes away again after this. */
const val LOADING_MS = 90_000L

// The API's salary/current answer. The amounts are kept as written, so nothing is rounded twice.
@Serializable
data class ApiPayMember(
    val memberId: String,
    val name: String,
    val baseSalary: JsonPrimitive,
    val deductions: JsonPrimitive,
    val bonuses: JsonPrimitive,
    val projected: JsonPrimitive,
)

@Serializable
data class ApiPayPeriod(val periodEnd: String, val members: List<ApiPayMember>)

interface PayService {
    /** The pay period that is running: one member's, or everybody's when [memberId] is null. */
    suspend fun currentPay(householdId: String, memberId: String?): ApiPayPeriod
}

/** Makes the hiding certain even if this process is gone by then. */
interface Hider {
    /** Replaces whatever was scheduled before. Returns once it is saved. */
    suspend fun hideIn(ms: Long)

    /** Saves, before the amounts are drawn, that they are about to be. A yes or no, never a figure. */
    fun amountsUp()

    /** True until the widget has been redrawn without them. */
    fun mayStillBeUp(): Boolean
}

// Amounts live in these, in memory, and nowhere else. None of them is Serializable, on purpose.
data class PayLine(val label: String, val amount: String)

sealed interface Slip {
    data class Mine(val name: String, val total: String, val lines: List<PayLine>) : Slip
    data class Everyone(val lines: List<PayLine>, val together: String) : Slip
    data object NoPay : Slip
}

sealed interface PayScreen {
    data object Hidden : PayScreen
    data object Loading : PayScreen
    data class Shown(val session: Session, val slip: Slip) : PayScreen
    data class Failed(val problem: Problem) : PayScreen
}

/** Whether the pay is up, for as long as the process lives. A new process starts hidden. */
class Payslip(
    private val store: StateStore,
    private val api: PayService,
    private val hider: Hider,
    private val newToken: () -> String,
) {
    private val flow = MutableStateFlow<PayScreen>(PayScreen.Hidden)
    val screen: StateFlow<PayScreen> get() = flow

    /** Names the tap being served. An answer or a timer with an older one is ignored. */
    private var token: String? = null

    /** A tap: hides what is up, or starts a fetch and returns its name. Null when there is nothing to fetch. */
    @Synchronized
    fun tap(): String? {
        if (flow.value is PayScreen.Shown || flow.value == PayScreen.Loading) {
            hide()
            return null
        }
        // Amounts left on the home screen by a process that is gone: this tap is to hide them.
        if (flow.value == PayScreen.Hidden && hider.mayStillBeUp()) return null
        if (store.read().session == null) return null
        flow.value = PayScreen.Loading
        return newToken().also { token = it }
    }

    suspend fun load(tapped: String) {
        val session = synchronized(this) { store.read().session.takeIf { tapped == token } } ?: return
        hider.hideIn(LOADING_MS)
        val screen = try {
            val period = api.currentPay(session.householdId, session.memberId.takeUnless { session.isAdmin })
            val slip = slip(session, period.members)
            val payday = payday(period.periodEnd)
            synchronized(this) {
                if (tapped != token) return
                store.update { if (it.session == session) it.copy(payday = payday) else it }
            }
            PayScreen.Shown(session, slip)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Never logged or passed on: the message of a decoding error quotes the answer.
            PayScreen.Failed(if (e is IOException && e !is ApiException) Problem.NO_INTERNET else Problem.FAILED)
        }
        if (synchronized(this) { tapped != token }) return
        // Scheduled first, shown after.
        hider.hideIn(SHOWN_MS)
        synchronized(this) {
            if (tapped != token) return
            if (store.read().session != session) return hide()
            if (screen is PayScreen.Shown) hider.amountsUp()
            flow.value = screen
        }
    }

    /** The time of one tap is up. */
    @Synchronized
    fun expire(tapped: String) {
        if (tapped == token) hide()
    }

    @Synchronized
    fun hide() {
        token = null
        flow.value = PayScreen.Hidden
    }

    private fun slip(session: Session, members: List<ApiPayMember>): Slip =
        if (session.isAdmin) everyone(members) else mine(members.single { it.memberId == session.memberId })

    private fun mine(me: ApiPayMember): Slip {
        val base = me.baseSalary.money()
        val missed = me.deductions.money()
        val bonus = me.bonuses.money()
        if (base.signum() == 0 && missed.signum() == 0 && bonus.signum() == 0) return Slip.NoPay
        val lines = buildList {
            add(PayLine("Base", kronor(base)))
            if (missed.whole().signum() != 0) add(PayLine("Missed chores", "−" + kronor(missed)))
            if (bonus.whole().signum() != 0) add(PayLine("Bonus", "+" + kronor(bonus)))
        }
        return Slip.Mine(me.name, kronor(me.projected.money()), lines)
    }

    private fun everyone(members: List<ApiPayMember>): Slip {
        val paid = members.filter {
            it.baseSalary.money().signum() > 0 || it.bonuses.money().signum() != 0 || it.deductions.money().signum() != 0
        }
        if (paid.isEmpty()) return Slip.NoPay
        // Summed as shown, so that the column adds up.
        val together = paid.sumOf { it.projected.money().whole() }
        return Slip.Everyone(paid.map { PayLine(it.name, kronor(it.projected.money())) }, kronor(together))
    }
}

private fun JsonPrimitive.money() = BigDecimal(content)

private fun BigDecimal.whole(): BigDecimal = setScale(0, RoundingMode.HALF_UP)

/** "1 400 kr", rounded as the site rounds, with spaces that do not break. */
fun kronor(amount: BigDecimal): String {
    val digits = amount.whole().abs().toPlainString().reversed().chunked(3).joinToString("\u00A0").reversed()
    val sign = if (amount.whole().signum() < 0) "−" else ""
    return "$sign$digits\u00A0kr"
}

/**
 * The period ends on the payday itself (the API's GetCurrentPayPeriod sets periodEnd to this month's
 * SalaryFolds.Payday at midnight UTC), so its date is the payday, read as written and not moved to local time.
 */
fun payday(periodEnd: String): String = LocalDate.parse(periodEnd.take(10)).toString()

/** "Payday 25 January", or null when none is known or it has passed. */
fun paydayLabel(payday: String?, now: Long): String? {
    val date = try {
        payday?.let(LocalDate::parse)
    } catch (e: DateTimeParseException) {
        null
    } ?: return null
    if (date < LocalDate.parse(Decisions.day(now))) return null
    return "Payday " + date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))
}

/** What the Payslip widget shows. */
sealed interface PayView {
    data object SignedOut : PayView
    data class Hidden(val payday: String?) : PayView
    data object Loading : PayView
    data class Failed(val problem: Problem) : PayView
    data class Shown(val slip: Slip, val payday: String?) : PayView
}

fun payslipView(state: WidgetState, screen: PayScreen, now: Long): PayView {
    val session = state.session ?: return PayView.SignedOut
    val payday = paydayLabel(state.payday, now)
    return when (screen) {
        PayScreen.Hidden -> PayView.Hidden(payday)
        PayScreen.Loading -> PayView.Loading
        is PayScreen.Failed -> PayView.Failed(screen.problem)
        // Pay fetched for somebody else is never drawn, whoever forgot to hide it.
        is PayScreen.Shown -> if (screen.session == session) PayView.Shown(screen.slip, payday) else PayView.Hidden(payday)
    }
}
