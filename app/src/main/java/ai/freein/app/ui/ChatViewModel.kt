package ai.freein.app.ui

import android.app.Application
import ai.freein.app.AppSettings
import ai.freein.app.SettingsStore
import ai.freein.app.agent.Diff
import ai.freein.app.agent.Tools
import ai.freein.app.agent.Workspace
import ai.freein.app.net.ChatMessage
import ai.freein.app.net.Failures
import ai.freein.app.net.HttpRefusal
import ai.freein.app.net.FreeinClient
import ai.freein.app.net.ModelInfo
import ai.freein.app.net.StreamEvent
import ai.freein.app.net.ToolCall
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.net.SocketTimeoutException
import java.util.UUID

data class UiMessage(
    val id: String = UUID.randomUUID().toString(),
    // The turn this bubble belongs to. Every step of one turn shares it, so the activity behind an
    // answer is exactly the calls that produced that answer.
    val turnId: String = "",
    val role: String,
    val text: String,
    val error: Boolean = false,
    /** The person stopped this turn, so this bubble is not a finished answer. */
    val stopped: Boolean = false,
    /** True only for an answer that landed while the screen was open: the bubble animates in. */
    val arrived: Boolean = false,
)

data class ActivityItem(
    val id: String = UUID.randomUUID().toString(),
    // The turn this call belongs to. Activity is no longer a section of the conversation: it hangs
    // off the answer that turn produced, and only that answer's own calls are behind its door.
    val turnId: String = "",
    val tool: String,
    val title: String,
    val detail: String,
    // The model's own heading for the call, when the endpoint supplied one.
    val label: String = "",
    val ok: Boolean = true,
    val pending: Boolean = false,
)

data class ApprovalRequest(
    val tool: String,
    val title: String,
    val detail: String,
    val diff: String? = null,
)

/**
 * One message in the merged chat: the message, and the thread it belongs to, so tapping it can
 * narrow the conversation to that thread.
 */
data class MergedMessage(
    val threadId: String,
    val title: String,
    val message: UiMessage,
    val ts: Long,
)

/** A conversation on this phone, as Recent lists it: the id is what opens it, the title is what it says. */
data class RecentThread(
    val id: String,
    val title: String,
    /** On the server but not yet on this phone: opening it fetches it. */
    val remote: Boolean = false,
)

/** The bot's hello on an account with nothing in it. Written here, not sent: it is not a turn. */
// Ash's own copy, verbatim and in three lines: what this is, what it can do, and the ask. Do not
// reword it - he edited it line by line and approved this wording.
const val WELCOME_TEXT = "Hi, I'm In, your AI assistant.\n" +
    "I can run commands, read and write files, search the web, and get things done for you.\n" +
    "What would you like me to do?"

data class ChatUiState(
    val messages: List<UiMessage> = emptyList(),
    val activity: List<ActivityItem> = emptyList(),
    val running: Boolean = false,
    /** Running, and nothing has come back yet. The screen says so instead of looking stuck. */
    val waiting: Boolean = false,
    /** The last turn ended in an error or a denial, so its last bubble is not a finished answer. */
    val turnFailed: Boolean = false,
    val models: List<ModelInfo> = emptyList(),
    val modelsError: String? = null,
    val settings: AppSettings = AppSettings(),
    val approval: ApprovalRequest? = null,
    val workspacePath: String = "",
    /** The conversations on this phone, newest first, for the Recent sheet. */
    val recent: List<RecentThread> = emptyList(),
    /** There is more of this conversation on the server than has been fetched yet. */
    val olderAvailable: Boolean = false,
    /**
     * The thread the conversation is narrowed to, or null for all of them. There is one
     * conversation; a thread is a filter over it, not a separate room.
     */
    val filter: RecentThread? = null,
    /** Every thread's messages in time order, for the unfiltered conversation. */
    val merged: List<MergedMessage> = emptyList(),
)

