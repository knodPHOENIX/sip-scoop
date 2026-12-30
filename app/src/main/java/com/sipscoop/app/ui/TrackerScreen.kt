package com.sipscoop.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.roundToInt
import com.sipscoop.app.data.Food
import com.sipscoop.app.data.AppState
import com.sipscoop.app.data.Entry
import com.sipscoop.app.data.KCAL_DAY_MAX
import com.sipscoop.app.data.KCAL_ENTRY_MAX
import com.sipscoop.app.data.KCAL_GOAL_MAX
import com.sipscoop.app.data.KCAL_GOAL_MIN
import com.sipscoop.app.data.addKcal
import com.sipscoop.app.data.addProtein
import com.sipscoop.app.data.addWater
import com.sipscoop.app.data.proteinRoom
import com.sipscoop.app.data.waterRoom
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

import androidx.compose.foundation.clickable

fun fmt(n: Int): String = String.format(Locale.US, "%,d", n)

fun liters(ml: Int): String {
    val s = if (ml % 1000 == 0) "${ml / 1000}" else
        String.format(Locale.US, "%.2f", ml / 1000.0).trimEnd('0').trimEnd('.')
    return "$s L"
}

/** "14:05" as "2:05 PM". */
fun clock12(time: String): String {
    val h = time.substringBefore(":").toIntOrNull() ?: return time
    val m = time.substringAfter(":", "00").take(2)
    return "${if (h % 12 == 0) 12 else h % 12}:$m ${if (h % 24 < 12) "AM" else "PM"}"
}

/** Room under each page, so its last card scrolls clear of the floating bottom bar. */
val PageBottomRoom = 104.dp

/** Every main page: cards one under another, scrolling beneath the bottom bar. */
@Composable
fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = PageBottomRoom),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content
    )
}

/** A row that can be tapped (and held). The pop-up it opens grows out of it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TapRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    onHold: (() -> Unit)? = null,
    holdLabel: String? = null,
    content: @Composable RowScope.() -> Unit
) {
    val view = LocalView.current
    val (origin, tap) = rememberTap(onClick)
    Row(
        modifier
            .trackOrigin(origin)
            .combinedClickable(
                onClickLabel = label,
                onLongClickLabel = holdLabel,
                onLongClick = onHold?.let { hold -> { Haptics.long(view); PopupOrigin.mark(origin.rect); hold() } },
                onClick = tap
            ),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** A note that shows for a few seconds, for example when the daily limit is reached. */
private class Notice {
    var text by mutableStateOf<String?>(null)
    var key by mutableIntStateOf(0)
    fun show(t: String) { text = t; key++ }
}

@Composable
private fun rememberNotice(): Notice {
    val n = remember { Notice() }
    LaunchedEffect(n.key) {
        if (n.text != null) {
            delay(3500)
            n.text = null
        }
    }
    return n
}

@Composable
private fun NoticeBox(notice: Notice) {
    AnimatedVisibility(visible = notice.text != null) { NoteBox(notice.text ?: "", warning = true) }
}

// ---------------------------------------------------------------- water

private const val POUR_MIN = 50
private const val POUR_MAX = 500
private const val POUR_STEP = 50

