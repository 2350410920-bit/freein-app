package ai.freein.app.net

import ai.freein.app.AppSettings
import ai.freein.app.agent.Tools
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The request the app actually puts on the wire, read back as JSON.
 *
 * Ash's phone answered every turn that carried tools with "Invalid discriminator value. Expected
 * 'function' | 'custom'". The tools were going out as {"function":{...}} with no discriminator,
 * because kotlinx.serialization leaves a property that holds its declared default out of the JSON -
 * and `ToolDef.type` is declared as "function". The endpoint parses the OpenAI shape, so a missing
 * `type` fails the whole request before a model sees it.
 *
 * These assertions are on the serialized body, not on the Kotlin objects: the objects were always
 * right, which is exactly why nothing caught this.
 */
class ChatPayloadTest {

    private val settings = AppSettings(model = "auto")

    private fun payload(
        messages: List<ChatMessage> = listOf(ChatMessage(role = "user", content = "hi")),
        tools: List<ToolDef> = Tools.defs,
    ): JsonObject = Json.parseToJsonElement(FreeinClient().chatPayload(settings, messages, tools)).jsonObject

    @Test
    fun everyToolCarriesItsTypeDiscriminator() {
        val tools = payload().getValue("tools").jsonArray
        assertEquals("the app sends the four workspace tools", 4, tools.size)
        for (tool in tools) {
            val obj = tool.jsonObject
            assertEquals(
                "a tool without type 'function' is refused by the gateway: $obj",
                "function",
                obj["type"]?.jsonPrimitive?.content,
            )
            val fn = obj.getValue("function").jsonObject
            assertTrue("a tool needs a name", fn["name"]?.jsonPrimitive?.content?.isNotBlank() == true)
            assertTrue("a tool needs a description", fn["description"]?.jsonPrimitive?.content?.isNotBlank() == true)
            assertEquals(
                "parameters must be a JSON schema object",
                "object",
                fn.getValue("parameters").jsonObject["type"]?.jsonPrimitive?.content,
            )
        }
    }

    @Test
    fun nothingIsInTheAnthropicShape() {
        val body = FreeinClient().chatPayload(settings, listOf(ChatMessage(role = "user", content = "hi")), Tools.defs)
        assertFalse("input_schema is the Anthropic key and the gateway does not read it", body.contains("input_schema"))
        // A tool entry with name at its own level is the other Anthropic shape.
        for (tool in payload().getValue("tools").jsonArray) {
            val obj = tool.jsonObject
            assertFalse("a bare tool object is the Anthropic shape: $obj", obj.containsKey("name"))
            assertFalse("a bare tool object is the Anthropic shape: $obj", obj.containsKey("input_schema"))
        }
    }

    @Test
    fun toolChoiceIsAuto() {
        assertEquals("auto", payload()["tool_choice"]?.jsonPrimitive?.content)
    }

    @Test
    fun aTurnWithoutToolsSendsNoToolsField() {
        val body = payload(tools = emptyList())
        assertFalse("an empty tools array is not the same as no tools", body.containsKey("tools"))
        assertFalse(body.containsKey("tool_choice"))
        assertEquals("hi", body.getValue("messages").jsonArray[0].jsonObject["content"]?.jsonPrimitive?.content)
    }

    @Test
    fun anAssistantToolCallKeepsItsTypeAndAToolResultKeepsItsId() {
        val messages = listOf(
            ChatMessage(role = "user", content = "read notes.txt"),
            ChatMessage(
                role = "assistant",
                tool_calls = listOf(
                    ToolCall(id = "call_1", function = FunctionCall(name = "read_file", arguments = "{\"path\":\"notes.txt\"}")),
                ),
            ),
            ChatMessage(role = "tool", content = "bread", tool_call_id = "call_1"),
        )
        val sent = payload(messages = messages, tools = emptyList()).getValue("messages").jsonArray
        val call = sent[1].jsonObject.getValue("tool_calls").jsonArray[0].jsonObject
        assertEquals("function", call["type"]?.jsonPrimitive?.content)
        assertEquals("call_1", call["id"]?.jsonPrimitive?.content)
        assertEquals("read_file", call.getValue("function").jsonObject["name"]?.jsonPrimitive?.content)
        // The id is what pairs the result with the call; without it the endpoint rejects the turn.
        assertEquals("call_1", sent[2].jsonObject["tool_call_id"]?.jsonPrimitive?.content)
        assertEquals("tool", sent[2].jsonObject["role"]?.jsonPrimitive?.content)
    }
}