class ChatViewModel(
    app: Application,
    overrideBaseUrl: String? = null,
    overrideApiKey: String? = null,
) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    // The transcript, on disk. Before this the conversation lived only in this process, so an
    // update or a force-stop took it - which is what Ash hit tonight, with an empty Recent to match.
    private val chats = ChatStore(app)
    private var threadId: String = UUID.randomUUID().toString()
    private val client = FreeinClient()
    val workspace = Workspace(File(app.filesDir, "workspace"))

    private val json = Json { ignoreUnknownKeys = true }
    private val history = mutableListOf<ChatMessage>()

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    // Which messages the server already has, by the id the phone gave them. Read back at launch so
    // a restart does not re-send a conversation the server already holds - the server would treat
    // each repeat as a duplicate and ignore it, but there is no reason to spend the request.
    private val synced = mutableSetOf<String>()
    // When each message was first seen, for the ts the server stores. Kept beside the messages
    // rather than inside them so the stored shape stays what it is.
    private val sentAt = mutableMapOf<String, Long>()
    private var syncJob: Job? = null
    // Where the next older page of the open conversation starts, when it came from the server.
    private var olderCursor: Long? = null
    private var loadingOlder = false

    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var runJob: Job? = null

    init {
        workspace.seed()
        val saved = store.load()
        val settings = saved.copy(
            baseUrl = overrideBaseUrl ?: saved.baseUrl,
            apiKey = overrideApiKey ?: saved.apiKey,
        )
        // Put back the thread that was open when the app last ran, and the list of the others.
        val stored = chats.load()
        val open = chats.openThread(stored)
        _state.update {
            it.copy(
                settings = settings,
                workspacePath = workspace.root.absolutePath,
                messages = open?.messages?.map { m ->
                    UiMessage(id = m.id, turnId = m.turnId, role = m.role, text = m.text, error = m.error, stopped = m.stopped)
                }.orEmpty(),
                activity = open?.activity?.map { a ->
                    ActivityItem(id = a.id, turnId = a.turnId, tool = a.tool, title = a.title, detail = a.detail, label = a.label, ok = a.ok, pending = a.pending)
                }.orEmpty(),
                recent = stored.threads.sortedByDescending { it.updatedAt }
                    .map { RecentThread(it.id, it.title) },
            )
        }
        stored.threads.flatMap { it.messages }.filter { it.synced }.forEach { synced.add(it.id) }
        if (open != null) {
            threadId = open.id
            // The model's own memory of the conversation is rebuilt from what was said, so a
            // reopened thread continues instead of starting over with the same screen.
            history.clear()
            open.messages.filter { it.role == "user" || it.role == "assistant" }
                .filter { it.text.isNotBlank() }
                .forEach { m -> history.add(ChatMessage(role = m.role, content = m.text)) }
        }
        // Written after a short quiet period rather than on every token: a streaming answer changes
        // the state dozens of times a second and each write is a whole file.
        viewModelScope.launch {
            var lastWrite = 0L
            var lastShape = -1
            var pendingWrite: Job? = null
            state.collect { snapshot ->
                // A turn finishing is a structural change too: the last bubble's final text is the
                // thing worth keeping, and without this the debounce could leave the stored answer
                // as an ellipsis while the screen showed the finished one.
                val shape = snapshot.messages.size * 1000 + snapshot.activity.size +
                    (if (snapshot.running || snapshot.waiting) 0 else 1_000_000)
                val now = System.currentTimeMillis()
                // A bubble appearing is the moment that must not be lost: it is written at once, so
                // sending a message and losing the app a moment later still keeps the message. Text
                // still arriving into a bubble that is already there is written once it goes quiet.
                if (shape != lastShape || now - lastWrite >= 500) {
                    lastShape = shape
                    lastWrite = now
                    pendingWrite?.cancel()
                    pendingWrite = null
                    persist(snapshot)
                    syncPending()
                } else {
                    pendingWrite?.cancel()
                    pendingWrite = viewModelScope.launch {
                        delay(400)
                        persist(_state.value)
                        syncPending()
                    }
                }
            }
        }
        refreshModels()
        // A conversation written just before the app died is on the phone but may not be on the
        // server. This is the run that closes that gap.
        syncPending()
        refreshRecentFromServer()
        // The unfiltered conversation is what the app opens on, so it is built before anything is
        // drawn rather than on the first change.
        rebuildMerged()
    }

    /**
     * Writes the open thread and the list of the others. The open one is written even when it is
     * the only one, and the list is capped so a long history cannot grow without bound.
     */
    private fun persist(s: ChatUiState) {
        if (s.messages.isEmpty()) return
        try {
            val title = s.messages.firstOrNull { it.role == "user" }
                ?.text?.lineSequence()?.firstOrNull()?.trim()?.take(80).orEmpty()
            val thread = StoredThread(
                id = threadId,
                title = title,
                updatedAt = System.currentTimeMillis(),
                messages = s.messages.map {
                    StoredMessage(
                        id = it.id, turnId = it.turnId, role = it.role, text = it.text,
                        error = it.error, stopped = it.stopped, synced = synced.contains(it.id),
                        ts = sentAt.getOrPut(it.id) { System.currentTimeMillis() / 1000 },
                    )
                },
                activity = s.activity.map {
                    StoredActivity(id = it.id, turnId = it.turnId, tool = it.tool, title = it.title, detail = it.detail, label = it.label, ok = it.ok, pending = it.pending)
                },
            )
            val previous = chats.load().threads.filterNot { it.id == threadId }
            val all = (listOf(thread) + previous).sortedByDescending { it.updatedAt }.take(20)
            chats.save(StoredChats(openThreadId = threadId, threads = all))
            val recent = all.map { RecentThread(it.id, it.title) }
            // Only when it actually changed: this runs inside a collector of the state it updates,
            // and an unconditional update here would write forever.
            if (recent != _state.value.recent) {
                _state.update { it.copy(recent = recent) }
            }
            rebuildMerged()
        } catch (e: Exception) {
            // Losing the transcript is bad; crashing the chat over it is worse.
        }
    }

    /**
     * Opens a conversation from Recent. The one being left is written first, so switching between
     * chats never loses either, and the model's memory is rebuilt from the reopened thread's own
     * words so it continues that conversation instead of the last one.
     */
    fun openThread(id: String) {
        if (id == threadId) return
        val stored = chats.load()
        val target = stored.threads.firstOrNull { it.id == id }
        if (target == null) {
            openThreadFromServer(id)
            return
        }
        runJob?.cancel()
        runJob = null
        persist(_state.value)
        threadId = target.id
        history.clear()
        target.messages.filter { it.role == "user" || it.role == "assistant" }
            .filter { it.text.isNotBlank() }
            .forEach { m -> history.add(ChatMessage(role = m.role, content = m.text)) }
        runCatching { chats.save(chats.load().copy(openThreadId = target.id)) }
        olderCursor = null
        _state.update { s ->
            s.copy(
                messages = target.messages.map {
                    UiMessage(id = it.id, turnId = it.turnId, role = it.role, text = it.text, error = it.error, stopped = it.stopped)
                },
                activity = target.activity.map {
                    ActivityItem(id = it.id, turnId = it.turnId, tool = it.tool, title = it.title, detail = it.detail, label = it.label, ok = it.ok, pending = it.pending)
                },
                approval = null,
                running = false,
                waiting = false,
                olderAvailable = false,
            )
        }
    }

    /**
     * Opens a conversation that is on the server and not on this phone. That is what a new phone,
     * or a phone whose store was lost, does: the conversation comes back rather than starting
     * empty. The fetched messages are marked as already on the server so they are not written back
     * up, and the newest page is written to the phone so the next launch opens it from disk.
     */
    private fun openThreadFromServer(id: String) {
        val settings = _state.value.settings
        if (settings.sessionToken.isBlank()) return
        runJob?.cancel()
        runJob = null
        persist(_state.value)
        threadId = id
        history.clear()
        olderCursor = null
        _state.update {
            it.copy(messages = emptyList(), activity = emptyList(), approval = null, running = false, waiting = false)
        }
        viewModelScope.launch {
            val page = runCatching { client.memoryThread(settings, id) }.getOrNull() ?: return@launch
            val messages = page.messages.sortedBy { it.ts }
                .filter { it.text.isNotBlank() }
                .map { UiMessage(id = it.id, role = it.role, text = it.text) }
            messages.forEach { synced.add(it.id) }
            olderCursor = page.nextBefore
            messages.filter { it.role == "user" || it.role == "assistant" }
                .forEach { history.add(ChatMessage(role = it.role, content = it.text)) }
            _state.update { s -> s.copy(messages = messages, olderAvailable = olderCursor != null) }
            persist(_state.value)
        }
    }

    /**
     * Sends whatever the server does not have yet, one message at a time, and stops at the first
     * refusal: a phone with no connection, or a token the endpoint will not take, must not spend
     * the rest of the conversation trying. Nothing here is load-bearing for the person - the local
     * store already has the message before this runs, so a failure costs the copy on the server,
     * never the conversation on the phone.
     */
    private fun syncPending() {
        val s = _state.value
        if (s.settings.sessionToken.isBlank()) return
        val pending = s.messages.filter {
            it.role != "error" && it.text.isNotBlank() && !synced.contains(it.id)
        }
        if (pending.isEmpty()) return
        if (syncJob?.isActive == true) return
        // The thread these belong to, taken now: opening another conversation mid-sync must not
        // file the messages under the thread the person switched to.
        val thread = threadId
        syncJob = viewModelScope.launch {
            for (m in pending) {
                val ts = sentAt.getOrPut(m.id) { System.currentTimeMillis() / 1000 }
                val ok = runCatching {
                    client.appendMemory(s.settings, m.id, thread, m.role, m.text, ts)
                }.getOrDefault(false)
                if (!ok) break
                synced.add(m.id)
            }
            persist(_state.value)
        }
    }

