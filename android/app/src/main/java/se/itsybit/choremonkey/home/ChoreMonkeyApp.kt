package se.itsybit.choremonkey.home

import android.app.Application
import android.content.Context
import androidx.glance.appwidget.updateAll
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import se.itsybit.choremonkey.home.core.Engine
import se.itsybit.choremonkey.home.core.FamilyRefresh
import se.itsybit.choremonkey.home.core.Hider
import se.itsybit.choremonkey.home.core.PayScreen
import se.itsybit.choremonkey.home.core.ReminderCheck
import se.itsybit.choremonkey.home.core.ReminderRules
import se.itsybit.choremonkey.home.core.Sound
import se.itsybit.choremonkey.home.core.Payslip
import se.itsybit.choremonkey.home.core.UNDO_MS
import se.itsybit.choremonkey.home.data.HttpApi
import se.itsybit.choremonkey.home.data.PrefsStore
import se.itsybit.choremonkey.home.notify.Notifications
import se.itsybit.choremonkey.home.widget.ChoreWidget
import se.itsybit.choremonkey.home.widget.FamilyWidget
import se.itsybit.choremonkey.home.widget.PayslipWidget
import se.itsybit.choremonkey.home.work.HidePayReceiver
import se.itsybit.choremonkey.home.work.ReminderAlarm
import se.itsybit.choremonkey.home.work.Work

class ChoreMonkeyApp : Application() {
    val store by lazy { PrefsStore(this) }
    val api by lazy { HttpApi(BuildConfig.API_URL) }
    val engine by lazy { Engine(store, api, System::currentTimeMillis) }
    val familyRefresh by lazy { FamilyRefresh(store, api, System::currentTimeMillis) }
    val payslip by lazy { Payslip(store, api, hider) { UUID.randomUUID().toString() } }

    val reminderCheck by lazy {
        ReminderCheck(store, store, engine, api, System::currentTimeMillis, { ZoneId.systemDefault() })
    }

    private val hider = object : Hider {
        override suspend fun hideIn(ms: Long) = HidePayReceiver.schedule(this@ChoreMonkeyApp, ms)
        override fun amountsUp() {
            store.payUp = true
        }

        override fun mayStillBeUp() = store.payUp
    }

    override fun onCreate() {
        super.onCreate()
        // A tap left over from a process that was stopped, or from before a restart.
        if (store.read().pending.isNotEmpty()) Work.send(this, UNDO_MS)
        // Pay left on the home screen by such a process. A new one knows no amounts, so drawing hides them.
        if (store.payUp) MainScope().launch { redrawPayslip() }
        ReminderAlarm.schedule(this)
        watchReminder()
    }

    /** Everything that changes who is signed in or what is done passes through the state. */
    private fun watchReminder() {
        var last = store.read().session
        MainScope().launch {
            store.state.collect { state ->
                val session = state.session
                if (session != last && session?.sameMember(last) != true) {
                    Notifications.cancel(this@ChoreMonkeyApp)
                    store.updateReminder(ReminderRules::otherMember)
                }
                last = session
                Notifications.tidy(this@ChoreMonkeyApp)
            }
        }
    }

    /** The reminder was turned on or off, moved, or given another sound. */
    fun setReminder(on: Boolean, at: Int, sound: Sound) {
        store.updateReminder { ReminderRules.changed(it, on, at, sound, System.currentTimeMillis()).copy(asked = true) }
        if (on) Notifications.channel(this, sound)
        Notifications.tidy(this)
        ReminderAlarm.schedule(this)
        if (on) Work.refresh(this)
    }

    suspend fun redrawPayslip() {
        PayslipWidget().updateAll(this)
        if (payslip.screen.value !is PayScreen.Shown) store.payUp = false
    }

    suspend fun redrawWidgets() {
        ChoreWidget().updateAll(this)
        FamilyWidget().updateAll(this)
        redrawPayslip()
    }
}

val Context.app: ChoreMonkeyApp get() = applicationContext as ChoreMonkeyApp
