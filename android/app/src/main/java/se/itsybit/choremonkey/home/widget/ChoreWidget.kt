package se.itsybit.choremonkey.home.widget

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider as UnitColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import se.itsybit.choremonkey.home.MainActivity
import se.itsybit.choremonkey.home.R
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.core.Look
import se.itsybit.choremonkey.home.core.Problem
import se.itsybit.choremonkey.home.core.RowView
import se.itsybit.choremonkey.home.core.WidgetView
import se.itsybit.choremonkey.home.core.view

/** Today's chores for the child signed in. Draws the view and nothing else. */
class ChoreWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = context.app.store
        provideContent {
            // Collected in here: an update to a live session only recomposes this.
            val state by store.state.collectAsState()
            Content(view(state, System.currentTimeMillis()))
        }
    }
}

// The widgets' colours are all in res/values*/colors.xml: day from values, night from values-night.
internal val Ink @Composable get() = widgetColor(R.color.ink)
internal val OnSuccess @Composable get() = widgetColor(R.color.on_success)
internal val OnLate @Composable get() = widgetColor(R.color.on_late)
internal val Alert @Composable get() = widgetColor(R.color.late)
internal val Success @Composable get() = widgetColor(R.color.success)

/** Both readings of a colour, so that the home screen can switch without the app drawing again. */
@Composable
internal fun widgetColor(id: Int): UnitColorProvider {
    val context = LocalContext.current
    fun read(night: Int): Color {
        val configuration = Configuration(context.resources.configuration)
        configuration.uiMode = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        return Color(context.createConfigurationContext(configuration).getColor(id))
    }
    return ColorProvider(day = read(Configuration.UI_MODE_NIGHT_NO), night = read(Configuration.UI_MODE_NIGHT_YES))
}

internal val openApp: Action = actionStartActivity<MainActivity>()
private val openHousehold: Action =
    actionStartActivity<MainActivity>(actionParametersOf(MainActivity.Open to MainActivity.HOUSEHOLD))

@Composable
private fun Content(view: WidgetView) {
    Box(
        modifier = GlanceModifier.fillMaxSize().appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_background)).padding(16.dp),
    ) {
        when (view) {
            is WidgetView.Chores -> ChoreList(view)
            is WidgetView.AllDone -> Big("All done!", heading = true)
            is WidgetView.Nothing -> Column(GlanceModifier.fillMaxSize().clickable(openApp)) {
                Header(view.name ?: "ChoreMonkey", null)
                Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nothing today", style = style(20, Ink))
                }
            }
            WidgetView.SignedOut -> Big("Open ChoreMonkey to sign in")
            is WidgetView.Waiting -> Big(view.problem?.let(::words) ?: "Loading…")
        }
    }
}

@Composable
internal fun Big(text: String, heading: Boolean = false) {
    val context = LocalContext.current
    val size = LocalSize.current
    val monkey = minOf(170f, size.height.value - 110f, size.width.value - 48f).coerceAtLeast(56f)
    Column(
        modifier = GlanceModifier.fillMaxSize().clickable(openApp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(ImageProvider(R.drawable.monkey), contentDescription = null, modifier = GlanceModifier.size(monkey.dp))
        Spacer(GlanceModifier.height(6.dp))
        if (heading) {
            Image(
                ImageProvider(headingImage(context, text, 36f, size.width.value - 32f)),
                contentDescription = text,
                colorFilter = ColorFilter.tint(Ink),
            )
        } else {
            Text(text, style = style(18, Ink, TextAlign.Center))
        }
    }
}

@Composable
internal fun Header(title: String, subtitle: String?, compact: Boolean = false) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = if (compact) 6.dp else 10.dp).clickable(openApp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(ImageProvider(R.drawable.monkey), contentDescription = "ChoreMonkey", modifier = GlanceModifier.size(if (compact) 44.dp else 52.dp))
        Spacer(GlanceModifier.width(10.dp))
        Column {
            Image(
                ImageProvider(headingImage(context, title, 26f, LocalSize.current.width.value - 102f)),
                contentDescription = title,
                colorFilter = ColorFilter.tint(Ink),
            )
            if (subtitle != null) Text(subtitle, style = style(15, Ink))
        }
    }
}

@Composable
private fun ChoreList(view: WidgetView.Chores) {
    Column(GlanceModifier.fillMaxSize()) {
        Header(view.name ?: "ChoreMonkey", "${view.toDo} to do")
        LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
            items(view.rows, itemId = { it.key.hashCode().toLong() }) { row ->
                Column(GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) { Chore(row) }
            }
        }
    }
}

@Composable
private fun Chore(row: RowView) {
    val green = row.look == Look.UNDOABLE || row.look == Look.SENDING
    val background = when {
        row.look == Look.LATE -> R.drawable.row_late
        row.look == Look.DONE -> R.drawable.row_done
        green -> R.drawable.row_sent
        else -> R.drawable.row_todo
    }
    val ring = when {
        row.look == Look.LATE -> R.drawable.ring_late
        row.look == Look.DONE -> R.drawable.ring_done
        green -> R.drawable.ring_sent
        else -> R.drawable.ring_todo
    }
    val ink = when {
        row.look == Look.LATE -> OnLate
        green -> OnSuccess
        else -> Ink
    }
    var modifier = GlanceModifier.fillMaxWidth().background(ImageProvider(background)).padding(horizontal = 14.dp, vertical = 12.dp)
    modifier = when (row.look) {
        // Missed: the app has the two answers, done after all or not done.
        Look.LATE -> modifier.clickable(openHousehold)
        Look.TODO -> modifier.clickable(actionRunCallback<TapAction>(actionParametersOf(ChoreId to row.choreId)))
        else -> modifier
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        val state = when (row.look) {
            Look.LATE -> "Missed"
            Look.TODO -> "To do"
            else -> "Done"
        }
        Image(ImageProvider(ring), contentDescription = state, modifier = GlanceModifier.size(32.dp))
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(row.title, style = style(18, ink), maxLines = 2)
            row.note?.let { Text(words(it), style = style(13, Alert)) }
        }
        val time = if (row.look == Look.LATE) row.period else row.due
        if (time != null) {
            Spacer(GlanceModifier.width(8.dp))
            Text(time, style = style(14, ink))
        }
        if (row.look == Look.UNDOABLE) {
            Text(
                "Undo",
                style = TextStyle(color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline),
                modifier = GlanceModifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)
                    .clickable(actionRunCallback<UndoAction>(actionParametersOf(ChoreId to row.choreId))),
            )
        }
    }
}

internal fun style(size: Int, color: androidx.glance.unit.ColorProvider, align: TextAlign = TextAlign.Start) =
    TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight.Bold, textAlign = align)

internal fun words(problem: Problem): String = when (problem) {
    Problem.NO_INTERNET -> "No internet, try again"
    Problem.FAILED -> "Didn't work, try again"
    Problem.SIGN_IN -> "Open ChoreMonkey to sign in"
}