/**
     * The conversations the server holds, merged with the ones on the phone.
     *
     * The phone stays the truth for anything it has: a thread written here is drawn from its own
     * copy, and the server only fills in conversations this phone never wrote - or has since lost,
     * which is the case that matters. A server thread that is not on the phone is marked remote so
     * opening it fetches instead of finding nothing.
     */
    fun refreshRecentFromServer() {
        val settings = _state.value.settings
        if (settings.sessionToken.isBlank()) return
        viewModelScope.launch {
            val server = runCatching { client.memoryThreads(settings) }.getOrNull() ?: return@launch
            val local = chats.load().threads
            val byId = LinkedHashMap<String, RecentThread>()
            local.sortedByDescending { it.updatedAt }.forEach { byId[it.id] = RecentThread(it.id, it.title) }
            server.forEach { s ->
                val existing = byId[s.id]
                byId[s.id] = RecentThread(
                    id = s.id,
                    title = existing?.title?.ifBlank { s.title } ?: s.title,
                    remote = existing == null,
                )
            }
            _state.update { it.copy(recent = byId.values.toList()) }
        }
    }

    /**
     * The next older page of the open conversation. The cursor is the server's, a timestamp rather
     * than an offset, so a message arriving while the person reads cannot shift the page.
     */
    fun loadOlder() {
        val settings = _state.value.settings
        val cursor = olderCursor ?: return
        if (loadingOlder || settings.sessionToken.isBlank()) return
        loadingOlder = true
        val thread = threadId
        viewModelScope.launch {
            val page = runCatching { client.memoryThread(settings, thread, before = cursor) }.getOrNull()
            loadingOlder = false
            if (page == null) return@launch
            olderCursor = page.nextBefore
            val older = page.messages.sortedBy { it.ts }
                .filter { it.text.isNotBlank() }
                .map { UiMessage(id = it.id, role = it.role, text = it.text) }
            if (older.isEmpty()) {
                _state.update { it.copy(olderAvailable = false) }
                return@launch
            }
            older.forEach { synced.add(it.id) }
            history.addAll(0, older.filter { it.role == "user" || it.role == "assistant" }
                .map { ChatMessage(role = it.role, content = it.text) })
            _state.update { s -> s.copy(messages = older + s.messages, olderAvailable = olderCursor != null) }
        }
    }

