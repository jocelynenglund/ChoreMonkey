package se.itsybit.choremonkey.home

import android.app.Application
import android.content.Context
import androidx.glance.appwidget.updateAll
import java.util.UUID
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import se.itsybit.choremonkey.home.core.Engine
import se.itsybit.choremonkey.home.core.FamilyRefresh
import se.itsybit.choremonkey.home.core.Hider
import se.itsybit.choremonkey.home.core.PayScreen
import se.itsybit.choremonkey.home.core.Payslip
import se.itsybit.choremonkey.home.core.UNDO_MS
import se.itsybit.choremonkey.home.data.HttpApi
import se.itsybit.choremonkey.home.data.PrefsStore
import se.itsybit.choremonkey.home.widget.ChoreWidget
import se.itsybit.choremonkey.home.widget.FamilyWidget
import se.itsybit.choremonkey.home.widget.PayslipWidget
import se.itsybit.choremonkey.home.work.HidePayReceiver
import se.itsybit.choremonkey.home.work.Work

class ChoreMonkeyApp : Application() {
    val store by lazy { PrefsStore(this) }
    val api by lazy { HttpApi(BuildConfig.API_URL) }
    val engine by lazy { Engine(store, api, System::currentTimeMillis) }
    val familyRefresh by lazy { FamilyRefresh(store, api, System::currentTimeMillis) }
    val payslip by lazy { Payslip(store, api, hider) { UUID.randomUUID().toString() } }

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
