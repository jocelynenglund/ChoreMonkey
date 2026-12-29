package se.itsybit.choremonkey.home.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.work.Work

class ChoreWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ChoreWidget()

    /** Called when the widget is added and then about every 30 minutes (see chore_widget_info). */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        // Not every time: WorkManager switching its own components on and off also lands here,
        // and asking for work from that would go round in circles.
        if (context.app.store.timeFor("periodic", 10 * 60_000L)) Work.refresh(context)
    }
}