/** Water: one slider to add, this week, and today's list. */
@Composable
fun WaterScreen(state: AppState, update: ((AppState) -> AppState) -> Unit) {
    val goal = maxOf(1, state.waterGoal)
    val left = maxOf(0, goal - state.waterTotal)
    val scope = rememberCoroutineScope()
    val pops = remember { mutableStateListOf<Pop>() }
    val notice = rememberNotice()
    var showType by remember { mutableStateOf(false) }
    var editRow by remember { mutableStateOf<LogRow?>(null) }

    fun add(amount: Int) {
        if (amount <= 0) return
        val room = state.waterRoom
        if (room <= 0) {
            notice.show("You've reached today's limit of 10,000 ml. Nothing more can be added today.")
            return
        }
        val actual = minOf(amount, room)
        update { it.addWater(actual) }
        if (actual < amount) notice.show("Only $actual ml added. 10,000 ml is the most you can log in a day.")
        val id = System.nanoTime()
        pops.add(Pop(id, "+$actual ml"))
        scope.launch {
            delay(1000)
            pops.removeAll { it.id == id }
        }
    }

    PageColumn {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                PourSlider(
                    amount = state.waterPour,
                    onChange = { v -> update { it.copy(waterPour = v, pourLearned = true) } },
                    onAdd = { add(state.waterPour) },
                    onType = { showType = true }
                )
                PopLayer(pops, C.BlueDark, Modifier.align(Alignment.TopCenter).fillMaxWidth().height(40.dp))
            }
            // Shown until the slider has been moved once.
            AnimatedVisibility(visible = !state.pourLearned) {
                Text(
                    "Tap + to add. Slide it to change the amount.",
                    style = T.body(12, C.Muted), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                )
            }
        }
        NoticeBox(notice)
        WeekBars(state, Track.WATER, "This week", Modifier.fillMaxWidth().height(178.dp))
        val glasses = (left + state.waterPour - 1) / maxOf(1, state.waterPour)
        LogCard(
            rows = state.water.map { LogRow(it, "${fmt(it.amount)} ml") },
            note = when {
                state.waterTotal >= goal -> "Goal reached"
                state.waterPour in 150..350 -> if (glasses == 1) "1 more glass to go" else "$glasses more glasses to go"
                else -> "${fmt(left)} ml to go"
            },
            empty = "Nothing yet today. Start with one glass of water."
        ) { editRow = it }
    }

    if (showType) {
        val room = state.waterRoom
        AmountDialog(
            title = "Add water",
            initial = 0, unit = "ml", accent = WaterAccent, confirmLabel = "Add",
            max = maxOf(1, room),
            maxNote = if (room <= 0) "You've reached today's limit of 10,000 ml."
            else "You can add ${fmt(room)} ml more today. 10,000 ml is the daily limit.",
            onDismiss = { showType = false },
            onConfirm = { v ->
                add(v)
                showType = false
            }
        )
    }
    editRow?.let { r -> EntryDialog(state, update, r.entry, Track.WATER) { editRow = null } }
    EditRequests(state, update, Track.WATER)
}

/**
 * The one control for adding water. Tap the white knob to add; slide to change how much,
 * and it stays there for next time. Tap the bar beside the knob to type an exact amount.
 */
