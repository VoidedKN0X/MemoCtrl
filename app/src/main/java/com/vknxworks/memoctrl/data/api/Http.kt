package com.vknxworks.memoctrl.data.api
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.data.net.RedirectGuard
import com.vknxworks.memoctrl.str

val ApiJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
}

/** A real answer from the server that isn't a success: a wrong token, a missing memo, a rejected change. */
class ApiException(
    message: String,
    val status: Int = 0,
    val generic: Boolean = false,
    /** Memos itself says that what was asked for isn't there. Not just any 404: a proxy in between has its own. */
    val notFound: Boolean = false,
) : IOException(message) {
    val isUnauthorized: Boolean get() = status == 401 || status == 403

    /** The server refused what was sent. Not when it is about who sends it (401, 403) or how often (429). */
    val aboutWhatWasSent: Boolean get() = status >= 400 && !isUnauthorized && status != 429
}

/** A change went to the server and no answer came: it may have been carried out or not. */
class NoAnswerException(cause: IOException) : IOException(cause.message, cause) {
    override val message: String? get() = runCatching { str(R.string.error_no_answer) }.getOrDefault(super.message)
}

/** Signing out asked the server to end the app's access token, it said it did, and it still accepts it. */
class TokenKeptException : IOException("token kept")

/** The saved access token no longer works. The user has to sign in again with a new one. */
class AccessTokenInvalidException :
    IOException(str(R.string.error_token_expired))

/** The saved access token can't be opened on this phone any more, so there is nothing to sign in with. */
class LoginLostException : IOException(str(R.string.login_lost_body))

@Serializable
private data class ErrorBody(val message: String? = null, val error: String? = null, val code: JsonElement? = null) {
    /** Memos 0.22 and newer give the reason as a code (5 is "not found"), Memos 0.21 only as a sentence. A proxy's or an unknown address's "Not Found" has neither. */
    val saysNotFound: Boolean
        get() = when (val c = (code as? JsonPrimitive)?.content) {
            null -> NOT_FOUND_021.containsMatchIn(message.orEmpty())
            // An address that Memos doesn't know has the code too, with "Not Found" and no word about what.
            else -> (c == "5" || c == "not_found") && !message?.trim().equals("Not Found", ignoreCase = true)
        }
}

private val NOT_FOUND_021 = Regex("^(memo|resource) not found", RegexOption.IGNORE_CASE)

private const val MAX_REDIRECTS = 5

/** [to] is [from] with https in place of http, and nothing else about it is different. */
internal fun movedToHttps(from: HttpUrl, to: HttpUrl): Boolean =
    RedirectGuard.sameServer(to, from) && !from.isHttps && to.isHttps && to.encodedPath == from.encodedPath && to.encodedQuery == from.encodedQuery

internal fun emptyOrJson(text: String): Boolean = text.isBlank() || runCatching { ApiJson.parseToJsonElement(text.trimStart('\uFEFF')) }
    // Lenient reading takes a bare word for a text; Memos never answers with one.
    .getOrNull()?.let { it !is JsonPrimitive || it.isString && text.trim().startsWith('"') || it.booleanOrNull != null || it is JsonNull || it.doubleOrNull != null } == true

private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

fun jsonBody(json: String): RequestBody = json.toRequestBody(JSON_TYPE)

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}

/**
 * Runs [request] and returns the body text. Error answers become [ApiException] with the server's
 * own message when it sent one.
 */
suspend fun OkHttpClient.fetchText(request: Request): String = fetchWithHeaders(request).first

