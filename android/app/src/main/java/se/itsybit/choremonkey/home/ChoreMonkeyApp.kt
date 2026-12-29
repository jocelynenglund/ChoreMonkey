package se.itsybit.choremonkey.home

import android.app.Application
import android.content.Context
import se.itsybit.choremonkey.home.core.Engine
import se.itsybit.choremonkey.home.core.UNDO_MS
import se.itsybit.choremonkey.home.data.HttpApi
import se.itsybit.choremonkey.home.data.PrefsStore
import se.itsybit.choremonkey.home.work.Work

class ChoreMonkeyApp : Application() {
    val store by lazy { PrefsStore(this) }
    val api by lazy { HttpApi(BuildConfig.API_URL) }
    val engine by lazy { Engine(store, api, System::currentTimeMillis) }

    override fun onCreate() {
        super.onCreate()
        // A tap left over from a process that was stopped, or from before a restart.
        if (store.read().pending.isNotEmpty()) Work.send(this, UNDO_MS)
    }
}

val Context.app: ChoreMonkeyApp get() = applicationContext as ChoreMonkeyApp