@Composable
private fun PourSlider(amount: Int, onChange: (Int) -> Unit, onAdd: () -> Unit, onType: () -> Unit) {
    val view = LocalView.current
    val density = LocalDensity.current
    val change by rememberUpdatedState(onChange)
    val add by rememberUpdatedState(onAdd)
    val type by rememberUpdatedState(onType)
    val now by rememberUpdatedState(amount)
    val origin = remember { OriginHolder() }
    val shape = RoundedCornerShape(22.dp)
    val inner = RoundedCornerShape(18.dp)
    val knobW = 56.dp
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .trackOrigin(origin)
            .background(C.pickColor(0x14_0F1318, 0x59_000000), shape)
            .border(1.dp, Brush.verticalGradient(listOf(C.pickColor(0x1F0F1318, 0x66000000), C.pickColor(0x0A0F1318, 0x14FFFFFF))), shape)
            .padding(4.dp)
    ) {
        val travel = maxWidth - knobW
        val travelPx = with(density) { travel.toPx() }.coerceAtLeast(1f)
        val knobPx = with(density) { knobW.toPx() }
        val target = ((amount - POUR_MIN).toFloat() / (POUR_MAX - POUR_MIN)).coerceIn(0f, 1f)
        val f by animateFloatAsState(target, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium), label = "pour")
        val x = travel * f
        val pop = remember { Animatable(1f) }
        val scope = rememberCoroutineScope()
        val addNow = {
            Haptics.tap(view)
            add()
            scope.launch {
                pop.snapTo(0.9f)
                pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
            }
            Unit
        }

        Box(
            Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = "Add water. Set to $amount millilitres."
                    progressBarRangeInfo = ProgressBarRangeInfo(amount.toFloat(), POUR_MIN.toFloat()..POUR_MAX.toFloat(), (POUR_MAX - POUR_MIN) / POUR_STEP - 1)
                    setProgress { v -> change(snapPour(v)); true }
                    onClick(label = "Add $amount millilitres") { addNow(); true }
                }
                .pointerInput(travelPx) {
                    detectTapGestures { o ->
                        val at = travelPx * ((now - POUR_MIN).toFloat() / (POUR_MAX - POUR_MIN)).coerceIn(0f, 1f)
                        if (o.x in (at - 6.dp.toPx())..(at + knobPx + 6.dp.toPx())) addNow()
                        else {
                            Haptics.tap(view)
                            PopupOrigin.mark(origin.rect)
                            type()
                        }
                    }
                }
                .pointerInput(travelPx) {
                    var value = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { value = now.toFloat() }
                    ) { ch, dx ->
                        ch.consume()
                        value = (value + dx / travelPx * (POUR_MAX - POUR_MIN)).coerceIn(POUR_MIN.toFloat(), POUR_MAX.toFloat())
                        val v = snapPour(value)
                        if (v != now) {
                            Haptics.tick(view)
                            change(v)
                        }
                    }
                }
        ) {
            // The water, from the left edge to the knob.
            Box(
                Modifier
                    .width(x + knobW)
                    .fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(C.pickColor(0xFF6FAAF3, 0xFF234E80), C.pickColor(0xFF2F80ED, 0xFF3B8BE6))), inner)
            )
            val inside = x >= 88.dp
            Text(
                "$amount ml",
                style = T.display(19, if (inside) Color.White else C.Ink),
                maxLines = 1, softWrap = false,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = if (inside) 16.dp else x + knobW + 14.dp)
            )
            if (amount <= 350) {
                Text("$POUR_MAX", style = T.bold(13, C.Muted), modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp))
            }
            Box(
                Modifier
                    .offset(x = x)
                    .width(knobW)
                    .fillMaxHeight()
                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .shadow(6.dp, inner)
                    .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFDCE9FA))), inner),
                contentAlignment = Alignment.Center
            ) { LineIcon("M12 5 L12 19 M5 12 L19 12", Color(0xFF1F6FD6), 22.dp, 2.6f) }
        }
    }
}

private fun snapPour(v: Float): Int = ((v / POUR_STEP).roundToInt() * POUR_STEP).coerceIn(POUR_MIN, POUR_MAX)

// ---------------------------------------------------------------- diet

