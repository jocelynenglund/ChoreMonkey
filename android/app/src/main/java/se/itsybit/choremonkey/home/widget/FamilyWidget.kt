package se.itsybit.choremonkey.home.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import java.time.ZoneId
import se.itsybit.choremonkey.home.R
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.core.ActivityRow
import se.itsybit.choremonkey.home.core.FamilyView
import se.itsybit.choremonkey.home.core.MemberBox
import se.itsybit.choremonkey.home.core.Mood
import se.itsybit.choremonkey.home.core.familyView
import se.itsybit.choremonkey.home.work.Work

/** For parents: how everybody is doing. Draws the view and nothing else; a tap only opens the app. */
class FamilyWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = context.app.store
        provideContent {
            val state by store.state.collectAsState()
            Content(familyView(state, System.currentTimeMillis(), ZoneId.systemDefault()))
        }
    }
}

class FamilyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FamilyWidget()

    /** The first one was just put on a home screen. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Work.refresh(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        // Throttled for the same reason as the chores widget, and on its own clock.
        if (context.app.store.timeFor("family", 10 * 60_000L)) Work.refresh(context)
    }
}

internal val Divider = ColorProvider(day = Color(0x222E1905), night = Color(0x22FFF3CF))

@Composable
private fun Content(view: FamilyView) {
    Box(
        modifier = GlanceModifier.fillMaxSize().appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_background)).padding(16.dp),
    ) {
        when (view) {
            is FamilyView.Family -> Family(view)
            FamilyView.NotParent -> Big("Parents: open ChoreMonkey and sign in with the admin PIN")
            FamilyView.SignedOut -> Big("Open ChoreMonkey to sign in")
            is FamilyView.Waiting -> Big(view.problem?.let(::words) ?: "Loading…")
        }
    }
}

@Composable
private fun Family(view: FamilyView.Family) {
    // Measured in letters rather than dp: large text needs the same room as a narrow widget.
    val room = LocalSize.current.width.value / LocalContext.current.resources.configuration.fontScale
    val columns = if (room < 200f) 1 else 2
    // Too narrow for a name and its status side by side.
    val stacked = columns == 2 && room < 320f
    Column(GlanceModifier.fillMaxSize().clickable(openApp)) {
        Header("The family", view.subtitle)
        if (view.boxes.isEmpty() && view.rows.isEmpty()) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nothing today", style = style(20, Ink))
            }
        } else {
            LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(view.boxes.chunked(columns), itemId = { it.first().memberId.hashCode().toLong() }) { boxes ->
                    Row(GlanceModifier.fillMaxWidth().padding(bottom = 8.dp).clickable(openApp)) {
                        boxes.forEachIndexed { index, box ->
                            if (index > 0) Spacer(GlanceModifier.width(8.dp))
                            Column(GlanceModifier.defaultWeight()) { Member(box, stacked) }
                        }
                        if (boxes.size < columns) {
                            Spacer(GlanceModifier.width(8.dp))
                            Spacer(GlanceModifier.defaultWeight())
                        }
                    }
                }
                items(view.rows.size) { Done(view.rows[it]) }
            }
        }
    }
}

@Composable
private fun Member(box: MemberBox, stacked: Boolean) {
    val (background, ink) = when (box.mood) {
        Mood.GOING -> R.drawable.row_todo to Ink
        Mood.DONE -> R.drawable.row_sent to OnSuccess
        Mood.MISSED -> R.drawable.row_late to OnLate
    }
    val shape = GlanceModifier.fillMaxWidth().background(ImageProvider(background)).padding(horizontal = 13.dp, vertical = 9.dp)
    if (stacked) {
        Column(shape) {
            Text(box.name, style = style(17, ink), maxLines = 1)
            Text(box.status, style = style(15, ink), maxLines = 1)
        }
    } else Row(shape, verticalAlignment = Alignment.CenterVertically) {
        Text(box.name, style = style(17, ink), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        Spacer(GlanceModifier.width(6.dp))
        Text(box.status, style = style(17, ink), maxLines = 1)
    }
}

@Composable
private fun Done(row: ActivityRow) {
    Column(GlanceModifier.fillMaxWidth().clickable(openApp)) {
        Box(GlanceModifier.fillMaxWidth().height(2.dp).background(Divider)) {}
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(row.text, style = style(16, Ink), maxLines = 2, modifier = GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(10.dp))
            Text(row.time, style = style(14, Ink), maxLines = 1)
        }
    }
}