/** Like [fetchText], and also hands back the answer's headers (for sign-in cookies). */
suspend fun OkHttpClient.fetchWithHeaders(request: Request, redirects: Int = 0): Pair<String, okhttp3.Headers> {
    // A change is sent once (see Once); only reads are asked again by OkHttp when a connection turns out to be dead.
    val once = if (request.method == "GET" || request.method == "HEAD") null else request.body?.let { Once(it) } ?: Once()
    val answer = try {
        // The server may have ended a kept connection meanwhile, and what goes out once isn't tried again.
        if (once == null) newCall(request).await() else forChanges().newCall(request.newBuilder().method(request.method, once).build()).await()
    } catch (e: IOException) {
        throw if (once?.sent == true) NoAnswerException(e) else e
    }
    // OkHttp doesn't pass a body that is sent once on to another address of the same server. That is a new request.
    if (once != null && (answer.code == 307 || answer.code == 308) && redirects < MAX_REDIRECTS) {
        val next = answer.header("Location")?.let { answer.request.url.resolve(it) }
        answer.close()
        if (next == null || !RedirectGuard.sameServer(next, request.url)) throw IOException(str(R.string.error_redirect_blocked, next?.host.orEmpty()))
        return fetchWithHeaders(request.newBuilder().url(next).build(), redirects + 1)
    }
    // After a 301, 302 or 303 OkHttp asks the new address with a GET. That answer says nothing about the change.
    if (once != null && answer.request.method != request.method) {
        val hops = generateSequence(answer) { it.priorResponse }.toList().reversed()
        val next = hops[1].request.url
        answer.close()
        // Only the move from http to https of this very address is one where the change belongs at the new one.
        if (hops[0].code != 303 && redirects < MAX_REDIRECTS && movedToHttps(request.url, next)) return fetchWithHeaders(request.newBuilder().url(next).build(), redirects + 1)
        throw ApiException(str(R.string.error_change_redirected, next.host + next.encodedPath), hops[0].code)
    }
    answer.use { response ->
        // Reading the body reads from the network (only its first few kilobytes come with the headers): never on the
        // main thread, where Android ends it with NetworkOnMainThreadException.
        val text = try {
            withContext(Dispatchers.IO) { response.body?.string().orEmpty() }
        } catch (e: IOException) {
            throw if (once != null) NoAnswerException(e) else e
        }
        if (!response.isSuccessful) {
            val body = runCatching { ApiJson.decodeFromString(ErrorBody.serializer(), text) }.getOrNull()
            val message = body?.let { it.message ?: it.error }?.takeIf { it.isNotBlank() }
            if (message != null) throw ApiException(message, response.code, notFound = response.code == 404 && body.saysNotFound)
            throw ApiException(
                str(R.string.error_server_answered, response.code, response.message.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()),
                response.code,
                generic = true,
            )
        }
        // A web page with "200 OK", such as a proxy's sign-in page, isn't Memos saying that a change was made.
        if (once != null && !emptyOrJson(text)) throw ApiException(str(R.string.error_not_memos), response.code)
        return text to response.headers
    }
}

suspend fun <T> OkHttpClient.fetchJson(request: Request, serializer: KSerializer<T>): T {
    val text = fetchText(request)
    return try {
        ApiJson.decodeFromString(serializer, text.ifBlank { "{}" })
    } catch (e: kotlinx.serialization.SerializationException) {
        throw ApiException(str(R.string.error_not_memos))
    } catch (e: IllegalArgumentException) {
        throw ApiException(str(R.string.error_not_memos))
    }
}

/** Appends a path like "api/v1/memos" to the server address, keeping any sub-path it has. */
fun HttpUrl.path(segments: String): HttpUrl.Builder = newBuilder().addPathSegments(segments.trim('/'))

/** RFC 3339 timestamps, with or without an offset. */
object Rfc3339InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Rfc3339Instant", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant {
        val s = decoder.decodeString()
        return runCatching { OffsetDateTime.parse(s).toInstant() }.getOrElse { Instant.parse(s) }
    }

    override fun serialize(encoder: Encoder, value: Instant) {
        encoder.encodeString(value.toString())
    }
}

@Serializable
enum class ApiVisibility {
    @SerialName("VISIBILITY_UNSPECIFIED") VISIBILITY_UNSPECIFIED,
    @SerialName("PRIVATE") PRIVATE,
    @SerialName("PROTECTED") PROTECTED,
    @SerialName("PUBLIC") PUBLIC,
    @SerialName("SPACE") SPACE,
}

fun ApiVisibility?.toModel(): com.vknxworks.memoctrl.data.model.MemoVisibility = when (this) {
    ApiVisibility.PROTECTED -> com.vknxworks.memoctrl.data.model.MemoVisibility.PROTECTED
    ApiVisibility.PUBLIC -> com.vknxworks.memoctrl.data.model.MemoVisibility.PUBLIC
    ApiVisibility.SPACE -> com.vknxworks.memoctrl.data.model.MemoVisibility.SPACE
    else -> com.vknxworks.memoctrl.data.model.MemoVisibility.PRIVATE
}

fun com.vknxworks.memoctrl.data.model.MemoVisibility.toApi(): ApiVisibility = when (this) {
    com.vknxworks.memoctrl.data.model.MemoVisibility.PRIVATE -> ApiVisibility.PRIVATE
    com.vknxworks.memoctrl.data.model.MemoVisibility.PROTECTED -> ApiVisibility.PROTECTED
    com.vknxworks.memoctrl.data.model.MemoVisibility.PUBLIC -> ApiVisibility.PUBLIC
    com.vknxworks.memoctrl.data.model.MemoVisibility.SPACE -> ApiVisibility.SPACE
}

/**
 * Marks a request that must not get the signed-in account's token added (sign-in, server checks).
 * The app's interceptor removes it before the request is sent.
 */
const val NO_SESSION_AUTH = "X-MemoCtrl-No-Session-Auth"
