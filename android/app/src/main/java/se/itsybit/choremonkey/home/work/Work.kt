package se.itsybit.choremonkey.home.work

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import se.itsybit.choremonkey.home.ChoreMonkeyApp
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.core.PayScreen
import se.itsybit.choremonkey.home.core.SHOWN_MS
import se.itsybit.choremonkey.home.core.UNDO_MS
import se.itsybit.choremonkey.home.widget.ChoreWidget
import se.itsybit.choremonkey.home.widget.FamilyWidget
import se.itsybit.choremonkey.home.widget.FamilyWidgetReceiver

/**
 * WorkManager runs the sends and refreshes because it also runs them when the app's process is gone.
 * Nothing here waits for a network: without one the send fails at once and the row goes back.
 */
object Work {
    fun send(context: Context, delayMs: Long) {
        WorkManager.getInstance(context).enqueue(
            OneTimeWorkRequestBuilder<SendWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS).build(),
        )
    }

    fun refresh(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "refresh",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<RefreshWorker>().build(),
        )
    }

    /** Only the tap's name goes into WorkManager's database, never anything about pay. */
    fun fetchPay(context: Context, token: String) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "payslip-fetch",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<PayWorker>().setInputData(workDataOf(TOKEN to token)).build(),
        )
    }
}

private const val TOKEN = "tap"

/** True when somebody has put this widget on a home screen. */
fun placed(context: Context, receiver: Class<*>): Boolean =
    AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, receiver)).isNotEmpty()

private suspend fun refreshFamily(app: ChoreMonkeyApp) {
    if (!placed(app, FamilyWidgetReceiver::class.java)) return
    app.familyRefresh.refresh()
    FamilyWidget().updateAll(app)
}

/** Fetches the pay after a tap, shows it, and takes it away again. */
class PayWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val token = inputData.getString(TOKEN) ?: return Result.success()
        app.payslip.load(token)
        app.redrawPayslip()
        if (app.payslip.screen.value != PayScreen.Hidden) {
            delay(SHOWN_MS)
            app.payslip.expire(token)
            app.redrawPayslip()
        }
        return Result.success()
    }
}

class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        app.engine.flush { ChoreWidget().updateAll(app) }
        ChoreWidget().updateAll(app)
        refreshFamily(app)
        // Run a little early and the tap would otherwise wait for something else to come by.
        app.store.read().pending.firstOrNull { !it.sending }?.let {
            Work.send(app, (it.tappedAt + UNDO_MS - System.currentTimeMillis()).coerceIn(500, UNDO_MS))
        }
        return Result.success()
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        app.engine.flush() // anything left from a run that was stopped
        app.engine.refresh()
        if (app.store.readReminder().on) app.reminderCheck.readPauses()
        ChoreWidget().updateAll(app)
        refreshFamily(app)
        return Result.success()
    }
}
