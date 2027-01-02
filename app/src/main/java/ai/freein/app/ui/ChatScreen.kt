package ai.freein.app.ui

import ai.freein.app.AppSettings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import ai.freein.app.ui.shell.D
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import ai.freein.app.ui.PlexMono
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Manrope
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.StartOffset
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: ChatViewModel,
    dark: Boolean = true,
    onToggleTheme: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val state by vm.state.collectAsState()
    // An error in the conversation is felt as well as read: one short buzz, the platform's own
    // "something went wrong" feel, and only when a new error appears.
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val lastError = state.messages.lastOrNull()?.takeIf { it.error }
    LaunchedEffect(lastError?.id) {
        if (lastError != null) {
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        }
    }
    // The bot says hello on an account with nothing in it. It is drawn here rather than stored as a
    // message: a hello that lived in the thread would make an empty account look like a conversation
    // that had started, would be written to the store and would show up in Recent as a thread of its
    // own. Drawn, it appears on an empty thread and is gone the moment there is something real.
    val signedIn = state.settings.sessionToken.isNotBlank() ||
        state.settings.apiKey.isNotBlank() || state.settings.invite.isNotBlank()
    // What someone typed survives a rotation: it is the only copy of their words.
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    // Which messages have already played their entrance. It lives up here, not inside the bubble,
    // because a bubble is disposed the moment it scrolls out: remembered inside it, a message would
    // replay its entrance every time it came back into view. Only ids that arrived while this screen
    // was open ever enter the set, so history drawn on open never animates.
    val arrivedIds = remember { mutableSetOf<String>() }
    // The keyboard is the platform's inset, not a guess at its height: adjustResize shrinks the
    // window and the composer is padded by the IME inset, so the pill sits on the keyboard and the
    // thread gets the space that is left. What is left is that the last message has to stay in
    // view, so opening the keyboard scrolls to the bottom of the thread.
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(imeOpen) {
        if (imeOpen) {
            val last = listState.layoutInfo.totalItemsCount - 1
            if (last >= 0) listState.animateScrollToItem(last)
        }
    }
    // The message that was at the top of the screen when older messages were asked for. Loading a
    // page above it must not move the conversation out from under the person reading it, so once
    // the page is in, the list is put back on that message.
    // The list of threads, opened from the header: it jumps the conversation to one thread rather
    // than opening a second screen.
    var recentOpen by remember { mutableStateOf(false) }

    // An older page needs no scroll correction: the list is laid out from the bottom, so the items
    // already on screen keep their positions when older ones are added above them. The scroll that
    // used to put the person back is what moved them, once the list grew upward.
    // Keyed on the last message, not on the count: fetching older messages at the top must not
    // throw the person back to the bottom of a conversation they were reading upwards.
    LaunchedEffect(state.messages.lastOrNull()?.id, state.activity.size, state.messages.lastOrNull()?.text) {
        // The list grows upward from the composer, so the newest thing is item 0.
        val total = state.messages.size + state.activity.size + if (state.olderAvailable) 1 else 0
        if (total > 0) listState.animateScrollToItem(0)
    }

    Box(modifier = Modifier.fillMaxSize().background(Freein.colors.bg)) {
        // Which thread the conversation is narrowed to. A filter, so it says so and offers the way
        // back, rather than looking like a different place.
        val filter = state.filter
        if (filter != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 64.dp)
                    .testTag("filter-row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    filter.title.ifBlank { "This thread" },
                    color = D.ink,
                    fontSize = D.tLabel,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "All chats",
                    color = D.ink2,
                    fontSize = D.tLabel,
                    modifier = Modifier
                        .clickable { vm.filterThread(null) }
                        .padding(start = 12.dp)
                        .testTag("filter-all"),
                )
            }
        }
        Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Row(
                // The window is edge to edge, so the bar has to move itself down or it is drawn
                // under the clock: statusBarsPadding first, then the bar's own 56 dp.
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ai.freein.app.ui.shell.FloatButton(onClick = { recentOpen = true }, tag = "chatRecent") {
                    ai.freein.app.ui.shell.ChevronLeft(D.ink, size = 18.dp, stroke = 1.8.dp)
                }
                Spacer(Modifier.weight(1f))
                // The character, floating between the two controls: bigger than the buttons on
                // either side so the eye lands on the face rather than on the chrome.
                ai.freein.app.ui.shell.MascotMark(
                    block = 56.dp,
                    disc = 54.dp,
                    rings = false,
                    modifier = Modifier.testTag("chat-mascot"),
                )
                Spacer(Modifier.weight(1f))
                // No plus: the assistant names and groups threads itself, so a manual new-thread
                // button has nothing to do. The space it took is kept so the mascot stays centred
                // between the back control and the edge, and starting a thread still lives on the
                // Recent sheet, which is where the list of them already is.
                Spacer(Modifier.size(D.float))
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // The box is as tall as what is in it, up to a limit, and then it scrolls
                    // inside itself. A fixed 56dp box cut a long message off at one line, so a
                    // person could not read what they were about to send.
                    .heightIn(min = D.composerH, max = 132.dp)
                    .clip(RoundedCornerShape(D.rField))
                    .background(D.surface)
                    .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                // Centre, not bottom. The pill has a 56dp floor while its content is 34dp, and
                // bottom-aligning both the row and the placeholder left the "Ask anything..." line
                // sitting about 7dp under the middle of the pill - the text sank as the box grew.
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(max = 116.dp)
                        .verticalScroll(rememberScrollState()),
                    // The placeholder is centred in the same box the field draws in, so it cannot
                    // sit on a different baseline from the text that replaces it.
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (input.isEmpty()) {
                        Text("Ask anything...", color = D.placeholder, fontSize = D.tBody)
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        textStyle = TextStyle(color = D.ink, fontSize = D.tBody, fontFamily = Manrope),
                        cursorBrush = SolidColor(D.ink),
                        modifier = Modifier.fillMaxWidth().testTag("input"),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(D.sendSize)
                        .clip(CircleShape)
                        .background(D.ink)
                        .clickable {
                            if (state.running) {
                                vm.stop()
                            } else {
                                val text = input
                                if (text.isNotBlank()) {
                                    input = ""
                                    vm.send(text)
                                }
                            }
                        }
                        .testTag(if (state.running) "stop" else "send"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.running) {
                        // A square, not an ellipsis: the same control stops the turn it started.
                        Box(Modifier.size(11.dp).clip(RoundedCornerShape(2.dp)).background(D.bg))
                    } else {
                        ai.freein.app.ui.shell.ArrowUp(D.bg)
                    }
                }
            }
            if (state.messages.isEmpty()) {
                Text(
                    "Free, because sponsors pay for it.",
                    fontSize = 12.sp,
                    color = Freein.colors.ink2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                )
            }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.modelsError != null && state.messages.isEmpty()) {
                Text(
                    text = "Could not load models: ${state.modelsError}",
                    color = Freein.colors.ink2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (state.messages.isEmpty()) {
                // The greeting is a message, so it sits where a message sits: at the bottom, on the
                // composer, with the page empty above it. It used to be pushed to the top by a
                // spacer underneath it, which read as a header rather than as the first thing the
                // bot says. The spacer goes first now, so the greeting holds the bottom and the
                // space it does not use is above it.
                Spacer(Modifier.weight(1f))
                if (signedIn) {
                    // The one thing an empty thread does say: the bot, in its own voice.
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Row(horizontalArrangement = Arrangement.Start) {
                            Text(
                                ai.freein.app.ui.WELCOME_TEXT,
                                color = Freein.colors.ink,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                fontFamily = Manrope,
                                modifier = Modifier
                                    .widthIn(max = 320.dp)
                                    .background(Freein.colors.bg2, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("welcome"),
                            )
                        }
                    }
                }
            } else {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.BottomCenter,
            ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("chat"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                // The conversation is anchored at the bottom: the list is laid out from the bottom
                // up, so one message sits just above the composer instead of hanging under the
                // header with the screen empty beneath it, and a long thread scrolls the normal
                // way. A lazy list fills the height it is given, so the anchor has to come from the
                // layout direction rather than from an arrangement: hence reverseLayout, and the
                // items below are fed newest-first.
                reverseLayout = true,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                // The house line marks a completed answer, not "the last thing on screen": an
                // error, a stopped turn, a tool failure and a half-streamed answer are not answers,
                // and a sponsor line under a failure reads as if the ad caused it.
                // One conversation. Unfiltered, that is every thread's messages in the order they
                // were said; a thread is a filter over the same list, not a different room.
                // An assistant bubble with no text yet is the turn in flight: its answer arrives
                // as one block, so the bubble is not drawn until there is something in it. The
                // typing indicator is what says the model is working.
                val shown: List<Pair<UiMessage, String>> = (if (state.filter == null) {
                    state.merged.map { it.message to it.threadId }
                } else {
                    state.messages.map { it to "" }
                }).filterNot { it.first.role == "assistant" && it.first.text.isBlank() }
                val shownMessages = shown.map { it.first }
                val lastAnswerIndex = shownMessages.indexOfLast { it.role == "assistant" }
                val turnFinished = !state.running && !state.waiting && !state.turnFailed
                // A sponsor line is one per finished turn at most, and none at all in a short
                // conversation: two questions is the floor. Before this it was drawn under every
                // assistant bubble, so a turn that said "let me look" before answering carried two
                // of them, which reads as more advertising than conversation.
                // Counted up to and including this answer's own turn, not over the whole
                // conversation: otherwise asking a second question puts a sponsor line under the
                // first answer as well, which is more advertising than the person has earned and
                // not what the floor was for.
                fun adsAllowedAt(index: Int): Boolean =
                    sponsorLineAllowed(shownMessages.take(index + 1).count { it.role == "user" })
                // The working state: a blank assistant bubble is filtered out of the list, so the
                // typing pill is drawn on its own while a turn runs. It disappears the moment the
                // answer lands, because the bubble it belonged to stops being blank.
                // The dots mean "the answer is being written", not "a turn is running". While a
                // tool call is out, the activity list is what says what is happening; dots there
                // read as the model talking when it is not. So they are drawn only for a blank
                // answer in a turn that has not called a tool yet.
                val blankAnswer = state.messages.lastOrNull()
                    ?.takeIf { it.role == "assistant" && it.text.isBlank() }
                val turnHasActivity = blankAnswer != null &&
                    state.activity.any { it.turnId == blankAnswer.turnId }
                if (state.running && blankAnswer != null && !turnHasActivity) {
                    item(key = "typing") {
                        Row(horizontalArrangement = Arrangement.Start) { TypingDots() }
                    }
                }
                if (state.waiting) {
                    item {
                        Text(
                            ChatViewModel.NO_ANSWER,
                            fontSize = 13.sp,
                            color = Freein.colors.ink2,
                            modifier = Modifier.fillMaxWidth().testTag("waiting-line"),
                        )
                    }
                }
                // Newest first, because the list grows upward from the composer. The index the
                // rest of this block reasons about is still the conversation's own order.
                itemsIndexed(shown.asReversed(), key = { _, row -> row.first.id }) { rowIndex, row ->
                    val index = shown.size - 1 - rowIndex
                    val message = row.first
                    // Every message arrives the same way, his own included: a short rise, a fade
                    // and a hair of scale, once, on the frame it first exists. It is a graphics
                    // layer, so the space is taken immediately and nothing else on the page moves.
                    val enter = arrival(message.id, message.arrived, arrivedIds)
                    // Is this the last bubble of its turn? The door hangs there and nowhere else.
                    val isTurnTail = shownMessages.drop(index + 1)
                        .none { it.turnId == message.turnId && it.role == "assistant" }
                    val finishedAnswer = message.role == "assistant" &&
                        !message.error &&
                        !message.stopped &&
                        message.text.isNotBlank() &&
                        isTurnTail &&
                        adsAllowedAt(index) &&
                        (index != lastAnswerIndex || turnFinished)
                    Box(
                        modifier = Modifier.fillMaxWidth().graphicsLayer {
                            alpha = enter.value
                            val sc = 0.965f + 0.035f * enter.value
                            scaleX = sc
                            scaleY = sc
                            translationY = (1f - enter.value) * 6.dp.toPx()
                        },
                    ) {
                    MessageBubble(
                        message,
                        // The calls this answer came from, shown only if someone opens them.
                        // One door per turn, on the answer that turn ended with: a turn can leave
                        // more than one assistant bubble behind (a "let me look" before the tool
                        // calls), and a door on each of them is the same list twice.
                        activity = if (message.turnId.isBlank() || !isTurnTail) emptyList()
                        else state.activity.filter { it.turnId == message.turnId },
                        sponsored = finishedAnswer,
                        // Only the answer that is still arriving is drawn as it grows; everything
                        // above it is finished text and formats normally.
                        streaming = state.running && index == lastAnswerIndex &&
                            message.id == state.messages.lastOrNull { it.role == "assistant" }?.id,
                        live = state.running && index == lastAnswerIndex &&
                            message.id == state.messages.lastOrNull { it.role == "assistant" }?.id,
                        onOpenSettings = onOpenSettings,
                        arrived = message.arrived,
                    )
                    }
                }
                // More of this conversation is on the server than has been fetched. The way to it is
                // a line at the top rather than loading as you scroll: fetching should be something
                // the person asks for, not something that happens to them while they read.
                if (state.olderAvailable) {
                    item(key = "older") {
                        Box(
                            Modifier.fillMaxWidth().height(44.dp).testTag("load-older")
                                .clickable { vm.loadOlder() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Earlier messages", color = D.ink3, fontSize = D.tLabel)
                        }
                    }
                }
                // Agent activity is not part of the conversation. It hangs off the answer that
                // turn produced, behind one small line under it, and only that turn's own calls
                // are behind its door.
            }
            }
            }
        }
    }
    }

    // Recent, opened from the header: it jumps the conversation to a thread instead of opening a
    // different screen, and starting a new one is the plus's job, not the sheet's.
    if (recentOpen) {
        ai.freein.app.ui.shell.RecentChatsSheet(
            threads = state.recent,
            onPick = { id ->
                recentOpen = false
                vm.filterThread(id)
            },
            onStart = {
                recentOpen = false
                vm.newChat()
            },
            onDismiss = { recentOpen = false },
            onOpenSettings = onOpenSettings,
        )
    }

    state.approval?.let { approval ->
        ApprovalDialog(approval = approval, onAnswer = { vm.answerApproval(it) })
    }

}


