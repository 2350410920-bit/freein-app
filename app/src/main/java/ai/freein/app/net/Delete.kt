package ai.freein.app.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Deleting what freein keeps about this person.
 *
 * The endpoint's contract, as the endpoint lane wrote it: POST /api/app/delete, the session token
 * as the bearer credential, no body, and a 200 that carries the counts it deleted plus a receipt.
 * The counts are the point - they are the only honest statement of what went - so they are parsed
 * as numbers and shown, never replaced with the word "deleted".
 *
 * The order on the server is conversation first, then the sign-in record, and it stops between
 * them, so a failure never leaves an account deleted with its history still there. On any failure
 * the action stays available and offers a retry, because a retry is safe: a second call answers
 * with zeros and the same receipt.
 */
sealed interface DeleteOutcome {
    data class Done(
        val messages: Int,
        val facts: Int,
        val factHistory: Int,
        val receipt: String,
        /** "none" for an invite session, "removed" when the sign-in record went, "kept" if not. */
        val account: String,
    ) : DeleteOutcome

    /** Nothing was deleted and nothing will be until the person signs in again: 401. */
    data class Refused(val message: String) : DeleteOutcome

    /** Something went wrong part way. The person should be told plainly and offered a retry. */
    data class Failed(val message: String) : DeleteOutcome
}

/** The delete endpoint lives beside the claim, on the same origin as the endpoint in Settings. */
fun deleteUrl(baseUrl: String): String {
    val trimmed = baseUrl.trim().trimEnd('/')
    val origin = when {
        trimmed.endsWith("/v1") -> trimmed.removeSuffix("/v1")
        else -> trimmed
    }
    return origin + "/api/app/delete"
}

/**
 * Reads the 200 body. A 200 without the counts is not a success the screen can describe, so it is
 * treated as a failure rather than as "deleted" with nothing behind it.
 */
@Serializable
private data class DeletedCounts(
    val messages: Int = 0,
    val facts: Int = 0,
    val fact_history: Int = 0,
)

@Serializable
private data class DeleteBody(
    val ok: Boolean = false,
    val deleted: DeletedCounts? = null,
    val receipt: String = "",
    val account: String = "none",
)

private val json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal fun parseDelete(body: String): DeleteOutcome.Done? = try {
    val parsed = json.decodeFromString(DeleteBody.serializer(), body)
    val counts = parsed.deleted
    if (!parsed.ok || counts == null) {
        null
    } else {
        DeleteOutcome.Done(
            messages = counts.messages,
            facts = counts.facts,
            factHistory = counts.fact_history,
            receipt = parsed.receipt,
            account = parsed.account,
        )
    }
} catch (e: Exception) {
    null
}

/** What was deleted, in the person's words, from the counts the server sent back. */
fun deletedSummary(done: DeleteOutcome.Done): String {
    val parts = mutableListOf<String>()
    parts += count(done.messages, "message", "messages")
    parts += count(done.facts, "fact", "facts")
    parts += count(done.factHistory, "earlier version of a fact", "earlier versions of facts")
    return "Deleted " + parts.joinToString(", ")
}

private fun count(n: Int, one: String, many: String): String =
    if (n == 1) "1 $one" else "$n $many"

/**
 * The line under the counts. It has to follow what the server actually did with the sign-in record:
 * saying "nothing of yours is left" when the record was kept would be the app telling someone their
 * account is gone when it is not.
 */
fun signOutNote(account: String): String = when (account) {
    "kept" -> "Signing out now. The conversation and the facts are gone; your sign-in record was kept."
    "removed" -> "Signing out now. Nothing of yours is left on the server."
    else -> "Signing out now. Nothing of yours is left on the server for this sign-in."
}

/** The one line about the sign-in record, only when the server said something about it. */
fun accountSummary(account: String): String? = when (account) {
    "removed" -> "Your sign-in record was removed too."
    "kept" -> "Your sign-in record was kept, so you can sign in again."
    else -> null
}

suspend fun deleteAccount(baseUrl: String, token: String): DeleteOutcome = withContext(Dispatchers.IO) {
    val request = Request.Builder()
        .url(deleteUrl(baseUrl))
        .header("Authorization", "Bearer $token")
        .post(ByteArray(0).toRequestBody(null))
        .build()
    try {
        Session.client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            when {
                response.isSuccessful -> parseDelete(text)
                    ?: DeleteOutcome.Failed("freein answered but did not say what was deleted. Nothing was confirmed.")
                response.code == 401 -> DeleteOutcome.Refused(
                    errorOf(text) ?: "This device is not signed in, so there is nothing to delete here."
                )
                else -> DeleteOutcome.Failed(
                    errorOf(text) ?: "freein could not finish deleting (HTTP ${response.code}). Try again."
                )
            }
        }
    } catch (e: Exception) {
        DeleteOutcome.Failed("Could not reach freein. Nothing was deleted as far as this phone knows. Try again.")
    }
}

@Serializable
private data class ErrorBody(val error: String = "")

private fun errorOf(body: String): String? = try {
    json.decodeFromString(ErrorBody.serializer(), body).error.ifBlank { null }
} catch (e: Exception) {
    null
}
