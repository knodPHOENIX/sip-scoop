package com.sipscoop.app.ui

import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.EnterExitState
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import com.sipscoop.app.data.AppState
import com.sipscoop.app.steps.StepStatus
import kotlinx.coroutines.launch

@Composable
fun AppRoot(
    state: AppState,
    update: ((AppState) -> AppState) -> Unit,
    onNeedNotificationPermission: () -> Unit,
    stepStatus: StepStatus = StepStatus.NO_SENSOR,
    onAskSteps: () -> Unit = {}
) {
    // The opening animation runs once per launch (not again when the screen rotates).
    var introDone by rememberSaveable { mutableStateOf(false) }
    remember { if (introDone) Intro.finish() else Intro.reset(); 0 }
    val screen = if (!state.onboarded) 1 else 2

    // Text size: the app's own size (Appearance → Text size), or the phone's if the user asked for that.
    val base = LocalDensity.current
    val phoneScale = LocalConfiguration.current.fontScale
    val scale = if (state.followPhoneText) phoneScale else state.textScale
    CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
    Box(Modifier.fillMaxSize()) {
    AnimatedContent(
        targetState = screen,
        transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(300)) },
        label = "root"
    ) { s ->
        when (s) {
            1 -> Box(Modifier.fillMaxSize().pageBackground().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Onboarding(state) { name, age, avatar, water, protein ->
                    update {
                        it.copy(
                            onboarded = true, seenWhatsNew = WHATS_NEW_VERSION, name = name, age = age, avatar = avatar,
                            waterGoal = water, proteinGoal = protein, since = it.date
                        )
                    }
                }
            }
            else -> MainScreen(state, update, onNeedNotificationPermission, stepStatus, onAskSteps)
        }
    }
    if (!introDone) IntroOverlay(state, stepStatus == StepStatus.ON) { introDone = true }
    }
    }
}

private const val HOME = 0
private const val PROFILE = 1
private const val APPEARANCE = 2
private const val HISTORY = 3
private const val FOOD = 4
private const val NOTIFICATIONS = 5

