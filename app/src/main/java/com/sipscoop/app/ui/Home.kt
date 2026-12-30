package com.sipscoop.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sipscoop.app.data.AppState

/** The corner every card on the main pages shares. */
val CardShape = RoundedCornerShape(22.dp)

/** A shallow well: only a shade darker than what it sits in. */
fun Modifier.well(shape: Shape): Modifier = background(C.Well, shape)

/** A hairline between rows of one card. */
@Composable
fun HairLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(C.Line))
}

/** The same line, standing up between two cells. */
@Composable
fun StandingLine(modifier: Modifier = Modifier) {
    Box(modifier.width(1.dp).fillMaxHeight().background(C.Line))
}

/** Title of a card, with an optional quiet note on the right. */
@Composable
fun CardTitle(text: String, note: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = T.bold(15), modifier = Modifier.weight(1f), maxLines = 1)
        if (note != null) Text(note, style = T.body(12, C.Muted), maxLines = 1)
    }
}

private class Section(val name: String, val icon: String, val color: Color, val text: Color)

@Composable
private fun sections() = listOf(
    Section("Steps", Ic.SHOE, C.Gold, C.GoldText),
    Section("Water", Ic.DROP, C.Blue, C.BlueDark),
    Section("Diet", Ic.CUTLERY, C.Orange, C.OrangeText)
)

/**
 * One glass bar under the rings with today's three numbers. Tap a number to go to its page;
 * hold water or diet for its edits.
 */
@Composable
fun NumberBar(
    state: AppState,
    current: Int,
    stepsOn: Boolean,
    onHold: (Int, Rect) -> Unit,
    onPick: (Int) -> Unit
) {
    val view = LocalView.current
    val values = listOf(
        (if (stepsOn) fmt(state.steps) else "–") to "steps",
        fmt(state.waterTotal) to "ml",
        "${state.proteinTotal}" to "g"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .glass(CardShape)
            .height(IntrinsicSize.Min)
    ) {
        sections().forEachIndexed { i, s ->
            if (i > 0) StandingLine(Modifier.padding(vertical = 12.dp))
            var bounds by remember { mutableStateOf(Rect.Zero) }
            val number by animateColorAsState(if (i == current) s.text else C.Ink, tween(250), label = "number")
            Row(
                Modifier
                    // Steps can reach five digits, so its cell is wider.
                    .weight(if (i == 0) 1.3f else if (i == 1) 1f else 0.75f)
                    .heightIn(min = 48.dp)
                    .onGloballyPositioned { bounds = it.boundsInRoot() }
                    .clip(CardShape)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        selected = i == current
                        contentDescription = "${s.name}: ${values[i].first} ${values[i].second}"
                        onClick(label = "Open ${s.name}") { onPick(i); true }
                        if (i > 0) onLongClick(label = "Edit ${s.name}") { onHold(i, bounds); true }
                    }
                    .pointerInput(i) {
                        detectTapGestures(
                            onTap = { Haptics.tap(view); onPick(i) },
                            onLongPress = {
                                if (i > 0) {
                                    Haptics.long(view)
                                    onHold(i, bounds)
                                }
                            }
                        )
                    }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
            ) {
                FillIcon(s.icon, s.color, 17.dp)
                Text(values[i].first, style = T.display(18, number), maxLines = 1, softWrap = false)
                Text(values[i].second, style = T.bold(12, C.Muted), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** The floating bottom bar: one piece of glass, each section only a shade apart. */
@Composable
fun BottomBar(current: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val view = LocalView.current
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier
            .fillMaxWidth()
            .shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
            .background(Brush.verticalGradient(listOf(C.DockTop, C.DockBottom)), shape)
            .border(1.dp, Brush.verticalGradient(listOf(C.DockEdge, C.DockEdge.copy(alpha = C.DockEdge.alpha * 0.3f))), shape)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        sections().forEachIndexed { i, s ->
            val on = i == current
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val fill by animateColorAsState(
                if (on) s.color.copy(alpha = 0.12f) else if (pressed) C.WellDeep else C.Well, tween(220), label = "tabFill"
            )
            val icon by animateColorAsState(if (on) s.color else C.TabIdle, tween(220), label = "tabIcon")
            val text by animateColorAsState(if (on) s.text else C.TabIdle, tween(220), label = "tabText")
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(19.dp))
                    .background(fill)
                    .semantics { selected = on }
                    .clickable(interactionSource = interaction, indication = null, role = Role.Tab) {
                        Haptics.tap(view)
                        onPick(i)
                    }
                    .heightIn(min = 54.dp)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
            ) {
                FillIcon(s.icon, icon, 22.dp)
                Text(s.name, style = T.bold(12, text), maxLines = 1)
            }
        }
    }
}
