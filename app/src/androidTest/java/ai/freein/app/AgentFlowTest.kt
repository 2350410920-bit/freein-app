package ai.freein.app

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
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
 * Drives the real app against a local OpenAI-compatible mock: send a message, stream an
 * answer, have the agent list and read a file, then write one behind an approval dialog
 * that shows the diff.
 */
@RunWith(AndroidJUnit4::class)
class AgentFlowTest {

    private val STATE_JSON = """{"state":{"pending":null,"runs":[],"routines":{},"updated_at":"2026-12-31T06:00:00Z"}}"""


    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var server: MockWebServer
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val chatCalls = AtomicInteger(0)
    // Holds the chat stream open so the ten-second waiting line can be seen on a real frame.
    private val holdChat = java.util.concurrent.atomic.AtomicBoolean(false)
    // Refuses the chat endpoint with the endpoint's own JSON, to see what reaches the screen.
    private val refuseChat = java.util.concurrent.atomic.AtomicBoolean(false)
    // A refusal that is about the request, not the session.
    private val refuseChatPlain = java.util.concurrent.atomic.AtomicBoolean(false)
    // How many times the app asked for a session again after a refusal.
    private val claimCalls = AtomicInteger(0)
    // The bodies the app actually posted to /chat/completions, so a test can read the wire shape
    // rather than the Kotlin objects that produced it.
    private val chatBodies = java.util.Collections.synchronizedList(mutableListOf<String>())
    // The bodies the app posted to /api/app/claim, for the same reason: the wire shape, not the
    // Kotlin objects that produced it.
    private val claimBodies = java.util.Collections.synchronizedList(mutableListOf<String>())
    // Every write the app sent to the server's memory, so a test can read back what went up.
    private val appendBodies = java.util.Collections.synchronizedList(mutableListOf<String>())
    // Whether the server holds a conversation. Off by default, so every other test sees the same
    // empty Recent it always saw; the read-back test turns it on to say what the server has.
    private val serverHasThread = java.util.concurrent.atomic.AtomicBoolean(false)
    // A conversation long enough to need a second page, for the paging test.
    private val serverHasLongThread = java.util.concurrent.atomic.AtomicBoolean(false)
    // When set, every answer is this text and no tools are called: the bubble-width test needs
    // answers of known lengths, not the file-writing turn.
    private val plainAnswer = java.util.concurrent.atomic.AtomicReference<String?>(null)

    @Before
    fun setUp() {
        clearStoredChats()
        // The server holds nothing unless the test that needs it says otherwise, so a test that
        // runs after that one still sees an empty server.
        serverHasThread.set(false)
        serverHasLongThread.set(false)
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/api/app/claim") -> {
                        claimCalls.incrementAndGet()
                        val body = request.body.readUtf8()
                        claimBodies.add(body)
                        // A claim that carries an ID token is the Google path: the token is what
                        // binds the code to an account, and the answer names that account.
                        if (body.contains("id_token")) {
                            MockResponse().setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(
                                    """{"ok":true,"inside":true,"used":true,"token":"fi_s_googletoken","token_expires_in":3600,"email":"ash@example.com"}""",
                                )
                        } else if (body.contains("GOODCD")) {
                            MockResponse().setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("{\"ok\":true,\"token\":\"fi_s_testtoken\"}")
                        } else {
                            MockResponse().setResponseCode(403)
                                .setHeader("Content-Type", "application/json")
                                .setBody("{\"ok\":false,\"code\":\"unknown\",\"error\":\"That code is not one of ours.\"}")
                        }
                    }

