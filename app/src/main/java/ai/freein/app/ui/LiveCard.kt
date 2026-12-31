package ai.freein.app.ui

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * One turn as it happens, reduced from the worker's event stream.
 *
 * This is the same contract the web card follows, moved here so the phone cannot tell a
 * different story from the page: the last thing the model said is the answer, what came before it
 * is narration and stays folded, the status comes from the run record rather than from a guess,
 * and a turn that goes quiet for four minutes says so instead of counting forever.
 *
 * Pure Kotlin on purpose: the rules are unit-tested on the JVM, not only on a phone.
 */
class LiveCard {

    data class Tool(val id: String, val name: String, val arg: String, val out: String)

    var id: String = ""
        private set
    /** queued, running, ok, error or cancelled. */
    var status: String = "queued"
        private set
    var done: Boolean = false
        private set
    /** The runner never said anything at all. */
    var silent: Boolean = false
        private set
    var error: String = ""
        private set
    var startedAt: Long = 0
        private set
    var lastEventAt: Long = 0
        private set
    var since: Int = 0
        private set

    val tools = mutableListOf<Tool>()

    // Text is kept per part: a whole-part update replaces, a delta appends, and the person's own
    // question never lands in the answer.
    private val parts = LinkedHashMap<String, String>()

    val answer: String get() = parts.values.lastOrNull().orEmpty()
    val narration: String get() = parts.values.toList().dropLast(1).joinToString("\n").trim()
    val running: Boolean get() = id.isNotBlank() && !done

    fun start(id: String, now: Long) {
        this.id = id
        status = "queued"
        done = false
        silent = false
        error = ""
        startedAt = now
        lastEventAt = now
        since = 0
        tools.clear()
        parts.clear()
    }

    /** Applies the events the worker has not sent before. Returns how many were new. */
    fun apply(events: List<JsonObject>, now: Long): Int {
        var n = 0
        for (e in events) {
            val seq = e["seq"]?.jsonPrimitive?.intOrNull ?: 0
            if (seq > since) since = seq
            lastEventAt = now
            n++
            when (e["k"]?.jsonPrimitive?.content) {
                "status" -> status = e["s"]?.jsonPrimitive?.content ?: status
                "text", "part" -> {
                    if (e["r"]?.jsonPrimitive?.content == "user") continue
                    val key = e["id"]?.jsonPrimitive?.content ?: "one"
                    val d = e["d"]?.jsonPrimitive?.content ?: ""
                    if (e["k"]?.jsonPrimitive?.content == "part") parts[key] = d
                    else parts[key] = (parts[key] ?: "") + d
                }
                "tool" -> {
                    val key = e["id"]?.jsonPrimitive?.content ?: "t${tools.size}"
                    val row = Tool(
                        id = key,
                        name = e["name"]?.jsonPrimitive?.content ?: "",
                        arg = e["arg"]?.jsonPrimitive?.content ?: "",
                        out = e["out"]?.jsonPrimitive?.content ?: "",
                    )
                    val at = tools.indexOfFirst { it.id == key }
                    if (at >= 0) tools[at] = row else tools.add(row)
                }
                "done" -> {
                    done = true
                    status = e["status"]?.jsonPrimitive?.content ?: "ok"
                    if (parts.isEmpty()) {
                        val a = e["answer"]?.jsonPrimitive?.content.orEmpty()
                        if (a.isNotEmpty()) parts["final"] = a
                    }
                }
                "error" -> {
                    done = true
                    status = "error"
                    error = e["m"]?.jsonPrimitive?.content ?: "the turn failed"
                }
            }
        }
        return n
    }

    /**
     * A turn that says nothing at all for twelve minutes is not a turn that is working: say so and
     * stop, rather than counting forever while the screen looks alive.
     *
     * Twelve, not four: the bot's host restarts for about nine minutes every four hours, and a
     * turn queued inside that window is held and answered when it comes back (measured 2026-12-31:
     * send 21:31:21, answer 21:33:21). Four minutes declared every restart a failure.
     */
    fun checkSilence(now: Long): Boolean {
        if (done || since > 0) return false
        if (now - startedAt < SILENT_MS) return false
        done = true
        status = "error"
        silent = true
        return true
    }

    /**
     * The run record is the truth about whether the turn worked. When the newest record for this
     * card is a failure, a cancellation or a success that started after the card opened, the card
     * follows it instead of sitting on "starting" while the history underneath already says
     * otherwise.
     *
     * Success is in that list because a turn queued during a restart can be declared silent here
     * before the runner comes back; when it does come back and answers, the record is how the card
     * learns it was wrong. Without this the card stays "failed" over an answer that did arrive.
     */
    fun fromRun(recordStatus: String, recordAt: Long, recordAnswer: String): Boolean {
        if (id.isBlank()) return false
        // A card that finished on its own (an answer or a real error arrived) stays finished. A card
        // that only gave up because nothing came back may be corrected by the record.
        if (done && !silent) return false
        if (recordAt < startedAt - 60_000) return false
        if (recordStatus != "error" && recordStatus != "cancelled" && recordStatus != "ok") return false
        done = true
        status = recordStatus
        silent = false
        error = when {
            recordStatus == "ok" -> ""
            recordAnswer.isNotBlank() -> recordAnswer
            recordStatus == "cancelled" -> "This turn was cancelled before it ran."
            else -> "The turn failed."
        }
        if (recordStatus == "ok" && parts.isEmpty() && recordAnswer.isNotBlank()) {
            parts["final"] = recordAnswer
        }
        return true
    }

    fun label(): String = when {
        !done -> if (status == "running") "running" else "starting"
        silent -> "no signal from the runner"
        status == "ok" -> "done"
        status == "cancelled" -> "cancelled"
        else -> "failed"
    }

    companion object {
        const val SILENT_MS = 12 * 60 * 1000L
        /** One request every 1.5 s while text is arriving, one every 3 s while waiting. */
        const val POLL_MS = 1_500L
        const val WAIT_MS = 3_000L
    }
}
