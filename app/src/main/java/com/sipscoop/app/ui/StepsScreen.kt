package com.sipscoop.app.ui

import com.sipscoop.app.data.Walk
import com.sipscoop.app.data.StepLog
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sipscoop.app.data.AppState
import com.sipscoop.app.data.STEP_GOAL_MAX
import com.sipscoop.app.data.kcalOf
import com.sipscoop.app.data.kmOf
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.sipscoop.app.steps.StepStatus
import java.time.LocalDate
import java.util.Locale

/** The first page: today's steps, counted by the phone on its own. */
@Composable
fun StepsScreen(
    state: AppState,
    update: ((AppState) -> AppState) -> Unit,
    status: StepStatus,
    onAskPermission: () -> Unit
) {
    when (status) {
        StepStatus.NO_SENSOR -> StepsMessage(
            sleepy = true,
            title = "No step sensor here",
            body = "This phone doesn't have the chip that counts steps, so Stride can't count. Water and protein work as usual, just swipe on."
        ) { SwipeHint("Swipe for water", Arrangement.Center) }
        StepStatus.NEED_PERMISSION -> StepsMessage(
            sleepy = false,
            title = "Meet Stride, your step buddy",
            body = "Your phone already counts steps. Allow \"Physical activity\" and Stride will show them here. Nothing leaves your phone."
        ) {
            Btn3D(
                onClick = onAskPermission,
                face = C.Gold, edge = C.GoldEdge, depth = 6.dp,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 13.dp)
            ) { Text("Start counting", style = T.display(19, Color.White)) }
            Text("Android will ask you once.", style = T.bold(13, C.Muted))
        }
        StepStatus.ON -> StepsToday(state, update)
    }
}

@Composable
private fun StepsMessage(sleepy: Boolean, title: String, body: String, actions: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 26.dp, end = 26.dp, top = 8.dp, bottom = PageBottomRoom),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StrideMascot(Modifier.size(70.dp, 54.dp), sleepy = sleepy)
        Text(title, style = T.display(21), textAlign = TextAlign.Center)
        Text(body, style = T.body(14, C.Muted), textAlign = TextAlign.Center)
        Spacer(Modifier.size(4.dp))
        actions()
    }
}

/** The picked day in one card (days, facts, hours), then its walks. */
@Composable
private fun StepsToday(state: AppState, update: ((AppState) -> AppState) -> Unit) {
    val context = LocalContext.current
    val today = runCatching { LocalDate.parse(state.date) }.getOrElse { LocalDate.now() }
    // 0 = today, 1 = yesterday ... the strip looks back a week.
    var back by remember { mutableIntStateOf(0) }
    val day = today.minusDays(back.toLong())
    val dayKey = day.toString()
    val daySteps = if (back == 0) state.steps else state.history[dayKey]?.steps ?: 0
    // Read again when steps are added, or when the phone's record set past hours right.
    val fixed = StepLog.revision.intValue
    val hours = remember(dayKey, state.steps, fixed) { StepLog.hours(context, dayKey) }
    val walks = remember(dayKey, state.steps, fixed) { StepLog.walks(context, dayKey) }

    PageColumn {
        Column(Modifier.fillMaxWidth().glass(CardShape).clip(CardShape)) {
            DayStrip(today, back) { back = it }
            HairLine(Modifier.padding(horizontal = 16.dp))
            // Tapping the facts or the graph opens the detailed view.
            Column(
                Modifier
                    .fillMaxWidth()
                    .opensChart(Track.STEPS)
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 13.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (back > 0) CardTitle(shortDay(day), "${fmt(daySteps)} steps")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Fact(Modifier.weight(1f), String.format(Locale.US, "%.1f km", state.kmOf(daySteps)), "Distance")
                    Fact(Modifier.weight(1f), "${fmt(state.kcalOf(daySteps))} kcal", "Burned, about")
                    Fact(Modifier.weight(1f), "${walks.sumOf { it.minutes }} min", "Active")
                }
                HourBars(hours)
            }
        }
        WalksCard(walks, if (back == 0) "Walks today" else "Walks on ${shortDay(day)}", back == 0)
    }
    StepGoalRequest(state, update)
}

/** Opens the goal when the number inside the rings is tapped. */
@Composable
private fun StepGoalRequest(state: AppState, update: ((AppState) -> AppState) -> Unit) {
    var showGoal by remember { mutableStateOf(false) }
    val request = TrackerEdits.request.value
    LaunchedEffect(request) {
        if (request != null && request.first == Track.STEPS) {
            showGoal = true
            TrackerEdits.request.value = null
        }
    }
    if (showGoal) {
        AmountDialog(
            title = "Daily step goal",
            initial = maxOf(1, state.stepGoal), unit = "steps", accent = StepAccent, confirmLabel = "Save",
            step = 500,
            max = STEP_GOAL_MAX,
            maxNote = "50,000 steps is the most you can set.",
            warning = { v -> if (v in 1 until 3000) "That's very low. Most people aim for 6,000 to 10,000 steps a day." else null },
            onDismiss = { showGoal = false },
            onConfirm = { v ->
                update { it.copy(stepGoal = v.coerceIn(500, STEP_GOAL_MAX)) }
                showGoal = false
            }
        )
    }
}

