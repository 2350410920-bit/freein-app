package ai.freein.app.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var text by remember { mutableStateOf("") }
    var sheet by remember { mutableStateOf(false) }
    // The keyboard takes the bottom half of the screen. Rather than let the layout be crushed
    // between the greeting and the composer, the page gives the keyboard its room and drops what
    // is decoration: the rings go, the mascot shrinks, the chips step aside. All of it follows the
    // IME inset on one curve, so nothing jumps when the keyboard arrives.
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val keyboardUp = imeBottom > 0
    val imePad by animateDpAsState(
        with(density) { imeBottom.toDp() },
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
                // The initial is the account's, not a decoration: with no name from the server the
                // circle stays empty rather than showing a letter nobody signed in with.
                if (userName.isNotBlank()) {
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
            MascotMark(block = markBlock, disc = markDisc, rings = !keyboardUp)
            Spacer(Modifier.height(if (keyboardUp) D.gapS else D.gapL))
            Text(
                if (userName.isBlank()) "Hi" else "Hi, $userName",
                color = D.ink,
                fontSize = D.tTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(D.gapXs))
            Text("What can I help with?", color = D.ink2, fontSize = D.tSub)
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
                    Chip("Install freein", Modifier.weight(1f)) { text = "How do I install freein?" }
                    Chip("Fix an error", Modifier.weight(1f)) { text = "Fix an error" }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        Composer(
            value = text,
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
            onDismiss = { sheet = false },
        )
    }
    }
}

@Composable
private fun Composer(value: String, onValueChange: (String) -> Unit, onSend: () -> Unit) {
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
                textStyle = TextStyle(color = D.ink, fontSize = D.tBody),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(D.ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier.fillMaxWidth().testTag("input"),
            )
        }
        Box(
            Modifier
                .size(D.sendSize)
                .clip(CircleShape)
                .background(D.ink)
                .testTag("send")
                .clickable { onSend() },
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
