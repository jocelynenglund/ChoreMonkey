package se.itsybit.choremonkey.home.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.ZoneId
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.core.ReminderRules
import se.itsybit.choremonkey.home.notify.Notifications

private const val DUE = "due"
private const val WINDOW_MS = 10 * 60_000L

/**
 * Two inexact alarms, neither of which needs a permission: one with a ten minute window, and one that
 * also comes while the phone dozes, perhaps later. Whichever comes first deals with the time.
 */
object ReminderAlarm {
    /** Sets, moves or removes the alarms to match what is chosen now. */
    fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val due = ReminderRules.next(context.app.store.readReminder(), now, ZoneId.systemDefault())
        val windowed = intent(context, 0, due)
        val dozing = intent(context, 1, due)
        if (due == null) {
            alarms.cancel(windowed)
            alarms.cancel(dozing)
            return
        }
        val at = maxOf(due, now)
        alarms.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, windowed)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, dozing)
    }

    private fun intent(context: Context, which: Int, due: Long?): PendingIntent = PendingIntent.getBroadcast(
        context, which,
        Intent(context, ReminderReceiver::class.java).setAction("reminder.$which").putExtra(DUE, due ?: 0L),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

}

/** The alarm itself, and everything that loses or shifts alarms: a restart, an update, a new clock. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.app
        val due = intent.getLongExtra(DUE, 0L)
        if (due == 0L) {
            ReminderAlarm.schedule(app)
            return
        }
        val pending = goAsync()
        MainScope().launch {
            try {
                app.reminderCheck.check(due)?.let { Notifications.show(app, it) }
                app.redrawWidgets()
            } finally {
                ReminderAlarm.schedule(app)
                pending.finish()
            }
        }
    }
}
