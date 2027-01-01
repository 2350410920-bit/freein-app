package ai.freein.app.net

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * The invite is a session, and the server hands it out as a cookie: the claim call answers with
 * `fbs` (HttpOnly, Secure, SameSite=Lax, six months) and every request after it has to carry the
 * cookie back. OkHttp drops cookies unless it is given a jar, so before this the app claimed a code,
 * threw the session away, and then asked for a key it should never have needed.
 *
 * The jar is in memory: a session lasts as long as the app process, and the invite code itself is
 * saved, so a restart claims nothing and simply shows the door again.
 */
object Session {

    private val cookies = mutableListOf<Cookie>()

    private val jar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(Session) {
                for (cookie in cookies) {
                    Session.cookies.removeAll { it.name == cookie.name && it.domain == cookie.domain }
                    Session.cookies.add(cookie)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(Session) {
            Session.cookies.filter { it.matches(url) }
        }
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(jar)
        .connectTimeout(30, TimeUnit.SECONDS)
        // Ninety seconds of silence ends the turn. Without it a stalled upstream is
        // indistinguishable from a slow answer and the screen waits forever.
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * What goes in the Authorization header: the person's own key if they brought one, otherwise the
     * session token the claim minted. The code itself is never the credential - sending it was the
     * bug behind "This request had neither a session token nor a key".
     */
    fun credential(apiKey: String, sessionToken: String): String = apiKey.ifBlank { sessionToken }
}
