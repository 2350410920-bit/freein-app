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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class FunctionCall(val name: String, val arguments: String = "{}")

@Serializable
data class ToolCall(
    val id: String = "",
    val type: String = "function",
    val function: FunctionCall,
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
)

@Serializable
private data class FunctionDelta(val name: String? = null, val arguments: String? = null)

/**
 * Talks to any OpenAI-compatible endpoint. Nothing is hard-coded beyond the URL the user
 * configures: models come from GET /models and chat from POST /chat/completions.
 */
class FreeinClient {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        // Ninety seconds of silence ends the turn. Without it a stalled upstream is
        // indistinguishable from a slow answer and the screen waits forever.
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun listModels(settings: AppSettings): List<ModelInfo> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(endpoint(settings.baseUrl, "models"))
            .header("Authorization", "Bearer ${settings.apiKey}")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("models: HTTP ${response.code} ${body.take(300)}")
            json.decodeFromString(ModelList.serializer(), body).data
        }
    }

    fun stream(
        settings: AppSettings,
        messages: List<ChatMessage>,
        tools: List<ToolDef>,
    ): Flow<StreamEvent> = flow {
        val payload = buildJsonObject {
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

        val request = Request.Builder()
            .url(endpoint(settings.baseUrl, "chat/completions"))
            .header("Authorization", "Bearer ${settings.apiKey}")
            .header("Accept", "text/event-stream")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            val body = response.body?.string().orEmpty()
            response.close()
            throw IOException("chat: HTTP ${response.code} ${body.take(500)}")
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
                    }
                }
            }
        }

        if (calls.isNotEmpty()) {
            val ready = calls.entries.sortedBy { it.key }.map { (_, value) ->
                ToolCall(
                    id = value.id.ifEmpty { "call_${value.name}" },
                    function = FunctionCall(name = value.name, arguments = value.arguments.toString()),
                )
            }
            emit(StreamEvent.ToolCalls(ready))
        }
        emit(StreamEvent.Done)
    }.flowOn(Dispatchers.IO)

    private class MutableCall {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()
    }

    private fun endpoint(baseUrl: String, path: String): String =
        baseUrl.trim().trimEnd('/') + "/" + path
}
