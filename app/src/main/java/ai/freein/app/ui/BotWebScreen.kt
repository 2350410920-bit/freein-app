package ai.freein.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import ai.freein.app.BuildConfig
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow

/**
 * The bot console, on the phone, as the console.
 *
 * This is a shell around the page the worker already serves at /bot: the same run, the same live
 * card, the same invite gate, the same history. Nothing here re-implements a turn, and nothing
 * here pretends to be the page: what the phone shows is what the browser shows, because it is the
 * same document.
 *
 * The app ships no ad SDK, and it does not stand between the page and its own ad: the page is the
 * product, ads are what pay for the tokens, and blocking them inside our own app would be the app
 * undercutting the thing it exists to fund.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BotWebScreen(
    url: String = DEFAULT_BOT_URL,
    onClose: () -> Unit = {},
) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var address by remember { mutableStateOf(url) }
    // A page that never arrives shows our sentence and a retry, not the platform's error page.
    var loadError by remember { mutableStateOf(false) }

    BackHandler {
        val w = webView
        if (w != null && w.canGoBack()) w.goBack() else onClose()
    }

    Scaffold(
        containerColor = Freein.colors.bg,
        topBar = {
            // A row, not a TopAppBar title slot: the address has to give way to the three actions
            // rather than pushing them off the screen. At 393dp the title slot let the address run
            // long and the close button ended up half outside the display.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    address.removePrefix("https://").removePrefix("http://"),
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    color = Freein.colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(
                    onClick = { webView?.reload() },
                    modifier = Modifier.size(36.dp).border(1.dp, Freein.colors.line2, CircleShape),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reload", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = { openOutside(context, address) },
                    modifier = Modifier.size(36.dp).border(1.dp, Freein.colors.line2, CircleShape),
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = "Open in the browser", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(36.dp).border(1.dp, Freein.colors.line2, CircleShape).testTag("closeBot"),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Back to the chat", modifier = Modifier.size(18.dp))
                }
            }
        },
    ) { pad ->
        Box(modifier = Modifier.fillMaxSize().padding(pad)) {
            if (loadError) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // The page itself did not load, so nothing of the person's was sent: the same
                    // voice as the site's failed demo, without claiming a message was saved.
                    Text(
                        "freein could not be reached. The page did not load; try again in a moment.",
                        color = Freein.colors.ink2,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("botLoadError"),
                    )
                    Spacer(Modifier.height(14.dp))
                    TextButton(
                        onClick = { loadError = false; webView?.reload() },
                        modifier = Modifier.testTag("botRetry"),
                    ) { Text("Try again", color = Freein.colors.ink, fontSize = 14.sp) }
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize().testTag("botWeb"),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        settings.apply {
                            javaScriptEnabled = true          // the console is a script; without this it is a blank page
                            domStorageEnabled = true          // the page keeps its own state in localStorage
                            databaseEnabled = true
                            builtInZoomControls = false
                            displayZoomControls = false
                            setSupportZoom(false)
                            mediaPlaybackRequiresUserGesture = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            allowFileAccess = false
                            allowContentAccess = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                            // Honest about what is asking: the page can tell the shell from a browser,
                            // and the version it reports is the one this build actually is.
                            userAgentString = userAgentString + " freein-app/" + BuildConfig.VERSION_NAME
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        // The invite cookie is first party on the console's own host. Anything a
                        // third party wants to set is refused.
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                if (url != null) address = url
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                if (url != null) address = url
                                loadError = false
                            }

                            override fun onReceivedError(
                                view: WebView,
                                request: WebResourceRequest,
                                error: WebResourceError,
                            ) {
                                if (request.isForMainFrame) loadError = true
                            }

                            override fun onReceivedHttpError(
                                view: WebView,
                                request: WebResourceRequest,
                                response: WebResourceResponse,
                            ) {
                                // A 4xx from the page is the page's own answer; a 5xx means nothing
                                // of ours answered, so it gets the same sentence as a dead network.
                                if (request.isForMainFrame && response.statusCode >= 500) loadError = true
                            }

                            // Same host stays in the shell; everything else belongs to the browser,
                            // where the user can see its address bar.
                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ): Boolean {
                                val target = request.url
                                if (target.host == BOT_HOST) return false
                                openOutside(context, target.toString())
                                return true
                            }

                        }
                        loadUrl(url)
                    }
                },
                update = { view -> webView = view },
            )
        }
    }
}

private fun openOutside(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        // No browser on the device: staying in the shell is better than crashing.
    }
}

// The web fallback is the invite console, not the operator's page: /bot is the console Ash uses
// to run the bot, and a visitor who taps the fallback belongs on /app.
const val DEFAULT_BOT_URL = "https://freein-ai.pages.dev/app"
private const val BOT_HOST = "freein-ai.pages.dev"
