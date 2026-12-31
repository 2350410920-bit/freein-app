package ai.freein.app

import android.content.Context

data class AppSettings(
    val baseUrl: String = DEFAULT_BASE_URL,
    val apiKey: String = "",
    val model: String = DEFAULT_MODEL,
    val invite: String = "",
    /** Stable per install: the endpoint mints a session token against it. */
    val installId: String = "",
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://freein-ai.pages.dev/v1"
        const val DEFAULT_MODEL = "freein-coder"
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("freein", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        baseUrl = prefs.getString(KEY_BASE_URL, null) ?: AppSettings.DEFAULT_BASE_URL,
        apiKey = prefs.getString(KEY_API_KEY, null) ?: "",
        model = prefs.getString(KEY_MODEL, null) ?: AppSettings.DEFAULT_MODEL,
        invite = prefs.getString(KEY_INVITE, null) ?: "",
        installId = prefs.getString(KEY_INSTALL, null) ?: newInstallId().also {
            prefs.edit().putString(KEY_INSTALL, it).apply()
        },
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_BASE_URL, settings.baseUrl)
            .putString(KEY_API_KEY, settings.apiKey)
            .putString(KEY_MODEL, settings.model)
            .putString(KEY_INVITE, settings.invite)
            .putString(KEY_INSTALL, settings.installId)
            .apply()
    }

    private companion object {
        const val KEY_BASE_URL = "baseUrl"
        const val KEY_API_KEY = "apiKey"
        const val KEY_MODEL = "model"
        const val KEY_INVITE = "invite"
        const val KEY_INSTALL = "installId"

        /** 32 lowercase hex characters, which is what /session requires. */
        fun newInstallId(): String = java.util.UUID.randomUUID().toString().replace("-", "")
    }
}