/**
 * The dot grid the artboard puts behind the empty state: one row and column of dots every
 * 18dp, in the line colour, so it reads as texture rather than pattern.
 */
@Composable
private fun DotGrid(modifier: Modifier = Modifier) {
    val dot = Freein.colors.line
    Canvas(modifier = modifier) {
        val step = 18.dp.toPx()
        val radius = 1.1f.dp.toPx()
        var y = step
        while (y < size.height) {
            var x = step
            while (x < size.width) {
                drawCircle(color = dot, radius = radius, center = Offset(x, y))
                x += step
            }
            y += step
        }
    }
}



/**
 * The entrance for one message: 220 ms of rise, fade and a hair of scale, played once and never
 * again. A message that was already on screen when the page opened has arrived=false and is drawn
 * at full size; an id that has played is recorded in arrivedIds, which lives at the screen level, so
 * scrolling away and back - which throws the bubble away and builds a new one - does not replay it.
 * No overshoot: the ease ends where it ends, so the bubble does not bounce against the layout.
 */
@Composable
private fun arrival(
    id: String,
    arrived: Boolean,
    arrivedIds: MutableSet<String>,
): Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val motion = ai.freein.app.ui.shell.animationsAllowed()
    val play = arrived && motion && id !in arrivedIds
    val enter = remember(id) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(id) {
        if (play) {
            arrivedIds += id
            enter.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }
    return enter
}

