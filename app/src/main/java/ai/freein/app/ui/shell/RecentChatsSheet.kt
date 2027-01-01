package ai.freein.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Frame "3b - Recent chats": a sheet over Home with a grabber, the title "Recent" and one row per
 * past conversation. The frame dims the page behind it; a tap anywhere outside closes it.
 */
@Composable
fun RecentChatsSheet(
    titles: List<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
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
            if (titles.isEmpty()) {
                Text(
                    "No chats yet.",
                    color = D.ink3,
                    fontSize = D.tBody,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                )
            }
            titles.forEach { t ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(53.dp)
                        .clickable { onPick(t) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t, color = D.ink, fontSize = D.tBody, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(D.gapS))
                    Text("›", color = D.ink3, fontSize = 16.sp)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(D.divider))
            }
        }
    }
}