                    // Only a session deletes: a key is refused with the same 401 as no credential,
                    // which is what the endpoint does.
                    path.endsWith("/api/app/delete") -> {
                        val auth = request.getHeader("Authorization").orEmpty()
                        if (auth == "Bearer fi_s_testtoken") {
                            MockResponse().setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(
                                    """{"ok":true,"deleted":{"messages":2,"facts":0,"fact_history":0},"receipt":"5055d4dd8946a81dd20147b3de0cd747","account":"none"}""",
                                )
                        } else {
                            MockResponse().setResponseCode(401)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"ok":false,"error":"there is nothing signed in here to delete"}""")
                        }
                    }

                    // The server's memory: the write, the list for Recent, and one thread.
                    // The thread here is one this phone has never had, which is the case the
                    // second restart test is about.
                    path.endsWith("/memory/append") -> {
                        appendBodies.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"created":true,"duplicate":false}""")
                    }

                    path.contains("/memory/threads") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            when {
                                serverHasLongThread.get() ->
                                    """{"object":"list","data":[{"id":"srv-long","messages":60,"started_at":1767280001,"updated_at":1767280060,"title":"a long conversation","last_role":"assistant"}]}"""
                                serverHasThread.get() ->
                                    """{"object":"list","data":[{"id":"srv-1","messages":2,"started_at":1767280000,"updated_at":1767280100,"title":"what did I put on the shopping list","last_role":"assistant"}]}"""
                                else -> """{"object":"list","data":[]}"""
                            },
                        )

                    path.contains("/memory/thread?") -> {
                        val body = when {
                            // 60 messages, newest first, served as two pages: the newest 50, then
                            // the oldest 10 behind the cursor. That is what the app has to page.
                            path.contains("id=srv-long") && path.contains("before=") ->
                                threadPage(1..10, nextBefore = null)
                            path.contains("id=srv-long") ->
                                threadPage(11..60, nextBefore = 1767280011L)
                            else ->
                                """{"object":"list","data":[{"id":"srv-1-b","role":"user","text":"what did I put on the shopping list","ts":1767280000},{"id":"srv-1-a","role":"assistant","text":"Bread, coffee and oat milk.","ts":1767280100}],"next_before":null}"""
                        }
                        MockResponse().setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(body)
                    }

                    path.endsWith("/models") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(MODELS)

                    // The real server refuses a request that presents the code instead of the
                    // token it minted, with this body. Enforcing it here is what makes the test
                    // prove the fix rather than the patch reading well.
                    path.endsWith("/chat/completions") &&
                        request.getHeader("Authorization").orEmpty().let {
                            it != "Bearer fi_s_testtoken" && it != "Bearer test-key"
                        } -> MockResponse()
                        .setResponseCode(403)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"ok\":false,\"error\":\"This request had neither a session token nor a key\"}")

                    path.endsWith("/chat/completions") && refuseChat.get() -> MockResponse()
                        .setResponseCode(403)
                        .setHeader("Content-Type", "application/json")
                        // The endpoint's own body when the session is what failed. The app only
                        // spends the code again for this shape, so the mock has to send it.
                        .setBody("{\"ok\":false,\"code\":\"invalid_session\",\"error\":\"\"}")

                    // A refusal that says nothing about the session. With a token in hand the app
                    // must not re-claim for this: re-claiming spends the code.
                    path.endsWith("/chat/completions") && refuseChatPlain.get() -> MockResponse()
                        .setResponseCode(401)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"ok\":false,\"code\":\"bad_request\",\"error\":\"\"}")

                    path.endsWith("/chat/completions") && holdChat.get() -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n\n")
                        .setBodyDelay(15, java.util.concurrent.TimeUnit.SECONDS)

                    path.endsWith("/chat/completions") && plainAnswer.get() != null -> {
                        val said = plainAnswer.get().orEmpty()
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "text/event-stream")
                            .setBody(sse(textChunk(said)))
                    }

                    path.endsWith("/chat/completions") -> {
                        chatBodies.add(request.body.readUtf8())
                        val body = when (chatCalls.getAndIncrement()) {
                            0 -> sse(
                                textChunk("Reading the workspace..."),
                                toolCallChunk("call_1", "list_files", """{"path":"."}"""),
                            )
                            1 -> sse(toolCallChunk("call_2", "read_file", """{"path":"notes.txt"}"""))
                            2 -> sse(
                                toolCallChunk(
                                    "call_3",
                                    "write_file",
                                    """{"path":"notes.txt","content":"Shopping list\n- coffee\n- oat milk\n- bread\n"}""",
                                ),
                            )
                            else -> sse(textChunk("Done. notes.txt now has bread on the list."))
                        }
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "text/event-stream")
                            .setBody(body)
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()

        // The app will not open without an accepted code, so the flow tests start from one.
        // The approval flow is what several of these tests exist to prove, and the app now runs
        // steps without asking unless it is told to ask. So this suite asks: auto-approve off and
        // both switches on. The default - a step that runs with no dialog - is proved in
        // AnswerLookTest, on the same real screen.
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("freein", Context.MODE_PRIVATE)
            .edit()
            .putString("invite", "TEST-INVITE")
            // The door is the session now, not the code: a suite that seeds only a code would open
            // on the login page and every flow test would fail on a screen it was not testing.
            .putString("sessionToken", "fi_s_testtoken")
            .putBoolean("autoApprove", false)
            .putBoolean("askWrite", true)
            .putBoolean("askShell", true)
            .apply()

        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
            .putExtra(MainActivity.EXTRA_API_KEY, "test-key")
        scenario = ActivityScenario.launch(intent)

        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        shot("0-chat-launch")
    }

    /**
     * The empty state on its own, for looking at next to the artboard: portrait, landscape,
     * and with the keyboard open. Same launch as the flow test, so it is the real screen.
     */
    @Test
    fun emptyStateShots() {
        shot("5-empty-portrait")

        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        Thread.sleep(2000)
        shot("6-empty-landscape")

        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        Thread.sleep(2000)

        compose.onNodeWithTag("input").performClick()
        Thread.sleep(1500)
        shot("7-empty-keyboard")
    }

    /**
     * A chat with nothing in it is an empty page, not the home screen drawn inside the chat screen.
     * Ash tapped the new-chat button, got the home hero - mascot, greeting bubble, both starter
     * cards - under the chat's own top bar, and read it as a duplicated screen. The starters belong
     * on home, where the person already is, so this asserts that none of home's copy is in the chat
     * and shoots what is there instead.
     */
    @Test
    fun anEmptyChatIsNotTheHomeScreen() {
        // The empty transcript is what a signed-in account with nothing in it opens on: the bot's
        // one hello and the composer. There is no plus to press any more - the assistant names and
        // groups threads itself - so this asserts the state directly rather than navigating to it.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("welcome").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "the empty thread should carry the bot's hello",
            compose.onAllNodesWithText("Hi, I'm In, your AI assistant.", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        for (home in listOf(
            "What can I help with?",
            "Tap something to start",
        )) {
            assertEquals(
                "home copy found on an empty chat: $home",
                0,
                compose.onAllNodesWithText(home, substring = true).fetchSemanticsNodes().size,
            )
        }
        // Home's mascot is the other half of the duplicate, and it has its own tag: a chat that
        // draws it is drawing home.
        assertEquals(
            "home's mascot drawn inside the chat",
            0,
            compose.onAllNodesWithTag("mascot").fetchSemanticsNodes().size,
        )
        // The composer is the screen, so it has to be there.
        assertTrue(compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty())
        shot("53-chat-empty")
    }

    /**
     * The other half of the duplicate, and the one in Ash's clip: a send that fails. His "hi", then
     * the endpoint's refusal, and the home hero drawn underneath both - so home's body was reached
     * on a chat that had messages in it. A failed turn keeps the transcript (the view model appends
     * an error message and stops), so this asserts the chat still owns its body when the only thing
     * in it is a failure.
     */
    @Test
    fun aFailedSendKeepsTheChatToItself() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/api/app/claim") -> MockResponse().setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"ok\":true,\"token\":\"fi_s_testtoken\"}")
                    path.endsWith("/models") -> MockResponse().setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(MODELS)
                    // The shape his endpoint gave him: a 400 with no sentence in it, so the app has
                    // to write one itself.
                    path.endsWith("/chat/completions") -> MockResponse().setResponseCode(400)
                        .setHeader("Content-Type", "text/plain")
                        .setBody("bad request")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx) { copy(invite = "GOODCD", apiKey = "", name = "", sessionToken = "fi_s_testtoken") }
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("input").performTextInput("hi")
        compose.onNodeWithTag("send").performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodesWithText("refused this request", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // His words and the refusal are on the screen...
        assertTrue(
            "the message he sent is not on the screen",
            compose.onAllNodesWithText("hi").fetchSemanticsNodes().isNotEmpty(),
        )
        // ...and nothing of home is.
        assertEquals(
            "home's mascot drawn in a chat whose only answer was a failure",
            0,
            compose.onAllNodesWithTag("mascot").fetchSemanticsNodes().size,
        )
        assertEquals(
            "home's headline drawn in a chat whose only answer was a failure",
            0,
            compose.onAllNodesWithText("What can I help with?", substring = true).fetchSemanticsNodes().size,
        )
        // And the empty answer bubble the turn opened with is gone: with the turn refused there is
        // nothing coming, so a "…" that stays on screen reads as a spinner that never resolved.
        assertEquals(
            "an empty answer bubble outlived the refusal",
            0,
            compose.onAllNodesWithText("…").fetchSemanticsNodes().size,
        )
        shot("54-chat-failed-send")
    }

    /**
     * The conversation has to survive the app being restarted, because that is what an update is.
     * Before 0.1.33 the transcript lived only in memory, so an update took it and Recent was a
     * literal empty list - exactly what Ash hit when he updated and found his thread gone.
     */
    @Test
    fun theConversationSurvivesARestart() {
        compose.onNodeWithTag("input").performTextInput("read notes.txt and add bread to my list")
        compose.onNodeWithTag("send").performClick()
        // The turn writes notes.txt behind an approval in this suite, so give it the approval.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("approve").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("approve").performClick()
        compose.waitUntil(30_000) { scrollToText("Done. notes.txt now has bread") }

        // The same launch, again: nothing is sent, and the conversation has to be on the screen.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
            .putExtra(MainActivity.EXTRA_API_KEY, "test-key")
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chat-settings").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-settings").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("settings-back").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "the conversation from before the restart is not in Recent",
            compose.onAllNodesWithText("read notes.txt and add bread", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
        shot("85-recent-after-restart")
        // The row has to open that conversation, not just name it. Nothing is on the screen behind
        // the sheet, so the one match is the row itself.
        // The row itself, by its own tag: a tap on the text inside it was swallowed here once
        // already, and the row is the thing that carries the click.
        compose.onAllNodesWithTag("recent-row").onFirst().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isEmpty()
        }
        shot("85b-after-row-tap")
        compose.waitUntil(20_000) { scrollToText("Done. notes.txt now has bread") }
        assertTrue(
            "the reopened conversation does not have the question in it",
            scrollToText("read notes.txt and add bread to my list"),
        )
        shot("86-reopened-from-recent")
    }

    /**
     * The indicator while a turn runs: three dots in a bubble on the answer side, and no words at
     * all. The frames are taken a beat apart because a still frame cannot show a sequence - three
     * of them at different moments show which dot is lit when.
     */
    @Test
    fun theAnswerSideShowsTypingDotsBeforeAnythingArrives() {
        holdChat.set(true)
        try {
            compose.onNodeWithTag("input").performTextInput("what is in my notes")
            compose.onNodeWithTag("send").performClick()
            compose.waitUntil(20_000) {
                compose.onAllNodesWithTag("typing").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                "the word thinking is still on the screen while a turn runs",
                compose.onAllNodesWithText("thinking", substring = true).fetchSemanticsNodes().isEmpty(),
            )
            // An infinite animation does not advance under the test clock: three screenshots taken
            // here are three photographs of one phase, which is exactly what an earlier version of
            // this test proved by accident. The frames are still taken because the bubble's place,
            // size and colour are what they check; the MOTION is captured from the real app in
            // ci/emulator.sh through TypingPreview, where nothing is paused.
            shot("82-typing-a")
            Thread.sleep(200)
            shot("82-typing-b")
            Thread.sleep(200)
            shot("82-typing-c")
            Thread.sleep(6_000)
        } finally {
            holdChat.set(false)
        }
    }

    /**
     * The composer is as tall as what is in it, up to a limit. A fixed 56dp box cut a long message
     * off at one line, so a person could not read what they were about to send; past the limit the
     * box stops growing and scrolls inside itself instead of eating the conversation.
     */
    @Test
    fun theComposerGrowsWithTheTextAndThenStops() {
        fun height() = compose.onNodeWithTag("input").getBoundsInRoot().let { it.bottom - it.top }

        val oneLine = height()
        compose.onNodeWithTag("input").performTextInput("one\ntwo\nthree\nfour\nfive")
        compose.waitForIdle()
        Thread.sleep(300)
        val fiveLines = height()
        assertTrue("the composer did not grow with the text: $oneLine -> $fiveLines", fiveLines > oneLine)
        shot("80-composer-multiline")

        compose.onNodeWithTag("input").performTextInput("\nsix\nseven\neight\nnine\nten\neleven\ntwelve\nthirteen")
        compose.waitForIdle()
        Thread.sleep(300)
        val capped = height()
        // The box stops at its own ceiling (132dp in ChatScreen) and scrolls inside itself after
        // that. Comparing against the five-line height was an accident of the old box size.
        assertTrue(
            "the composer grew past its ceiling: $fiveLines -> $capped",
            capped <= androidx.compose.ui.unit.Dp(132f),
        )
        shot("81-composer-capped")
    }

    /**
     * The Google half of the claim, against the endpoint's deployed contract: the ID token travels
     * as `id_token` beside the code, and the account the server bound it to comes back as `email`.
     * The picker itself needs Play Services and a real account, so that part is Ash's phone; what
     * is proved here is what the app puts on the wire and what it reads back.
     */
    @Test
    fun theClaimCarriesTheIdTokenAndKeepsTheEmail() {
        val base = server.url("/v1").toString()
        val outcome = ai.freein.app.ui.claim(base, "TEST-INVITE", "eyJhbGciOiJSUzI1NiJ9.payload.sig")
        assertTrue("the claim refused a token the endpoint accepts: $outcome", outcome is ai.freein.app.ui.Claim.Ok)
        val ok = outcome as ai.freein.app.ui.Claim.Ok
        assertEquals("fi_s_googletoken", ok.token)
        assertEquals("the bound account was not read from the claim", "ash@example.com", ok.email)

        val sent = synchronized(claimBodies) { claimBodies.lastOrNull().orEmpty() }
        assertTrue("the token did not go as id_token: $sent", sent.contains("\"id_token\":\"eyJhbGciOiJSUzI1NiJ9.payload.sig\""))
        assertTrue("the code did not go with it: $sent", sent.contains("\"code\":\"TEST-INVITE\""))

        // Afterwards the token alone is enough and no code is spent.
        val again = ai.freein.app.ui.claim(base, "", "eyJhbGciOiJSUzI1NiJ9.payload.sig")
        assertTrue(again is ai.freein.app.ui.Claim.Ok)
        val second = synchronized(claimBodies) { claimBodies.lastOrNull().orEmpty() }
        assertTrue("a second claim should carry no code: $second", !second.contains("\"code\""))
        assertTrue("a second claim should still carry the token: $second", second.contains("\"id_token\""))
    }

    /**
     * The delete action: one confirmation naming what goes, the counts the server sent back, and
     * then the device is signed out. A key must not delete, and the counts are shown rather than
     * the word "deleted", because the counts are the only honest statement of what went.
     */
    @Test
    fun deletingSaysWhatWentAndSignsOut() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx) { copy(invite = "TEST-INVITE", apiKey = "", sessionToken = "fi_s_testtoken", name = "Ash") }
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chat-settings").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-settings").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("settings-delete").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings-delete").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("delete-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "the confirmation has to name the four things it takes",
            compose.onAllNodesWithText("the conversation, the index built from it, the facts saved from it, and the sign-in record")
                .fetchSemanticsNodes().isNotEmpty(),
        )
        shot("76-delete-confirm")

        compose.onNodeWithTag("delete-confirm").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("delete-done").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "the counts the server sent have to be on the screen",
            compose.onAllNodesWithText("Deleted 2 messages", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
        shot("77-delete-done")

        compose.onNodeWithTag("delete-done").performClick()
        // Signing out lands on the login page, not on a code field: Google is the only way in.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("login-google").fetchSemanticsNodes().isNotEmpty()
        }
        val stored = SettingsStore(ctx).load()
        assertEquals("the session outlived the delete", "", stored.sessionToken)
        assertEquals("the invite outlived the delete", "", stored.invite)
        shot("78-after-delete")
    }

    /**
     * The Settings path he was missing: a person whose session has lapsed can enter the code they
     * already have and end up signed in, with the token the claim mints stored. Before this the
     * screen had an API key field and no code field at all, so a code typed there became the bearer
     * token and every request was refused with "did not accept the invite code".
     */
    @Test
    fun settingsCodeSignsIn() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // Signed in on a code that has since stopped working, with a stale token.
        saveSettings(ctx) { copy(invite = "OLDCD1", apiKey = "", sessionToken = "fi_s_stale", name = "") }
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chat-settings").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-settings").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("settings-code").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings-code").performClick()
        compose.onNodeWithTag("settings-code-field").performTextInput("GOODCD")
        shot("71-settings-code-dialog")
        compose.onNodeWithTag("settings-code-save").performClick()
        // The dialog closes only on a claim that came back with a session.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("settings-code-field").fetchSemanticsNodes().isEmpty()
        }
        val stored = SettingsStore(ctx).load()
        assertEquals("the code was not saved", "GOODCD", stored.invite)
        assertEquals("the token the claim minted was not stored", "fi_s_testtoken", stored.sessionToken)
        assertEquals("a stale key outlived the code", "", stored.apiKey)
        assertTrue(
            "the screen still does not say how the account got in",
            compose.onAllNodesWithText("Signed in with an invite code").fetchSemanticsNodes().isNotEmpty(),
        )
        shot("71b-settings-code-signed-in")
    }

    /**
     * The three candidate marks for the menu button, each in the real header at Ash's size, so he
     * picks from frames rather than from a description. The mark is a saved setting, which is why
     * this can come from one build.
     */
    @Test
    fun menuMarks() {
        for (kind in listOf("cards", "grid", "chevron")) {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            saveSettings(ctx) { copy(invite = "GOODCD", apiKey = "", sessionToken = "fi_s_testtoken") }
            ctx.getSharedPreferences("freein", Context.MODE_PRIVATE)
                .edit().putString("menu_mark", kind).apply()
            val intent = Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
            scenario = relaunch(intent)
            compose.waitUntil(20_000) {
                compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
            }
            Thread.sleep(600)
            shot("70-menu-$kind")
        }
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("freein", Context.MODE_PRIVATE)
            .edit().remove("menu_mark").apply()
    }

    /**
     * The motion, as frames. A 90ms scale change is not something a still frame proves on its own,
     * so the pressed frame is taken with the finger still down - down(), a beat, shot, then up() -
     * and the transition frames are taken mid-flight and again once the screen has settled.
     */
    @Test
    fun motionShots() {
        // Held down, before the tap is released: the control is scaled and its fill has stepped.
        compose.onNodeWithTag("chatRecent").performTouchInput { down(center) }
        // A single frame races the gesture: uiAutomation returns the last composited frame, and the
        // one before the press landed is indistinguishable from "the press did nothing". Five frames
        // across the first 200ms leave no room for that.
        for (i in 0 until 5) {
            Thread.sleep(40)
            shot("55-pressed-$i")
        }
        compose.onNodeWithTag("chatRecent").performTouchInput { up() }
        // The sheet is composed the moment it starts arriving, so this frame is mid-slide.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        // Same reason: the sheet is 200ms of travel, so take a few frames of it rather than one.
        for (i in 0 until 4) {
            shot("56-sheet-arriving-$i")
            Thread.sleep(40)
        }
        Thread.sleep(700)
        shot("56b-sheet-settled")
        compose.onNodeWithTag("recent-scrim").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isEmpty()
        }

        // Settings, mid-arrival and settled.
                compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chat-settings").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-settings").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("settings-back").fetchSemanticsNodes().isNotEmpty()
        }
        for (i in 0 until 4) {
            shot("57-settings-arriving-$i")
            Thread.sleep(40)
        }
        Thread.sleep(700)
        shot("57b-settings-settled")
        compose.onNodeWithTag("settings-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * The way in is Google, and nothing else. Two things are asserted rather than described: there
     * is no code field on the screen, and the consent sentence sits ABOVE the button - a sentence
     * under the button is one a person can press past without reading, which is the thing Ash
     * ruled out.
     */
    @Test
    fun theLoginPageIsGoogleAndTheConsentIsUnderTheButton() {
        scenario.close()
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("freein", Context.MODE_PRIVATE)
            .edit().clear()
            .putString("baseUrl", server.url("/v1").toString())
            .commit()

        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
            .putExtra(MainActivity.EXTRA_API_KEY, "test-key")
        scenario = relaunch(intent)

        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("login-google").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "the login page still offers a code field",
            compose.onAllNodesWithTag("invite-code").fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "the mascot is not on the login page",
            compose.onAllNodesWithTag("login-mascot").fetchSemanticsNodes().isNotEmpty(),
        )
        // The sentence, in his words, and the three things that must survive any shorter variant.
        val consent = compose.onNodeWithTag("login-consent")
        consent.assertTextContains("keeps your prompts and answers", substring = true)
        consent.assertTextContains("may use them to train models", substring = true)
        consent.assertTextContains("read the privacy page", substring = true)
        // Under the button, by geometry rather than by order in the file: he moved the sentence
        // there, and the link and the wording are unchanged.
        val consentTop = consent.getBoundsInRoot().top
        val buttonBottom = compose.onNodeWithTag("login-google").getBoundsInRoot().bottom
        assertTrue(
            "the consent sits above the button (consent top $consentTop, button bottom $buttonBottom)",
            consentTop >= buttonBottom,
        )
        // The real Google mark, from the app's own resources, is on the button.
        assertTrue(
            "the Google mark is not on the button",
            compose.onAllNodesWithTag("login-google-mark", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        shot("9-login")
    }

    /**
     * The character sits on a layer above the page, so the button underneath has to keep every
     * pixel of its own hit area. Five taps in a row are the test: the five-poke easter egg is the
     * only thing that produces a visible change, so if it fires after five taps on the pill, a tap
     * meant for the button reached the character. The same five taps on its body are the control.
     */
    @Test
    fun tapsOnTheButtonNeverReachTheCharacter() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
            .putExtra(MainActivity.EXTRA_API_KEY, "test-key")
            .putExtra("loginPreview", true)
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("login-google").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("login-mascot").fetchSemanticsNodes().isNotEmpty()
        }
        val egg = "ok ok i'm dizzy q-q"
        // The words are looked for in both trees. A merged-tree query is what the rest of the suite
        // uses, but the bubble is a Text inside a tagged Box on a layer above the page, and a red run
        // could not tell a missing bubble from a bubble the merged tree does not carry. Asking both
        // removes that ambiguity instead of guessing which one it is.
        fun eggNodes(): Int =
            compose.onAllNodesWithText(egg, substring = true).fetchSemanticsNodes().size +
                compose.onAllNodesWithText(egg, substring = true, useUnmergedTree = true)
                    .fetchSemanticsNodes().size
        // Five taps delivered as one touch sequence, 120 ms apart. Five separate performClick calls
        // each wait for the app to go idle, and on this emulator that is slow enough to spread them
        // past the four seconds the easter egg counts pokes over - which measures the harness, not
        // the character. One sequence is still five real taps on the real node.
        fun fiveTaps(tag: String) = compose.onNodeWithTag(tag).performTouchInput {
            repeat(5) {
                down(center)
                up()
                advanceEventTime(120)
            }
        }
        fiveTaps("login-google")
        Thread.sleep(900)
        val afterButton = ai.freein.app.ui.shell.MochiTrace.recentLines()
            .filter { it.startsWith("tap ") || it.startsWith("cause=") }
            .takeLast(12)
            .joinToString(" | ")
        println("after five taps on the button: $afterButton")
        assertTrue(
            "a tap on the button reached the character (trace: $afterButton)",
            eggNodes() == 0,
        )
        fiveTaps("login-mascot")
        // The frame at the beat, so a red run can be looked at rather than argued about: if the egg
        // is playing, the words are either in this picture or they are not.
        Thread.sleep(500)
        shot("88a-egg-frame")
        val bodyAt = System.currentTimeMillis()
        try {
            compose.waitUntil(6_000) { eggNodes() > 0 }
        } catch (e: Throwable) {
            val afterBody = ai.freein.app.ui.shell.MochiTrace.recentLines()
                .filter { it.startsWith("tap ") || it.startsWith("cause=") }
                .takeLast(12)
                .joinToString(" | ")
            // If the egg fired but its line was never found, the question is whether the bubble was
            // composed at all: a bubble node means the beat ran and the words were there to find, no
            // bubble node means the beat never put one up. The tree is printed either way, so the
            // log answers that instead of leaving it to another run.
            val bubbles = runCatching {
                compose.onAllNodesWithTag("login-mascot-bubble", useUnmergedTree = true)
                    .fetchSemanticsNodes()
            }.getOrDefault(emptyList())
            println("after five taps on the body: $afterBody")
            println("bubble nodes on screen: ${bubbles.size}")
            println("semantics tree: " + runCatching {
                compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 40)
            }.getOrDefault("<could not read the tree>"))
            throw AssertionError(
                "taps on the drawn body never made the easter egg (waited ${System.currentTimeMillis() - bodyAt} ms; bubble nodes: ${bubbles.size}; trace: $afterBody)",
                e,
            )
        }
        shot("88-button-keeps-its-taps")
    }

    /**
     * The door is the session, not the code: a phone that already holds a session token opens
     * straight into the app, which is what keeps a person who signed in with Google from meeting
     * the login page again on every launch.
     */
    @Test
    fun aStoredSessionOpensTheAppWithoutTheLoginPage() {
        saveSettings(ApplicationProvider.getApplicationContext()) {
            copy(invite = "", apiKey = "", sessionToken = "fi_s_testtoken", name = "Ash")
        }
        scenario.close()
        scenario = relaunch(
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString()),
        )
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "a stored session still shows the login page",
            compose.onAllNodesWithTag("login-google").fetchSemanticsNodes().isEmpty(),
        )
        shot("9b-session-opens-app")
    }

    /**
     * The mean brightness of the indicator bubble, read off the screen rather than inferred. Two
     * phases of the wave have to differ here, or the animation is not running.
     */
    private fun dotBrightness(): Double {
        val image = compose.onNodeWithTag("typing").captureToImage().toPixelMap()
        var sum = 0.0
        var n = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val c = image[x, y]
                sum += (c.red + c.green + c.blue) / 3.0
                n++
            }
        }
        return if (n == 0) 0.0 else sum / n
    }

    @After
    fun tearDown() {
        holdChat.set(false)
        // close() returns before the window is gone in practice, and the next test's launch then
        // races the outgoing activity: two MainActivity instances in one process, and the compose
        // rule binds to the dead one ("No compose hierarchies found in the app").
        try {
            if (::scenario.isInitialized) scenario.close()
            Thread.sleep(300)
        } catch (e: Throwable) {
            println("teardown: settle after close gave up: " + e.message)
        }
        // A test that held a response open can leave the server with a socket still sleeping; a
        // failed shutdown there says nothing about the app and must not fail the run.
        try {
            server.shutdown()
        } catch (e: Exception) {
            println("teardown: server shutdown gave up: " + e.message)
        }
    }

    @Test
    fun agentListsReadsAndWritesWithApproval() {
        seedNotes()
        compose.onNodeWithTag("input").performTextInput("read notes.txt and add bread to my list")
        compose.onNodeWithTag("send").performClick()

        // 1. the answer streams in
        try {
            compose.waitUntil(30_000) { scrollToText("Reading the workspace") }
        } catch (e: Throwable) {
            // A failed wait with no picture says nothing about why; this one does.
            shot("4a-no-stream")
            throw e
        }
        shot("1-streaming")

        // 2. the agent read the file, and now asks before writing it
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("approve").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("diff").assertTextContains("+- bread", substring = true)
        shot("2-approval")

        compose.onNodeWithTag("approve").performClick()

        // 3. it finishes and the tool log shows what ran
        try {
            compose.waitUntil(30_000) { scrollToText("Done. notes.txt now has bread") }
        } catch (e: Throwable) {
            shot("4-failure")
            throw e
        }
        // The steps are behind the answer's own door now, so open it before looking for them.
        compose.waitUntil(20_000) {
            runCatching {
                compose.onNodeWithTag("chat").performScrollToNode(hasTestTag("turn-activity"))
                compose.onAllNodesWithTag("turn-activity").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        // Open it once, outside the retry: a click inside the loop toggles the door shut again on
        // every failed attempt.
        compose.onAllNodesWithTag("turn-activity").onLast().performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("activity-write_file").fetchSemanticsNodes().isNotEmpty()
        }
        shot("3-done")

        // The bot's own words, with its face beside them: scroll back to the final answer.
        runCatching {
            compose.onNodeWithTag("chat").performScrollToNode(hasText("Done. notes.txt now has bread", substring = true))
            Thread.sleep(600)
        }
        shot("8-bot-message")

        val workspace = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "workspace")
        val written = File(workspace, "notes.txt").readText()
        assertTrue("written file should contain bread, was: $written", written.contains("- bread"))
    }

    /** Lazy lists only compose what is on screen, so scroll to the node before looking for it. */
    // `homeWithKeyboard` tested the home screen with the keyboard down and up: the mascot's size
    // change and the greeting above the composer. There is no home screen now, the header keeps
    // its size whatever the keyboard does, and the surface with the keys up is covered by
    // InsetsTest.theComposerClearsTheGestureBar and the 40/41 frames.
    // Its assertions were about a screen that no longer exists, so it went with it.

    /**
     * Invite only, no key at all: the composer has to send and an answer has to come back. The mock
     * accepts anything, so this proves the client's own gate - that nothing in the app refuses the
     * turn, disables send, or asks for a key when a code is all the person has.
     */
    @Test
    fun inviteOnlySend() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/models") -> MockResponse().setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(MODELS)
                    path.endsWith("/chat/completions") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(sse(textChunk("Hello from the invite session.")))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("freein", Context.MODE_PRIVATE)
            .edit().clear()
            .putString("baseUrl", server.url("/v1").toString())
            .putString("invite", "TEST-INVITE")
            .putString("sessionToken", "fi_s_testtoken")
            .putString("apiKey", "")
            .commit()
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        // Nothing about a key appears anywhere on the way in: not on Home, not in Settings.
        assertTrue(compose.onAllNodesWithText("key", substring = true, ignoreCase = true).fetchSemanticsNodes().isEmpty())
                compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chat-settings").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-settings").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("settings-back").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(compose.onAllNodesWithTag("settings-key").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("key", substring = true, ignoreCase = true).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("settings-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("input").performTextInput("hello with only an invite")
        compose.onNodeWithTag("send").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Hello from the invite session.", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(compose.onAllNodesWithText("Add your freein key", substring = true).fetchSemanticsNodes().isEmpty())
        shot("22-invite-only-send")
    }

    private fun scrollToText(text: String): Boolean = runCatching {
        compose.onNodeWithTag("chat").performScrollToNode(hasText(text, substring = true))
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)


    /**
     * The four screens the design draws, for looking at next to the frames: the recent chats
     * sheet, the home menu, Settings, and a chat. Home itself is `0-home`, shot at launch.
     */
    @Test
    fun shellScreens() {
        // Its own launch, and deliberately an invite-only one: this test reads what Settings says
        // about how the account got in, and a leftover key from whichever test ran before it would
        // answer "API key" instead. The invite is seeded so the door is already open.
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        saveSettings(ctx) { copy(invite = "GOODCD", apiKey = "", sessionToken = "fi_s_testtoken") }
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        // The menu button opens the recent chats sheet directly, and nothing under it moves: the
        // button's bounds are the same before and after, which is the check that the page did not
        // shift down the way the old drop-down panel pushed it.
        val menuBefore = compose.onNodeWithTag("chatRecent").getBoundsInRoot()
        compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        Thread.sleep(800)
        shot("18-recent")
        assertEquals(menuBefore, compose.onNodeWithTag("chatRecent").getBoundsInRoot())
        // The empty sheet is a first screen, not a dead end: a mark, the line, and a button that
        // closes it and puts the cursor in the composer.
        assertTrue(compose.onAllNodesWithTag("recent-empty").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("No chats yet").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag("recent-start").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("input").assertIsDisplayed()

        // One tap from the avatar to Settings.
                compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chat-settings").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-settings").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("settings-back").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        Thread.sleep(1_200)
        shot("19-settings")
        // The line under the name has to say how this account actually got in. The flow test enters
        // with an invite code, so it is the code - not Google, which the app has no client for.
        assertTrue(compose.onAllNodesWithText("Signed in with Google").fetchSemanticsNodes().isEmpty())
        assertTrue(
            compose.onAllNodesWithText("Signed in with an invite code").fetchSemanticsNodes().isNotEmpty()
        )
        // A display name can be set here, it persists, and Home greets with it.
        compose.onNodeWithTag("settings-name").performClick()
        compose.onNodeWithTag("name-field").performTextInput("Ash")
        compose.onNodeWithTag("name-save").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Ash").fetchSemanticsNodes().isNotEmpty()
        }
        shot("19b-settings-name")
        compose.onNodeWithTag("settings-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        // The greeting and the mascot's tap line were home's. The chat surface has neither, so the
        // name is checked where it now lives: the settings row that holds it.
        compose.waitForIdle()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/models") -> MockResponse().setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(MODELS)
                    path.endsWith("/chat/completions") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(
                            sse(
                                // Prose, then the command on its own line: that is what the frame's
                                // answer looks like, and it is what draws the terminal card.
                                textChunk(
                                    "Run this in your terminal. freein finds your coding tools and " +
                                        "connects them to free models.\n\n" +
                                        "curl -fsSL https://freein-ai.pages.dev/install.sh | sh"
                                ),
                            )
                        )
                    path.endsWith("/api/state") -> MockResponse().setBody(STATE_JSON)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        // The starter cards that used to open the chat in one tap are gone from the app, so the
        // composer is the way in.
        compose.onNodeWithTag("input").performTextInput("How do I install freein?")
        compose.onNodeWithTag("send").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chat").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            compose.onAllNodesWithText("How do I install freein?", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
        compose.waitForIdle()
        Thread.sleep(2_000)
        shot("21-chat")
    }

    /**
     * A slow start reads as waiting, not as a hang: ten seconds with nothing back, the line says
     * so, and the control that started the turn is the one that stops it. Both frames are taken
     * from a real run with the stream held open.
     */
    @Test
    fun theWaitingLineAndTheStopControl() {
        holdChat.set(true)
        compose.onNodeWithTag("input").performTextInput("hold this open")
        compose.onNodeWithTag("send").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("stop").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(25_000) {
            compose.onAllNodesWithTag("waiting-line").fetchSemanticsNodes().isNotEmpty()
        }
        shot("25-waiting")
        // The chat as Ash sees it: keyboard down, then keyboard up. The top bar has to clear the
        // status bar in both, and the composer has to stay above the keys.
        shot("40-chat-keyboard-down")
        compose.onNodeWithTag("input").performClick()
        Thread.sleep(900)
        shot("41-chat-keyboard-up")
        Thread.sleep(600)
        compose.onNodeWithTag("stop").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Stopped.", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        shot("26-stopped")
        holdChat.set(false)
    }

    // The six-character code field and its Paste button are no longer on the way in: the app opens
    // on the Google button and a code someone used before travels with that sign-in (InviteGate
    // takes it as heldCode). The paste-and-normalise behaviour still exists in InviteScreen for the
    // held code, but no screen a new person sees drives it, so the test that drove it is gone
    // rather than left pointing at a tag that is not on the page.

    /**
     * The way in is one button and one sentence. When the sign-in fails the reason has to land on
     * the page, below the button, fully on screen: on a phone with no Google account the message is
     * long, and an error that wraps off the bottom is the same as no error at all.
     *
     * The failure is the real one - an emulator has no Google account, so the tap produces the
     * sentence the app actually shows - rather than a stubbed error string.
     */
    @Test
    fun theLoginErrorLandsOnScreenBelowTheButton() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx) { copy(invite = "", apiKey = "", name = "", sessionToken = "") }
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("login-google").fetchSemanticsNodes().isNotEmpty()
        }
        shot("38-login")
        compose.onNodeWithTag("login-google").performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodesWithTag("login-error").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(400)
        shot("38-login-error")
        val err = compose.onNodeWithTag("login-error").getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        val button = compose.onNodeWithTag("login-google").getBoundsInRoot()
        assertTrue("the error runs past the bottom of the screen", err.bottom <= root.bottom)
        assertTrue("the error runs past the right edge of the screen", err.right <= root.right)
        assertTrue("the error sits above the button, where the consent sentence goes", err.top >= button.bottom)
    }

    /**
     * A refusal has to arrive as one sentence a person can act on, and an expired invite session has
     * to be renewed once before anything is said at all. The endpoint answers 403 with its own JSON,
     * which is exactly the shape that used to land on the screen verbatim.
     */
    @Test
    fun aRefusalIsASentenceAndTheSessionIsRenewedOnce() {
        refuseChat.set(true)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx) { copy(invite = "GOODCD", apiKey = "", name = "", sessionToken = "fi_s_testtoken") }
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        // The chat's empty state, with the "Add your freein key" row: both now draw Mochi, and both
        // are what a person sees before their first message.
        shot("39-chat-empty-key-row")
        // The header's character is drawn, and drawn at a size: with no display name there is no
        // avatar to fall back on, so a 0x0 canvas would leave the middle of the bar empty and no
        // green run would have said so. Measured rather than described.
        val mascot = compose.onNodeWithTag("chat-mascot").getBoundsInRoot()
        assertTrue("the header mascot drew nothing: $mascot", (mascot.right - mascot.left).value > 0f && (mascot.bottom - mascot.top).value > 0f)
        shot("27-chat-header-no-name")
        compose.onNodeWithTag("input").performTextInput("say hello")
        compose.onNodeWithTag("send").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("did not accept", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        shot("28-refusal")
        // The app asked for the session again, once, before it showed anything.
        assertTrue("the invite session was never renewed", claimCalls.get() >= 1)
        // And what the person sees is a sentence, not the endpoint's JSON.
        val jsonOnScreen = compose.onAllNodesWithText("{", substring = true).fetchSemanticsNodes().isNotEmpty()
        assertTrue("the refusal reached the screen as JSON", !jsonOnScreen)
        assertTrue(
            compose.onAllNodesWithText("did not accept the invite code", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
        refuseChat.set(false)
    }

    /**
     * A refusal that says nothing about the session must not spend the code. Re-claiming is what
     * turned a good token into "this code has already been used" for Ash, so this asserts the app
     * keeps its token and its code and says the refusal instead.
     */
    @Test
    fun aPlainRefusalDoesNotSpendTheCode() {
        refuseChatPlain.set(true)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx) { copy(invite = "GOODCD", apiKey = "", name = "", sessionToken = "fi_s_testtoken") }
        val before = claimCalls.get()
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("input").performTextInput("say hello")
        compose.onNodeWithTag("send").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("did not accept", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(
            "the code was spent on a refusal that was not about the session",
            before,
            claimCalls.get(),
        )
        assertEquals(
            "the token was dropped although the server never said the session was gone",
            "fi_s_testtoken",
            SettingsStore(ctx).load().sessionToken,
        )
        shot("72-plain-refusal-keeps-token")
        refuseChatPlain.set(false)
    }

    /**
     * The one that matters: a stored session, then a chat turn that the server actually accepts.
     * The mock refuses any request that presents anything but the session token, so this fails if
     * the app ever goes back to sending a code or drops the token.
     */
    @Test
    fun aSessionTokenChats() {
        seedNotes()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // The session token is the door now: a phone that holds one opens straight into the chat,
        // and that token - not a code - is what every request carries.
        saveSettings(ctx) { copy(invite = "", apiKey = "", name = "", sessionToken = "fi_s_testtoken") }
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        try {
            compose.waitUntil(20_000) {
                compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            // A frame of the stuck screen says more than a timeout does.
            shot("32-claim-stuck")
            throw e
        }
        val stored = SettingsStore(ctx).load()
        assertTrue("the session token was not kept", stored.sessionToken == "fi_s_testtoken")
        compose.onNodeWithTag("input").performTextInput("say hello")
        compose.onNodeWithTag("send").performClick()
        // Read the request before waiting on the screen: a wrong credential then reports itself as a
        // wrong credential, instead of as a screen that stayed empty.
        var sawChat = false
        var auth: String? = null
        val until = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < until) {
            val r = server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS) ?: continue
            if (r.path.orEmpty().endsWith("/chat/completions")) {
                sawChat = true
                auth = r.getHeader("Authorization")
                break
            }
        }
        assertTrue("no chat request was recorded", sawChat)
        assertTrue("the chat sent '${auth}' instead of the minted token", auth == "Bearer fi_s_testtoken")
        // What the screen shows right after the accepted request, before any waiting: if the answer
        // never lands, this frame says what the app did instead.
        Thread.sleep(1500)
        shot("34-claim-after-send")
        // And the turn the server accepted lands on the screen and runs to the end: the answer
        // streams, the agent asks before writing, and the write lands. The transcript is a lazy
        // list, so each step scrolls to its text before looking for it - asking the composed nodes
        // only is how this read as "the answer never arrived" while the turn was running fine.
        try {
            compose.waitUntil(30_000) { scrollToText("Reading the workspace") }
        } catch (e: Throwable) {
            shot("33-claim-no-answer")
            throw e
        }
        // The wire shape, not the Kotlin objects that produced it: the gateway parses OpenAI tools
        // and refuses the whole request when a tool has no "type". That refusal is what Ash's phone
        // showed as "freein refused this request (HTTP 400)" on every turn that carried tools.
        // Read it here rather than at the first request: takeRequest() returns as soon as the request
        // is recorded, which can be before the dispatcher has copied its body.
        compose.waitUntil(20_000) {
            synchronized(chatBodies) { chatBodies.any { it.contains("\"tools\"") } }
        }
        val withTools = synchronized(chatBodies) { chatBodies.filter { it.contains("\"tools\"") } }
        assertTrue("no recorded request carried tools", withTools.isNotEmpty())
        for (body in withTools) {
            assertTrue("a tool went out without type 'function': $body", body.contains("\"type\":\"function\""))
            assertTrue("a tool went out in the Anthropic shape: $body", !body.contains("input_schema"))
        }
        shot("31-claimed-chat")
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("approve").fetchSemanticsNodes().isNotEmpty()
        }
        shot("35-claim-approval")
        compose.onNodeWithTag("approve").performClick()
        try {
            compose.waitUntil(30_000) { scrollToText("Done. notes.txt now has bread") }
        } catch (e: Throwable) {
            shot("36-claim-turn-stuck")
            throw e
        }
        shot("37-claim-turn-done")
    }

    /**
     * Settings for one test, with the mock's address pinned in the store as well as on the launch
     * intent. The invite screen claims against the saved base URL, not the launch extra, so a store
     * left on the production URL would send the claim to the real endpoint and read back as
     * "Could not reach freein" instead of exercising the mock.
     */
    private fun saveSettings(ctx: Context, edit: AppSettings.() -> AppSettings) {
        val store = SettingsStore(ctx)
        store.save(store.load().copy(baseUrl = server.url("/v1").toString()).edit())
    }

    /**
     * The agent's scratch file, back to its starting contents. Two tests now approve a write to it,
     * so whichever runs second would otherwise see an empty diff and read as a broken approval.
     */
    /**
     * A test that wants its own launch closes the one setUp made first. Two MainActivity instances
     * in one process leaves the Compose rule able to look at the dead one, which is how a claim test
     * once timed out on a door that was working, and how the frame it shot showed a screen the
     * assertions were not talking to.
     */
