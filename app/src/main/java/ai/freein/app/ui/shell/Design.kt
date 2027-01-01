package ai.freein.app.ui.shell

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Numbers measured from the Figma file "freein bot - Android" (frames 390x844).
 * Nothing here is a guess: each value is the rendered pixel value read off the frame.
 * The design has no accent colour, so a state is a filled or an empty mark, never a hue.
 */
object D {
    // surfaces
    val bg = Color(0xFF0B0B0B)        // page
    val surface = Color(0xFF141414)   // cards, composer, code block, settings rows, disabled button, user bubble
    val border = Color(0xFF262626)    // chip and outline-button stroke, sign-out stroke
    val divider = Color(0xFF1D1D1D)   // rules inside the settings card
    val ring = Color(0xFF232323)      // the mascot's orbit rings
    val scrim = Color(0x99000000)     // behind the recent chats sheet
    // The mascot's face, one colour per state. These are the only coloured things in the app: the
    // chrome stays hue-free, so a state is still a word and a filled or empty mark everywhere else.
    // All four are low-saturation and read as one face in four moods, not four mascots.
    val faceIdle = Color(0xFFFFFFFF)     // white, as the frames draw it
    val faceHappy = Color(0xFFFFF4E0)    // warm cream
    val faceSurprised = Color(0xFFFFE6B8) // pale amber
    val faceDozing = Color(0xFFD8D8D2)   // cool grey

    // type
    val ink = Color(0xFFF5F5F2)       // primary
    val ink2 = Color(0xFFA1A19F)      // secondary
    val ink3 = Color(0xFF80807F)      // tertiary
    val caption = Color(0xFF666662)   // legal line under the invite button
    val sponsored = Color(0xFF585855) // sponsored line under an answer
    val disabledLabel = Color(0xFF7A7A76)
    val signOutLabel = Color(0xFF9D9D9B)
    val placeholder = Color(0xFF9C9C96) // the composer's "Ask anything...", readable at 3:1 or better

    // spacing (design px == dp at 390x844, 1:1)
    val gutter = 20.dp        // left and right page padding
    val gapXs = 6.dp
    val gapS = 10.dp
    val gapM = 16.dp
    val gapL = 24.dp
    val gapXl = 40.dp

    // shape
    val rChip = 20.dp      // frame chips read ~20 on a 51px chip
    val rField = 26.dp     // the composer is nearly a pill in the frames
    val rCard = 16.dp
    val rButton = 28.dp    // Continue and Sign out are pills at 56-58 tall
    val rPill = 999.dp

    // type scale (sp; weight in the component)
    val tWordmark = 20.sp
    val tTitle = 32.sp        // "Hi, Ash"
    val tH2 = 28.sp          // "Enter your invite", "Settings"
    val tBody = 15.sp        // body and composer
    val tLabel = 13.sp       // chips, buttons
    val tSub = 16.sp         // Home's "What can I help with?"
    val tCaption = 11.sp     // legal, sponsored, timestamps

    // components
    val buttonH = 56.dp
    val chipH = 50.dp
    val composerH = 56.dp
    val sendSize = 34.dp
    val rowH = 56.dp
    val avatar = 32.dp
    val mascot = 240.dp       // the ringed block, frame 3
    val mascotDisc = 91.dp    // the white disc inside it
    val inviteCellH = 68.dp   // frame 2's six boxes
    val inviteCellW = 46.dp
    val inviteCellR = 14.dp
}