@Composable
private fun MessageBubble(
    message: UiMessage,
    activity: List<ActivityItem> = emptyList(),
    sponsored: Boolean = false,
    streaming: Boolean = false,
    live: Boolean = false,
    onOpenSettings: () -> Unit = {},
    arrived: Boolean = false,
) {
    val c = Freein.colors
    if (message.text.startsWith("Add your freein key")) {
        // A bare sentence in a bubble reads like a dead end. This is a door, so it looks
        // like one: the mascot, what is missing, and where to fix it.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenSettings() }
                .border(1.dp, c.line2, RoundedCornerShape(15.dp))
                .padding(horizontal = 15.dp, vertical = 12.dp)
                .testTag("key-prompt"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ai.freein.app.ui.shell.MascotFace(size = 24.dp)
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Add your freein key", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                Text("Open settings to paste it", fontSize = 12.sp, color = c.ink2, modifier = Modifier.padding(top = 3.dp))
            }
            Text("→", fontSize = 18.sp, color = c.ink)
        }
        return
    }
    val isUser = message.role == "user"
    val shape = RoundedCornerShape(20.dp)
    val background = if (isUser) c.ink else c.bg2
    val textColor = when {
        isUser -> c.bg
        message.error -> c.ink2
        else -> c.ink
    }
    if (!isUser) {
        // The answer sits on its own surface, one step lighter than the page, so a reply is a thing
        // you can see the edges of next to his message. Errors stay plain: an error is a note from
        // the app, not something the assistant said.
        // The answer arrives in one piece now, so it can arrive rather than appear: a short rise
        // with a slight scale and a fade, on this bubble only. It is drawn in a graphics layer, so
        // the list layout never moves - the bubbles above stay where they are and the composer does
        // not shift. Only an answer that landed while this screen was open animates: history loaded
        // on open, a thread re-render and a recomposition all draw at full size.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
        ) {
            // Nothing is drawn for an answer that has not said anything yet. An empty bubble with
            // three dots in it reads as a stalled screen; the status line below says what is
            // happening, so that is the only thing on the page until the first word arrives.
            val text = message.text
            if (text.isBlank() && !message.error) {
                // The turn is running and has not said anything yet: three dots, in the bubble's
                // own place and at the bubble's own edge, so the first word lands where they were
                // instead of pushing the layout down.
                if (live) TypingDots()
            } else if (message.error) {
                Text(
                    text = text,
                    color = textColor,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontFamily = Manrope,
                )
            } else {
                Column(
                    modifier = Modifier
                        // The bubble is the size of what it says, up to most of the screen - the
                        // same rule his own messages follow, so a two-word answer looks like two
                        // words and a paragraph wraps. Full-bleed bubbles made every answer look
                        // like the same block of text.
                        .widthIn(max = 320.dp)
                        .background(D.bubble, RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("answer"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    markdownBlocks(text, streaming).forEach { block ->
                        MdBlockView(block, color = textColor, body = 15.sp)
                    }
                }
            }
            // The dots above are the only thing the app says while a turn runs: no "thinking",
            // no step line. When the turn ends the door takes the place under the answer.
            if (!live && activity.isNotEmpty()) {
                TurnActivity(activity)
            }
            if (sponsored) {
                Text(
                    "Sponsored · This spot is open to sponsors",
                    color = c.ink2,
                    fontSize = 11.sp,
                    fontFamily = Manrope,
                    modifier = Modifier.padding(top = 10.dp).testTag("sponsored"),
                )
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                // A bubble is the size of what it says, up to most of the screen, instead of
                // every message being the same wide box whether it is "Done." or a paragraph.
                .widthIn(max = 320.dp)
                .background(background, shape)
                .padding(12.dp),
        ) {
            SelectionContainer {
                Text(
                    text = message.text,
                    color = textColor,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontFamily = Manrope,
                )
            }
        }
    }
}

/**
 * Whether a sponsor line may be drawn at all in this conversation. The floor is two questions: a
 * person who has asked one thing and got one answer is not shown an advertisement, and past that
 * the line belongs to a finished turn, once, under its last answer.
 */
internal fun sponsorLineAllowed(userTurns: Int): Boolean = userTurns >= 2

/** One piece of an answer: prose, or a command the frame draws as a terminal card. */
internal sealed interface Segment {
    data class Prose(val text: String) : Segment
    data class Command(val code: String) : Segment
}

/**
 * Splits an answer into prose and commands. A fenced block is a command; so is a line that is only
 * a shell command, because a model writing `curl ...` on its own line means "run this".
 */
internal fun segments(text: String): List<Segment> {
    val out = mutableListOf<Segment>()
    val fence = Regex("```[a-zA-Z]*\\n?([\\s\\S]*?)```")
    var at = 0
    for (m in fence.findAll(text)) {
        val before = text.substring(at, m.range.first).trim()
        if (before.isNotEmpty()) out += Segment.Prose(before)
        out += Segment.Command(m.groupValues[1].trim())
        at = m.range.last + 1
    }
    val rest = text.substring(at).trim()
    if (rest.isEmpty()) return out
    val commandPrefixes = listOf("curl ", "wget ", "npm ", "npx ", "git ", "adb ", "sh ", "$ ")
    val lines = rest.lines()
    val commandLines = lines.filter { line -> commandPrefixes.any { line.trim().startsWith(it) } }
    if (commandLines.isEmpty()) {
        out += Segment.Prose(rest)
        return out
    }
    val prose = lines.filter { it !in commandLines }.joinToString("\n").trim()
    if (prose.isNotEmpty()) out += Segment.Prose(prose)
    commandLines.forEach { out += Segment.Command(it.trim().removePrefix("$ ")) }
    return out
}

/** The frame's terminal card: a label and Copy in the header, the command in monospace below. */
@Composable
private fun CodeCard(code: String) {
    val c = Freein.colors
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // Read here, in the composable: LocalHapticFeedback.current is a composable getter and cannot be
    // called from inside the click lambda the patch put it in.
    val copyHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .background(c.bg2, RoundedCornerShape(14.dp))
            .border(1.dp, c.line, RoundedCornerShape(14.dp))
            .testTag("code-block"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("terminal", fontSize = 11.sp, fontFamily = PlexMono, color = c.ink2)
            Spacer(Modifier.weight(1f))
            Text(
                "Copy",
                fontSize = 12.sp,
                color = c.ink2,
                modifier = Modifier
                    .clickable {
                        // Copying is a thing that happened; say so with the platform's short tick.
                        copyHaptics.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove
                        )
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(code))
                    }
                    .testTag("copy"),
            )
        }
        Text(
            text = code,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontFamily = PlexMono,
            color = c.ink,
            modifier = Modifier.padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        )
    }
}

