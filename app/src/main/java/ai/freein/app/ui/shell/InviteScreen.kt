package ai.freein.app.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Manrope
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
fun InviteScreen(baseUrl: String, onAccepted: (code: String, token: String, name: String) -> Unit) {
    // The code someone is halfway through typing survives a rotation.
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // The keyboard covers the bottom of this screen. Rather than let it cut Continue in half, the
    // screen gives the keyboard its space and keeps the button pinned above it: the part above the
    // button scrolls, and the mark and the gap at the top shrink so the boxes stay in view while
    // somebody types.
    val keyboardUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // The mascot answers the code as it is typed: the eyes slide with its length, they go happy at
    // six, they look around while the code is being checked, and a rejected code shakes the boxes
    // and startles it.
    val haptics = LocalHapticFeedback.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    LaunchedEffect(code.length) {
        if (code.length == 6) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val look = rememberInfiniteTransition(label = "look")
    val lookX by look.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "lookX",
    )
    val shake = remember { Animatable(0f) }
    LaunchedEffect(error) {
        if (error != null) {
            repeat(3) {
                shake.animateTo(7f, tween(45))
                shake.animateTo(-7f, tween(45))
            }
            shake.animateTo(0f, tween(60))
        }
    }
    val mood = when {
        error != null -> Mood.Surprised
        code.length == 6 && !busy -> Mood.Happy
        else -> Mood.Idle
    }
    val topGap by animateDpAsState(if (keyboardUp) 16.dp else 96.dp, label = "invite-top")
    val markBlock by animateDpAsState(if (keyboardUp) 96.dp else 150.dp, label = "invite-mark")
    val markDisc by animateDpAsState(if (keyboardUp) 56.dp else 86.dp, label = "invite-disc")

    fun submit() {
        if (busy || code.length != 6) return
        busy = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { claim(baseUrl, code) }
            busy = false
            when (result) {
                is Claim.Ok -> onAccepted(code, result.token, result.name)
                is Claim.Rejected -> error = result.message
                is Claim.Unreachable -> error = result.message
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(D.bg)
            .statusBarsPadding()
            .imePadding()
            // Without this the Continue button sits under the gesture bar: the IME inset is zero
            // whenever the keyboard is down, and down is exactly when the button is the only way on.
            .navigationBarsPadding()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(topGap))
            MascotMark(block = markBlock, disc = markDisc, mood = mood)
            Spacer(Modifier.height(D.gapL))
            Text("Enter your invite", color = D.ink, fontSize = D.tH2, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(D.gapXs))
            Text("Six characters, from whoever invited you.", color = D.ink3, fontSize = D.tLabel)
            Spacer(Modifier.height(D.gapL))

            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.offset(x = shake.value.dp),
                ) {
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
                BasicTextField(
                    value = code,
                    onValueChange = { raw ->
                        // Codes are upper-case letters and digits. A phone set to Thai opens a Thai
                        // keyboard, so what arrives here is not trusted to be ASCII: anything else is
                        // dropped as it is typed or pasted, and the paste still works because it goes
                        // through the same filter.
                        code = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
                        error = null
                    },
                    textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp, fontFamily = Manrope),
                    cursorBrush = SolidColor(Color.Transparent),
                    // The field carries a Done action that submits the code itself, and the button
                    // stays above the keyboard, so a person typing a code can reach it either way.
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (code.length == 6 && !busy) submit() }),
                    modifier = Modifier.fillMaxWidth().height(D.inviteCellH).testTag("invite-code"),
                )
            }

            // One tap takes a code out of the clipboard: a code arrives in a message, so copying and
            // pasting it by hand through a field that hides what it holds is the slow way round.
            Spacer(Modifier.height(D.gapS))
            Box(
                Modifier
                    .height(44.dp)
                    // The same object as the composer and the floating controls: a filled surface
                    // with no border, rather than a stroked chip.
                    .clip(RoundedCornerShape(D.rButton))
                    .background(D.surface)
                    .clickable {
                        val pasted = clipboard.getText()?.text.orEmpty()
                            .uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
                        if (pasted.isNotEmpty()) {
                            code = pasted
                            error = null
                        }
                    }
                    .padding(horizontal = 16.dp)
                    .testTag("invite-paste"),
                contentAlignment = Alignment.Center,
            ) {
                Text("Paste code", color = D.ink2, fontSize = D.tLabel)
            }

            Spacer(Modifier.height(D.gapM))
        }

        // The refusal sits above the button, outside the scrolling part: inside it, the sentence ran
        // under the button and off the bottom of the screen whenever the keyboard was up, so the one
        // thing a person needs to read was the one thing they could not see.
        error?.let {
            Text(
                it,
                color = D.ink,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, D.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("invite-error"),
            )
            Spacer(Modifier.height(D.gapM))
        }

        val enabled = code.length == 6 && !busy
        val submitInteraction = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxWidth()
                .height(D.buttonH)
                .pressFeedback(submitInteraction)
                .clip(RoundedCornerShape(D.rButton))
                .background(if (enabled) D.ink else D.surface)
                .clickable(interactionSource = submitInteraction, indication = null, enabled = enabled) { submit() }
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
        Spacer(Modifier.height(D.gapM))
    }
}
