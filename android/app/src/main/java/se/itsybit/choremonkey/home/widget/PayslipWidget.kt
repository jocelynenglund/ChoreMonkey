package se.itsybit.choremonkey.home.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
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
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import se.itsybit.choremonkey.home.R
import se.itsybit.choremonkey.home.app
import se.itsybit.choremonkey.home.core.PayLine
import se.itsybit.choremonkey.home.core.PayView
import se.itsybit.choremonkey.home.core.Slip
import se.itsybit.choremonkey.home.core.payslipView
import se.itsybit.choremonkey.home.work.Work

/** The pay so far, hidden until tapped. Draws the view and nothing else. */
class PayslipWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.app
        provideContent {
            val state by app.store.state.collectAsState()
            val screen by app.payslip.screen.collectAsState()
            Content(payslipView(state, screen, System.currentTimeMillis()))
        }
    }
}

/** Nothing is fetched from here: only a tap does that. */
class PayslipWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PayslipWidget()
}

/** Shows the pay, or hides it at once when it is up. */
class PayTapAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.app
        app.payslip.tap()?.let { Work.fetchPay(context, it) }
        app.redrawPayslip()
    }
}

private val tap: Action = actionRunCallback<PayTapAction>()

@Composable
private fun Content(view: PayView) {
    val compact = LocalSize.current.height.value < 200f
    Box(
        modifier = GlanceModifier.fillMaxSize().appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_background))
            .padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 16.dp),
    ) {
        when (view) {
            PayView.SignedOut -> Big("Open ChoreMonkey to sign in")
            is PayView.Hidden -> Message("Tap to see your pay", view.payday, heading = true)
            PayView.Loading -> Message("Loading…")
            is PayView.Failed -> Message(words(view.problem))
            is PayView.Shown -> when (val slip = view.slip) {
                is Slip.Mine -> Mine(slip, view.payday)
                is Slip.Everyone -> Everyone(slip, view.payday)
                Slip.NoPay -> Message("No pay set up yet", view.payday)
            }
        }
    }
}

@Composable
private fun Message(text: String, below: String? = null, heading: Boolean = false) {
    val context = LocalContext.current
    val size = LocalSize.current
    val scale = context.resources.configuration.fontScale
    val monkey = (size.height.value - 40f - 62f * scale).coerceIn(0f, 54f)
    Column(
        modifier = GlanceModifier.fillMaxSize().clickable(tap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (monkey >= 24f) {
            Image(ImageProvider(R.drawable.ic_monkey), contentDescription = null, modifier = GlanceModifier.size(monkey.dp))
        }
        if (heading) {
            Image(
                ImageProvider(headingImage(context, text, 25f, size.width.value - 32f)),
                contentDescription = text,
                colorFilter = ColorFilter.tint(Ink),
            )
        } else {
            Text(text, style = style(18, Ink, TextAlign.Center))
        }
        if (below != null) Text(below, style = style(15, Ink, TextAlign.Center))
    }
}

/** How a child's slip is laid out so that its last line is on the widget, whatever its size and the font size. */
private data class Fit(val amountSp: Float, val gap: Float, val oneRow: Boolean, val scroll: Boolean)

private fun fit(height: Float, padding: Float, scale: Float, lines: Int): Fit {
    val line = 15f * 1.37f * scale
    val room = height - 2 * padding
    // A heading picture is 1.12 times its text size tall.
    for (gap in listOf(8f, 1f)) {
        val amount = (room - line * (1 + lines) - 2 * gap) / (1.12f * scale)
        if (amount >= 26f) return Fit(minOf(46f, amount), gap, oneRow = false, scroll = false)
    }
    // Too low for a row of its own: the amount goes beside the name.
    val top = maxOf(line, 1.12f * 24f * scale)
    return Fit(24f, 0f, oneRow = true, scroll = top + lines * line > room)
}

@Composable
private fun Mine(slip: Slip.Mine, payday: String?) {
    val context = LocalContext.current
    val size = LocalSize.current
    val padding = if (size.height.value < 200f) 10f else 16f
    val fit = fit(size.height.value, padding, context.resources.configuration.fontScale, slip.lines.size)
    val amount: @Composable () -> Unit = {
        Image(
            ImageProvider(headingImage(context, slip.total, fit.amountSp, size.width.value - 32f)),
            contentDescription = slip.total,
            colorFilter = ColorFilter.tint(Ink),
        )
    }
    Column(GlanceModifier.fillMaxSize().clickable(tap)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${slip.name}, so far", style = style(15, Ink), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            if (fit.oneRow) amount() else if (payday != null) Text(payday, style = style(15, Ink), maxLines = 1)
        }
        if (!fit.oneRow) {
            Spacer(GlanceModifier.height(fit.gap.dp))
            amount()
            Spacer(GlanceModifier.height(fit.gap.dp))
        }
        if (fit.scroll) {
            LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(slip.lines.size) { Line(slip.lines[it]) }
            }
        } else {
            slip.lines.forEach { Line(it) }
        }
    }
}

@Composable
private fun Line(line: PayLine) {
    Row(GlanceModifier.fillMaxWidth().clickable(tap)) {
        Text(line.label, style = style(15, Ink), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        Text(line.amount, style = style(15, Ink), maxLines = 1)
    }
}

@Composable
private fun Everyone(slip: Slip.Everyone, payday: String?) {
    val compact = LocalSize.current.height.value < 260f
    Column(GlanceModifier.fillMaxSize().clickable(tap)) {
        if (compact) {
            Row(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Pay so far", style = style(15, Ink), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                if (payday != null) Text(payday, style = style(15, Ink), maxLines = 1)
            }
        } else {
            Header("Pay so far", payday)
        }
        LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
            items(slip.lines.size) { Total(slip.lines[it].label, slip.lines[it].amount, 2, compact) }
        }
        // Below the list, not in it: the sum stays in sight however long the list is.
        Total("Together", slip.together, 4, compact)
    }
}

@Composable
private fun Total(name: String, amount: String, rule: Int, compact: Boolean) {
    val text = if (compact) 16 else 18
    Column(GlanceModifier.fillMaxWidth().clickable(tap)) {
        Box(GlanceModifier.fillMaxWidth().height(rule.dp).background(Divider)) {}
        Row(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = if (compact) 3.dp else 8.dp)) {
            Text(name, style = style(text, Ink), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(10.dp))
            Text(amount, style = style(text, Ink), maxLines = 1)
        }
    }
}
