package se.itsybit.choremonkey.home.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.ZoneId
import java.time.ZonedDateTime
import se.itsybit.choremonkey.home.MainActivity
import se.itsybit.choremonkey.home.R
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.core.Notice
import se.itsybit.choremonkey.home.core.ReminderRules
import se.itsybit.choremonkey.home.core.Sound

val Sound.resource: Int
    get() = when (this) {
        Sound.MONKEY -> R.raw.chore_monkey
        Sound.BOING -> R.raw.chore_boing
        Sound.DRUM -> R.raw.chore_drum
    }

/** Plain notification audio: a phone on silent stays silent. */
val notificationAudio: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

private const val CHANNEL = "reminder_"
private const val ID = 1

object Notifications {
    /**
     * Android fixes a channel's sound when the channel is made, so each sound has its own. Only the
     * chosen one exists, so the system settings show one "Chore reminder".
     */
    fun channel(context: Context, sound: Sound): String {
        val manager = context.getSystemService(NotificationManager::class.java)
        val id = CHANNEL + sound.name.lowercase()
        val others = manager.notificationChannels.filter { it.id.startsWith(CHANNEL) && it.id != id }
        if (manager.getNotificationChannel(id) == null) {
            val importance = others.firstOrNull()?.importance ?: NotificationManager.IMPORTANCE_DEFAULT
            val channel = NotificationChannel(id, context.getString(R.string.reminder_channel), importance)
            // By name: a resource number can change with an update, and the channel keeps this address.
            val name = context.resources.getResourceEntryName(sound.resource)
            channel.setSound(
                Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/$name"),
                notificationAudio,
            )
            manager.createNotificationChannel(channel)
        }
        others.forEach { manager.deleteNotificationChannel(it.id) }
        return id
    }

    fun needsPermission(context: Context): Boolean = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** False when the permission, the app's notifications or the reminder's channel is off. */
    fun allowed(context: Context): Boolean {
        if (needsPermission(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = manager.getNotificationChannel(CHANNEL + context.app.store.readReminder().sound.name.lowercase())
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun show(context: Context, notice: Notice) {
        val sound = context.app.store.readReminder().sound
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.Open.name, MainActivity.HOUSEHOLD),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val now = ZonedDateTime.now(ZoneId.systemDefault())
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        val notification = NotificationCompat.Builder(context, channel(context, sound))
            .setSmallIcon(R.drawable.ic_stat_monkey)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            // Yesterday's "left today" must not still be there.
            .setTimeoutAfter(java.time.Duration.between(now, midnight).toMillis())
            .build()
        if (!needsPermission(context)) NotificationManagerCompat.from(context).notify(ID, notification)
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(ID)

    /** Takes the reminder away once it no longer says anything true. */
    fun tidy(context: Context) {
        val store = context.app.store
        if (!ReminderRules.isOver(store.readReminder(), store.read())) return
        cancel(context)
        store.updateReminder { it.copy(posted = emptyList()) }
    }
}