/**
 * One tool call, as one line.
 *
 * A turn that reads three files used to be three cards of monospace: the screen was the agent's
 * log, not the answer. Now each call is a line - a mark, the heading, the tool's name - and the
 * output is behind a tap for the times someone wants to see what actually ran.
 *
 * The heading is the model's own line when it wrote one, in whatever language it wrote it. The
 * app's own title is the fallback, never an override.
 */
/**
 * The three dots that stand in for a turn which has not said anything yet.
 *
 * One indicator and no words: it should read as someone typing on the other side, not as a status
 * line about the app. Three cases still have to look deliberate rather than broken - a phone whose
 * animations are switched off, an app in the background, and any failure to animate - so all three
 * of them draw the same three dots at rest instead of an empty bubble.
 */
@Composable
internal fun TypingDots() {
    val context = androidx.compose.ui.platform.LocalContext.current
    // A phone with animations switched off gets dots that sit still, and so does an app that is not
    // in front: a pulse nobody is looking at is only a battery cost.
    val scale = remember(context) {
        try {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        } catch (e: Throwable) {
            1f
        }
    }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var inFront by remember(owner) { mutableStateOf(false) }
    DisposableEffect(owner) {
        // Read the state when the observer is installed, not when the composition was built: an
        // effect that only listens for the next event misses the resume that already happened, and
        // that left the dots frozen at rest with the app in the foreground.
        inFront = owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            inFront = owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val animate = scale > 0f && inFront
    Row(
        modifier = Modifier
            .padding(top = 2.dp)
            .widthIn(max = 320.dp)
            .background(D.surface, RoundedCornerShape(20.dp))
            // Snug around the dots rather than the old, roomier box: bigger dots and a tighter gap
            // want the pill to close in on them, or it reads as padding with dots lost inside it.
            .padding(horizontal = 12.dp, vertical = 11.dp)
            .testTag("typing"),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until 3) TypingDot(index = i, animate = animate, scale = scale)
    }
}

