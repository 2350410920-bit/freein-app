package ai.freein.app.ui

import ai.freein.app.net.ConsoleClient
import ai.freein.app.net.Failures
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The console, native: the runs from `/api/state`, a turn started with `/api/say`, and that turn
 * watched on `/api/app/live`. Same API the page uses, so the two cannot drift apart in what they
 * know; the card's rules live in [LiveCard], which is unit-tested.
 */
class ConsoleViewModel(
    private val client: ConsoleClient,
    private val apiKey: String,
    originFallback: Boolean = false,
) : ViewModel() {

    data class RunRow(
        val id: String,
        val at: String,
        val bot: String,
        val status: String,
        val message: String,
        val answer: String,
        val steps: List<Pair<String, String>>,
        val engine: String,
        val ms: Long,
    )

    data class BotRow(val id: String, val runs: Int, val lastAt: String, val lastStatus: String)

    data class Ui(
        val runs: List<RunRow> = emptyList(),
        val bots: List<BotRow> = emptyList(),
        val live: LiveCard? = null,
        val liveVersion: Int = 0,
        val notice: String = "",
        val signedIn: Boolean = false,
        val busy: Boolean = false,
    )

    private val _ui = MutableStateFlow(
        Ui(
            notice = if (originFallback) {
                "Talking to freein-ai.pages.dev: the saved address is not a usable URL."
            } else "",
        ),
    )
    val ui: StateFlow<Ui> = _ui

    private var pollJob: Job? = null

    fun signIn(code: String) {
        _ui.value = _ui.value.copy(notice = "checking the code…")
        viewModelScope.launch {
            withContext(Dispatchers.IO) { client.enter(code) }
                .onSuccess {
                    _ui.value = _ui.value.copy(signedIn = true, notice = "")
                    refresh()
                }
                .onFailure {
                    // An exception with no message is what the screen used to hide behind "the code
                    // was refused"; print the class so a silent failure names itself.
                    println("CONSOLE-SIGNIN-FAILED " + it.javaClass.name + " : " + it.message)
                    _ui.value = _ui.value.copy(notice = Failures.describe(it))
                }
        }
    }

    fun signedInWith(cookie: String) {
        if (cookie.isBlank()) return
        client.cookie = cookie
        _ui.value = _ui.value.copy(signedIn = true)
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { client.state() }
                .onSuccess { state ->
                    val runs = parseRuns(ConsoleClient.runsOf(state))
                    _ui.value = _ui.value.copy(runs = runs, bots = botsOf(runs), notice = "")
                    // The run record ends the card when the stream never did.
                    val card = _ui.value.live
                    val top = runs.firstOrNull()
                    if (card != null && top != null) {
                        if (card.fromRun(top.status, atMillis(top.at), top.answer)) bump()
                    }
                }
                .onFailure { e ->
                    // A 404 is the route not being there, not the session ending; anything else
                    // leaves the session alone and says what happened.
                    val gone = (e as? ConsoleClient.HttpFailure)?.status == 404
                    _ui.value = _ui.value.copy(notice = Failures.describe(e), signedIn = _ui.value.signedIn && !gone)
                }
        }
    }

    fun send(text: String, allow: Boolean, engine: Boolean) {
        if (text.isBlank() || _ui.value.busy) return
        _ui.value = _ui.value.copy(busy = true, notice = "")
        viewModelScope.launch {
            withContext(Dispatchers.IO) { client.say(text.trim(), allow, apiKey, if (engine) "opencode" else "") }
                .onSuccess { res ->
                    _ui.value = _ui.value.copy(busy = false)
                    val liveId = res["live"]?.jsonPrimitive?.content
                    if (liveId.isNullOrBlank()) {
                        // No live id: the worker sent this down the old path, so there is no stream.
                        _ui.value = _ui.value.copy(notice = QUEUED_NOTE)
                        watchRecord()
                    } else {
                        val card = LiveCard().also { it.start(liveId, System.currentTimeMillis()) }
                        _ui.value = _ui.value.copy(live = card, liveVersion = _ui.value.liveVersion + 1)
                        watchLive(card)
                    }
                }
                .onFailure { e ->
                    println("CONSOLE-SEND-FAILED " + e.javaClass.name + " : " + e.message)
                    _ui.value = _ui.value.copy(busy = false, notice = Failures.describe(e))
                }
        }
    }

    private fun watchLive(card: LiveCard) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive && !card.done) {
                val got = withContext(Dispatchers.IO) { client.live(card.id, card.since) }
                got.onSuccess { j ->
                    val events = j["events"]?.jsonArray ?: JsonArray(emptyList())
                    if (card.apply(events.map { it.jsonObject }, System.currentTimeMillis()) > 0) bump()
                }
                if (card.checkSilence(System.currentTimeMillis())) bump()
                if (card.done) break
                delay(if (card.since > 0) LiveCard.POLL_MS else LiveCard.WAIT_MS)
            }
            bump()
            refresh()
        }
    }

    /** No live id: fall back to the history, which still ends the card when the record lands. */
    private fun watchRecord() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            var waited = 0L
            while (isActive && waited < 4 * 60 * 1000L) {
                delay(6_000)
                waited += 6_000
                refresh()
                if (_ui.value.runs.firstOrNull()?.status == "ok") break
            }
        }
    }

    fun dismissLive() {
        pollJob?.cancel()
        _ui.value = _ui.value.copy(live = null)
    }

    private fun bump() {
        _ui.value = _ui.value.copy(liveVersion = _ui.value.liveVersion + 1)
    }

    private fun parseRuns(arr: JsonArray): List<RunRow> = arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
        RunRow(
            id = id,
            at = o["at"]?.jsonPrimitive?.content ?: "",
            bot = o["bot"]?.jsonPrimitive?.content ?: "main",
            status = o["status"]?.jsonPrimitive?.content ?: "",
            message = o["message"]?.jsonPrimitive?.content ?: "",
            answer = o["answer"]?.jsonPrimitive?.content ?: "",
            steps = (o["steps"] as? JsonArray)?.mapNotNull { s ->
                val so = s as? JsonObject ?: return@mapNotNull null
                (so["tool"]?.jsonPrimitive?.content ?: "") to (so["arg"]?.jsonPrimitive?.content ?: "")
            } ?: emptyList(),
            engine = o["engine"]?.jsonPrimitive?.content ?: "",
            ms = o["ms"]?.jsonPrimitive?.intOrNull?.toLong() ?: 0L,
        )
    }

    private fun botsOf(runs: List<RunRow>): List<BotRow> =
        runs.groupBy { it.bot }.map { (id, mine) ->
            BotRow(id, mine.size, mine.first().at, mine.first().status)
        }.sortedBy { it.id }

    companion object {
        /**
         * Said whenever a turn is queued. It is true on this path: the worker holds the run and
         * answers it when the bot is back, so the sentence can promise the answer.
         */
        const val QUEUED_NOTE =
            "queued. The bot restarts for about nine minutes every four hours; " +
                "your message is saved and will be answered."

        /** "2026-12-31T04:31:07.638Z" to millis, without pulling in a date library. */
        fun atMillis(iso: String): Long = runCatching {
            java.time.Instant.parse(iso).toEpochMilli()
        }.getOrDefault(0L)
    }
}
