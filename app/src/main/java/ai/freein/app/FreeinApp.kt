package ai.freein.app

import android.app.Application
import com.koahlabs.android.Koah
import com.koahlabs.android.KoahLogLevel

/**
 * Koah is initialised once, here, and only when this build carries a publisher id.
 *
 * A blank id throws inside the SDK's first init, and a placeholder would be worse: it would look
 * wired and serve nothing. So the id comes from the build (gradle property `koahPublisherId` or
 * the KOAH_PUBLISHER_ID environment variable), an app built without one never starts Koah at all,
 * and the ad composable renders nothing. Nothing else in the app depends on it.
 */
class FreeinApp : Application() {

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.KOAH_PUBLISHER_ID.isBlank()) return
        runCatching {
            Koah(context = this) {
                publisherId = BuildConfig.KOAH_PUBLISHER_ID
                logLevel = KoahLogLevel.NONE
            }
        }.onFailure {
            // An ad SDK that cannot start must never take the app down with it.
            println("KOAH-INIT-FAILED " + it.javaClass.name + " : " + it.message)
        }
    }
}
