package ai.freein.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The mascot as the frames draw it: a white disc with two eyes, inside a ringed block with two
 * orbit dots. Measured off frame 3: block 243px across, disc 91px, eyes 12x20 with a 14px gap;
 * the invite frame draws the same mark smaller, at 150px with an 86px disc.
 */
@Composable
fun MascotMark(
    block: Dp = D.mascot,
    disc: Dp = D.mascotDisc,
    discColor: Color = Color.White,
    eyeColor: Color = D.bg,
    rings: Boolean = true,
    eyeW: Dp = 12.dp,
    eyeH: Dp = 20.dp,
    eyeGap: Dp = 14.dp,
) {
    Box(Modifier.size(block), contentAlignment = Alignment.Center) {
        if (rings) {
            Box(Modifier.size(block).clip(CircleShape).border(1.dp, D.ring, CircleShape))
            Box(Modifier.size(block * 0.66f).clip(CircleShape).border(1.dp, D.ring, CircleShape))
        }
        if (rings) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(x = block * 0.22f, y = block * 0.11f)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(D.ink2)
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset(x = -block * 0.26f, y = -block * 0.17f)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(D.ink3)
            )
        }
        Box(
            Modifier.size(disc).clip(CircleShape).background(discColor),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(eyeGap)) {
                repeat(2) {
                    Box(Modifier.width(eyeW).height(eyeH).clip(CircleShape).background(eyeColor))
                }
            }
        }
    }
}
