package ai.freein.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.RecentThread

/**
 * Frame "3b - Recent chats": a sheet over Home with a grabber, the title "Recent" and one row per
 * past conversation. The frame dims the page behind it; a tap anywhere outside closes it.
 */
@Composable
fun RecentChatsSheet(
    threads: List<RecentThread>,
    onPick: (String) -> Unit,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
    // Settings is the only other surface in the app, and the sheet is the one place that holds
    // everything that is not the conversation, so its way in lives here rather than in the header.
    onOpenSettings: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(D.scrim).testTag("recent-scrim").clickable { onDismiss() })
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .testTag("recent-sheet")
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(D.surface)
                .heightIn(min = 150.dp)
                // The sheet's own background goes to the bottom edge of the screen, behind the
                // navigation bar; only the rows inside it stop above the bar.
                .navigationBarsPadding()
                .padding(bottom = D.gapL)
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(D.rPill))
                        .background(D.border)
                )
            }
            Text(
                "Recent",
                color = D.ink2,
                fontSize = D.tLabel,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp),
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(D.divider))
            if (threads.isEmpty()) {
                // An empty sheet is a first screen, not a dead end: the mark, one line and the way
                // out of here, which puts the cursor in the composer.
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp).testTag("recent-empty"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MascotMark(block = 96.dp, disc = 52.dp, rings = false)
                    Spacer(Modifier.height(14.dp))
                    Text("No chats yet", color = D.ink, fontSize = D.tBody, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(16.dp))
                    val startInteraction = remember { MutableInteractionSource() }
                    Box(
                        Modifier
                            .height(44.dp)
                            .pressFeedback(startInteraction)
                            .clip(RoundedCornerShape(D.rButton))
                            .background(D.ink)
                            .clickable(interactionSource = startInteraction, indication = null) { onStart() }
                            .padding(horizontal = 20.dp)
                            .testTag("recent-start"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Start a chat", color = D.bg, fontSize = D.tLabel, fontWeight = FontWeight.Medium)
                    }
                }
            }
            threads.forEach { t ->
                // A row is a control too, so it answers the finger the same way the buttons do.
                val rowInteraction = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(53.dp)
                        .pressFeedback(rowInteraction, pressedScale = 0.99f)
                        .clickable(interactionSource = rowInteraction, indication = null) { onPick(t.id) }
                        .testTag("recent-row")
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t.title, color = D.ink, fontSize = D.tBody, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(D.gapS))
                    Text("›", color = D.ink3, fontSize = 16.sp)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(D.divider))
            }
            val settingsInteraction = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(53.dp)
                    .pressFeedback(settingsInteraction, pressedScale = 0.99f)
                    .clickable(interactionSource = settingsInteraction, indication = null) {
                        onDismiss()
                        onOpenSettings()
                    }
                    .testTag("chat-settings")
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Settings", color = D.ink, fontSize = D.tBody, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(D.gapS))
                Text("›", color = D.ink3, fontSize = 16.sp)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(D.divider))
        }
    }
}