@Composable
fun MainScreen(
    state: AppState,
    update: ((AppState) -> AppState) -> Unit,
    onNeedNotificationPermission: () -> Unit,
    stepStatus: StepStatus,
    onAskSteps: () -> Unit
) {
    var page by rememberSaveable { mutableIntStateOf(HOME) }
    var calendar by remember { mutableStateOf<String?>(null) }
    // Water or protein number held: it grows into its edit menu.
    var chipMenu by remember { mutableStateOf<Pair<Int, androidx.compose.ui.geometry.Rect>?>(null) }
    // Steps first, then water, then protein.
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { i -> scope.launch { pager.animateScrollToPage(i) } }

    var toast by remember { mutableStateOf<String?>(null) }
    var toastKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(toastKey) {
        if (toast != null) {
            delay(3000)
            toast = null
        }
    }

    BackHandler(enabled = page != HOME) {
        page = if (page == PROFILE || page == FOOD) HOME else PROFILE
    }

    Box(
        Modifier
            .fillMaxSize()
            .pageBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(tween(380)) { w -> if (forward) w / 3 else -w / 3 } + fadeIn(tween(380))) togetherWith
                    (slideOutHorizontally(tween(280)) { w -> if (forward) -w / 3 else w / 3 } + fadeOut(tween(200)))
            },
            label = "pages"
        ) { p ->
            when (p) {
                PROFILE -> ProfileScreen(
                    state, update,
                    onBack = { page = HOME },
                    onAppearance = { page = APPEARANCE },
                    onNotifications = { page = NOTIFICATIONS },
                    onHistory = { page = HISTORY }
                )
                APPEARANCE -> AppearanceScreen(state, update, onBack = { page = PROFILE })
                NOTIFICATIONS -> NotificationsScreen(state, update, onBack = { page = PROFILE }, onNeedNotificationPermission = onNeedNotificationPermission)
                HISTORY -> HistoryScreen(state, onBack = { page = PROFILE })
                FOOD -> FoodSearchScreen(
                    state, update,
                    onBack = { page = HOME },
                    onAdded = { msg ->
                        toast = msg
                        toastKey++
                    }
                )
                else -> {
                    val pos = pager.currentPage + pager.currentPageOffsetFraction
                    val ringFactor = 1f - (LocalDensity.current.fontScale - 1f).coerceIn(0f, 0.2f) * 0.6f
                    Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                    // Fixed top: greeting, streaks and profile stay put while the pages slide.
                    Box(Modifier.introIn(1300f, 1750f, (-18).dp).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp)) {
                        GreetingHeader(
                            state.firstName, state.stepStreak, state.streak, state.avatar,
                            onStepStreak = { calendar = "steps" },
                            onDietStreak = { calendar = "diet" }
                        ) { page = PROFILE }
                    }
                    // One shared set of rings; the page below slides.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        SharedRings(
                            state, pos, stepStatus == StepStatus.ON,
                            onPick = go,
                            // A little smaller at big text sizes, so the page below still fits.
                            modifier = Modifier.size(214.dp * ringFactor),
                            // The number in the middle opens that page's goal.
                            onCentre = { i, _ ->
                                if (i > 0 || stepStatus == StepStatus.ON) {
                                    TrackerEdits.request.value = Track.entries[i] to EditAction.GOAL
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.introIn(1380f, 1820f, 22.dp)) {
                        NumberBar(
                            state, pager.currentPage, stepStatus == StepStatus.ON,
                            onHold = { i, r ->
                                chipMenu = i to r
                                go(i)
                            },
                            onPick = go
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.weight(1f).introIn(1450f, 1950f, 40.dp)) {
                        HorizontalPager(state = pager, beyondViewportPageCount = 1) { t ->
                            when (t) {
                                0 -> StepsScreen(state, update, stepStatus, onAskSteps)
                                1 -> WaterScreen(state, update)
                                else -> DietScreen(state, update, onSearchFood = { page = FOOD })
                            }
                        }
                    }
                    }
                    // The page fades out under the floating bar instead of ending at a hard line.
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(96.dp)
                            .background(Brush.verticalGradient(listOf(C.PageBottom.copy(alpha = 0f), C.PageBottom)))
                    )
                    BottomBar(
                        pager.currentPage,
                        Modifier
                            .align(Alignment.BottomCenter)
                            .introIn(1500f, 1950f, 60.dp)
                            .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                        onPick = go
                    )
                    }
                }
            }
        }
        calendar?.let { kind ->
            StreakCalendarDialog(state, steps = kind == "steps") { calendar = null }
        }
        chipMenu?.let { (i, r) ->
            ChipEditMenu(state, i, r) { chipMenu = null }
        }
        ChartDetail.open.value?.let { (track, r) ->
            ChartDetailOverlay(state, track, r) { ChartDetail.open.value = null }
        }
        // Once, after updating: what's new in this version.
        if (state.onboarded && state.seenWhatsNew < WHATS_NEW_VERSION && !Intro.active.value) {
            WhatsNewDialog { update { it.copy(seenWhatsNew = WHATS_NEW_VERSION) } }
        }
        AnimatedVisibility(
            visible = toast != null && page == HOME,
            enter = slideInVertically(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)) { -it * 2 } + fadeIn(),
            exit = slideOutVertically(tween(260)) { -it * 2 } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(start = 16.dp, end = 16.dp, top = 96.dp)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(C.Sheet, RoundedCornerShape(16.dp))
                    .border(1.dp, C.Green.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.size(28.dp).background(C.Green, CircleShape), contentAlignment = Alignment.Center) {
                    LineIcon(Ic.CHECK, Color.White, 14.dp, 4f)
                }
                Text(toast ?: "", style = T.bold(15), modifier = Modifier.weight(1f))
            }
        }
        CelebrationLayer(state)
    }
}