/** Diet: calories with one bar to add anything, quick foods, this week, and today's list. */
@Composable
fun DietScreen(state: AppState, update: ((AppState) -> AppState) -> Unit, onSearchFood: () -> Unit) {
    val goal = maxOf(1, state.proteinGoal)
    val left = maxOf(0, goal - state.proteinTotal)
    val scope = rememberCoroutineScope()
    val pops = remember { mutableStateListOf<Pop>() }
    val notice = rememberNotice()
    var showSheet by remember { mutableStateOf(false) }
    var showProtein by remember { mutableStateOf(false) }
    var showKcal by remember { mutableStateOf(false) }
    var showKcalGoal by remember { mutableStateOf(false) }
    var showFoods by remember { mutableStateOf(false) }
    var editRow by remember { mutableStateOf<LogRow?>(null) }

    fun add(amount: Int) {
        if (amount <= 0) return
        val room = state.proteinRoom
        if (room <= 0) {
            notice.show("You've reached today's limit of 400 g. Nothing more can be added today.")
            return
        }
        val actual = minOf(amount, room)
        update { it.addProtein(actual) }
        if (actual < amount) notice.show("Only $actual g added. 400 g is the most you can log in a day.")
        val id = System.nanoTime()
        pops.add(Pop(id, "+$actual g"))
        scope.launch {
            delay(1000)
            pops.removeAll { it.id == id }
        }
    }

    PageColumn {
        CalorieCard(
            total = state.kcalTotal, goal = state.kcalGoal,
            onGoal = { showKcalGoal = true }, onAdd = { showSheet = true }
        )
        NoticeBox(notice)
        Box {
            QuickFoods(state.foods, onAdd = { add(it.grams) }, onEdit = { showFoods = true })
            PopLayer(pops, C.OrangeText, Modifier.align(Alignment.TopCenter).fillMaxWidth().height(40.dp))
        }
        WeekBars(state, Track.PROTEIN, "This week", Modifier.fillMaxWidth().height(178.dp))
        LogCard(
            rows = (state.protein.map { LogRow(it, "${it.amount} g") } + state.kcal.map { LogRow(it, "${fmt(it.amount)} kcal", kcal = true) })
                .sortedBy { it.entry.id },
            note = if (left == 0) "Protein goal reached" else "$left g protein to go",
            empty = "Nothing yet today. Log your first meal."
        ) { editRow = it }
    }

    if (showSheet) {
        AddToDietSheet(
            foods = state.foods,
            onDismiss = { showSheet = false },
            onSearch = { showSheet = false; onSearchFood() },
            onFood = { f -> showSheet = false; add(f.grams) },
            onProtein = { showSheet = false; showProtein = true },
            onKcal = { showSheet = false; showKcal = true }
        )
    }
    if (showProtein) {
        val room = state.proteinRoom
        AmountDialog(
            title = "Add protein",
            initial = 0, unit = "g", accent = ProteinAccent, confirmLabel = "Add",
            max = maxOf(1, room),
            maxNote = if (room <= 0) "You've reached today's limit of 400 g."
            else "You can add $room g more today. 400 g is the daily limit.",
            onDismiss = { showProtein = false },
            onConfirm = { v ->
                add(v)
                showProtein = false
            }
        )
    }
    if (showKcal) {
        val room = (KCAL_DAY_MAX - state.kcalTotal).coerceAtLeast(0)
        AmountDialog(
            title = "Add calories",
            initial = 0, unit = "kcal", accent = ProteinAccent, confirmLabel = "Add",
            max = maxOf(1, minOf(KCAL_ENTRY_MAX, room)),
            maxNote = if (room <= 0) "You've reached today's limit of ${fmt(KCAL_DAY_MAX)} kcal."
            else "You can add up to ${fmt(minOf(KCAL_ENTRY_MAX, room))} kcal at a time.",
            onDismiss = { showKcal = false },
            onConfirm = { v ->
                update { it.addKcal(v) }
                showKcal = false
            }
        )
    }
    if (showKcalGoal) {
        AmountDialog(
            title = "Daily calorie goal",
            initial = state.kcalGoal, unit = "kcal", accent = ProteinAccent, confirmLabel = "Save",
            step = 50,
            max = KCAL_GOAL_MAX,
            maxNote = "${fmt(KCAL_GOAL_MAX)} kcal is the most you can set.",
            warning = { v -> if (v in 1 until KCAL_GOAL_MIN) "That's too low for an adult. Please keep it at least ${fmt(KCAL_GOAL_MIN)} kcal a day." else null },
            onDismiss = { showKcalGoal = false },
            onConfirm = { v ->
                update { s -> s.copy(kcalGoal = v.coerceIn(KCAL_GOAL_MIN, KCAL_GOAL_MAX)) }
                showKcalGoal = false
            }
        )
    }
    editRow?.let { r -> EntryDialog(state, update, r.entry, if (r.kcal) null else Track.PROTEIN) { editRow = null } }
    if (showFoods) FoodsDialog(state, update) { showFoods = false }
    EditRequests(state, update, Track.PROTEIN, onAmounts = { showFoods = true })
}

/** Today's calories against the goal (tap to change it), and below it the one bar that adds anything. */
@Composable
private fun CalorieCard(total: Int, goal: Int, onGoal: () -> Unit, onAdd: () -> Unit) {
    val over = total > goal
    val fill by animateFloatAsState((total.toFloat() / maxOf(1, goal)).coerceIn(0f, 1f), tween(600), label = "kcal")
    val color = if (over) C.Red else C.Orange
    Column(Modifier.fillMaxWidth().glass(CardShape).padding(6.dp)) {
        val (origin, tap) = rememberTap(onGoal)
        Column(
            Modifier
                .fillMaxWidth()
                .trackOrigin(origin)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = "Change calorie goal", onClick = tap)
                .padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Calories", style = T.bold(15), modifier = Modifier.weight(1f))
                Text(fmt(total), style = T.display(18, if (over) C.Red else C.Ink))
                Text(" / ${fmt(goal)} kcal", style = T.body(12, C.Muted))
            }
            Box(Modifier.fillMaxWidth().height(9.dp).background(C.WellDeep, CircleShape)) {
                Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(color, CircleShape).glassSheen(CircleShape))
            }
            if (over) Text("${fmt(total - goal)} kcal over your goal", style = T.bold(12, C.Red))
        }
        SearchWell("Add food or protein", C.Ink, onAdd)
    }
}

