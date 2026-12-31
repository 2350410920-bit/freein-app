package ai.freein.app.ui

import androidx.compose.runtime.Composable
import ai.freein.app.BuildConfig
import com.koahlabs.android.KoahAdContext
import com.koahlabs.android.KoahAxisSize
import com.koahlabs.android.KoahCard

/**
 * The Koah ad under one finished answer.
 *
 * A no-fill is invisible by construction, not by our own layout trickery: KoahCard renders
 * nothing at all when the request comes back without an ad (Koah's own Android docs: "KoahCard
 * renders nothing on no-fill"), so there is no reserved box, no placeholder and no error text.
 * Koah serves US traffic in practice, so on a Thai device this is the normal case and the
 * conversation stays exactly as tall as it was.
 *
 * Height is left unbounded, which is what Koah recommends for a chat slot: the card wraps its own
 * content inside the parent, which keeps the most formats eligible. Width fills the column; on a
 * scroll axis only height must stay unbounded, and it does.
 *
 * The caller decides whether an answer is finished. This composable is never shown while a turn is
 * waiting, on an error, or on a turn the person stopped.
 */
@Composable
fun KoahAnswerAd(
    question: String,
    answer: String,
    messageId: String,
) {
    if (BuildConfig.KOAH_PUBLISHER_ID.isBlank()) return
    if (answer.isBlank()) return
    KoahCard(
        adContext = KoahAdContext.Conversation(question = question, answer = answer),
        cacheKey = messageId,
        width = KoahAxisSize.fill(),
    )
}