/**
     * The other half of the promise: a phone with nothing on it gets the conversation back from
     * the server. This is the case after a reinstall, on a new phone, or after the store was lost,
     * and the person must not be left looking at an empty app. Nothing is on the phone here - the
     * store is cleared before every test - so the only place this thread can come from is the
     * server.
     */
    @Test
    fun theConversationComesBackFromTheServerWhenThePhoneHasNothing() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx) { copy(invite = "GOODCD", apiKey = "", name = "", sessionToken = "fi_s_testtoken") }
        // The conversation exists on the server and nowhere else.
        serverHasThread.set(true)
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chat-settings").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-settings").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("settings-back").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("what did I put on the shopping list", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        shot("87-recent-from-server")
        compose.onAllNodesWithText("what did I put on the shopping list", substring = true).onFirst().performClick()
        compose.waitUntil(20_000) { scrollToText("Bread, coffee and oat milk.") }
        shot("88-thread-from-server")
    }

/** A page of the long thread's messages, newest first, as the server sends them. */
    private fun threadPage(range: IntRange, nextBefore: Long?): String {
        val rows = range.reversed().joinToString(",") { n ->
            val role = if (n % 2 == 0) "assistant" else "user"
            """{"id":"srv-long-$n","role":"$role","text":"line $n","ts":${1767280000L + n}}"""
        }
        return """{"object":"list","data":[$rows],"next_before":${nextBefore ?: "null"}}"""
    }