private fun shortDay(d: LocalDate): String =
    d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.US) + " " + d.dayOfMonth

private fun clock(min: Int): String {
    val h = (min / 60) % 24
    return clock12(String.format(Locale.US, "%02d:%02d", h, min % 60))
}

private fun hourLabel(h: Int): String {
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$h12 ${if (h % 24 < 12) "AM" else "PM"}"
}

/** Today and the 6 days before it as plain text; the picked one sits in a tinted key. */
@Composable
private fun DayStrip(today: LocalDate, back: Int, onPick: (Int) -> Unit) {
    val view = LocalView.current
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
        (6 downTo 0).forEach { b ->
            val d = today.minusDays(b.toLong())
            val on = b == back
            val key by animateColorAsState(if (on) C.Gold.copy(alpha = 0.18f) else C.Gold.copy(alpha = 0f), tween(220), label = "dayKey")
            val edge by animateColorAsState(if (on) C.Gold.copy(alpha = 0.35f) else C.Gold.copy(alpha = 0f), tween(220), label = "dayEdge")
            Column(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(key)
                    .border(1.dp, edge, shape)
                    .semantics { selected = on }
                    .clickable(onClickLabel = "Show this day") { Haptics.tap(view); onPick(b) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.US),
                    style = T.body(11, if (on) C.GoldText else C.Muted), maxLines = 1, softWrap = false
                )
                Text("${d.dayOfMonth}", style = T.display(16), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Fact(modifier: Modifier, value: String, label: String) {
    Column(modifier) {
        Text(value, style = T.display(17, C.GoldText), maxLines = 1, softWrap = false)
        Text(label, style = T.body(12, C.Muted), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/** Steps hour by hour, from 6 AM or earlier if there were steps earlier. */
@Composable
private fun HourBars(hours: IntArray) {
    val first = minOf(6, hours.indexOfFirst { it > 0 }.takeIf { it >= 0 } ?: 6)
    val top = maxOf(1, hours.maxOrNull() ?: 0)
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val grow by animateFloatAsState(if (started) 1f else 0f, tween(900, easing = FastOutSlowInEasing), label = "hours")
    val bar = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 2.dp, bottomEnd = 2.dp)
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().height(74.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            for (h in first..23) {
                val v = hours[h]
                if (v <= 0) Box(Modifier.weight(1f).height(3.dp).background(C.Grey, CircleShape))
                else Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight((v.toFloat() / top).coerceIn(0.05f, 1f) * grow)
                        .background(if (v >= StepLog.WALK_MIN_STEPS) C.Gold else C.Gold.copy(alpha = 0.55f), bar)
                )
            }
        }
        // Each label starts under its own hour.
        BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp)) {
            val slot = (maxWidth + 4.dp) / (24 - first)
            val every = if (first >= 5) 3 else 6
            (first..21).filter { (it - first) % every == 0 }.forEach { h ->
                Text(
                    hourLabel(h), style = T.body(11, C.Muted), maxLines = 1, softWrap = false,
                    modifier = Modifier.offset(x = slot * (h - first))
                )
            }
        }
    }
}

/** The day's walks: 500+ steps in a row, with start and end time. */
@Composable
private fun WalksCard(walks: List<Walk>, title: String, isToday: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .glass(CardShape)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CardTitle(
            title,
            if (walks.isEmpty()) null
            else "${walks.size} ${if (walks.size == 1) "walk" else "walks"} · ${walks.sumOf { it.minutes }} min"
        )
        if (walks.isEmpty()) {
            Text(
                if (isToday) "No walks yet. Walk 500 steps in a row and it shows up here with the time."
                else "No walks of 500 steps or more that day.",
                style = T.body(13, C.Muted)
            )
        }
        walks.forEachIndexed { i, w ->
            if (i > 0) HairLine()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(38.dp).background(C.GoldSoft, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) { FillIcon(Ic.SHOE, C.Gold, 18.dp) }
                Column(Modifier.weight(1f)) {
                    Text("${clock(w.startMin)} – ${clock(w.endMin)}", style = T.bold(14), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${walkName(w.startMin)} · ${w.minutes} min", style = T.body(12, C.Muted), maxLines = 1)
                }
                Text("${fmt(w.steps)} steps", style = T.bold(14), maxLines = 1)
            }
        }
    }
}

private fun walkName(startMin: Int): String = when (startMin / 60) {
    in 4..10 -> "Morning walk"
    in 11..13 -> "Lunch walk"
    in 14..16 -> "Afternoon walk"
    in 17..20 -> "Evening walk"
    else -> "Night walk"
}
