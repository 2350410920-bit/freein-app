package ai.freein.app

import android.content.Context

data class AppSettings(
    val baseUrl: String = DEFAULT_BASE_URL,
    val apiKey: String = "",
    val model: String = DEFAULT_MODEL,
    val invite: String = "",
    // What the server calls this account, if it says. Empty means it did not, and the app then
    // greets without a name rather than inventing one.
    val name: String = "",
    // The invite session's credential, minted by the claim and good for an hour. Kept apart from
    // apiKey: one is the person's own key, this is what their code bought.
    val sessionToken: String = "",
    // Tools run without a dialog unless the person asks for one. It is on by default because a
    // prompt per file write is a prompt per step of every task, and the work stalls on a phone
    // in a pocket. The two switches underneath are the way back: ask before a file is written,
    // ask before a command runs.
    // The Google account this session is bound to, as the claim reported it. Empty means no
    // account: the person came in on a code and has not signed in, which is a normal way to use
    // the app and not a state to nag about.
    val email: String = "",
    val autoApprove: Boolean = true,
    val askWrite: Boolean = false,
    val askShell: Boolean = false,
    // The character's sounds: on unless the person turns them off. Stored, so the choice survives
    // the app being killed, and checked every time a sound would play rather than once at startup.
    val soundOn: Boolean = true,
) {
    /**
     * Whether this call should stop and ask. Auto-approve off means ask for everything, which is
     * what the app did before this setting existed.
     */
    fun asksBefore(tool: String): Boolean = when {
        !autoApprove -> true
        tool == "write_file" -> askWrite
        tool == "run_shell" -> askShell
        else -> false
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://freein-ai.pages.dev/v1"
        const val DEFAULT_MODEL = "auto"
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("freein", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        baseUrl = prefs.getString(KEY_BASE_URL, null) ?: AppSettings.DEFAULT_BASE_URL,
        apiKey = prefs.getString(KEY_API_KEY, null) ?: "",
        model = prefs.getString(KEY_MODEL, null) ?: AppSettings.DEFAULT_MODEL,
        invite = prefs.getString(KEY_INVITE, null) ?: "",
        name = prefs.getString(KEY_NAME, null) ?: "",
        sessionToken = prefs.getString(KEY_TOKEN, null) ?: "",
        email = prefs.getString(KEY_EMAIL, null) ?: "",
        autoApprove = prefs.getBoolean(KEY_AUTO_APPROVE, true),
        askWrite = prefs.getBoolean(KEY_ASK_WRITE, false),
        askShell = prefs.getBoolean(KEY_ASK_SHELL, false),
        soundOn = prefs.getBoolean(KEY_SOUND_ON, true),
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_BASE_URL, settings.baseUrl)
            .putString(KEY_API_KEY, settings.apiKey)
            .putString(KEY_MODEL, settings.model)
            .putString(KEY_INVITE, settings.invite)
            .putString(KEY_NAME, settings.name)
            .putString(KEY_TOKEN, settings.sessionToken)
            .putString(KEY_EMAIL, settings.email)
            .putBoolean(KEY_AUTO_APPROVE, settings.autoApprove)
            .putBoolean(KEY_ASK_WRITE, settings.askWrite)
            .putBoolean(KEY_ASK_SHELL, settings.askShell)
            .putBoolean(KEY_SOUND_ON, settings.soundOn)
            .apply()
    }

    private companion object {
        const val KEY_BASE_URL = "baseUrl"
        const val KEY_API_KEY = "apiKey"
        const val KEY_MODEL = "model"
        const val KEY_INVITE = "invite"
        const val KEY_NAME = "name"
        const val KEY_TOKEN = "sessionToken"
        const val KEY_EMAIL = "email"
        const val KEY_AUTO_APPROVE = "autoApprove"
        const val KEY_ASK_WRITE = "askWrite"
        const val KEY_ASK_SHELL = "askShell"
        const val KEY_SOUND_ON = "soundOn"
    }
}