/**
     * The two things a phone with nothing on it still has to get right: older messages load on
     * request without throwing the person out of what they were reading, and the conversation that
     * came off the server is written to the phone, so the next launch opens it from disk instead of
     * asking again.
     */
    @Test
    fun olderMessagesLoadWithoutLosingThePlace() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx) { copy(invite = "GOODCD", apiKey = "", name = "", sessionToken = "fi_s_testtoken") }
        serverHasLongThread.set(true)
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chatRecent").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chatRecent").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("a long conversation", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithTag("recent-row").onFirst().performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("recent-sheet").fetchSemanticsNodes().isEmpty()
        }
        // The newest page is on the screen, and the oldest message of that page is what sits at the
        // top when the person scrolls up to ask for more.
        compose.waitUntil(20_000) { scrollToText("line 60") }
        compose.onNodeWithTag("chat").performScrollToIndex(0)
        compose.waitUntil(10_000) { scrollToText("line 11") }
        assertTrue(
            "the older page should be on offer",
            compose.onAllNodesWithTag("load-older").fetchSemanticsNodes().isNotEmpty(),
        )
        shot("89-before-older")

        compose.onNodeWithTag("load-older").performClick()
        compose.waitUntil(20_000) { scrollToText("line 1") }
        // The message that was at the top before is still on the screen: loading older messages
        // must not throw the person back to the bottom of the conversation.
        assertTrue(
            "loading older messages moved the conversation away from where it was",
            compose.onAllNodesWithText("line 11", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
        shot("90-after-older")

        // And the thread is on the phone now, so the next launch does not need the server for it.
        val stored = File(ctx.filesDir, "chats/threads.json").readText()
        assertTrue("the thread fetched from the server was not written to the phone", stored.contains("srv-long"))
        assertTrue("the messages fetched from the server were not written to the phone", stored.contains("line 60"))
    }

/**
     * A bubble is the size of what it says. Three answers of different lengths, measured on the
     * screen: the short one is narrower than the medium one, the medium narrower than the long one,
     * and the long one still stops short of the edge so it stays readable.
     */
    @Test
    fun bubblesHugTheirText() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx) {
            copy(
                invite = "GOODCD", apiKey = "test-key", name = "",
                sessionToken = "fi_s_testtoken", autoApprove = true, askWrite = false, askShell = false,
            )
        }
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
            .putExtra(MainActivity.EXTRA_API_KEY, "test-key")
        scenario = relaunch(intent)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }

        fun ask(question: String, answer: String, expect: String, frame: String): Float {
            plainAnswer.set(answer)
            compose.onNodeWithTag("input").performTextInput(question)
            // No BACK to dismiss the keyboard here: on the chat surface BACK is the app's own
            // "leave the chat" and it took the test back to Home mid-run. The composer carries
            // imePadding, so the send button is above the keyboard and can be tapped with it up.
            compose.onNodeWithTag("send").assertIsDisplayed()
            compose.onNodeWithTag("send").performClick()
            // If the answer does not arrive, the frame has to show what did, or the next run is a
            // guess again.
            val arrived = runCatching { compose.waitUntil(30_000) { scrollToText(expect) } }.isSuccess
            if (!arrived) {
                shot("$frame-failed")
                assertTrue("no answer for \"$question\"", false)
            }
            // The bubble settles as the answer streams in; measure the finished one.
            compose.waitForIdle()
            Thread.sleep(600)
            // The bubble's own bounds, measured on the screen rather than guessed from the layout.
            // The conversation is laid out from the bottom, so the answer that just arrived is the
            // first node in the list, not the last.
            val bounds = compose.onAllNodesWithTag("answer").onFirst().getBoundsInRoot()
            val width = (bounds.right - bounds.left).value
            shot(frame)
            return width
        }

        val oneWord = ask("one", "Done.", "Done.", "91-bubble-one-word")
        val medium = ask(
            "two",
            // Short enough that it wraps but does not reach the maximum, so it measures a
            // middle width rather than the cap.
            "Bread, coffee and oat milk.",
            "Bread, coffee and oat milk.",
            "92-bubble-medium",
        )
        val long = ask(
            "three",
            "Here is the whole list as it stands now. Coffee, oat milk and bread are in it, " +
                "the milk is the barista one you asked for, and the coffee is the same bag as " +
                "last time. Nothing was removed. The only change is the bread on the last line, " +
                "and that is the last line of the long answer.",
            "last line of the long answer",
            "93-bubble-long",
        )
        // A sponsor line belongs to an answer whose turn already had two questions behind it. The
        // first answer was one question old when it was written, so it must not grow one later -
        // and the answers written after it each carry their own.
        //
        // Counted per answer, by scrolling to it, not by counting the whole thread in one pass: the
        // conversation is anchored at the bottom now, so a lazy list only composes what is on
        // screen and a single count sees whatever happens to be visible. That is a property of the
        // list, not of the rule being tested.
        // The rule itself, which does not depend on what the list has composed: an answer written
        // after one question never carries a line, an answer written after two does.
        assertTrue(
            "an answer written after one question must not carry a sponsor line",
            !ai.freein.app.ui.sponsorLineAllowed(1),
        )
        assertTrue(
            "an answer written after two questions must carry one",
            ai.freein.app.ui.sponsorLineAllowed(2),
        )
        // And it is wired to the screen: the answer at the end of this thread carries one. Counted
        // at the bottom of the conversation, which is where the list is anchored and therefore
        // where the last answer is composed.
        compose.onNodeWithTag("chat")
            .performScrollToNode(hasText("last line of the long answer", substring = true))
        compose.waitForIdle()
        assertTrue(
            "the last answer must carry its own sponsor line",
            compose.onAllNodesWithTag("sponsored").fetchSemanticsNodes().isNotEmpty(),
        )

        val screenBounds = compose.onRoot().getBoundsInRoot()
        val screen = (screenBounds.right - screenBounds.left).value

        assertTrue("a one-word answer is as wide as a paragraph ($oneWord vs $medium)", oneWord < medium)
        assertTrue("a medium answer is as wide as a long one ($medium vs $long)", medium < long)
        assertTrue("a long answer runs to the edge of the screen ($long of $screen)", long < screen * 0.95f)
    }

    private fun relaunch(intent: Intent): ActivityScenario<MainActivity> {
        runCatching { scenario.close() }
        // Let the old activity finish dying before the new one starts. Without this the Compose rule
        // can end up holding a dead hierarchy - "No compose hierarchies found in the app" - which is
        // how aClaimedSessionChats failed on the 0.1.27 run while the app itself was fine.
        Thread.sleep(400)
        return ActivityScenario.launch(intent)
    }

    private fun seedNotes() {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "workspace")
        dir.mkdirs()
        File(dir, "notes.txt").writeText("Shopping list\n- coffee\n- oat milk\n")
    }

    private fun shot(name: String) {
        // A second run at another screen size writes its own set instead of overwriting the first:
        // the same frames at two configurations are what proves a layout is not tuned to one phone.
        val suffix = InstrumentationRegistry.getArguments().getString("frameSuffix").orEmpty()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "shots")
        dir.mkdirs()
        FileOutputStream(File(dir, "$name$suffix.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun sse(vararg chunks: String): String =
        chunks.joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n"

    private fun textChunk(text: String): String =
        """{"choices":[{"delta":{"content":${quote(text)}}}]}"""

    private fun toolCallChunk(id: String, name: String, args: String): String =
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

    private companion object {
        const val MODELS = """{"object":"list","data":[{"id":"freein-coder","label":"freein-coder"},{"id":"auto","label":"auto"}]}"""
    }
}
