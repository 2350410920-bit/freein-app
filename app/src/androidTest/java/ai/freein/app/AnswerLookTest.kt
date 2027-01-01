package ai.freein.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * What a turn looks like on the screen: the tool calls as one line each, and the answer read as
 * formatting rather than as markdown source.
 *
 * Runs the real app against a local OpenAI-compatible mock. The mock speaks the endpoint's label
 * protocol - `x-freein-tool-labels: 1` in, `freein_label` back on the call - so the heading on the
 * tool line is the model's own line and not the app's fallback, which is the thing that was asked
 * for. The answer it streams is the markdown Ash was reading raw: bold, a list, a six-column table
 * and a command.
 */
@RunWith(AndroidJUnit4::class)
class AnswerLookTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var server: MockWebServer
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val chatCalls = AtomicInteger(0)
    private val labelHeaders = java.util.Collections.synchronizedList(mutableListOf<String>())

    // The model's own line, in Thai: his locale, not the app's English fallback.
    private val modelLabel = "อ่านไฟล์บันทึก"

    @Before
    fun setUp() {
        clearStoredChats()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/api/app/claim") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"ok\":true,\"token\":\"fi_s_testtoken\"}")

                    path.endsWith("/models") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"data":[{"id":"auto","label":"auto"}]}""")

                    path.endsWith("/chat/completions") -> {
                        labelHeaders.add(request.getHeader("x-freein-tool-labels").orEmpty())
                        when (chatCalls.getAndIncrement()) {
                            0 -> sse(
                                textChunk("Let me look."),
                                labelledToolCall("call_1", "read_file", """{"path":"notes.txt"}""", modelLabel),
                            )
                            1 -> sse(
                                labelledToolCall(
                                    "call_2",
                                    "write_file",
                                    """{"path":"notes.txt","content":"Shopping list\n- coffee\n- oat milk\n- bread\n"}""",
                                    "เพิ่มขนมปังในรายการ",
                                ),
                            )
                            else -> sse(textChunk(ANSWER))
                        }.let { body ->
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "text/event-stream")
                                .setBody(body)
                        }
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()

        val workspace = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "workspace")
        workspace.mkdirs()
        File(workspace, "notes.txt").writeText("Shopping list\n- coffee\n- oat milk\n")

        // Defaults, untouched: auto-approve is on, so a step that changes a file must run with no
        // dialog at all. This suite is where that default is proved on a real screen.
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("freein", Context.MODE_PRIVATE)
            .edit().putString("invite", "TEST-INVITE").apply()

        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
            .putExtra(MainActivity.EXTRA_API_KEY, "test-key")
        scenario = ActivityScenario.launch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
        runCatching { server.shutdown() }
    }

    @Test
    fun aToolCallIsOneLineAndTheAnswerIsFormatted() {
        compose.onNodeWithTag("input").performTextInput("summarise notes.txt")
        compose.hideKeyboard()
        compose.onNodeWithTag("send").performClick()

        // 1. Nothing about the agent's work is in the conversation: the chat is the answer.
        compose.waitUntil(30_000) {
            runCatching {
                compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("answer"))
                compose.onAllNodesWithTag("answer").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.waitForIdle()
        Thread.sleep(400)
        assertTrue(
            "agent activity must not be in the conversation at all",
            compose.onAllNodesWithTag("activity-read_file").fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "a one-question conversation must not carry a sponsor line",
            compose.onAllNodesWithTag("sponsored").fetchSemanticsNodes().isEmpty(),
        )
        shot("70-turn-closed")

        // 2. One small line under the answer opens this turn's steps, at reading size.
        compose.waitUntil(15_000) {
            runCatching {
                compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("turn-activity"))
                compose.onAllNodesWithTag("turn-activity").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.onAllNodesWithTag("turn-activity").onLast().performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("activity-read_file").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        Thread.sleep(600)
        assertTrue(
            "the model's own heading should be on the opened step, not the app's title",
            compose.onAllNodesWithText(modelLabel, substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "the opened step has to show its output",
            compose.onAllNodesWithTag("tool-detail", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )
        // Scroll the opened steps into view before the frame: the door sits at the bottom of a long
        // answer, so the steps it just opened are below the fold.
        compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("activity-read_file"))
        compose.waitForIdle()
        Thread.sleep(400)
        shot("71-turn-open")
        compose.onAllNodesWithTag("turn-activity").onLast().performClick()

        // 3. The answer: bold without asterisks, a wide table as rows, the command as a card.
        compose.waitUntil(30_000) {
            runCatching {
                compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("answer"))
                compose.onAllNodesWithTag("answer").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        Thread.sleep(800)
        shot("72-answer")

        assertTrue(
            "the asterisks should be gone: they are formatting, not text",
            compose.onAllNodesWithText("**", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "a six-column table has to be laid out as rows on a phone",
            compose.onAllNodesWithTag("table-rows", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "a closed fence is a code block with a copy button",
            compose.onAllNodesWithTag("code-block", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "the app has to opt in to labels on every request",
            labelHeaders.isNotEmpty() && labelHeaders.all { it == "1" },
        )
        // The write ran by itself: no dialog was ever shown, and the file on disk is changed. This
        // is the auto-approve default proved end to end rather than only in the setting's logic.
        assertTrue(
            "auto-approve is on by default, so no approval dialog should ever appear",
            compose.onAllNodesWithTag("approve", useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "the write should have happened without a prompt",
            File(
                File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "workspace"),
                "notes.txt",
            ).readText().contains("- bread"),
        )
        // The write ran by itself too, and it is in the same turn's door.
        compose.waitUntil(15_000) {
            runCatching {
                compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("turn-activity"))
                compose.onAllNodesWithTag("turn-activity").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        // Open it once, outside the retry: a click inside the loop toggles the door shut again on
        // every failed attempt.
        compose.onAllNodesWithTag("turn-activity").onLast().performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("activity-write_file").fetchSemanticsNodes().isNotEmpty()
        }
        shot("74-write-step")

        compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("code-block"))
        Thread.sleep(400)
        shot("73-answer-code")

        // His message and the answer in one frame: the two boxes side by side is the thing being
        // checked, and the answer is long enough that they are never both on screen by accident.
        runCatching {
            compose.onNodeWithTag("chat").performScrollToNode(hasText("summarise notes.txt", substring = true))
            Thread.sleep(400)
        }
        shot("75-thread")
    }

    private val ANSWER = """
        ## Notes

        Your list has **coffee**, oat milk and bread. Three things stand out:

        - the coffee is the **only** thing bought twice
        - oat milk is running low
        - bread is a maybe

        | item | qty | shop | aisle | price | note |
        |---|---|---|---|---|---|
        | coffee | 2 | Big C | 4 | ฿120 | buy one get one |
        | oat milk | 1 | Big C | 7 | ฿89 | low |
        | bread | 1 | Tops | 2 | ฿45 | maybe |

        To check it yourself:

        ```
        curl -s https://freein.ai/v1/models -H "Authorization: Bearer ${'$'}KEY"
        ```
    """.trimIndent()

    private fun sse(vararg chunks: String): String =
        chunks.joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n"

    private fun textChunk(text: String): String =
        """{"choices":[{"delta":{"content":${quote(text)}}}]}"""

    private fun labelledToolCall(id: String, name: String, args: String, label: String): String =
        """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"$id","type":"function","function":{"name":"$name","arguments":${quote(args)}},"freein_label":${quote(label)}}]}}]}"""

    private fun quote(value: String): String {
        val out = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> out.append(ch)
            }
        }
        return out.append("\"").toString()
    }

    private fun shot(name: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "shots")
        dir.mkdirs()
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