@Composable
private fun TypingDot(index: Int, animate: Boolean, scale: Float) {
    // Each dot rises and falls, one after the other, the way a person typing lifts a finger at a
    // time. Not a brightness wave and not all three together: the vertical position is the motion,
    // and it is what Ash asked for after watching the first version.
    val rise = if (animate) {
        val beat = (520 * scale).toInt().coerceIn(120, 4_000)
        val transition = rememberInfiniteTransition(label = "typing")
        val y by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = beat / 2, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
                initialStartOffset = StartOffset(index * (beat / 3)),
            ),
            label = "typing-dot-rise",
        )
        y
    } else {
        0f
    }
    // A gentle lift - about the height of the dot itself - so it reads as waiting rather than as a
    // loading spinner. The others rest at the baseline while one is up.
    val lift = androidx.compose.ui.unit.Dp(-5f * rise)
    Box(
        modifier = Modifier
            .offset(y = lift)
            .size(10.dp)
            .clip(CircleShape)
            .background(D.ink3.copy(alpha = 0.55f + 0.45f * rise)),
    )
}

/**
 * The door to what the agent did for one answer.
 *
 * Closed, it is one short line under the answer - how many steps, and a chevron - because the
 * conversation is the answer, not the agent's log. Open, it is the roomy treatment: each call at
 * reading size with its output under it, which is what a person wants when they are checking what
 * actually ran.
 */
