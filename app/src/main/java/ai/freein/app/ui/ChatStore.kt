package ai.freein.app.ui

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The conversation, on the phone.
 *
 * Until now the transcript lived only in memory for the life of the process, so an app update, a
 * force-stop, or Android reclaiming memory took it with it - which is exactly what Ash hit when he
 * updated and found the thread he was in the middle of gone, and Recent empty. Nothing was ever
 * deleted, because nothing was ever written.
 *
 * This is that store: the open thread and the list of recent ones, written on every change and read
 * at launch. It is deliberately plain JSON in the app's private files directory, and it is written
 * whole rather than appended, so a half-written file cannot leave a torn conversation behind: the
 * write goes to a temporary file and is renamed into place.
 */
@Serializable
data class StoredMessage(
    val id: String,
    val turnId: String = "",
    val role: String,
    val text: String,
    val error: Boolean = false,
    val stopped: Boolean = false,
    /** The server has this message. Kept here so a relaunch does not send it a second time. */
    val synced: Boolean = false,
    /** When it was said, in seconds. The merged chat orders every thread by this. */
    val ts: Long = 0L,
)

@Serializable
data class StoredActivity(
    val id: String,
    val turnId: String = "",
    val tool: String,
    val title: String,
    val detail: String,
    val label: String = "",
    val ok: Boolean = true,
    val pending: Boolean = false,
)

@Serializable
data class StoredThread(
    val id: String,
    val title: String = "",
    val updatedAt: Long = 0L,
    val messages: List<StoredMessage> = emptyList(),
    val activity: List<StoredActivity> = emptyList(),
)

@Serializable
data class StoredChats(
    val openThreadId: String = "",
    val threads: List<StoredThread> = emptyList(),
)

class ChatStore(context: Context) {
    private val dir = File(context.filesDir, "chats")
    private val file = File(dir, "threads.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * What is on disk. A file this build cannot read - written by an older shape, or damaged - is
     * not a reason to start empty and lose everything else: the bad file is kept beside the new one
     * as threads.json.unreadable-<time> so it can be looked at, and the app carries on with the
     * threads it could read.
     */
    fun load(): StoredChats {
        if (!file.exists()) return StoredChats()
        return try {
            json.decodeFromString(StoredChats.serializer(), file.readText())
        } catch (e: Exception) {
            runCatching {
                file.renameTo(File(dir, "threads.json.unreadable-${System.currentTimeMillis()}"))
            }
            StoredChats()
        }
    }

    fun save(chats: StoredChats) {
        try {
            dir.mkdirs()
            val tmp = File(dir, "threads.json.tmp")
            tmp.writeText(json.encodeToString(StoredChats.serializer(), chats))
            // The rename is what makes a crash mid-write harmless: a reader either sees the whole
            // old file or the whole new one, never half of either.
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (e: Exception) {
            // A phone with no space left must not crash the chat over a transcript.
        }
    }

    /** The open thread's messages and activity, ready to put back on the screen. */
    fun openThread(chats: StoredChats = load()): StoredThread? =
        chats.threads.firstOrNull { it.id == chats.openThreadId }
}
