package ai.freein.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * A send that fails on the endpoint's side is retried, and a refusal is not.
 *
 * The rule the test exists for is the one that is easy to get wrong: a retry that arrives after the
 * first attempt actually succeeded must not produce a second answer or a second stored turn. That is
 * why the turn's id is generated once, when the person presses send, and sent again on every
 * attempt - and why both attempts here are checked for the same id.
 */
@RunWith(AndroidJUnit4::class)
class RetryTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var server: MockWebServer
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val chatCalls = AtomicInteger(0)
    private val messageIds = Collections.synchronizedList(mutableListOf<String>())

    @Before
    fun setUp() {
        clearStoredChats()
        server = MockWebServer()
        server.start()

        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("freein", Context.MODE_PRIVATE)
            .edit().putString("invite", "TEST-INVITE").apply()
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
        runCatching { server.shutdown() }
    }

    private fun start() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
            .putExtra(MainActivity.EXTRA_API_KEY, "test-key")
        scenario = ActivityScenario.launch(intent)
        // Wait for the whole composer, not just the field: the send button is a separate node and
        // it arrives with the same frame. Waiting only for the field let a test click a button the
        // rule had not composed yet, which fails as "no compose hierarchies found" rather than as
        // the thing being tested.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("send").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun send(text: String) {
        // The rule can lose the hierarchy between start() and here if the activity is rebuilt;
        // wait for it again rather than clicking into nothing.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("send").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("input").performTextInput(text)
        compose.hideKeyboard()
        compose.onNodeWithTag("send").performClick()
    }

    /** The turn id the app sent, if any, on this request. */
    private fun record(request: RecordedRequest): String {
        val id = request.getHeader("x-freein-msg-id").orEmpty()
        if (id.isNotBlank()) messageIds.add(id)
        return id
    }

    @Test
    fun aServerErrorIsRetriedOnceWithTheSameTurnId() {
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
                        record(request)
                        when (chatCalls.getAndIncrement()) {
                            // The endpoint's own fault: worth exactly one more attempt.
                            0 -> MockResponse()
                                .setResponseCode(500)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"error":"freein had a problem on its side"}""")

                            else -> MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "text/event-stream")
                                .setBody(sse(textChunk("answered on the second attempt")))
                        }
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        start()
        send("is this thing on")

        compose.waitUntil(30_000) {
            compose.onAllNodesWithText("answered on the second attempt", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals("the 500 was not retried, or was retried more than once", 2, chatCalls.get())
        val ids = synchronized(messageIds) { messageIds.toList() }
        assertEquals("the retry did not carry the turn id", 2, ids.size)
        assertEquals("the two attempts carried different ids, so the endpoint cannot dedupe them", ids[0], ids[1])
        // One question, one answer: a retry must not leave a second turn behind.
        assertEquals(
            "the retry left a second copy of the question on the screen",
            1,
            compose.onAllNodesWithText("is this thing on", substring = true).fetchSemanticsNodes().size,
        )
        shot("85-retry-after-500")
    }

    @Test
    fun aRefusalIsNotRetried() {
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
                        record(request)
                        chatCalls.incrementAndGet()
                        // A client bug: the same id with different words. It must fail loudly, not resend.
                        MockResponse()
                            .setResponseCode(409)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"ok":false,"code":"msg_id_reused","error":"this message id was already used for different words"}""")
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        start()
        send("this one is a refusal")

        compose.waitUntil(20_000) { chatCalls.get() >= 1 }
        // Give a retry, if there were going to be one, time to happen.
        Thread.sleep(2_500)
        assertEquals("a 4xx was retried; a refusal is an answer, not a failure to repeat", 1, chatCalls.get())
        // The endpoint's own sentence is printable ASCII, so the app shows it as written rather than
        // replacing it: that is the Failures gate working, and it is what the person reads.
        assertTrue(
            "the refusal was not shown to the person",
            compose.onAllNodesWithText("already used for different words", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        // And their message is still on the screen to send again: a refusal is not a reason to lose it.
        assertTrue(
            "the message was taken off the screen by the refusal",
            compose.onAllNodesWithText("this one is a refusal", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        shot("86-refusal-not-retried")
    }

    private fun sse(vararg chunks: String): String =
        chunks.joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n"

    private fun textChunk(text: String): String =
        """{"choices":[{"delta":{"content":${quote(text)}}}]}"""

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