@Composable
private fun TurnActivity(activity: List<ActivityItem>) {
    var open by rememberSaveable(activity.firstOrNull()?.turnId ?: "") { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { open = !open }
                .padding(vertical = 4.dp, horizontal = 2.dp)
                .testTag("turn-activity"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (activity.size == 1) "1 step" else "${activity.size} steps",
                fontSize = 11.sp,
                color = D.ink3,
                fontFamily = PlexMono,
            )
            Spacer(Modifier.width(4.dp))
            ai.freein.app.ui.shell.ChevronRight(D.ink3, size = 10.dp, stroke = 1.4.dp, rotate = if (open) 90f else 0f)
        }
        if (open) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                activity.forEach { item -> ActivityCard(item, live = true) }
            }
        }
    }
}

@Composable
private fun ActivityCard(item: ActivityItem, live: Boolean = false) {
    var open by rememberSaveable(item.id) { mutableStateOf(false) }
    val expanded = open || live
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (live) 16.dp else 12.dp))
            .background(D.surface)
            .clickable { open = !open }
            .padding(horizontal = if (live) 16.dp else 12.dp, vertical = if (live) 14.dp else 10.dp)
            .testTag("activity-${item.tool}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ToolMark(pending = item.pending, ok = item.ok, big = live)
            Text(
                text = item.label.ifBlank { item.title },
                fontSize = if (live) 15.sp else 13.sp,
                color = D.ink,
                fontFamily = Manrope,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(item.tool, fontSize = if (live) 11.sp else 10.sp, color = D.ink3, fontFamily = PlexMono)
            if (!live) {
                Spacer(Modifier.width(6.dp))
                ai.freein.app.ui.shell.ChevronRight(D.ink3, size = 12.dp, stroke = 1.6.dp, rotate = if (open) 90f else 0f)
            }
        }
        if (expanded) {
            SelectionContainer {
                Text(
                    item.detail,
                    fontSize = if (live) 12.sp else 11.sp,
                    lineHeight = if (live) 18.sp else 16.sp,
                    fontFamily = PlexMono,
                    color = D.ink2,
                    modifier = Modifier
                        .padding(top = if (live) 10.dp else 8.dp)
                        .heightIn(max = if (live) 220.dp else 256.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("tool-detail"),
                )
            }
        }
    }
}

