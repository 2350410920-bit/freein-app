package ai.freein.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * A tool that fails must not end the turn.
 *
 * The failure goes back to the model as something it can read - what was attempted and what came
 * back - and the loop continues so it can work around it. The person sees the answer the model
 * produced afterwards, not the tool's error, and the failed step is still there behind the answer's
 * door with its own mark.
 */
@RunWith(AndroidJUnit4::class)
class ToolFailureTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var server: MockWebServer
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val chatCalls = AtomicInteger(0)
    // The tool results the app sent back to the model, so the test can read what it was told.
    private val toolResults = java.util.Collections.synchronizedList(mutableListOf<String>())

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
                        .setBody("""{"ok":true,"token":"fi_s_testtoken"}""")

                    path.endsWith("/models") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"data":[{"id":"auto","label":"auto"}]}""")

                    path.endsWith("/chat/completions") -> {
                        val body = request.body.readUtf8()
                        // Every tool result the app hands back, for the assertions below.
                        Regex("\"role\":\"tool\"[^}]*\"content\":\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(body)
                            .forEach { toolResults.add(it.groupValues[1]) }
                        val reply = when (chatCalls.getAndIncrement()) {
                            // A file that is not there: the tool fails, and the model is told so.
                            0 -> sse(
                                textChunk("I will read the list."),
                                toolCall("call_1", "read_file", """{"path":"not-there.txt"}"""),
                            )
                            // The model's second attempt, after reading the failure.
                            else -> sse(textChunk("That file is not there, so I stopped looking for it. The workspace only has notes.txt."))
                        }
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "text/event-stream")
                            .setBody(reply)
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()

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
    fun aFailingToolDoesNotEndTheTurn() {
        compose.onNodeWithTag("input").performTextInput("read not-there.txt")
        compose.hideKeyboard()
        compose.onNodeWithTag("send").performClick()

        // The turn goes on: the model's second answer arrives after the tool failed.
        compose.waitUntil(30_000) {
            runCatching {
                compose.onNodeWithTag("chat").performScrollToNode(
                    androidx.compose.ui.test.hasText("The workspace only has notes.txt", substring = true),
                )
                compose.onAllNodesWithText("The workspace only has notes.txt", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        shot("83-after-tool-failure")

        // The failure went back to the model as words it can use, not as a blob.
        val told = synchronized(toolResults) { toolResults.joinToString("\n---\n") }
        assertTrue("the model was never told the tool failed: $told", told.contains("read_file tool failed"))
        assertTrue("the model was not told what was attempted: $told", told.contains("What was attempted"))
        assertTrue("the model was not told what came back: $told", told.contains("What came back"))

        // And the person's screen shows the answer, not the tool's error.
        assertEquals(
            "a tool failure was shown to the person as an error message",
            0,
            compose.onAllNodesWithText("read_file failed", substring = true).fetchSemanticsNodes().size,
        )

        // The failed step is still recorded, behind the answer's door.
        compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("turn-activity"))
        compose.onAllNodesWithTag("turn-activity").onLast().performClick()
        // The mark lives inside the card's merged clickable subtree, so it is only visible in the
        // unmerged tree.
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("tool-failed", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("activity-read_file"))
        compose.waitForIdle()
        Thread.sleep(400)
        compose.onAllNodesWithTag("tool-failed", useUnmergedTree = true)[0].assertIsDisplayed()
        shot("84-failed-step")
    }

    private fun sse(vararg chunks: String): String =
        chunks.joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n"

    private fun textChunk(text: String): String =
        """{"choices":[{"delta":{"content":${quote(text)}}}]}"""

    private fun toolCall(id: String, name: String, args: String): String =
        """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"$id","type":"function","function":{"name":"$name","arguments":${quote(args)}}}]}}]}"""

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
