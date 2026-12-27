package com.vknxworks.memoctrl.data.api

import com.vknxworks.memoctrl.data.model.MemoLocation
import com.vknxworks.memoctrl.data.model.MemoLocationChange
import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.LinkPreview
import com.vknxworks.memoctrl.data.model.RemoteMemo
import com.vknxworks.memoctrl.data.model.RemoteReaction
import com.vknxworks.memoctrl.data.model.RemoteRelation
import com.vknxworks.memoctrl.data.model.SavedView
import kotlinx.coroutines.Dispatchers
import com.vknxworks.memoctrl.data.model.RemoteResource
import com.vknxworks.memoctrl.data.model.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.str

// ---------- Memos 0.27 and newer (api/v1 with resource names) ----------

@Serializable
enum class V1State {
    @SerialName("STATE_UNSPECIFIED") STATE_UNSPECIFIED,
    @SerialName("NORMAL") NORMAL,
    @SerialName("ARCHIVED") ARCHIVED,
}

@Serializable
data class V1User(
    val name: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    @Serializable(with = Rfc3339InstantSerializer::class)
    val createTime: Instant? = null,
    /** "ADMIN" (or "HOST" on older servers) for administrators. */
    val role: String? = null,
)

@Serializable
private data class V1CurrentUser(val user: V1User? = null)

@Serializable
private data class V1GeneralSetting(val memoVisibility: ApiVisibility? = null)

@Serializable
private data class V1UserSetting(val generalSetting: V1GeneralSetting? = null)

@Serializable
data class V1Attachment(
    val name: String? = null,
    @Serializable(with = Rfc3339InstantSerializer::class)
    val createTime: Instant? = null,
    val filename: String? = null,
    val externalLink: String? = null,
    val type: String? = null,
    val size: String? = null,
    val memo: String? = null,
)

@Serializable
data class V1Memo(
    val name: String,
    val state: V1State? = null,
    val creator: String? = null,
    @Serializable(with = Rfc3339InstantSerializer::class)
    val createTime: Instant? = null,
    @Serializable(with = Rfc3339InstantSerializer::class)
    val updateTime: Instant? = null,
    val content: String? = null,
    val visibility: ApiVisibility? = null,
    val pinned: Boolean? = null,
    val attachments: List<V1Attachment>? = null,
    val location: MemoLocation? = null,
    val parent: String? = null,
    val reactions: List<V1Reaction>? = null,
    val relations: List<V1Relation>? = null,
)

@Serializable
data class V1Reaction(
    val name: String? = null,
    val creator: String? = null,
    /** Memos 0.27 to 0.30 want the memo's name here; 0.31 dropped the field and ignores it. */
    val contentId: String? = null,
    val reactionType: String? = null,
)

@Serializable
data class V1RelationMemo(val name: String? = null, val snippet: String? = null)

@Serializable
data class V1Relation(val memo: V1RelationMemo? = null, val relatedMemo: V1RelationMemo? = null, val type: String? = null)

@Serializable
private data class V1ListReactions(val reactions: List<V1Reaction> = emptyList(), val nextPageToken: String? = null)

@Serializable
private data class V1UpsertReaction(val reaction: V1Reaction)

@Serializable
private data class V1ListRelations(val relations: List<V1Relation>? = null, val nextPageToken: String? = null)

@Serializable
private data class V1SetRelations(val relations: List<V1Relation>)

@Serializable
private data class V1View(val name: String? = null, val title: String? = null, val filter: String? = null)

/** Memos 0.31 calls them "memoViews", 0.27 to 0.30 "shortcuts". */
@Serializable
private data class V1ListViews(val memoViews: List<V1View>? = null, val shortcuts: List<V1View>? = null)

@Serializable
private data class V1MemoRelatedSetting(val reactions: List<String>? = null)

@Serializable
private data class V1InstanceSetting(val memoRelatedSetting: V1MemoRelatedSetting? = null)

@Serializable
private data class V1LinkMetadata(val url: String? = null, val title: String? = null, val description: String? = null, val image: String? = null)

@Serializable
private data class V1ListMemos(val memos: List<V1Memo> = emptyList(), val nextPageToken: String? = null)

@Serializable
private data class V1CreateMemo(
    val content: String,
    val visibility: ApiVisibility? = null,
    val attachments: List<V1Attachment>? = null,
    @Serializable(with = Rfc3339InstantSerializer::class)
    val createTime: Instant? = null,
    val location: MemoLocation? = null,
    /** "memos/abc" for a comment on a server where a comment is a memo with a parent (see [MemosV1.listComments]). */
    val parent: String? = null,
)

@Serializable
private data class V1UpdateMemo(
    val content: String? = null,
    val visibility: ApiVisibility? = null,
    val state: V1State? = null,
    val pinned: Boolean? = null,
    @Serializable(with = Rfc3339InstantSerializer::class)
    val updateTime: Instant? = null,
    val attachments: List<V1Attachment>? = null,
    val location: MemoLocation? = null,
) {
    /** Absent fields are left out of the JSON, so the mask names what to change (and clears a removed location). */
    fun updateMask(includeLocation: Boolean): String = buildList {
        if (content != null) add("content")
        if (visibility != null) add("visibility")
        if (state != null) add("state")
        if (pinned != null) add("pinned")
        if (updateTime != null) add("update_time")
        if (attachments != null) add("attachments")
        if (includeLocation) add("location")
    }.joinToString(",")
}