/** A sunken bar that looks like, and opens, a search. */
@Composable
private fun SearchWell(text: String, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(17.dp)
    TapRow(
        onClick,
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(C.WellDeep)
            .border(1.dp, C.Line, shape)
            .heightIn(min = 50.dp)
            .padding(horizontal = 16.dp)
    ) {
        LineIcon(Ic.SEARCH, C.OrangeText, 19.dp, 2.4f)
        Spacer(Modifier.width(12.dp))
        Text(text, style = T.bold(15, color), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Saved foods in one card, two to a row. One tap adds; hold to change them. */
@Composable
private fun QuickFoods(foods: List<Food>, onAdd: (Food) -> Unit, onEdit: () -> Unit) {
    if (foods.isEmpty()) return
    Column(Modifier.fillMaxWidth().glass(CardShape).clip(CardShape)) {
        CardTitle("Quick foods", "Hold to edit", Modifier.padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 5.dp))
        foods.chunked(2).forEachIndexed { r, pair ->
            if (r > 0) HairLine()
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                pair.forEachIndexed { i, f ->
                    if (i > 0) StandingLine()
                    FoodCell(f, Modifier.weight(1f), { onAdd(f) }, onEdit)
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FoodCell(f: Food, modifier: Modifier, onAdd: () -> Unit, onEdit: () -> Unit) {
    TapRow(
        onAdd,
        modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp),
        label = "Add ${f.grams} grams", onHold = onEdit, holdLabel = "Edit quick foods"
    ) {
        Text(f.name, style = T.bold(14), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(6.dp))
        Text("+${f.grams} g", style = T.bold(14, C.OrangeText), maxLines = 1, softWrap = false)
    }
}

/** The sheet behind "Add food or protein": search, saved foods, or a typed number. */
@Composable
private fun AddToDietSheet(
    foods: List<Food>,
    onDismiss: () -> Unit,
    onSearch: () -> Unit,
    onFood: (Food) -> Unit,
    onProtein: () -> Unit,
    onKcal: () -> Unit
) {
    Popup(onDismiss = onDismiss, centered = false, atBottom = true) {
        // The sheet folds away first, then the choice happens.
        val close = LocalPopupClose.current
        fun then(action: () -> Unit) { if (close != null) close(action) else action() }
        PopupTitle("Add to diet", centered = false)
        SearchWell("Search any food", C.Muted) { then(onSearch) }
        Column {
            foods.forEach { f ->
                SheetRow(f.name, "${f.grams} g", C.OrangeText) { then { onFood(f) } }
                HairLine()
            }
            SheetRow("Protein only", "Type", C.Muted) { then(onProtein) }
            HairLine()
            SheetRow("Calories only", "Type", C.Muted) { then(onKcal) }
        }
    }
}

@Composable
private fun SheetRow(name: String, value: String, color: Color, onClick: () -> Unit) {
    TapRow(onClick, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Text(name, style = T.bold(15), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = T.bold(15, color), maxLines = 1)
    }
}

/** Change the names and grams of the quick foods. */
@Composable
private fun FoodsDialog(state: AppState, update: ((AppState) -> AppState) -> Unit, onDismiss: () -> Unit) {
    val draft = remember { mutableStateListOf<Food>().apply { addAll(state.foods) } }
    Popup(onDismiss = onDismiss, centered = false) {
        PopupTitle("Quick foods", centered = false)
        Text("Change a name or its protein. Clear the name to remove it.", style = T.body(13, C.Muted))
        draft.forEachIndexed { i, f ->
            key(i) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InlineText(value = f.name, onChange = { n -> draft[i] = draft[i].copy(name = n) }, modifier = Modifier.weight(1f))
                    InlineNumber(
                        value = f.grams, unit = "g", accent = ProteinAccent, max = Limits.PROTEIN_MAX,
                        onChange = { g -> draft[i] = draft[i].copy(grams = g) }, modifier = Modifier.width(86.dp)
                    )
                }
            }
        }
        if (draft.size < 8) Pill("Add another food", ProteinAccent) { draft.add(Food("", 10)) }
        PopupButton("Save", C.Orange, C.OrangeDark) {
            val foods = draft.map { it.copy(name = it.name.trim()) }.filter { it.name.isNotEmpty() && it.grams > 0 }
            update { it.copy(foods = foods) }
            onDismiss()
        }
    }
}

// ---------------------------------------------------------------- shared

private class LogRow(val entry: Entry, val text: String, val kcal: Boolean = false)

/** Today's entries, newest first. Tap one to change or delete it. */
@Composable
private fun LogCard(rows: List<LogRow>, note: String, empty: String, onPick: (LogRow) -> Unit) {
    Column(Modifier.fillMaxWidth().glass(CardShape).clip(CardShape).padding(bottom = 4.dp)) {
        CardTitle("Today", note, Modifier.padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 5.dp))
        if (rows.isEmpty()) {
            Text(empty, style = T.body(13, C.Muted), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp))
        }
        rows.asReversed().forEachIndexed { i, r ->
            key(r.entry.id, r.kcal) {
                if (i > 0) HairLine(Modifier.padding(horizontal = 16.dp))
                TapRow({ onPick(r) }, Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), label = "Change this entry") {
                    Text(clock12(r.entry.time), style = T.body(14, C.Muted), modifier = Modifier.weight(1f))
                    Text(r.text, style = T.bold(15))
                }
            }
        }
    }
}

