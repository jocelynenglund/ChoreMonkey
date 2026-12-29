package se.itsybit.choremonkey.home.work

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.core.UNDO_MS
import se.itsybit.choremonkey.home.widget.ChoreWidget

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
}

class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        app.engine.flush { ChoreWidget().updateAll(app) }
        ChoreWidget().updateAll(app)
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
        ChoreWidget().updateAll(app)
        return Result.success()
    }
}
