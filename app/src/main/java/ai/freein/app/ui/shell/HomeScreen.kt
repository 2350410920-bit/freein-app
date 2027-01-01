package ai.freein.app.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Manrope
import kotlinx.coroutines.launch
import ai.freein.app.ui.Freein

/**
 * Frame "3 - Home": menu, wordmark, avatar, the idle mascot, the greeting, two starter chips
 * and the composer pinned to the bottom.
 */
@Composable
fun HomeScreen(
    userName: String,
    onSend: (String) -> Boolean,
    onOpenSettings: () -> Unit,
    recentTitles: List<String> = emptyList(),
) {
    // The composer's text survives a rotation: it is the only copy of what was typed.
    var text by rememberSaveable { mutableStateOf("") }
    var sheet by remember { mutableStateOf(false) }
    // "Start a chat" closes the sheet and puts the cursor where the typing goes, so the button does
    // what it says instead of leaving the person to find the field themselves.
    val composerFocus = remember { FocusRequester() }
    var focusComposer by remember { mutableStateOf(false) }
    // Tapping the mascot is the one playful thing Home does: it squishes, looks happy, taps back and
    // says something new. After half a minute with no input it dozes off and wakes on the next touch.
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val squish = remember { Animatable(1f) }
    var pat by remember { mutableStateOf(false) }
    var pats by remember { mutableStateOf(0) }
    var dozing by remember { mutableStateOf(false) }
    LaunchedEffect(pat) {
        if (pat) {
            kotlinx.coroutines.delay(1_600)
            pat = false
        }
    }
    LaunchedEffect(text, pat) {
        dozing = false
        kotlinx.coroutines.delay(30_000)
        dozing = true
    }
    val lines = listOf("Hey, that tickles.", "Happy to see you.", "Got code? Bring it on.")
    // The keyboard takes the bottom half of the screen. Rather than let the layout be crushed
    // between the greeting and the composer, the page gives the keyboard its room and drops what
    // is decoration: the rings go, the mascot shrinks, the chips step aside. All of it follows the
    // IME inset on one curve, so nothing jumps when the keyboard arrives.
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    // With the keyboard down the IME inset is zero, and zero is not "clear of the system": the
    // composer would sit under the gesture bar. Take whichever is taller - the keyboard already
    // covers the navigation bar when it is up, so this never double-counts.
    val navBottom = WindowInsets.navigationBars.getBottom(density)
    val keyboardUp = imeBottom > 0
    val imePad by animateDpAsState(
        with(density) { maxOf(imeBottom, navBottom).toDp() },
        animationSpec = tween(220),
        label = "ime",
    )
    val markBlock by animateDpAsState(
        if (keyboardUp) 120.dp else D.mascot,
        animationSpec = tween(220),
        label = "mark",
    )
    val markDisc by animateDpAsState(
        if (keyboardUp) 64.dp else D.mascotDisc,
        animationSpec = tween(220),
        label = "disc",
    )
    Box(Modifier.fillMaxSize().background(D.bg)) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(bottom = imePad)
            .padding(horizontal = D.gutter)
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The menu button opens the recent chats sheet itself, and the avatar opens Settings.
            // The panel that used to drop down from the button pushed the whole page down by its
            // own height and then asked for a second tap to reach anything.
            IconCircle(onClick = { sheet = true }, tag = "home-menu") {
                MenuGlyph(D.ink)
            }
            Spacer(Modifier.weight(1f))
            Wordmark()
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(D.avatar)
                    .clip(CircleShape)
                    .background(D.surface)
                    .border(1.dp, D.border, CircleShape)
                    .testTag("home-avatar")
                    .clickable { onOpenSettings() },
                contentAlignment = Alignment.Center,
            ) {
                // The initial is the account's, not a decoration. With no name the circle shows the
                // mascot's face instead of an empty ring: a stroked circle with nothing in it reads
                // as a control that failed to load.
                if (userName.isBlank()) {
                    MascotFace(
                        size = 20.dp,
                        mood = Mood.Idle,
                        modifier = Modifier.testTag("home-avatar-face"),
                    )
                } else {
                    Text(
                        userName.take(1).uppercase(),
                        color = D.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MascotMark(
                block = markBlock,
                disc = markDisc,
                rings = !keyboardUp,
                mood = when {
                    pat -> Mood.Happy
                    dozing -> Mood.Dozing
                    else -> Mood.Idle
                },
                scale = squish.value,
                modifier = Modifier.testTag("mascot").clickable {
                    pats += 1
                    pat = true
                    dozing = false
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        squish.animateTo(0.9f, tween(90))
                        squish.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow))
                    }
                },
            )
            Spacer(Modifier.height(if (keyboardUp) D.gapS else D.gapL))
            val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
            val hello = when {
                hour < 12 -> "Good morning"
                hour < 18 -> "Good afternoon"
                else -> "Good evening"
            }
            Text(
                if (userName.isBlank()) hello else "$hello, $userName",
                color = D.ink,
                fontSize = D.tTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(D.gapXs))
            AnimatedVisibility(visible = pat) {
                Text(
                    lines[(pats - 1).coerceAtLeast(0) % lines.size],
                    color = D.ink2,
                    fontSize = D.tSub,
                    modifier = Modifier.testTag("mascot-line"),
                )
            }
            if (!pat) Text("What can I help with?", color = D.ink2, fontSize = D.tSub)
        }
        Spacer(Modifier.weight(1f))
        // The frame puts the pair just above the composer, full width, not under the subtitle.
        // They are starters for an empty screen; once somebody is typing they are in the way.
        AnimatedVisibility(
            visible = !keyboardUp,
            enter = fadeIn(tween(180)) + expandVertically(tween(180)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
        ) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(D.gapS)) {
                    // A starter is a message, not a suggestion: one tap sends it and opens the chat.
                    // Filling the composer left the person to send it themselves, which is the tap
                    // the chip was supposed to save.
                    Chip("Install freein", Modifier.weight(1f)) { onSend("How do I install freein?") }
                    Chip("Fix an error", Modifier.weight(1f)) { onSend("Fix an error") }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        Composer(
            value = text,
            focusRequester = composerFocus,
            requestFocus = focusComposer,
            onFocused = { focusComposer = false },
            onValueChange = { text = it },
            onSend = {
                val t = text.trim()
                // Clear the field only when the message was actually taken. A send the view model
                // refused (a turn is already running) used to erase what the person typed and say
                // nothing at all.
                if (t.isNotEmpty() && onSend(t)) text = ""
            },
        )
        Spacer(Modifier.height(D.gapM))
    }
    if (sheet) {
        RecentChatsSheet(
            titles = recentTitles,
            onPick = { t -> sheet = false; onSend(t) },
            onStart = { sheet = false; focusComposer = true },
            onDismiss = { sheet = false },
        )
    }
    }
}

@Composable
private fun Composer(
    value: String,
    focusRequester: FocusRequester,
    requestFocus: Boolean,
    onFocused: () -> Unit,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focusRequester.requestFocus()
            onFocused()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(D.composerH)
            .clip(RoundedCornerShape(D.rField))
            .background(D.surface)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text("Ask anything...", color = D.placeholder, fontSize = D.tBody)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(color = D.ink, fontSize = D.tBody, fontFamily = Manrope),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(D.ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    // A short tick, not a buzz: the platform's own "this happened" feel.
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSend()
                }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).testTag("input"),
            )
        }
        Box(
            Modifier
                .size(D.sendSize)
                .clip(CircleShape)
                .background(D.ink)
                .testTag("send")
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSend()
                },
            contentAlignment = Alignment.Center,
        ) {
            ArrowUp(D.bg)
        }
    }
}

@Composable
private fun Chip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(D.chipH)
            .clip(RoundedCornerShape(D.rChip))
            .border(1.dp, D.border, RoundedCornerShape(D.rChip))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = D.ink2, fontSize = D.tLabel)
    }
}