/** Change or delete one entry. [track] null means a calorie entry. */
@Composable
private fun EntryDialog(state: AppState, update: ((AppState) -> AppState) -> Unit, e: Entry, track: Track?, onDismiss: () -> Unit) {
    fun change(f: (List<Entry>) -> List<Entry>) = update { s ->
        when (track) {
            Track.WATER -> s.copy(water = f(s.water))
            null -> s.copy(kcal = f(s.kcal))
            else -> s.copy(protein = f(s.protein))
        }
    }
    val max = when (track) {
        Track.WATER -> state.waterRoom + e.amount
        null -> minOf(KCAL_ENTRY_MAX, (KCAL_DAY_MAX - state.kcalTotal).coerceAtLeast(0) + e.amount)
        else -> state.proteinRoom + e.amount
    }
    AmountDialog(
        title = "Change the ${clock12(e.time)} entry",
        initial = e.amount,
        unit = when (track) { Track.WATER -> "ml"; null -> "kcal"; else -> "g" },
        accent = if (track == Track.WATER) WaterAccent else ProteinAccent,
        confirmLabel = "Save",
        max = max,
        maxNote = "${fmt(max)} is the most that fits in today's limit.",
        onDismiss = onDismiss,
        onConfirm = { v ->
            change { list -> list.map { if (it.id == e.id) it.copy(amount = v) else it } }
            onDismiss()
        },
        onDelete = {
            change { list -> list.filter { it.id != e.id } }
            onDismiss()
        }
    )
}