@Serializable
data class V1Profile(val version: String = "")

@Serializable
private data class V1PasswordCredentials(val username: String, val password: String)

@Serializable
private data class V1SignIn(val passwordCredentials: V1PasswordCredentials)

@Serializable
private data class V1SignInResponse(val user: V1User? = null, val accessToken: String? = null)

@Serializable
private data class V1CreateToken(val description: String, val expiresInDays: Int = 0)

@Serializable
private data class V1TokenInfo(val name: String? = null)

@Serializable
private data class V1CreateTokenResponse(val personalAccessToken: V1TokenInfo? = null, val token: String? = null)

class MemosV1(
    override val host: String,
    private val http: OkHttpClient,
    private val accessToken: String?,
    /** "users/1"; empty while signing in, before the user is known. */
    private val userName: String = "",
    /** The Memos version this account last saw on the server ("0.31.0", "26.10.0"), when there is one. */
    private val versionHint: String? = null,
) : MemosRemote {
    private val base: HttpUrl = host.toHttpUrl()

    /** What [versionHint] says about the API's root: true for "api/…", false for "api/v1/…", null for no idea. */
    private val hintUnversioned: Boolean? = unversionedSince(versionHint)

    override val supportsLocation: Boolean get() = true

    private fun request(url: HttpUrl): Request.Builder = Request.Builder().url(url).apply {
        if (!accessToken.isNullOrBlank()) header("Authorization", "Bearer $accessToken")
        else header(NO_SESSION_AUTH, "1")
        header("Accept", "application/json")
    }

    /**
     * The API's root on this server: "api/v1" (Memos 0.27 to 0.31, and the default), or "api" once it is
     * known that this server has the API there (Memos 26.10 and newer dropped the "v1" part).
     */
    private fun apiRoot(): HttpUrl.Builder = base.path(if (routes[host] == true) UNVERSIONED_ROOT else VERSIONED_ROOT)

    private fun api(path: String): HttpUrl.Builder = apiRoot().addPathSegments(path)

    /**
     * Asks for the server's profile under [root] without any token. Only a profile that names a version
     * counts; everything else is an [ApiException] (with the server's status when it answered with one).
     */
    private suspend fun probeProfile(root: String): V1Profile {
        val profile = http.fetchJson(
            Request.Builder().url(base.path("$root/instance/profile").build())
                .header(NO_SESSION_AUTH, "1")
                .header("Accept", "application/json")
                .build(),
            V1Profile.serializer(),
        )
        if (profile.version.isBlank()) throw ApiException(str(R.string.error_not_memos))
        return profile
    }

    /**
     * Finds out, without any token, which of the two roots has this server's profile, and remembers it.
     * The second root is only asked when the first one answered 404, 410 or something that isn't a Memos
     * profile. Throws what the server answered when neither root has a profile, or when the first one
     * failed in another way (the server is down, for example); nothing is remembered then.
     */
    private suspend fun determineRoutes(unversionedFirst: Boolean) {
        val first = if (unversionedFirst) UNVERSIONED_ROOT else VERSIONED_ROOT
        val second = if (unversionedFirst) VERSIONED_ROOT else UNVERSIONED_ROOT
        try {
            probeProfile(first)
            routes[host] = unversionedFirst
            return
        } catch (e: ApiException) {
            // Status 0 is an answer that wasn't a Memos profile.
            if (e.status != 404 && e.status != 410 && e.status != 0) throw e
        }
        probeProfile(second)
        routes[host] = !unversionedFirst
    }

    /**
     * Makes sure it is known where this server's API is before a request goes out, in this order:
     * 1. What was already found out for this server since the app started is used as it is.
     * 2. Otherwise the Memos version the account last saw decides. Older than 26.10: "api/v1/…", as always,
     *    with no extra request. 26.10 or newer: "api/…", but only after a request without the token has
     *    shown that the profile really is there (once per app start), so the token never goes to a route
     *    that hasn't been seen to exist.
     * 3. With no version to go by, one request without the token looks for the profile on "api/v1/…" and,
     *    if it isn't there, on "api/…". The profile request itself ([isProfile]) skips this: it is that
     *    check already. If the check can't tell, "api/v1/…" is used as before and nothing is remembered.
     */
    private suspend fun ensureRoutes(isProfile: Boolean) {
        if (routes.containsKey(host)) return
        if (hintUnversioned == false) return
        if (hintUnversioned == null && isProfile) return
        routesMutex.withLock {
            if (routes.containsKey(host)) return
            if (hintUnversioned == true) {
                determineRoutes(unversionedFirst = true)
            } else {
                try {
                    determineRoutes(unversionedFirst = false)
                } catch (e: ApiException) {
                    // Can't tell: the request goes to "api/v1/…" like it always did and reports what's wrong.
                }
            }
        }
    }

    /**
     * Runs a request built with [api] / [apiRoot], after [ensureRoutes] has settled where the API is.
     * Every supported Memos version (0.27 to 0.31) answers on "api/v1/…", so that stays the default. Memos
     * 26.10 moved the same routes to "api/…" and answers 410 Gone on the old ones; a later Memos removes
     * the old ones altogether (404). As a last resort for a server that changed after the choice was made:
     * when a request on "api/v1/…" answers 410, or the profile request ([isProfile]) answers 404 or 410 on
     * either root, and a request without the token finds the server's profile on the other root, the same
     * request is sent once more there and the choice is remembered for this server until the app is
     * restarted. A 404 on any other request is a memo or file that isn't there, and is left alone.
     * [call] builds its request anew each time it runs.
     */
    private suspend fun <T> routed(isProfile: Boolean = false, call: suspend () -> T): T {
        ensureRoutes(isProfile)
        val wasUnversioned = routes[host] == true
        try {
            return call()
        } catch (e: ApiException) {
            val gone = e.status == 410 && !wasUnversioned
            val profileMissing = isProfile && (e.status == 404 || e.status == 410)
            if (!gone && !profileMissing) throw e
            if ((routes[host] == true) == wasUnversioned) {
                val confirmed = try {
                    probeProfile(if (wasUnversioned) VERSIONED_ROOT else UNVERSIONED_ROOT)
                    true
                } catch (c: CancellationException) {
                    throw c
                } catch (x: Exception) {
                    false
                }
                if (!confirmed) throw e
                routes[host] = !wasUnversioned
            }
        }
        return call()
    }

    /** "memos/abc" (or "memos/abc|…") to "abc". */
    /** Comments are memos too on newer servers (they have a parent): never part of a timeline, archive or search. */
    private fun List<V1Memo>.withoutComments(): List<V1Memo> = filter { it.parent.isNullOrBlank() }

    private fun idOf(name: String) = name.substringBefore('|').substringAfterLast('/')
    private fun nameOf(identifier: String) = identifier.substringBefore('|')

    private fun fileUrl(a: V1Attachment): String {
        // Only a web address counts as an external link: a file: or content: address from the server must
        // never make the app open or show a file on the phone.
        a.externalLink?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }?.let { return it }
        return base.newBuilder()
            .addPathSegment("file")
            .addPathSegments(a.name.orEmpty())
            .addPathSegment(a.filename.orEmpty())
            .build().toString()
    }

    private fun convert(a: V1Attachment) = RemoteResource(
        remoteId = a.name ?: throw ApiException(str(R.string.error_attachment_without_name)),
        date = a.createTime ?: Instant.now(),
        filename = a.filename.orEmpty(),
        uri = fileUrl(a),
        mimeType = a.type,
    )

    private fun convert(m: V1Memo) = RemoteMemo(
        remoteId = m.name,
        content = m.content.orEmpty(),
        date = m.createTime ?: Instant.now(),
        pinned = m.pinned ?: false,
        visibility = m.visibility.toModel(),
        resources = m.attachments.orEmpty().filter { it.name != null }.map(::convert),
        archived = m.state == V1State.ARCHIVED,
        updatedAt = m.updateTime,
        location = m.location,
        creatorId = m.creator,
        parent = m.parent?.takeIf { it.isNotBlank() },
        reactions = m.reactions.orEmpty().mapNotNull(::convert),
        relations = m.relations.orEmpty().mapNotNull(::convert),
    )

    private fun convert(r: V1Reaction): RemoteReaction? {
        val type = r.reactionType?.takeIf { it.isNotBlank() } ?: return null
        return RemoteReaction(name = r.name.orEmpty(), creator = r.creator.orEmpty(), type = type)
    }

    private fun convert(r: V1Relation): RemoteRelation? {
        val memo = r.memo?.name?.takeIf { it.isNotBlank() } ?: return null
        val related = r.relatedMemo?.name?.takeIf { it.isNotBlank() } ?: return null
        return RemoteRelation(memo, r.memo?.snippet.orEmpty(), related, r.relatedMemo?.snippet.orEmpty(), comment = r.type == "COMMENT")
    }

    suspend fun profile(): V1Profile {
        val profile = routed(isProfile = true) {
            http.fetchJson(request(api("instance/profile").build()).build(), V1Profile.serializer())
        }
        // The root that answered with a real profile is the one to keep using for this server.
        if (profile.version.isNotBlank()) routes.putIfAbsent(host, false)
        return profile
    }

    override suspend fun serverVersion(): String = profile().version.trim()

    suspend fun me(): V1User =
        routed { http.fetchJson(request(api("auth/me").build()).build(), V1CurrentUser.serializer()) }.user
            ?: throw ApiException(str(R.string.error_not_signed_in), 401)

    override suspend fun currentUser(): User {
        val user = me()
        val visibility = runCatching {
            routed {
                http.fetchJson(
                    request(api("users/${idOf(user.name)}/settings/GENERAL").build()).build(),
                    V1UserSetting.serializer(),
                )
            }.generalSetting?.memoVisibility
        }.getOrNull()
        return User(
            identifier = user.name,
            name = user.displayName?.takeIf { it.isNotBlank() } ?: user.username,
            startDate = user.createTime ?: Instant.now(),
            defaultVisibility = visibility.toModel(),
            avatarUrl = user.avatarUrl,
        )
    }

    private suspend fun page(pageSize: Int, pageToken: String?, state: V1State?, filter: String?): V1ListMemos = routed {
        val url = api("memos").apply {
            addQueryParameter("pageSize", pageSize.toString())
            if (!pageToken.isNullOrEmpty()) addQueryParameter("pageToken", pageToken)
            if (state != null) addQueryParameter("state", state.name)
            if (filter != null) addQueryParameter("filter", filter)
        }.build()
        http.fetchJson(request(url).build(), V1ListMemos.serializer())
    }

    private suspend fun listAll(state: V1State): List<RemoteMemo> {
        val out = ArrayList<RemoteMemo>()
        var token: String? = null
        do {
            val p = page(PAGE_SIZE, token, state, "creator == \"$userName\"")
            out += p.memos.withoutComments().map(::convert)
            token = p.nextPageToken?.takeIf { it.isNotEmpty() }
        } while (token != null)
        return out
    }

    override suspend fun listMemos() = listAll(V1State.NORMAL)
    override suspend fun listArchivedMemos() = listAll(V1State.ARCHIVED)

    override suspend fun findMemo(remoteId: String): RemoteMemo? {
        val memo = try {
            routed { http.fetchJson(request(api("memos").addPathSegment(idOf(remoteId)).build()).build(), V1Memo.serializer()) }
        } catch (e: ApiException) {
            if (e.notFound) return null
            throw e
        }
        // (An answer with nothing but its name says nothing about the memo.)
        if (idOf(memo.name) != idOf(remoteId) || memo.content == null && memo.updateTime == null && memo.createTime == null) throw ApiException(str(R.string.error_not_memos))
        return convert(memo)
    }

    override suspend fun listExploreMemos(pageSize: Int, pageToken: String?): Pair<List<RemoteMemo>, String?> {
        val all = page(pageSize, pageToken, null, "visibility in [\"PUBLIC\", \"PROTECTED\"]")
        val p = all.copy(memos = all.memos.withoutComments())
        val creators = p.memos.mapNotNull { it.creator }.toSet()
        val users = coroutineScope {
            creators.map { creator ->
                async {
                    runCatching {
                        routed { http.fetchJson(request(api("users/${idOf(creator)}").build()).build(), V1User.serializer()) }
                    }.getOrNull()
                }
            }.awaitAll()
        }.filterNotNull().associateBy { it.name }
        val memos = p.memos.map { m ->
            convert(m).copy(
                creator = m.creator?.let { c ->
                    users[c]?.let { u -> User(u.name, u.displayName?.takeIf { it.isNotBlank() } ?: u.username, u.createTime ?: Instant.now()) }
                },
            )
        }
        return memos to p.nextPageToken?.takeIf { it.isNotEmpty() }
    }

    override suspend fun createMemo(
        content: String,
        visibility: MemoVisibility,
        resourceRemoteIds: List<String>,
        createdAt: Instant?,
        location: MemoLocation?,
        id: String?,
    ): RemoteMemo {
        val body = V1CreateMemo(
            content = content,
            visibility = visibility.toApi(),
            attachments = resourceRemoteIds.map { V1Attachment(name = nameOf(it)) },
            createTime = createdAt,
            location = location,
        )
        val json = ApiJson.encodeToString(V1CreateMemo.serializer(), body)
        return convert(routed { http.fetchJson(request(api("memos").apply { id?.let { addQueryParameter("memoId", it) } }.build()).post(jsonBody(json)).build(), V1Memo.serializer()) })
    }

    override suspend fun updateMemo(
        remoteId: String,
        content: String?,
        resourceRemoteIds: List<String>?,
        visibility: MemoVisibility?,
        pinned: Boolean?,
        archived: Boolean?,
        location: MemoLocationChange?,
    ): RemoteMemo {
        val body = V1UpdateMemo(
            content = content,
            visibility = visibility?.toApi(),
            state = archived?.let { if (it) V1State.ARCHIVED else V1State.NORMAL },
            pinned = pinned,
            updateTime = Instant.now(),
            attachments = resourceRemoteIds?.map { V1Attachment(name = nameOf(it)) },
            location = location?.value,
        )
        val json = ApiJson.encodeToString(V1UpdateMemo.serializer(), body)
        return convert(
            routed {
                val url = api("memos").addPathSegment(idOf(remoteId))
                    .addQueryParameter("updateMask", body.updateMask(includeLocation = location != null))
                    .build()
                http.fetchJson(request(url).patch(jsonBody(json)).build(), V1Memo.serializer())
            },
        )
    }

    override suspend fun deleteMemo(remoteId: String) {
        routed { http.fetchText(request(api("memos").addPathSegment(idOf(remoteId)).build()).delete().build()) }
    }

    override suspend fun createResource(
        filename: String,
        type: MediaType?,
        contentLength: Long?,
        openInputStream: () -> InputStream,
        memoRemoteId: String?,
        id: String?,
    ): RemoteResource {
        return convert(
            routed {
                val body = StreamingBase64JsonRequestBody(
                    filename = filename,
                    type = type?.toString() ?: "application/octet-stream",
                    memo = memoRemoteId?.let(::nameOf),
                    rawLength = contentLength,
                    openInputStream = openInputStream,
                )
                http.fetchJson(request(api("attachments").apply { id?.let { addQueryParameter("attachmentId", it) } }.build()).post(body).build(), V1Attachment.serializer())
            },
        )
    }

    override suspend fun findResource(id: String): RemoteResource? = try {
        convert(routed { http.fetchJson(request(api("attachments").addPathSegment(id).build()).build(), V1Attachment.serializer()) })
            .takeIf { idOf(it.remoteId) == id }
    } catch (e: ApiException) {
        // Older servers can refuse the question itself; then it is sent again, never held up for good.
        if (e.status in setOf(400, 404, 405, 410)) null else throw e
    }

    override suspend fun hasResource(remoteId: String): Boolean? = try {
        val there = routed { http.fetchJson(request(api("attachments").addPathSegment(idOf(remoteId)).build()).build(), V1Attachment.serializer()) }
        if (idOf(convert(there).remoteId) == idOf(remoteId)) true else null
    } catch (e: ApiException) {
        if (e.notFound) false else if (e.status in setOf(400, 404, 405, 410)) null else throw e
    }

    override suspend fun deleteResource(remoteId: String) {
        routed { http.fetchText(request(api("attachments").addPathSegment(idOf(remoteId)).build()).delete().build()) }
    }

    override fun memoUrl(remoteId: String): String =
        base.newBuilder().addPathSegments(nameOf(remoteId)).build().toString()

    override suspend fun createTokenWithPassword(username: String, password: String, description: String): IssuedToken {
        val signIn = routed {
            http.fetchJson(
                Request.Builder().url(api("auth/signin").build()).header(NO_SESSION_AUTH, "1")
                    .header("Accept", "application/json")
                    .post(jsonBody(ApiJson.encodeToString(V1SignIn.serializer(), V1SignIn(V1PasswordCredentials(username, password)))))
                    .build(),
                V1SignInResponse.serializer(),
            )
        }
        val session = signIn.accessToken?.takeIf { it.isNotBlank() } ?: throw ApiException(str(R.string.error_no_signin))
        val user = signIn.user ?: throw ApiException(str(R.string.error_no_signin))
        try {
            val created = routed {
                http.fetchJson(
                    Request.Builder()
                        .url(apiRoot().addPathSegments(user.name).addPathSegment("personalAccessTokens").build())
                        .header("Authorization", "Bearer $session")
                        .header("Accept", "application/json")
                        .post(jsonBody(ApiJson.encodeToString(V1CreateToken.serializer(), V1CreateToken(description))))
                        .build(),
                    V1CreateTokenResponse.serializer(),
                )
            }
            val token = created.token?.takeIf { it.isNotBlank() } ?: throw ApiException(str(R.string.error_no_token))
            return IssuedToken(token, created.personalAccessToken?.name)
        } finally {
            // The short sign-in session isn't needed anymore: the app uses its own token from now on.
            runCatching {
                routed {
                    http.fetchText(
                        Request.Builder().url(api("auth/signout").build())
                            .header("Authorization", "Bearer $session")
                            .post(jsonBody("{}"))
                            .build(),
                    )
                }
            }
        }
    }

    override suspend fun revokeToken(tokenId: String) {
        routed { http.fetchText(request(apiRoot().addPathSegments(tokenId).build()).delete().build()) }
        // Memos up to 0.29 notes after every request when its token was last used, and that brings back a token
        // that has just revoked itself, though the server said it was gone. So look.
        delay(REVOKE_CHECK_MS)
        val stillWorks = try {
            me()
            true
        } catch (e: ApiException) {
            false
        }
        if (stillWorks) throw TokenKeptException()
    }

    // ---------- Comments, reactions, links between memos, saved views, link previews, live updates ----------

    override val supportsSocial: Boolean get() = true

    @Volatile private var admin: Boolean? = null
    private val adminMutex = Mutex()

    override suspend fun isAdmin(): Boolean {
        admin?.let { return it }
        return adminMutex.withLock {
            admin ?: run {
                val role = me().role.orEmpty()
                (role == "ADMIN" || role == "HOST").also { admin = it }
            }
        }
    }

    @Volatile private var reactionList: List<String>? = null

    override suspend fun reactionChoices(): List<String> {
        reactionList?.let { return it }
        val fromServer = runCatching {
            routed { http.fetchJson(request(api("instance/settings/MEMO_RELATED").build()).build(), V1InstanceSetting.serializer()) }
                .memoRelatedSetting?.reactions.orEmpty().filter { it.isNotBlank() }
        }.getOrNull()
        if (fromServer.isNullOrEmpty()) return DEFAULT_REACTIONS
        return fromServer.also { reactionList = it }
    }

    /** Names of the people who wrote [memos], looked up once each. Someone who can't be looked up stays without a name. */
    private suspend fun withCreators(memos: List<V1Memo>): List<RemoteMemo> {
        val creators = memos.mapNotNull { it.creator }.toSet()
        val users = coroutineScope {
            creators.map { creator ->
                async {
                    runCatching {
                        routed { http.fetchJson(request(api("users/${idOf(creator)}").build()).build(), V1User.serializer()) }
                    }.getOrNull()
                }
            }.awaitAll()
        }.filterNotNull().associateBy { it.name }
        return memos.map { m ->
            convert(m).copy(
                creator = m.creator?.let { c ->
                    users[c]?.let { u -> User(u.name, u.displayName?.takeIf { it.isNotBlank() } ?: u.username, u.createTime ?: Instant.now()) }
                },
            )
        }
    }

    override suspend fun getMemo(remoteId: String): RemoteMemo {
        val memo = routed { http.fetchJson(request(api("memos").addPathSegment(idOf(remoteId)).build()).build(), V1Memo.serializer()) }
        return withCreators(listOf(memo)).first()
    }

    /**
     * True once this server showed it has no "memos/{id}/comments" (Memos 26.11): there a comment is an
     * ordinary memo with a "parent", listed with a filter and made like any memo. Such comments also come
     * along in every list of memos, which is why the lists leave out memos with a parent ([withoutComments]).
     */
    @Volatile private var commentsAreMemos = false

    private suspend fun commentsPage(memoRemoteId: String, token: String?, byParent: Boolean): V1ListMemos =
        if (byParent) {
            page(100, token, null, "parent == \"memos/${idOf(memoRemoteId)}\"")
        } else {
            routed {
                val url = api("memos").addPathSegment(idOf(memoRemoteId)).addPathSegment("comments").apply {
                    addQueryParameter("pageSize", "100")
                    if (!token.isNullOrEmpty()) addQueryParameter("pageToken", token)
                }.build()
                http.fetchJson(request(url).build(), V1ListMemos.serializer())
            }
        }

    /**
     * Runs [call] the way this server is known to keep comments. A 404 from ".../comments" on a server with
     * the new addresses is tried once more the other way; if that doesn't work either, the first answer stands
     * (the memo itself may be gone).
     */
    private suspend fun <T> commentCall(call: suspend (byParent: Boolean) -> T): T {
        if (commentsAreMemos) return call(true)
        try {
            return call(false)
        } catch (e: ApiException) {
            if (e.status != 404 || routes[host] != true) throw e
            val other = try {
                call(true)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                throw e
            }
            commentsAreMemos = true
            return other
        }
    }

    override suspend fun listComments(memoRemoteId: String): List<RemoteMemo> {
        val out = ArrayList<V1Memo>()
        var token: String? = null
        do {
            val p = commentCall { byParent -> commentsPage(memoRemoteId, token, byParent) }
            out += p.memos
            token = p.nextPageToken?.takeIf { it.isNotEmpty() }
        } while (token != null && out.size < MAX_LISTED)
        return withCreators(out).sortedBy { it.date }
    }

    override suspend fun createComment(memoRemoteId: String, content: String, visibility: MemoVisibility): RemoteMemo {
        val memo = commentCall { byParent ->
            if (byParent) {
                val json = ApiJson.encodeToString(
                    V1CreateMemo.serializer(),
                    V1CreateMemo(content = content, visibility = visibility.toApi(), parent = "memos/${idOf(memoRemoteId)}"),
                )
                routed { http.fetchJson(request(api("memos").build()).post(jsonBody(json)).build(), V1Memo.serializer()) }
            } else {
                val json = ApiJson.encodeToString(V1CreateMemo.serializer(), V1CreateMemo(content = content, visibility = visibility.toApi()))
                routed {
                    val url = api("memos").addPathSegment(idOf(memoRemoteId)).addPathSegment("comments").build()
                    http.fetchJson(request(url).post(jsonBody(json)).build(), V1Memo.serializer())
                }
            }
        }
        return withCreators(listOf(memo)).first()
    }

    override suspend fun listReactions(memoRemoteId: String): List<RemoteReaction> {
        val out = ArrayList<RemoteReaction>()
        var token: String? = null
        do {
            val p = routed {
                val url = api("memos").addPathSegment(idOf(memoRemoteId)).addPathSegment("reactions").apply {
                    addQueryParameter("pageSize", "200")
                    if (!token.isNullOrEmpty()) addQueryParameter("pageToken", token)
                }.build()
                http.fetchJson(request(url).build(), V1ListReactions.serializer())
            }
            out += p.reactions.mapNotNull(::convert)
            token = p.nextPageToken?.takeIf { it.isNotEmpty() }
        } while (token != null && out.size < MAX_LISTED)
        return out
    }

    override suspend fun addReaction(memoRemoteId: String, type: String): RemoteReaction {
        val body = V1UpsertReaction(V1Reaction(contentId = "memos/${idOf(memoRemoteId)}", reactionType = type))
        val json = ApiJson.encodeToString(V1UpsertReaction.serializer(), body)
        val made = routed {
            val url = api("memos").addPathSegment(idOf(memoRemoteId)).addPathSegment("reactions").build()
            http.fetchJson(request(url).post(jsonBody(json)).build(), V1Reaction.serializer())
        }
        return convert(made) ?: RemoteReaction(made.name.orEmpty(), userName, type)
    }

    override suspend fun deleteReaction(reactionName: String) {
        // "memos/abc/reactions/12": only a name of that shape is ever put in the address.
        val parts = reactionName.split('/')
        if (parts.size != 4 || parts[0] != "memos" || parts[2] != "reactions" || parts.any { it.isBlank() }) {
            throw ApiException(str(R.string.error_not_memos))
        }
        routed {
            val url = api("memos").addPathSegment(parts[1]).addPathSegment("reactions").addPathSegment(parts[3]).build()
            http.fetchText(request(url).delete().build())
        }
    }

    override suspend fun listRelations(memoRemoteId: String): List<RemoteRelation> = relations(memoRemoteId).first.orEmpty().mapNotNull(::convert)

    /** What the server lists, and whether that's all of it. Without a list in the answer: null. */
    private suspend fun relations(memoRemoteId: String): Pair<List<V1Relation>?, Boolean> {
        val out = ArrayList<V1Relation>()
        var token: String? = null
        do {
            val p = routed {
                val url = api("memos").addPathSegment(idOf(memoRemoteId)).addPathSegment("relations").apply {
                    addQueryParameter("pageSize", "200")
                    if (!token.isNullOrEmpty()) addQueryParameter("pageToken", token)
                }.build()
                http.fetchJson(request(url).build(), V1ListRelations.serializer())
            }
            out += p.relations ?: return null to false
            token = p.nextPageToken?.takeIf { it.isNotEmpty() }
        } while (token != null && out.size < MAX_LISTED)
        return out to (token == null)
    }

    /**
     * Memos only takes the whole list, so it's read right before: a link made elsewhere since the page opened stays.
     * Every Memos since 0.27 writes the list, also an empty one. One that is missing, cut off or partly unreadable is
     * never written back.
     */
    override suspend fun changeReference(memoRemoteId: String, relatedRemoteId: String, on: Boolean) = referencesMutex.withLock {
        val (all, whole) = relations(memoRemoteId)
        if (all == null || !whole || all.any { convert(it) == null || it.type !in RELATION_TYPES }) throw ApiException(str(R.string.error_not_memos))
        val there = all.mapNotNull(::convert).filter { !it.comment && idOf(it.memo) == idOf(memoRemoteId) }.map { idOf(it.related) }
        val related = idOf(relatedRemoteId)
        val next = if (on) (there + related).distinct() else there - related
        if (next.toSet() != there.toSet()) setReferences(memoRemoteId, next)
    }

    private suspend fun setReferences(memoRemoteId: String, relatedRemoteIds: List<String>) {
        val self = V1RelationMemo(name = "memos/${idOf(memoRemoteId)}")
        val body = V1SetRelations(
            relatedRemoteIds.map { V1Relation(memo = self, relatedMemo = V1RelationMemo(name = "memos/${idOf(it)}"), type = "REFERENCE") },
        )
        val json = ApiJson.encodeToString(V1SetRelations.serializer(), body)
        routed {
            val url = api("memos").addPathSegment(idOf(memoRemoteId)).addPathSegment("relations").build()
            http.fetchText(request(url).patch(jsonBody(json)).build())
        }
    }

    /**
     * Where this server keeps saved views: "views" on Memos 0.31 and newer, "shortcuts" on 0.27 to 0.30.
     * Decided by the version the account last saw; without one, by which of the two answers.
     */
    private var viewsSegment: String? = when {
        versionHint == null -> null
        unversionedSince(versionHint) == true -> "views"
        else -> versionHint.trim().removePrefix("v").split('.', '-', '+').let { p ->
            val major = p.getOrNull(0)?.toIntOrNull()
            val minor = p.getOrNull(1)?.toIntOrNull()
            if (major == null || minor == null) null else if (major > 0 || minor >= 31) "views" else "shortcuts"
        }
    }

    private fun userPath(): String = "users/${idOf(userName)}"

    private suspend fun <T> withViews(call: suspend (segment: String) -> T): T {
        viewsSegment?.let { return call(it) }
        return try {
            call("views").also { viewsSegment = "views" }
        } catch (e: ApiException) {
            // 404, 405 and 501 are "no such route": this server still calls them shortcuts.
            if (e.status != 404 && e.status != 405 && e.status != 501) throw e
            call("shortcuts").also { viewsSegment = "shortcuts" }
        }
    }

    private fun convert(v: V1View): SavedView? {
        val name = v.name?.takeIf { it.isNotBlank() } ?: return null
        return SavedView(name, v.title.orEmpty(), v.filter.orEmpty())
    }

    /** "users/1/views/abc" or "users/steven/shortcuts/abc": the two parts that go in the address. */
    private fun viewAddress(name: String): Pair<String, String> {
        val parts = name.split('/')
        if (parts.size != 4 || parts[0] != "users" || (parts[2] != "views" && parts[2] != "shortcuts") || parts.any { it.isBlank() }) {
            throw ApiException(str(R.string.error_not_memos))
        }
        return "users/${parts[1]}/${parts[2]}" to parts[3]
    }

    override suspend fun listViews(): List<SavedView> = withViews { segment ->
        val list = routed { http.fetchJson(request(api("${userPath()}/$segment").build()).build(), V1ListViews.serializer()) }
        (list.memoViews ?: list.shortcuts).orEmpty().mapNotNull(::convert)
    }

    override suspend fun createView(title: String, filter: String): SavedView = withViews { segment ->
        val json = ApiJson.encodeToString(V1View.serializer(), V1View(title = title, filter = filter))
        val made = routed { http.fetchJson(request(api("${userPath()}/$segment").build()).post(jsonBody(json)).build(), V1View.serializer()) }
        convert(made) ?: throw ApiException(str(R.string.error_not_memos))
    }

    override suspend fun updateView(name: String, title: String, filter: String): SavedView {
        val (path, id) = viewAddress(name)
        val json = ApiJson.encodeToString(V1View.serializer(), V1View(name = name, title = title, filter = filter))
        val made = routed {
            val url = api(path).addPathSegment(id).addQueryParameter("updateMask", "title,filter").build()
            http.fetchJson(request(url).patch(jsonBody(json)).build(), V1View.serializer())
        }
        return convert(made) ?: SavedView(name, title, filter)
    }

    override suspend fun deleteView(name: String) {
        val (path, id) = viewAddress(name)
        routed { http.fetchText(request(api(path).addPathSegment(id).build()).delete().build()) }
    }

    override suspend fun listMemosByFilter(filter: String, pageSize: Int, pageToken: String?): Pair<List<RemoteMemo>, String?> {
        val own = "creator == \"$userName\""
        val p = page(pageSize, pageToken, V1State.NORMAL, if (filter.isBlank()) own else "$own && ($filter)")
        return p.memos.withoutComments().map(::convert) to p.nextPageToken?.takeIf { it.isNotEmpty() }
    }

    /** False once this server said it has no link previews (Memos 0.27 and 0.28), so it isn't asked again. */
    private var hasLinkPreviews = true

    override suspend fun linkPreview(url: String): LinkPreview? {
        if (!hasLinkPreviews) return null
        val meta = try {
            routed {
                val address = api("memos/-/linkMetadata").addQueryParameter("url", url).build()
                http.fetchJson(request(address).build(), V1LinkMetadata.serializer())
            }
        } catch (e: ApiException) {
            if (e.status == 404 || e.status == 405 || e.status == 501) hasLinkPreviews = false
            return null
        }
        val title = meta.title.orEmpty().trim()
        val description = meta.description.orEmpty().trim()
        if (title.isEmpty() && description.isEmpty()) return null
        return LinkPreview(url, title, description, meta.image.orEmpty().trim())
    }

    override suspend fun watchChanges(onConnected: () -> Unit, onChange: () -> Unit) {
        ensureRoutes(isProfile = false)
        // The connection stays open and silent between events (the server pings every 30 seconds).
        val client = http.newBuilder().readTimeout(90, java.util.concurrent.TimeUnit.SECONDS).build()
        val call = client.newCall(request(api("sse").build()).header("Accept", "text/event-stream").build())
        val response = call.await()
        coroutineScope {
            val reader = async(Dispatchers.IO) {
                response.use { r ->
                    if (!r.isSuccessful) throw ApiException(str(R.string.error_server_answered, r.code, ""), r.code, generic = true)
                    if (r.header("Content-Type")?.startsWith("text/event-stream") != true) throw ApiException(str(R.string.error_server_too_old))
                    val source = r.body?.source() ?: return@use
                    onConnected()
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        if (line.startsWith("data:")) onChange()
                    }
                }
            }
            try {
                reader.await()
            } finally {
                // Reading blocks; cancelling the call is what ends it when the app stops listening.
                call.cancel()
            }
        }
    }

    companion object {
        private const val PAGE_SIZE = 200

        /** Long enough for an older server to have written down that the token was used. */
        private const val REVOKE_CHECK_MS = 400L

        /** Comments, reactions and relations of one memo are read up to this many. */
        private const val MAX_LISTED = 1000

        private val RELATION_TYPES = listOf("REFERENCE", "COMMENT")

        /** Links are read and written back as a whole: one change at a time. */
        private val referencesMutex = Mutex()

        /** The reactions Memos offers when the server's own list can't be read. */
        val DEFAULT_REACTIONS = listOf("👍", "👎", "❤️", "🎉", "😄", "😕", "😢", "😡")

        private const val VERSIONED_ROOT = "api/v1"
        private const val UNVERSIONED_ROOT = "api"

        /**
         * Where each server's API was found since the app started: true for "api/…", false for "api/v1/…".
         * A server that isn't in here hasn't been settled yet. Kept in memory only.
         */
        private val routes = ConcurrentHashMap<String, Boolean>()

        /** One check for the API's root at a time, so requests that start together share its result. */
        private val routesMutex = Mutex()

        /** Forgets where [host]'s API was found, so it is looked up again (signing in to a server). */
        fun forgetRoutes(host: String) {
            routes.remove(host)
        }

        /**
         * Whether a Memos [version] has the API on "api/…" (26.10 and newer, calendar versions like "26.10.0",
         * "26.10-rc.1" or "26.11.3-dev.abc1234") instead of "api/v1/…" ("0.31.0" and older). Null when
         * [version] isn't a version number.
         */
        fun unversionedSince(version: String?): Boolean? {
            val parts = version?.trim()?.removePrefix("v")?.split('.', '-', '+') ?: return null
            val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val minor = parts.getOrNull(1)?.toIntOrNull() ?: return null
            return major > 26 || (major == 26 && minor >= 10)
        }
    }
}
