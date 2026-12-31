package ai.freein.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Claim
import ai.freein.app.ui.claim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Frame "2 - Invite code": the mascot, the ask, six boxes and Continue. The code is still checked
 * on freein's server through the same claim call the old screen used; only the surface changed.
 * No Google button: there is no client for it yet, and a button that does nothing is worse than none.
 */
@Composable
fun InviteScreen(baseUrl: String, onAccepted: (String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit() {
        if (busy || code.length != 6) return
        busy = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { claim(baseUrl, code) }
            busy = false
            when (result) {
                is Claim.Ok -> onAccepted(code)
                is Claim.Rejected -> error = result.message
                is Claim.Unreachable -> error = "Could not reach freein. Check your connection and try again."
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(D.bg)
            .imePadding()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(96.dp))
        MascotMark(block = 150.dp, disc = 86.dp)
        Spacer(Modifier.height(D.gapL))
        Text("Enter your invite", color = D.ink, fontSize = D.tH2, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(D.gapXs))
        Text("Six characters, from whoever invited you. The code opens the bot; chat runs on a key this device gets for itself.", color = D.ink3, fontSize = D.tLabel)
        Spacer(Modifier.height(D.gapL))

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until 6) {
                    val filled = i < code.length
                    // One shape for the clip and the stroke. With two, the clip (a larger radius)
                    // cut the stroke's corners away and the cells rendered as bare edges.
                    val cell = RoundedCornerShape(D.inviteCellR)
                    Box(
                        Modifier
                            .size(width = D.inviteCellW, height = D.inviteCellH)
                            .clip(cell)
                            .background(if (filled) D.surface else D.bg)
                            .border(1.dp, if (i == code.length) D.ink else D.border, cell),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (filled) {
                            Text(code[i].toString(), color = D.ink, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            // The real field sits invisibly on top of the boxes: one field, six cells.
            //
            // The keyboard covers Continue on a 780dp-tall screen - the button sits below the cells
            // and the IME takes the bottom half - so the field carries a Done action that submits
            // the code itself, and the column takes the IME inset so the button stays reachable.
            BasicTextField(
                value = code,
                onValueChange = { raw ->
                    code = raw.uppercase().filter { it.isLetterOrDigit() }.take(6)
                    error = null
                },
                textStyle = TextStyle(color = androidx.compose.ui.graphics.Color.Transparent, fontSize = 1.sp),
                cursorBrush = SolidColor(androidx.compose.ui.graphics.Color.Transparent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (code.length == 6 && !busy) submit() }),
                modifier = Modifier.fillMaxWidth().height(D.inviteCellH).testTag("invite-code"),
            )
        }

        error?.let {
            Spacer(Modifier.height(D.gapM))
            Text(
                it,
                color = D.ink,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .border(1.dp, D.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("invite-error"),
            )
        }

        Spacer(Modifier.height(D.gapL))
        val enabled = code.length == 6 && !busy
        Box(
            Modifier
                .fillMaxWidth()
                .height(D.buttonH)
                .clip(RoundedCornerShape(D.rButton))
                .background(if (enabled) D.ink else D.surface)
                .clickable(enabled = enabled) { submit() }
                .testTag("invite-submit"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (busy) "Checking..." else "Continue",
                color = if (enabled) D.bg else D.disabledLabel,
                fontSize = D.tBody,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