/** Opens the goal, today's readings or the widget buttons when the rings or the number bar ask for it. */
@Composable
private fun EditRequests(state: AppState, update: ((AppState) -> AppState) -> Unit, track: Track, onAmounts: () -> Unit = {}) {
    val isWater = track == Track.WATER
    val accent = if (isWater) WaterAccent else ProteinAccent
    var open by remember { mutableStateOf<EditAction?>(null) }
    val request = TrackerEdits.request.value
    LaunchedEffect(request) {
        if (request != null && request.first == track) {
            if (request.second == EditAction.AMOUNTS) onAmounts() else open = request.second
            TrackerEdits.request.value = null
        }
    }
    when (open) {
        EditAction.GOAL -> AmountDialog(
            title = if (isWater) "Daily water goal" else "Daily protein goal",
            initial = if (isWater) state.waterGoal else state.proteinGoal,
            unit = if (isWater) "ml" else "g", accent = accent, confirmLabel = "Save",
            step = if (isWater) 250 else 5,
            max = Limits.max(isWater),
            maxNote = Limits.maxNote(isWater),
            warning = { v -> Limits.goalWarning(isWater, v) },
            onDismiss = { open = null },
            onConfirm = { v ->
                update { s -> if (isWater) s.copy(waterGoal = v) else s.copy(proteinGoal = v) }
                open = null
            }
        )
        EditAction.TODAY -> EditReadingDialog(
            isWater = isWater,
            entries = if (isWater) state.water else state.protein,
            onDismiss = { open = null },
            onSave = { list ->
                update { s -> if (isWater) s.copy(water = list) else s.copy(protein = list) }
                open = null
            }
        )
        EditAction.WIDGETS -> WidgetAmountsDialog(state, update, isWater, accent) { open = null }
        else -> {}
    }
}

/** The two amounts on the home-screen widget's add buttons. */
@Composable
private fun WidgetAmountsDialog(state: AppState, update: ((AppState) -> AppState) -> Unit, isWater: Boolean, accent: Accent, onDismiss: () -> Unit) {
    val list = if (isWater) state.waterQuick else state.proteinQuick
    // The widget shows the first and third water amounts, and the first two protein ones.
    val slots = (if (isWater) listOf(0, 2) else listOf(0, 1)).filter { it in list.indices }
    val draft = remember { mutableStateListOf<Int>().apply { addAll(list) } }
    Popup(onDismiss = onDismiss, centered = false) {
        PopupTitle("Widget buttons", centered = false)
        Text("What the add buttons on your home-screen widget add.", style = T.body(13, C.Muted))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            slots.forEach { i ->
                InlineNumber(
                    value = draft[i], unit = if (isWater) "ml" else "g", accent = accent, max = Limits.max(isWater),
                    onChange = { draft[i] = it }, modifier = Modifier.weight(1f)
                )
            }
        }
        PopupButton("Save", accent.face, accent.edge) {
            val saved = draft.toList()
            update { if (isWater) it.copy(waterQuick = saved) else it.copy(proteinQuick = saved) }
            onDismiss()
        }
    }
}

/** A small box for typing a number straight into an amount slot. */
@Composable
fun InlineNumber(value: Int, unit: String, accent: Accent, onChange: (Int) -> Unit, modifier: Modifier = Modifier, max: Int = 9999) {
    var text by remember(value) { mutableStateOf(if (value > 0) value.toString() else "") }
    Column(
        modifier = modifier
            .heightIn(min = 60.dp)
            .glass(RoundedCornerShape(16.dp), tint = accent.face)
            .border(1.dp, accent.face.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        BasicTextField(
            value = text,
            onValueChange = { v ->
                val d = v.filter { it.isDigit() }.take(5)
                val n = d.toIntOrNull()
                if (n != null && n > max) {
                    text = max.toString()
                    onChange(max)
                } else {
                    text = d
                    n?.let { if (it > 0) onChange(it) }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = T.display(20).copy(textAlign = TextAlign.Center),
            cursorBrush = SolidColor(accent.face),
            modifier = Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(10.dp))
                .padding(vertical = 4.dp)
        )
        Text(unit, style = T.bold(12, accent.text))
    }
}

@Composable
fun InlineText(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf(value) }
    BasicTextField(
        value = text,
        onValueChange = { v ->
            val t = v.take(24)
            text = t
            onChange(t)
        },
        singleLine = true,
        textStyle = T.body(15),
        cursorBrush = SolidColor(C.Orange),
        modifier = modifier
            .glass(RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp)
    )
}

/** A small nudge that the next screen is one swipe away. */
@Composable
fun SwipeHint(text: String = "Swipe for diet", arrangement: Arrangement.Horizontal = Arrangement.End, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "hint")
    val dx by inf.animateFloat(0f, -8f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dx")
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = dx * density },
        horizontalArrangement = arrangement,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = T.bold(13, C.Muted))
        Spacer(Modifier.width(6.dp))
        LineIcon(Ic.BACK, C.Muted, 16.dp, 3f)
    }
}

