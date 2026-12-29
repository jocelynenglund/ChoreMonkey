package se.itsybit.choremonkey.home

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.RadioButton
import android.widget.Switch
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.time.ZoneId
import java.util.Calendar
import se.itsybit.choremonkey.home.core.Reminder
import se.itsybit.choremonkey.home.core.ReminderRules
import se.itsybit.choremonkey.home.core.Sound
import se.itsybit.choremonkey.home.notify.Notifications
import se.itsybit.choremonkey.home.notify.notificationAudio
import se.itsybit.choremonkey.home.notify.resource

/** This phone's reminder: on or off, when, and with which sound. */
class ReminderActivity : ComponentActivity() {
    private lateinit var on: Switch
    private lateinit var time: Button
    private var player: MediaPlayer? = null

    private val sounds = mapOf(
        Sound.MONKEY to (R.id.sound_monkey to R.id.play_monkey),
        Sound.BOING to (R.id.sound_boing to R.id.play_boing),
        Sound.DRUM to (R.id.sound_drum to R.id.play_drum),
    )

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        app.store.updateReminder { it.copy(refused = !granted, asked = true) }
        if (granted) change { it.copy(on = true) } else show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reminder)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.reminder_root)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        on = findViewById(R.id.reminder_on)
        time = findViewById(R.id.reminder_time)

        on.setOnClickListener { turn(on.isChecked) }
        time.setOnClickListener { pickTime() }
        for ((sound, ids) in sounds) {
            findViewById<View>(ids.first).setOnClickListener { change { it.copy(sound = sound) } }
            val label = findViewById<RadioButton>(ids.first).text
            findViewById<View>(ids.second).apply {
                contentDescription = getString(R.string.play_sound, label)
                setOnClickListener { play(sound) }
            }
        }
        findViewById<View>(R.id.reminder_open_settings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    /** Also on the way back from Android's own settings. */
    override fun onResume() {
        super.onResume()
        show()
    }

    override fun onStop() {
        super.onStop()
        stopPlaying()
    }

    private fun turn(wanted: Boolean) {
        if (wanted && Build.VERSION.SDK_INT >= 33 && Notifications.needsPermission(this)) {
            on.isChecked = false
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            change { it.copy(on = wanted) }
        }
    }

    private fun change(edit: (Reminder) -> Reminder) {
        val next = edit(app.store.readReminder())
        app.setReminder(next.on, next.at, next.sound)
        show()
    }

    private fun pickTime() {
        val at = app.store.readReminder().at
        TimePickerDialog(
            this,
            { _, hour, minute -> change { it.copy(at = hour * 60 + minute) } },
            at / 60, at % 60, DateFormat.is24HourFormat(this),
        ).show()
    }

    private fun show() {
        val reminder = app.store.readReminder()
        on.isChecked = reminder.on
        val clock = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, reminder.at / 60)
            set(Calendar.MINUTE, reminder.at % 60)
        }
        time.text = getString(R.string.reminder_time, DateFormat.getTimeFormat(this).format(clock.time))
        findViewById<RadioButton>(sounds.getValue(reminder.sound).first).isChecked = true
        for ((sound, ids) in sounds) if (sound != reminder.sound) findViewById<RadioButton>(ids.first).isChecked = false

        visible(R.id.reminder_blocked_box, (reminder.on || reminder.refused) && !Notifications.allowed(this))
        val silent = getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL
        visible(R.id.reminder_silent, silent)
        val early = !ReminderRules.sameDayAsServer(clock.timeInMillis, ZoneId.systemDefault())
        visible(R.id.reminder_early, reminder.on && early)
        visible(R.id.reminder_signed_out, reminder.on && app.store.read().session == null)
    }

    private fun visible(id: Int, shown: Boolean) {
        findViewById<View>(id).visibility = if (shown) View.VISIBLE else View.GONE
    }

    private fun play(sound: Sound) {
        stopPlaying()
        val audio = getSystemService(AudioManager::class.java)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        player = MediaPlayer.create(this, sound.resource, notificationAudio, audio.generateAudioSessionId())?.apply {
            setOnCompletionListener { stopPlaying() }
            start()
        }
    }

    private fun stopPlaying() {
        player?.release()
        player = null
    }
}
