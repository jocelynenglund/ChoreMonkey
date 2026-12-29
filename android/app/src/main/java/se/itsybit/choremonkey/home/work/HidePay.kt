package se.itsybit.choremonkey.home.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import se.itsybit.choremonkey.home.app

/** Glance draws after updateAll has returned. */
private const val DRAWING_MS = 3_000L

/**
 * Takes the pay off the home screen even if this process is gone by then. An alarm, not WorkManager:
 * Android holds back a delayed job from a process that was killed, for minutes. An inexact alarm needs
 * no permission and comes between the asked time and three quarters of it later.
 */
class HidePayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.app
        val pending = goAsync()
        MainScope().launch {
            try {
                app.payslip.hide()
                app.redrawPayslip()
                delay(DRAWING_MS)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Replaces the alarm set before. */
        fun schedule(context: Context, delayMs: Long) {
            val intent = PendingIntent.getBroadcast(
                context, 0, Intent(context, HidePayReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            context.getSystemService(AlarmManager::class.java)
                .set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delayMs, intent)
        }
    }
}
