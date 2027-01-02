package ai.freein.app.net

import ai.freein.app.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * An HTTP refusal, kept as its parts rather than folded into a string: the screen needs the status
 * to decide whether this is worth one retry (an expired invite session) and the body only to read
 * the endpoint's own sentence out of it.
 */
class HttpRefusal(val code: Int, val body: String) : IOException("HTTP $code")

@Serializable
data class FunctionCall(val name: String, val arguments: String = "{}")

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
data class ToolCall(
    val id: String = "",
    val type: String = "function",
    val function: FunctionCall,
    // The model's own one-line heading for this call, when the endpoint asks it for one. Empty
    // means it did not write one and the app shows its own title instead.
    //
    // Never encoded: this field exists because the endpoint sends it, and a tool call is also sent
    // back to the endpoint in the next request's history. A gateway that already refuses an unknown
    // discriminator is not the place to find out it also refuses an unknown field.
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val freein_label: String = "",
)

@Serializable
data class ChatMessage(
    val role: String,
    val content: String? = null,
    val tool_calls: List<ToolCall>? = null,
    val tool_call_id: String? = null,
)

@Serializable
data class ToolDef(val type: String = "function", val function: FunctionDef)

@Serializable
data class FunctionDef(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

@Serializable
data class ModelInfo(val id: String, val label: String? = null)

@Serializable
data class ModelList(val data: List<ModelInfo> = emptyList())

sealed interface StreamEvent {
    data class Text(val delta: String) : StreamEvent
    data class ToolCalls(val calls: List<ToolCall>) : StreamEvent
    data object Done : StreamEvent
}

@Serializable
private data class StreamChunk(val choices: List<StreamChoice> = emptyList())

@Serializable
private data class StreamChoice(val delta: Delta = Delta(), val finish_reason: String? = null)

@Serializable
private data class Delta(val content: String? = null, val tool_calls: List<ToolCallDelta>? = null)

@Serializable
private data class ToolCallDelta(
    val index: Int = 0,
    val id: String? = null,
    val function: FunctionDelta? = null,
    // The label travels with the call it describes, which is where the endpoint puts it.
    val freein_label: String? = null,
)

@Serializable
private data class FunctionDelta(val name: String? = null, val arguments: String? = null)

/** One conversation as the server's memory lists it: enough for Recent without fetching a thread. */
data class ServerThread(
    val id: String,
    val title: String,
    val messages: Int,
    val updatedAt: Long,
)

/** One message as the server's memory holds it. The id is the one the phone generated. */
data class ServerMessage(val id: String, val role: String, val text: String, val ts: Long)

/** A page of one thread: newest first, with the cursor for the next older page. */
data class ThreadPage(val messages: List<ServerMessage>, val nextBefore: Long?)

/**
 * Talks to any OpenAI-compatible endpoint. Nothing is hard-coded beyond the URL the user
 * configures: models come from GET /models and chat from POST /chat/completions.
 */
class FreeinClient {

    // encodeDefaults matters here, and it is not a style choice. `ToolDef.type` is declared with
    // the default "function", and kotlinx.serialization leaves a property that holds its default out
    // of the JSON unless this is on - so every tool went out as {"function":{...}} with no
    // discriminator, and the gateway rejected the whole request with "Invalid discriminator value.
    // Expected 'function' | 'custom'". A default that carries meaning has to be on the wire.
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    // One client for the whole app: it carries the invite session's cookie, so the claim and the
    // chat that follows it are the same session rather than two strangers.
    private val client = Session.client

    suspend fun listModels(settings: AppSettings): List<ModelInfo> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(endpoint(settings.baseUrl, "models"))
            .header("Authorization", "Bearer ${Session.credential(settings.apiKey, settings.sessionToken)}")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw HttpRefusal(response.code, body)
            json.decodeFromString(ModelList.serializer(), body).data
        }
    }

    /**
     * The body of a chat request, built in one place so it can be read back and checked. The shape
     * is the OpenAI one, which is what the endpoint parses: tools are
     * `{"type":"function","function":{"name","description","parameters"}}` and tool_choice is
     * "auto". Anything Anthropic-shaped here (input_schema, a bare tool object) is refused by the
     * gateway before a model sees it.
     */
    internal fun chatPayload(
        settings: AppSettings,
        messages: List<ChatMessage>,
        tools: List<ToolDef>,
    ): String = buildJsonObject {
        put("model", settings.model)
        put("stream", true)
        putJsonArray("messages") {
            for (message in messages) add(json.encodeToJsonElement(ChatMessage.serializer(), message))
        }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                for (tool in tools) add(json.encodeToJsonElement(ToolDef.serializer(), tool))
            }
            put("tool_choice", "auto")
        }
    }.toString()

    fun stream(
        settings: AppSettings,
        messages: List<ChatMessage>,
        tools: List<ToolDef>,
        /**
         * The turn's own id, generated once when the person pressed send. Sent on every attempt,
         * including a retry, so an endpoint that dedupes can recognise the repeat instead of
         * queueing the same question twice. Null on paths that are not a person's message.
         */
        messageId: String? = null,
    ): Flow<StreamEvent> = flow {
        val payload = chatPayload(settings, messages, tools)

        val request = Request.Builder()
            .url(endpoint(settings.baseUrl, "chat/completions"))
            .header("Authorization", "Bearer ${Session.credential(settings.apiKey, settings.sessionToken)}")
            .header("Accept", "text/event-stream")
            .header("x-freein-tool-labels", "1")
            .header("x-freein-lang", language())
            .apply { if (!messageId.isNullOrBlank()) header("x-freein-msg-id", messageId) }
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            val body = response.body?.string().orEmpty()
            response.close()
            throw HttpRefusal(response.code, body)
        }

        val calls = LinkedHashMap<Int, MutableCall>()
        response.use { resp ->
            val source = resp.body?.source() ?: throw IOException("chat: empty response body")
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (line.isBlank() || !line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") break
                val chunk = try {
                    json.decodeFromString(StreamChunk.serializer(), data)
                } catch (e: Exception) {
                    continue
                }
                for (choice in chunk.choices) {
                    choice.delta.content?.let { text -> if (text.isNotEmpty()) emit(StreamEvent.Text(text)) }
                    for (delta in choice.delta.tool_calls.orEmpty()) {
                        val acc = calls.getOrPut(delta.index) { MutableCall() }
                        delta.id?.let { acc.id = it }
                        delta.function?.name?.let { acc.name = it }
                        delta.function?.arguments?.let { acc.arguments.append(it) }
                        // Beside id and function on the call, never inside function: arguments is
                        // clean JSON and never carries the label.
                        delta.freein_label?.let { acc.label = it }
                    }
                }
            }
        }

        if (calls.isNotEmpty()) {
            val ready = calls.entries.sortedBy { it.key }.map { (_, value) ->
                ToolCall(
                    id = value.id.ifEmpty { "call_${value.name}" },
                    function = FunctionCall(name = value.name, arguments = value.arguments.toString()),
                    freein_label = value.label,
                )
            }
            emit(StreamEvent.ToolCalls(ready))
        }
        emit(StreamEvent.Done)
    }.flowOn(Dispatchers.IO)

    private class MutableCall {
        var id: String = ""
        var name: String = ""
        var label: String = ""
        val arguments = StringBuilder()
    }

    /**
     * The language the tool lines should come back in: the app's own locale, so the model writes
     * its one-line heading in the language the person reads. Not translated afterwards - the
     * model's line is used as it comes.
     */

    /**
     * Writes one message to the server's memory.
     *
     * The id is generated on the phone and kept in the local store, so the phone and the server
     * name the same message. That is what makes the write safe to retry: the server keeps the id
     * and answers {"created":false,"duplicate":true} for one it already has, so a connection that
     * drops after the write landed cannot put the turn in twice. A message with no thread lands in
     * a thread called main, so nothing sent from here is ever unreadable.
     */
    suspend fun appendMemory(
        settings: AppSettings,
        id: String,
        thread: String,
        role: String,
        text: String,
        ts: Long,
    ): Boolean = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("id", id)
            put("thread", thread)
            put("role", role)
            put("text", text)
            put("ts", ts)
        }
        val request = Request.Builder()
            .url(endpoint(settings.baseUrl, "memory/append"))
            .header("Authorization", "Bearer ${Session.credential(settings.apiKey, settings.sessionToken)}")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw HttpRefusal(response.code, body)
            true
        }
    }

    /** The conversations the server holds, newest activity first, for Recent. */
    suspend fun memoryThreads(settings: AppSettings): List<ServerThread> = withContext(Dispatchers.IO) {
        val root = runCatching { json.parseToJsonElement(get(settings, "memory/threads")).jsonObject }.getOrNull()
            ?: return@withContext emptyList()
        (root["data"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            ServerThread(
                id = id,
                title = o.str("title").orEmpty(),
                messages = (o.num("messages") ?: 0L).toInt(),
                updatedAt = o.num("updated_at") ?: 0L,
            )
        }
    }

    /**
     * One thread's messages, newest first. [before] is the cursor from the previous page, which is
     * a timestamp rather than an offset, so a message arriving mid-read cannot shift what the next
     * page contains. A null [ThreadPage.nextBefore] means the thread is exhausted.
     */
    suspend fun memoryThread(
        settings: AppSettings,
        id: String,
        before: Long? = null,
        limit: Int = 50,
    ): ThreadPage = withContext(Dispatchers.IO) {
        val path = buildString {
            append("memory/thread?id=").append(URLEncoder.encode(id, "UTF-8"))
            append("&limit=").append(limit)
            if (before != null) append("&before=").append(before)
        }
        val root = runCatching { json.parseToJsonElement(get(settings, path)).jsonObject }.getOrNull()
            ?: return@withContext ThreadPage(emptyList(), null)
        // "data" is what the list endpoints use; the thread endpoint has also answered with
        // "messages" while it was being built, so both are read rather than one guessed at.
        val rows = (root["data"] as? JsonArray) ?: (root["messages"] as? JsonArray) ?: JsonArray(emptyList())
        val messages = rows.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            ServerMessage(
                id = o.str("id").orEmpty(),
                role = o.str("role").orEmpty(),
                text = o.str("text").orEmpty(),
                ts = o.num("ts") ?: 0L,
            )
        }
        ThreadPage(messages, root.num("next_before"))
    }

    /** A GET that returns the body, or throws [HttpRefusal] with the endpoint's own sentence in it. */
    private fun get(settings: AppSettings, path: String): String {
        val request = Request.Builder()
            .url(endpoint(settings.baseUrl, path))
            .header("Authorization", "Bearer ${Session.credential(settings.apiKey, settings.sessionToken)}")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw HttpRefusal(response.code, body)
            return body
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.num(key: String): Long? = (this[key] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()

    private fun language(): String =
        java.util.Locale.getDefault().language.ifBlank { "en" }

    private fun endpoint(baseUrl: String, path: String): String =
        baseUrl.trim().trimEnd('/') + "/" + path
}