/**
     * Rebuilds the unfiltered conversation: every thread's messages in the order they were said,
     * with the thread each one came from so the screen can narrow to it. The thread that is open is
     * taken from memory rather than from disk, so an answer still arriving is in the right place.
     */
    private fun rebuildMerged() {
        try {
            val stored = chats.load().threads
            val live = _state.value.messages
            val items = mutableListOf<MergedMessage>()
            stored.filter { it.id != threadId }.forEach { thread ->
                thread.messages.forEach { m ->
                    items += MergedMessage(
                        threadId = thread.id,
                        title = thread.title,
                        message = UiMessage(
                            id = m.id, turnId = m.turnId, role = m.role, text = m.text,
                            error = m.error, stopped = m.stopped,
                        ),
                        ts = m.ts,
                    )
                }
            }
            val openTitle = stored.firstOrNull { it.id == threadId }?.title.orEmpty()
            live.forEach { m ->
                items += MergedMessage(
                    threadId = threadId,
                    title = openTitle,
                    message = m,
                    ts = sentAt.getOrPut(m.id) { System.currentTimeMillis() / 1000 },
                )
            }
            val ordered = items.sortedBy { it.ts }
            if (ordered != _state.value.merged) _state.update { it.copy(merged = ordered) }
        } catch (e: Exception) {
            // The conversation on screen matters more than the merged copy of it.
        }
    }

    /**
     * Narrows the conversation to one thread, or widens it to all of them with null. Narrowing also
     * opens that thread, so what the person types next continues the thread they are looking at
     * rather than the one they were in before.
     */
    fun filterThread(id: String?) {
        if (id == null) {
            _state.update { it.copy(filter = null) }
            return
        }
        val known = _state.value.recent.firstOrNull { it.id == id } ?: return
        _state.update { it.copy(filter = known) }
        if (id != threadId) openThread(id)
    }

    /** A new chat: the transcript and the model's memory of it both start empty. Files stay. */
    fun newChat() {
        // A turn still in flight belongs to the chat it started in. Left alive it would write its
        // answer into the new, empty chat when it came back.
        runJob?.cancel()
        runJob = null
        history.clear()
        // The thread being left is written before the new one starts, so opening a new chat never
        // loses the old one.
        persist(_state.value)
        threadId = UUID.randomUUID().toString()
        // A new thread is a new thread: the conversation widens back to everything, and the new
        // thread is where the next message goes.
        _state.update { it.copy(filter = null) }
        // The empty chat is the open one from here on, so a relaunch after "New chat" opens a new
        // chat rather than dropping the person back into the thread they just left.
        runCatching { chats.save(chats.load().copy(openThreadId = threadId)) }
        _state.update {
            it.copy(messages = emptyList(), activity = emptyList(), approval = null, running = false, waiting = false)
        }
    }

    /**
     * Stop the turn in flight. Whatever already arrived stays on the screen; nothing is promised
     * about a message being kept anywhere, because on this path the request is the only copy.
     */
    fun stop() {
        val job = runJob
        if (job == null || !_state.value.running) return
        runJob = null
        job.cancel()
        _state.update { s ->
            val kept = s.messages.map {
                if (it.role == "assistant" && it.text.isNotBlank()) it.copy(stopped = true) else it
            }.filterNot { it.role == "assistant" && it.text.isBlank() }
            s.copy(
                messages = kept + UiMessage(role = "error", text = "Stopped.", error = true),
                running = false,
                waiting = false,
                approval = null,
            )
        }
    }

    fun updateSettings(settings: AppSettings) {
        store.save(settings)
        _state.update { it.copy(settings = settings) }
        refreshModels()
    }

    fun refreshModels() {
        val settings = _state.value.settings
        // A key is optional. With only an invite the model list comes back on the invite session,
        // and with only a session token - the state a Google sign-in leaves - it comes back on that.
        if (settings.apiKey.isBlank() && settings.invite.isBlank() && settings.sessionToken.isBlank()) return
        viewModelScope.launch {
            try {
                val models = client.listModels(settings)
                _state.update { it.copy(models = models, modelsError = null) }
            } catch (e: Exception) {
                _state.update { it.copy(modelsError = Failures.describe(e)) }
            }
        }
    }

    fun answerApproval(allow: Boolean) {
        approvalDeferred?.complete(allow)
    }

    fun send(text: String) {
        val current = _state.value
        if (current.running || text.isBlank()) return
        // No key required, and no code either. The session token is the account: the claim set it
        // and every request carries it, so a person who signed in with Google - who never had a
        // code - can type and send straight away. Without this the token alone left send doing
        // nothing at all, which is the whole door for a new person.
        if (current.settings.apiKey.isBlank() && current.settings.invite.isBlank() && current.settings.sessionToken.isBlank()) return
        dropTrailingFailedAttempt()
        history.add(ChatMessage(role = "user", content = text))
        _state.update {
            it.copy(
                    // arrived = true: his own message animates in the moment he sends it, the same
                    // entrance the answer gets when it lands. A message read back from history is
                    // built without it, so opening a thread does not animate the whole page.
                    messages = it.messages + UiMessage(role = "user", text = text, arrived = true),
                    running = true,
                    turnFailed = false,
                )
        }
        runJob = viewModelScope.launch { runAgent(current.settings) }
    }

    /**
     * A turn that produced no answer must not leave its question behind, in the transcript or in
     * the model's memory: once the person sends again, the screen would show the same question
     * twice with one answer, and the model would be asked it twice.
     *
     * So before a new message goes in, a trailing failed attempt is removed: the last error line,
     * and the question it belongs to when nothing in between ever answered. A question that got an
     * answer is never touched.
     *
     * Intended consequence, do not "fix" it back: a person who fails and then types something
     * unrelated will see the old unanswered question disappear from the screen. It was never
     * answered, the error line already said so, and keeping it is exactly what produces the
     * duplicate question the moment they send the same thing again.
     */
    private fun dropTrailingFailedAttempt() {
        val messages = _state.value.messages
        if (messages.isEmpty() || messages.last().role != "error") return
        val askedAt = messages.indexOfLast { it.role == "user" }
        if (askedAt < 0) return
        val answered = messages.drop(askedAt + 1).any { it.role == "assistant" && it.text.isNotBlank() }
        if (answered) return

        _state.update { it.copy(messages = it.messages.take(askedAt)) }

        // The same attempt out of the model's memory. Every turn appends its own question last, so
        // the nearest user entry is this attempt's; everything after it (a partial answer, a tool
        // call, a tool result) belongs to the same attempt and goes with it.
        while (history.isNotEmpty()) {
            val last = history.removeAt(history.size - 1)
            if (last.role == "user") break
        }
    }

    private suspend fun runAgent(settings: AppSettings, retried: Boolean = false) {
        val turnId = UUID.randomUUID().toString()
        // The last thing a tool said when it failed, so the ceiling can name it rather than repeat
        // the same failure silently.
        var lastFailure: String? = null
        var finished = false
        // Whether any prose arrived at all. A turn that finishes with nothing is not a finished
        // answer: the person is left looking at their own question, and saying nothing about it is
        // the one thing worse than an error line.
        var answered = false
        var step = 0
        // How many tools actually ran this turn, so the ceiling can say what it stopped rather than
        // printing the ceiling itself. MAX_STEPS is a const, so "$MAX_STEPS" was folded into the
        // text at compile time and read the same number whatever had happened.
        var toolCalls = 0
        try {
            while (step < MAX_STEPS) {
                step++
                val assistantId = UUID.randomUUID().toString()
                _state.update { it.copy(messages = it.messages + UiMessage(id = assistantId, turnId = turnId, role = "assistant", text = "")) }
                val buffer = StringBuilder()
                val calls = mutableListOf<ToolCall>()

                streamTurnWithRetry(settings, assistantId, buffer, calls, turnId)

                val answer = buffer.toString()
                if (answer.isNotBlank()) answered = true
                if (answer.isBlank() && calls.isNotEmpty()) {
                    // a turn that only calls tools leaves no prose behind: drop its empty bubble
                    _state.update { s -> s.copy(messages = s.messages.filterNot { it.id == assistantId }) }
                }
                history.add(
                    ChatMessage(
                        role = "assistant",
                        content = answer.ifBlank { null },
                        tool_calls = calls.ifEmpty { null },
                    ),
                )

                if (calls.isEmpty()) {
                    finished = true
                    break
                }

                for (call in calls) {
                    val args = parseArgs(call.function.arguments)
                    val diff = if (call.function.name == Tools.WRITE_FILE) previewDiff(args) else null
                    val itemId = UUID.randomUUID().toString()
                    val title = titleFor(call.function.name, args)
                    val detail = detailFor(call.function.name, args, diff)
                    _state.update { s ->
                        toolCalls++
                        s.copy(activity = s.activity + ActivityItem(id = itemId, turnId = turnId, tool = call.function.name, title = title, detail = detail, label = call.freein_label, pending = true))
                    }

                    // The gate is the setting's, not the tool's: by default a step runs, and the
                    // person who wants to see each one turns that on in Settings.
                    if (Tools.needsApproval(call.function.name) && settings.asksBefore(call.function.name)) {
                        val approved = askApproval(ApprovalRequest(call.function.name, title, detail, diff))
                        if (!approved) {
                            _state.update { s ->
                                s.copy(
                                    activity = s.activity.map {
                                        if (it.id == itemId) it.copy(pending = false, ok = false, detail = it.detail + "\n\ndenied by you") else it
                                    },
                                    messages = s.messages + UiMessage(role = "error", text = "Denied: ${call.function.name}. Stopped.", error = true),
                                    running = false,
                                    turnFailed = true,
                                )
                            }
                            return
                        }
                    }

                    val result = Tools.execute(call.function.name, args, workspace)
                    // A failed tool is information for the model, not the end of the turn. It goes
                    // back as what was attempted and what came back, in words the model can act on,
                    // and the loop continues so it can try to fix it.
                    val feedback = if (result.ok) {
                        result.output
                    } else {
                        buildString {
                            append("The ").append(call.function.name).append(" tool failed.\n")
                            append("What was attempted: ").append(detail.lineSequence().first()).append("\n")
                            append("What came back: ").append(result.output.take(1200))
                        }
                    }
                    if (!result.ok) lastFailure = feedback
                    history.add(ChatMessage(role = "tool", tool_call_id = call.id, content = feedback))
                    _state.update { s ->
                        s.copy(activity = s.activity.map {
                            if (it.id == itemId) {
                                it.copy(pending = false, ok = result.ok, detail = it.detail + "\n\n" + result.output.take(4000))
                            } else {
                                it
                            }
                        })
                    }
                    // The turn does not end here. Only the model finishing, or something it cannot
                    // act on at all, ends a turn; a tool that failed is something to work around.
                }
            }
            if (finished && !answered) {
                _state.update {
                    it.copy(
                        messages = it.messages + UiMessage(
                            role = "error",
                            text = "freein returned no answer for that. Try again, or pick another model.",
                            error = true,
                        ),
                        turnFailed = true,
                    )
                }
            }
            if (!finished && step >= MAX_STEPS) {
                // A ceiling exists so a tool that always fails cannot loop forever. Hitting it is
                // said in the answer, in words, with what was going wrong - never silence.
                val why = lastFailure?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }
                val ran = toolCalls
                val what = if (ran == 1) "1 step" else "$ran steps"
                val text = if (why != null) {
                    "Stopped after $what without finishing. The last problem was: $why"
                } else {
                    "Stopped after $what without finishing."
                }
                _state.update {
                    it.copy(messages = it.messages + UiMessage(role = "assistant", turnId = turnId, text = text))
                }
            }
            _state.update { it.copy(running = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ai.freein.app.net.HttpRefusal) {
            // An invite session expires. A refusal once is not a permanent refusal, so the app asks
            // for the session again with the code it already holds and tries the turn one more time
            // before it says anything to the person.
            // Re-claiming spends the code, so it is only worth doing when there is no token at all
            // or the server says the session is gone. A refusal with a good token in hand is about
            // the request, not about the session.
            val sessionGone = settings.sessionToken.isBlank() ||
                ai.freein.app.net.Failures.sessionGone(e.body)
            val canRenew = (e.code == 401 || e.code == 403) && settings.invite.isNotBlank() &&
                !retried && sessionGone
            if (canRenew) {
                val renewed = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    claim(settings.baseUrl, settings.invite)
                }
                if (renewed is Claim.Ok && renewed.token.isNotBlank()) {
                    // The new token is the credential for the retry: keep it, or the next turn is
                    // refused exactly the way this one was.
                    val fresh = settings.copy(sessionToken = renewed.token)
                    store.save(fresh)
                    _state.update { it.copy(settings = fresh) }
                    runAgent(fresh, retried = true)
                    return
                }
                // The re-claim did not come back with a session. Two cases, and they are not the
                // same thing:
                //  - "already used": the code was redeemed, so the account state is the good one and
                //    the token stays. Telling him his code is bad while he is signed in is the worst
                //    of both worlds, and dropping the token would leave him signed in nowhere.
                //  - anything else: the stored token stands for nothing, so it goes, and the claim's
                //    own words are what he sees.
                val claimSaid = when (renewed) {
                    is Claim.Rejected -> renewed.message
                    is Claim.Unreachable -> renewed.message
                    else -> null
                }
                val already = claimSaid != null && alreadyRedeemed(claimSaid)
                val why = if (already) {
                    "This phone is already signed in on that code, so it cannot be redeemed again. " +
                        "freein refused the message anyway - try once more, or enter a fresh code in Settings."
                } else {
                    claimSaid
                }
                if (!already && settings.sessionToken.isNotBlank()) {
                    val cleared = settings.copy(sessionToken = "")
                    store.save(cleared)
                    _state.update { it.copy(settings = cleared) }
                }
                if (why != null) {
                    _state.update { s ->
                        s.copy(
                            messages = s.messages.filterNot { it.role == "assistant" && it.text.isBlank() } +
                                UiMessage(role = "error", text = why, error = true),
                            running = false,
                            waiting = false,
                            turnFailed = true,
                        )
                    }
                    return
                }
            }
            _state.update { s ->
                s.copy(
                    // The empty assistant message the turn opened with goes: with the turn refused
                    // there is nothing coming, and a bubble that stays empty reads as a spinner that
                    // never resolved. Ash's own frame showed the dots still sitting above the
                    // refusal line.
                    messages = s.messages.filterNot { it.role == "assistant" && it.text.isBlank() } +
                        UiMessage(
                            role = "error",
                            text = Failures.refusal(e.code, e.body, settings.invite),
                            error = true,
                        ),
                    running = false,
                    waiting = false,
                    turnFailed = true,
                )
            }
        } catch (e: Exception) {
            // Ninety seconds of silence and a dead upstream arrive here as the same thing: the
            // turn produced no answer. Say that in words a person can act on, not the exception.
            val silent = e is SocketTimeoutException || e.cause is SocketTimeoutException
            val note = Failures.describe(e)
            _state.update { s ->
                val messages = if (silent) s.messages.filterNot { it.role == "assistant" && it.text.isBlank() } else s.messages
                s.copy(
                    messages = messages + UiMessage(
                        role = "error",
                        text = if (silent) NO_ANSWER else note,
                        error = true,
                    ),
                    running = false,
                    waiting = false,
                    turnFailed = true,
                )
            }
        }
    }

    /**
     * One streamed turn. The waiting line appears if nothing has come back after ten seconds, and
     * goes away the moment the first token lands, so a slow start reads as waiting rather than as
     * a broken screen.
     */
    /**
     * One streamed turn, with a bounded retry on the failures that are worth one.
     *
     * Two rules decide whether a second attempt happens, and both are about not making things worse:
     *  - only a connection failure or a 5xx, never a 4xx: a refusal is an answer, and asking again
     *    cannot change it;
     *  - only before anything arrived. Once a delta is in the buffer the answer is partial, and a
     *    retry would append a second beginning to it. A half answer marked "stopped" is honest; two
     *    beginnings stitched together is not.
     *
     * [turnId] is the turn's own id, generated once when the person pressed send and reused on every
     * attempt, so the endpoint can recognise a repeat rather than queue the same question twice.
     */
    private suspend fun streamTurnWithRetry(
        settings: AppSettings,
        assistantId: String,
        buffer: StringBuilder,
        calls: MutableList<ToolCall>,
        turnId: String,
    ) {
        var attempt = 0
        while (true) {
            try {
                streamTurn(settings, assistantId, buffer, calls, turnId)
                return
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                val retryable = (e is HttpRefusal && e.code in 500..599) ||
                    (e is IOException && e !is HttpRefusal)
                if (!retryable || attempt >= MAX_SEND_RETRIES || buffer.isNotEmpty() || calls.isNotEmpty()) throw e
                attempt++
                // Short, and jittered: a busy endpoint should not get every phone at once.
                delay(300L * attempt + kotlin.random.Random.nextLong(0L, 250L))
                _state.update { it.copy(waiting = true) }
            }
        }
    }

    private suspend fun streamTurn(
        settings: AppSettings,
        assistantId: String,
        buffer: StringBuilder,
        calls: MutableList<ToolCall>,
        turnId: String,
    ) = coroutineScope {
        var heard = false
        val waitingTimer = launch {
            delay(WAITING_MS)
            if (!heard) _state.update { it.copy(waiting = true) }
        }
        var done = false
        try {
            client.stream(settings, history.toList(), Tools.defs, messageId = turnId).collect { event ->
                when (event) {
                    is StreamEvent.Text -> {
                        if (!heard) {
                            heard = true
                            waitingTimer.cancel()
                            _state.update { it.copy(waiting = false) }
                        }
                        // Held, not painted. Ash: the answer arrives as one block, so the bubble
                        // fills when the turn is done; the typing indicator is the working state.
                        buffer.append(event.delta)
                    }
                    is StreamEvent.ToolCalls -> calls.addAll(event.calls)
                    StreamEvent.Done -> done = true
                }
            }
        } finally {
            waitingTimer.cancel()
            val text = buffer.toString()
            _state.update { s ->
                s.copy(
                    waiting = false,
                    // One write of the whole answer. `stopped` is what a socket that died mid-answer
                    // leaves behind: the text that did arrive, marked as not the finished reply, so
                    // half a sentence never reads as a whole one.
                    messages = if (text.isBlank()) s.messages else s.messages.map {
                        if (it.id == assistantId) it.copy(text = text, stopped = !done, arrived = true) else it
                    },
                )
            }
        }
    }

    private suspend fun askApproval(request: ApprovalRequest): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        approvalDeferred = deferred
        _state.update { it.copy(approval = request) }
        val allowed = deferred.await()
        _state.update { it.copy(approval = null) }
        approvalDeferred = null
        return allowed
    }

    private fun previewDiff(args: JsonObject): String? {
        val path = args.string("path") ?: return null
        val content = args.string("content") ?: return null
        return try {
            val old = if (workspace.exists(path)) workspace.read(path) else null
            Diff.unified(path, old, content)
        } catch (e: Exception) {
            "cannot preview: ${e.message}"
        }
    }

    private fun parseArgs(raw: String): JsonObject = try {
        val element = json.parseToJsonElement(raw.ifBlank { "{}" })
        element as? JsonObject ?: JsonObject(emptyMap())
    } catch (e: Exception) {
        JsonObject(emptyMap())
    }

    private fun titleFor(tool: String, args: JsonObject): String = when (tool) {
        Tools.LIST_FILES -> "List ${args.string("path") ?: "."}"
        Tools.READ_FILE -> "Read ${args.string("path") ?: "?"}"
        Tools.WRITE_FILE -> "Write ${args.string("path") ?: "?"}"
        Tools.RUN_SHELL -> "Run shell command"
        else -> tool
    }

    private fun detailFor(tool: String, args: JsonObject, diff: String?): String = when (tool) {
        Tools.WRITE_FILE -> diff ?: "no changes"
        Tools.RUN_SHELL -> "$ ${args.string("command") ?: ""}"
        Tools.READ_FILE, Tools.LIST_FILES -> args.string("path") ?: "."
        else -> ""
    }

    companion object {
        const val MAX_STEPS = 8

        /** Two retries at most: a message that cannot get through in three tries is an error to show. */
        const val MAX_SEND_RETRIES = 2

        /** Ten seconds of silence before the screen says it is waiting. */
        const val WAITING_MS = 10_000L

        /** What a turn that produced nothing says, in both the stall and the timeout case. */
        const val NO_ANSWER = "No answer from freein yet."

        fun factory(app: Application, baseUrl: String?, apiKey: String?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ChatViewModel(app, baseUrl, apiKey) as T
            }
    }
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