/** The state of a call in one small mark: a ring while it runs, a tick when it worked, a cross when it did not. */
@Composable
private fun ToolMark(pending: Boolean, ok: Boolean, big: Boolean = false) {
    val mark = if (big) 14.dp else 11.dp
    if (pending) {
        val pulse = rememberInfiniteTransition(label = "tool")
        val alpha by pulse.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "toolAlpha",
        )
        Box(
            Modifier.size(mark).clip(CircleShape).border(if (big) 2.dp else 1.5.dp, D.ink2.copy(alpha = alpha), CircleShape),
        )
        return
    }
    Text(
        text = if (ok) "\u2713" else "\u2715",
        fontSize = if (big) 14.sp else 11.sp,
        color = if (ok) D.ink else D.ink2,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.testTag(if (ok) "tool-ok" else "tool-failed"),
    )
}

@Composable
private fun ApprovalDialog(approval: ApprovalRequest, onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text(approval.title) },
        text = {
            Column {
                Text(
                    if (approval.diff != null) "This is what will change:" else "This is what will run:",
                    fontSize = 12.sp,
                    color = Freein.colors.ink2,
                )
                SelectionContainer {
                    Text(
                        text = approval.detail,
                        fontFamily = PlexMono,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                            .testTag("diff"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAnswer(true) }, modifier = Modifier.testTag("approve")) { Text("Approve") }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer(false) }, modifier = Modifier.testTag("deny")) { Text("Deny") }
        },
    )
}

@Composable
private fun ModelPicker(models: List<String>, selected: String, onPick: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.testTag("model-picker")) {
            Text(selected, fontSize = 12.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (models.isEmpty()) {
                DropdownMenuItem(text = { Text("no models loaded", fontSize = 12.sp) }, onClick = { expanded = false })
            }
            models.forEach { model ->
                DropdownMenuItem(
                    text = { Text(model, fontSize = 12.sp) },
                    onClick = {
                        expanded = false
                        onPick(model)
                    },
                )
            }
        }
    }
}

