package se.itsybit.choremonkey.home.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import se.itsybit.choremonkey.home.core.Reminder
import se.itsybit.choremonkey.home.core.ReminderStore
import se.itsybit.choremonkey.home.core.StateStore
import se.itsybit.choremonkey.home.core.WidgetState

/** The widget's state and the family's short name, on this device. */
class PrefsStore(private val prefs: SharedPreferences) : StateStore, ReminderStore {
    constructor(context: Context) : this(context.getSharedPreferences("choremonkey", Context.MODE_PRIVATE))

    private val json = Json { ignoreUnknownKeys = true }
    private val flow = MutableStateFlow(load())
    val state: StateFlow<WidgetState> get() = flow

    override fun read(): WidgetState = flow.value

    @Synchronized
    override fun update(change: (WidgetState) -> WidgetState): WidgetState {
        val next = change(flow.value)
        if (next != flow.value) {
            // commit, not apply: a tap must be on disk before the process can be killed.
            prefs.edit().putString(STATE, json.encodeToString(next)).commit()
            flow.value = next
        }
        return next
    }

    /** Kept apart from the widgets' state, so signing out does not forget what the phone chose. */
    private var reminder: Reminder = loadReminder()

    @Synchronized
    override fun readReminder(): Reminder = reminder

    @Synchronized
    override fun updateReminder(change: (Reminder) -> Reminder): Reminder {
        val next = change(reminder)
        if (next != reminder) {
            prefs.edit().putString(REMINDER, json.encodeToString(next)).commit()
            reminder = next
        }
        return next
    }

    private fun loadReminder(): Reminder = try {
        prefs.getString(REMINDER, null)?.let { json.decodeFromString<Reminder>(it) } ?: Reminder()
    } catch (e: SerializationException) {
        Reminder()
    }

    /** Set while pay may be on the home screen. */
    var payUp: Boolean
        get() = prefs.getBoolean(PAY_UP, false)
        set(value) {
            prefs.edit().putBoolean(PAY_UP, value).commit()
        }

    var family: String?
        // 1.2 let the Family widget's clock write a number over the name: read that as no name.
        get() = prefs.all[FAMILY] as? String
        set(value) {
            prefs.edit().putString(FAMILY, value).apply()
        }

    /** True at most once per [every] milliseconds. */
    @Synchronized
    fun timeFor(key: String, every: Long): Boolean {
        val now = System.currentTimeMillis()
        // Its own names, apart from everything else that is stored.
        val clock = "clock_$key"
        if (now - prefs.getLong(clock, 0) in 0 until every) return false
        prefs.edit().putLong(clock, now).apply()
        return true
    }

    private fun load(): WidgetState = try {
        prefs.getString(STATE, null)?.let { json.decodeFromString<WidgetState>(it) } ?: WidgetState()
    } catch (e: SerializationException) {
        WidgetState()
    }

    private companion object {
        const val STATE = "state"
        const val FAMILY = "family"
        const val PAY_UP = "pay_up"
        const val REMINDER = "reminder"
    }
}
