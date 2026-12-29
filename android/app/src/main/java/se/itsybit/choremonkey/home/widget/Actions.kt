package se.itsybit.choremonkey.home.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.core.UNDO_MS
import se.itsybit.choremonkey.home.work.Work

val ChoreId = ActionParameters.Key<String>("chore")

class TapAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val chore = parameters[ChoreId] ?: return
        if (context.app.engine.tap(chore)) Work.send(context, UNDO_MS)
        ChoreWidget().updateAll(context)
    }
}

class UndoAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val chore = parameters[ChoreId] ?: return
        context.app.engine.undo(chore)
        ChoreWidget().updateAll(context)
    }
}
