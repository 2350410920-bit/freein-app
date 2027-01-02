package ai.freein.app

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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

/**
 * Every screen's bottom- and top-anchored control, against the phone's own system bars.
 *
 * Ash reported this twice in one day - the chat bar under the clock, then the invite button under
 * the gesture bar - so it is checked as a class here, not screen by screen as bugs arrive. Each
 * test measures the real insets the window reports and asserts the control clears them, and takes a
 * frame so the numbers can be looked at too.
 *
 * The frames carry a suffix from the `frameSuffix` instrumentation argument, so the same tests run
 * at a second screen size and density write their own set instead of overwriting the first.
 */
@RunWith(AndroidJUnit4::class)
class InsetsTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var server: MockWebServer
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val suffix: String =
        InstrumentationRegistry.getArguments().getString("frameSuffix").orEmpty()

    @Before
    fun setUp() {
        clearStoredChats()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/api/app/claim") -> MockResponse().setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"ok\":true,\"token\":\"fi_s_testtoken\"}")
                    path.endsWith("/models") -> MockResponse().setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"data\":[{\"id\":\"auto\",\"name\":\"auto\"}]}")
                    path.endsWith("/chat/completions") -> MockResponse().setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"hello\"}}]}\n\ndata: [DONE]\n\n")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        try {
            if (::scenario.isInitialized) scenario.close()
            Thread.sleep(300)
        } catch (e: Throwable) {
            println("teardown: settle gave up: " + e.message)
        }
        try {
            server.shutdown()
        } catch (e: Exception) {
            println("teardown: server shutdown gave up: " + e.message)
        }
    }

    /** The window's own insets, in the same pixels the compose root's bounds are in. */
    // Dp, not pixels: the bounds the test compares against are in dp, and on a 440dpi screen the
    // two units differ by a factor of nearly three, so a pixel inset would pass anything.
    private fun insets(): Pair<Dp, Dp> {
        var status = 0
        var nav = 0
        scenario.onActivity { activity ->
            val wi = ViewCompat.getRootWindowInsets(activity.window!!.decorView)
            if (wi != null) {
                status = wi.getInsets(WindowInsetsCompat.Type.statusBars()).top
                nav = wi.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            }
        }
        return with(compose.density) { status.toDp() to nav.toDp() }
    }

    private fun saveSettings(ctx: Context, invite: String) {
        val store = SettingsStore(ctx)
        store.save(
            store.load().copy(
                baseUrl = server.url("/v1").toString(),
                invite = invite,
                apiKey = "",
                name = "",
                sessionToken = if (invite.isBlank()) "" else "fi_s_testtoken",
            ),
        )
    }

    private fun launch(invite: String) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        saveSettings(ctx, invite)
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_BASE_URL, server.url("/v1").toString())
        scenario = ActivityScenario.launch(intent)
    }

    private fun shot(name: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "shots")
        dir.mkdirs()
        val file = if (suffix.isBlank()) "$name.png" else "$name-$suffix.png"
        FileOutputStream(File(dir, file)).use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun theLoginButtonClearsTheGestureBar() {
        launch(invite = "")
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("login-google").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(500)
        shot("50-login-bottom")
        val (_, nav) = insets()
        val button = compose.onNodeWithTag("login-google").getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        assertTrue(
            "the Continue with Google button runs into the gesture bar: button bottom ${button.bottom}, " +
                "root bottom ${root.bottom}, navigation inset $nav",
            button.bottom <= root.bottom - nav,
        )
    }

    @Test
    fun theComposerClearsTheGestureBar() {
        launch(invite = "GOODCD")
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(500)
        shot("51-home-composer-bottom")
        val (status, nav) = insets()
        val input = compose.onNodeWithTag("input").getBoundsInRoot()
        val avatar = compose.onNodeWithTag("home-avatar").getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        assertTrue(
            "the composer runs into the gesture bar: input bottom ${input.bottom}, " +
                "root bottom ${root.bottom}, navigation inset $nav",
            input.bottom <= root.bottom - nav,
        )
        assertTrue(
            "the home top row is in the status bar: avatar top ${avatar.top}, " +
                "root top ${root.top}, status inset $status",
            avatar.top >= root.top + status,
        )
    }

    @Test
    fun theChatBarClearsTheStatusBar() {
        launch(invite = "GOODCD")
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("input").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("input").performTextInput("hello")
        compose.hideKeyboard()
        compose.onNodeWithTag("send").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("chatBack").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(500)
        shot("52-chat-top")
        val (status, nav) = insets()
        val back = compose.onNodeWithTag("chatBack").getBoundsInRoot()
        val input = compose.onNodeWithTag("input").getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        assertTrue(
            "the chat bar is in the status bar: back top ${back.top}, root top ${root.top}, " +
                "status inset $status",
            back.top >= root.top + status,
        )
        assertTrue(
            "the chat composer runs into the gesture bar: input bottom ${input.bottom}, " +
                "root bottom ${root.bottom}, navigation inset $nav",
            input.bottom <= root.bottom - nav,
        )
    }
}
