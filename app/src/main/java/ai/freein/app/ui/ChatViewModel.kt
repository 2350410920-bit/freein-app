package ai.freein.app.ui

import android.app.Application
import ai.freein.app.AppSettings
import ai.freein.app.SettingsStore
import ai.freein.app.agent.Diff
import ai.freein.app.agent.Tools
import ai.freein.app.agent.Workspace
import ai.freein.app.net.ChatMessage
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.UUID

data class UiMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val text: String,
    val error: Boolean = false,
)

data class ActivityItem(
    val id: String = UUID.randomUUID().toString(),
    val tool: String,
    val title: String,
    val detail: String,
    val ok: Boolean = true,
    val pending: Boolean = false,
)

data class ApprovalRequest(
    val tool: String,
    val title: String,
    val detail: String,
    val diff: String? = null,
)

data class ChatUiState(
    val messages: List<UiMessage> = emptyList(),
    val activity: List<ActivityItem> = emptyList(),
    val running: Boolean = false,
    val models: List<ModelInfo> = emptyList(),
    val modelsError: String? = null,
    val settings: AppSettings = AppSettings(),
    val approval: ApprovalRequest? = null,
    val workspacePath: String = "",
)

class ChatViewModel(
    app: Application,
    overrideBaseUrl: String? = null,
    overrideApiKey: String? = null,
) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val client = FreeinClient()
    val workspace = Workspace(File(app.filesDir, "workspace"))

    private val json = Json { ignoreUnknownKeys = true }
    private val history = mutableListOf<ChatMessage>()

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var runJob: Job? = null

    init {
        workspace.seed()
        val saved = store.load()
        val settings = saved.copy(
            baseUrl = overrideBaseUrl ?: saved.baseUrl,
            apiKey = overrideApiKey ?: saved.apiKey,
        )
        _state.update {
            it.copy(settings = settings, workspacePath = workspace.root.absolutePath)
        }
        refreshModels()
    }

    /** A new chat: the transcript and the model's memory of it both start empty. Files stay. */
    fun newChat() {
        runJob?.cancel()
        runJob = null
        history.clear()
        _state.update {
            it.copy(messages = emptyList(), activity = emptyList(), approval = null, running = false)
        }
    }

    /**
     * Sign out for real. Clearing the saved invite and key is not enough: this view model outlives
     * the gate, so its transcript, its memory of the conversation, the key it holds and the files in
     * the workspace would all still be here for the next person who enters a code.
     */
    fun signOut() {
        approvalDeferred?.cancel()
        approvalDeferred = null
        history.clear()
        workspace.clear()
        val cleared = _state.value.settings.copy(apiKey = "", invite = "")
        store.save(cleared)
        _state.value = ChatUiState(settings = cleared, workspacePath = workspace.root.absolutePath)
    }

    fun updateSettings(settings: AppSettings) {
        store.save(settings)
        _state.update { it.copy(settings = settings) }
        refreshModels()
    }

    fun refreshModels() {
        val settings = _state.value.settings
        if (settings.apiKey.isBlank()) return
        viewModelScope.launch {
            try {
                val models = client.listModels(settings)
                _state.update { it.copy(models = models, modelsError = null) }
            } catch (e: Exception) {
                _state.update { it.copy(modelsError = e.message ?: "could not load models") }
            }
        }
    }

    fun answerApproval(allow: Boolean) {
        approvalDeferred?.complete(allow)
    }

    /** Stop the turn in flight: the person asked for it, and nothing else ends it. */
    fun stop() {
        runJob?.cancel()
        runJob = null
        approvalDeferred?.cancel()
        approvalDeferred = null
        _state.update {
            it.copy(
                running = false,
                approval = null,
                messages = it.messages + UiMessage(role = "error", text = "Stopped.", error = false),
            )
        }
    }

    fun send(text: String) {
        val current = _state.value
        // Sending during a run used to vanish: the text was dropped and nothing said so. Say it.
        if (current.running) {
            _state.update {
                it.copy(messages = it.messages + UiMessage(role = "error", text = "One answer at a time - stop this one first, then send that.", error = false))
            }
            return
        }
        if (text.isBlank()) return
        if (current.settings.apiKey.isBlank()) {
            _state.update {
                it.copy(messages = it.messages + UiMessage(role = "error", text = "Add your freein key in settings first.", error = true))
            }
            return
        }
        history.add(ChatMessage(role = "user", content = text))
        _state.update {
            it.copy(messages = it.messages + UiMessage(role = "user", text = text), running = true)
        }
        runJob = viewModelScope.launch { runAgent(current.settings) }
    }

    private suspend fun runAgent(settings: AppSettings) {
        var step = 0
        try {
            while (step < MAX_STEPS) {
                step++
                val assistantId = UUID.randomUUID().toString()
                _state.update { it.copy(messages = it.messages + UiMessage(id = assistantId, role = "assistant", text = "")) }
                val buffer = StringBuilder()
                val calls = mutableListOf<ToolCall>()

                client.stream(settings, history.toList(), Tools.defs).collect { event ->
                    when (event) {
                        is StreamEvent.Text -> {
                            buffer.append(event.delta)
                            val snapshot = buffer.toString()
                            _state.update { s ->
                                s.copy(messages = s.messages.map { if (it.id == assistantId) it.copy(text = snapshot) else it })
                            }
                        }
                        is StreamEvent.ToolCalls -> calls.addAll(event.calls)
                        StreamEvent.Done -> Unit
                    }
                }

                val answer = buffer.toString()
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

                if (calls.isEmpty()) break

                for (call in calls) {
                    val args = parseArgs(call.function.arguments)
                    val diff = if (call.function.name == Tools.WRITE_FILE) previewDiff(args) else null
                    val itemId = UUID.randomUUID().toString()
                    val title = titleFor(call.function.name, args)
                    val detail = detailFor(call.function.name, args, diff)
                    _state.update { s ->
                        s.copy(activity = s.activity + ActivityItem(id = itemId, tool = call.function.name, title = title, detail = detail, pending = true))
                    }

                    if (Tools.needsApproval(call.function.name)) {
                        val approved = askApproval(ApprovalRequest(call.function.name, title, detail, diff))
                        if (!approved) {
                            _state.update { s ->
                                s.copy(
                                    activity = s.activity.map {
                                        if (it.id == itemId) it.copy(pending = false, ok = false, detail = it.detail + "\n\ndenied by you") else it
                                    },
                                    messages = s.messages + UiMessage(role = "error", text = "Denied: ${call.function.name}. Stopped.", error = true),
                                    running = false,
                                )
                            }
                            return
                        }
                    }

                    val result = Tools.execute(call.function.name, args, workspace)
                    history.add(ChatMessage(role = "tool", tool_call_id = call.id, content = result.output))
                    _state.update { s ->
                        s.copy(activity = s.activity.map {
                            if (it.id == itemId) {
                                it.copy(pending = false, ok = result.ok, detail = it.detail + "\n\n" + result.output.take(4000))
                            } else {
                                it
                            }
                        })
                    }
                    if (!result.ok) {
                        _state.update { s ->
                            s.copy(
                                messages = s.messages + UiMessage(
                                    role = "error",
                                    text = "${call.function.name} failed: ${result.output.take(600)}",
                                    error = true,
                                ),
                                running = false,
                            )
                        }
                        return
                    }
                }
            }
            if (step >= MAX_STEPS) {
                _state.update {
                    it.copy(messages = it.messages + UiMessage(role = "error", text = "Stopped after $MAX_STEPS steps.", error = true))
                }
            }
            _state.update { it.copy(running = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    messages = it.messages + UiMessage(role = "error", text = e.message ?: e.toString(), error = true),
                    running = false,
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
