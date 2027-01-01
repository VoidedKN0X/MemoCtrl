package com.vknxworks.memoctrl.data.auth

import android.net.Uri
import androidx.datastore.preferences.core.stringPreferencesKey
import com.vknxworks.memoctrl.data.api.ApiException
import com.vknxworks.memoctrl.data.api.ApiJson
import com.vknxworks.memoctrl.data.api.LocalRemote
import com.vknxworks.memoctrl.data.api.MemosRemote
import com.vknxworks.memoctrl.data.api.MemosV0
import com.vknxworks.memoctrl.data.api.MemosV1
import com.vknxworks.memoctrl.data.api.TokenKeptException
import com.vknxworks.memoctrl.data.UNREADABLE
import com.vknxworks.memoctrl.data.appPrefs
import com.vknxworks.memoctrl.data.eachInTurn
import com.vknxworks.memoctrl.data.db.MemoDatabase
import com.vknxworks.memoctrl.data.files.FileStorage
import com.vknxworks.memoctrl.data.lock.LockVault
import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.User
import com.vknxworks.memoctrl.data.net.CleartextPolicy
import com.vknxworks.memoctrl.data.settings.SettingsRepository
import com.vknxworks.memoctrl.data.sync.SyncingRepository
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException
import java.time.Instant
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.str

/** Which generation of the Memos API a server speaks. */
@Serializable
enum class ServerApi {
    V0,
    V1,

    /** No server at all: "Use without a server". */
    LOCAL,
}

@Serializable
data class Account(
    /** Server address without a trailing slash, e.g. "https://memos.example.com". */
    val host: String,
    val api: ServerApi,
    /** "users/1" on newer servers, "1" on Memos 0.21. */
    val remoteIdentifier: String,
    val username: String,
    val displayName: String = "",
    /** Optional name you gave the account when signing in. */
    val label: String = "",
    /** Access token, encrypted with the Keystore. */
    val tokenEnc: String,
    val startDateEpochSecond: Long = 0,
    val defaultVisibility: MemoVisibility = MemoVisibility.PRIVATE,
    val avatarUrl: String? = null,
    val serverVersion: String? = null,
    /** Server versions newer than the app knows that you chose to sync with anyway. */
    val acceptedVersions: List<String> = emptyList(),
    /** Set when the app made the token itself (password sign-in), so signing out can revoke it. */
    val tokenId: String? = null,
) {
    val key: String get() = "memos:$host:$remoteIdentifier"
    /** A local-only account: memos stay on the phone, there's no server, login or sync. */
    val isLocal: Boolean get() = api == ServerApi.LOCAL
    val serverName: String get() = if (isLocal) str(R.string.local_account_name) else Uri.parse(host).host ?: host
    val isEncrypted: Boolean get() = isLocal || host.startsWith("https://", ignoreCase = true)
    val title: String get() = label.trim().ifEmpty { displayName.trim().ifEmpty { username.trim().ifEmpty { serverName } } }

    fun toUser() = User(
        identifier = remoteIdentifier,
        name = displayName.ifBlank { username },
        startDate = if (startDateEpochSecond > 0) Instant.ofEpochSecond(startDateEpochSecond) else Instant.now(),
        defaultVisibility = defaultVisibility,
        avatarUrl = avatarUrl,
    )
}

/** How the user signs in: a username and password (the app then makes its own token), or a token. */
sealed interface Credentials {
    data class Password(val username: String, val password: String) : Credentials
    data class Token(val token: String) : Credentials
}

/** The signed-in account, with its token (in memory only) and its memos. */
data class ActiveSession(
    val account: Account,
    val token: String,
    val repo: SyncingRepository,
    /**
     * The saved login can't be opened (its key stopped working). Everything of the account stays on the phone and can be
     * read and changed; nothing goes to or comes from the server until the user signs in again.
     */
    val loginLost: Boolean = false,
    /** Counts since the app started how often a login was lost or came back: the pages start over then. */
    val renewed: Int = 0,
) {
    val remote: MemosRemote get() = repo.remote
}

/**
 * Thrown when HTTPS couldn't be reached for an address typed without a scheme. The UI asks the user
 * whether to try plain HTTP (which sends the token unencrypted) and signs in again with [httpUrl].
 */
class HttpFallbackNeeded(val httpUrl: String, cause: Throwable) :
    Exception(str(R.string.error_https_fallback), cause)

/** The server runs a Memos version newer than the app was made for. The user can continue anyway. */
class NewerServerException(val version: String) : Exception(
    str(R.string.error_newer_server, version, VersionPolicy.supportedText()),
)

object VersionPolicy {
    fun supportedText(): String = str(R.string.supported_versions)
    private val V0_MIN = listOf(0, 21, 0)
    private val V1_MIN = listOf(0, 27, 0)
    /** Every release of this month's series, not a later month. */
    private val V1_MAX = listOf(26, 11)

    enum class Verdict { SUPPORTED, TOO_OLD, NEWER }

    /** "v0.31.0" or "26.10-rc.1" to [0, 31, 0] / [26, 10, 0]; null when it isn't a version. */
    fun parse(version: String): List<Int>? {
        val parts = version.trim().removePrefix("v").substringBefore('-').substringBefore('+').split('.')
        val nums = parts.take(3).map { it.toIntOrNull() ?: return null }
        if (nums.isEmpty()) return null
        return nums + List(3 - nums.size) { 0 }
    }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until 3) if (a[i] != b[i]) return a[i].compareTo(b[i])
        return 0
    }

    fun verdict(api: ServerApi, version: String): Verdict {
        if (version.isBlank()) return Verdict.TOO_OLD
        val v = parse(version)
        return when (api) {
            ServerApi.V0 -> if (v != null && compare(v, V0_MIN) < 0) Verdict.TOO_OLD else Verdict.SUPPORTED
            ServerApi.V1 -> when {
                v == null -> Verdict.NEWER
                compare(v, V1_MIN) < 0 -> Verdict.TOO_OLD
                compare(v.take(2) + 0, V1_MAX + 0) > 0 -> Verdict.NEWER
                else -> Verdict.SUPPORTED
            }
            ServerApi.LOCAL -> Verdict.SUPPORTED
        }
    }
}

/** What the version check before a sync decided. */
sealed interface SyncCheck {
    data object Allowed : SyncCheck
    /** The saved login can't be opened: the user has to sign in again first. */
    data object LoginLost : SyncCheck
    /** No sync. [message] is null for automatic syncs, which stay quiet. */
    data class Blocked(val message: String?) : SyncCheck
    data class NeedsConfirmation(val version: String, val message: String) : SyncCheck
}

/** See [SessionManager.cantOpen]. [active]: null while no account is open. */
internal suspend fun cantOpen(active: Flow<Any?>, unreadable: Flow<Boolean>): Boolean =
    combine(active, unreadable) { a, bad -> if (bad) true else if (a != null) false else null }.filterNotNull().first()

/** Saved Memos accounts and the active one. Tokens are stored encrypted and never leave the phone except to their server. */
class SessionManager(
    private val context: Context,
    /** The app's HTTP client. Asked for only when a server is talked to, so it can be built late. */
    private val httpClient: () -> OkHttpClient,
    private val db: MemoDatabase,
    private val files: FileStorage,
    private val settings: SettingsRepository,
    private val vault: LockVault,
    /** Whether a login is sealed with the app lock now. Asked with [mutex] held, see [com.vknxworks.memoctrl.data.lock.SealNow]. */
    private val sealNow: () -> Boolean,
    private val scope: CoroutineScope,
) {
    private val http: OkHttpClient get() = httpClient()

    private val accountsKey = stringPreferencesKey("accounts")
    private val activeKey = stringPreferencesKey("active_account")
    private val mutex = Mutex()

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _active = MutableStateFlow<ActiveSession?>(null)
    /** See [ActiveSession.renewed]. */
    @Volatile var renewed = 0
        private set
    val active: StateFlow<ActiveSession?> = _active.asStateFlow()

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val copy = AccountsCopy(java.io.File(context.noBackupFilesDir, "accounts.json"))

    private val _unreadable = MutableStateFlow(false)

    /** The list of accounts is there but can't be read. Nothing is written over it, and nobody is asked to sign in. */
    val unreadable: StateFlow<Boolean> = _unreadable.asStateFlow()

    init {
        scope.launch { load() }
    }

    /**
     * Whether the saved accounts certainly can't be read, so that no page of the app is there. While the app is locked that
     * isn't known yet: waits for the answer. A login that can't be opened is none of this: the app opens without it.
     */
    suspend fun cantOpen(): Boolean = cantOpen(_active, _unreadable)

    private suspend fun load() = mutex.withLock { loadLocked() }

    private suspend fun loadLocked() {
        val stored = context.appPrefs.data.first()[accountsKey]
        val copied = withContext(Dispatchers.IO) { copy.read() }
        val read = readAccounts(stored, copied)
        _unreadable.value = read == null
        if (read == null) return
        if (read.fromCopy) {
            setAside(stored)
            persist(read.list, context.appPrefs.data.first()[activeKey])
        } else if (stored != null && stored != copied) {
            withContext(Dispatchers.IO) { copy.write(stored) }
        }
        _accounts.value = read.list
        // With the app lock on, the login can only be decrypted after unlocking; onUnlocked() continues.
        if (vault.enabled && !vault.isOpen) return
        runCatching { renewKeys() }
        activateSaved()
        _ready.value = true
    }

    /** What can't be read is kept beside the new list, never written over. */
    private suspend fun setAside(stored: String?) {
        if (stored != null) context.appPrefs.edit { it[stringPreferencesKey("accounts$UNREADABLE" + System.currentTimeMillis())] = stored }
    }

    /** "Try again" on the page that says the accounts can't be read. */
    suspend fun readAgain() = load()

    /** The user's own choice there: the list is kept aside, and the app starts at signing in. */
    suspend fun startWithoutAccounts() = mutex.withLock {
        if (!_unreadable.value) return@withLock
        setAside(context.appPrefs.data.first()[accountsKey])
        persist(emptyList(), null)
        loadLocked()
    }

    /** A new database took the place of a damaged one: the account starts over with it and gets its memos from the server. */
    suspend fun reopen() = mutex.withLock { if (!vault.enabled || vault.isOpen) activateSaved() }

    private suspend fun activateSaved() {
        val activeKeyValue = context.appPrefs.data.first()[activeKey]
        val list = _accounts.value
        db.check(expected = list.isNotEmpty())
        val acc = list.firstOrNull { it.key == activeKeyValue } ?: list.firstOrNull()
        if (acc != null) activate(acc) else _active.value = null
    }

    /** The token of [acc], or null while it's sealed by the app lock and the app is locked. */
    private suspend fun tokenOf(acc: Account): String? = withContext(Dispatchers.Default) { unsealed(KeystoreCrypto.decrypt(acc.tokenEnc), vault::open) }

    /** Encrypts a token for saving: with the Keystore, and also with the app lock's key when it's on. Call with [mutex] held. */
    private suspend fun storeToken(token: String): String = withContext(Dispatchers.Default) {
        val inner = if (sealNow()) vault.seal(token) ?: throw ApiException(str(R.string.error_unlock_first)) else token
        KeystoreCrypto.encrypt(inner)
    }

    /** The app locked: forget the session and its token until the next unlock. */
    fun onLocked() {
        if (!vault.enabled) return
        _ready.value = false
        _active.value?.repo?.close()
        _active.value = null
    }

    /** The app unlocked: decrypt the login and open the session again. */
    fun onUnlocked() {
        scope.launch {
            mutex.withLock {
                // The first page says that they can't be read.
                if (_unreadable.value) return@withLock
                // If the app stopped between turning the lock on and sealing the logins, they are still only
                // Keystore-encrypted: seal them now.
                runCatching { sealUnsealed() }
                runCatching { renewKeys() }
                if (_active.value == null) activateSaved()
                _ready.value = true
            }
        }
    }

    /** Moves logins to the newer Keystore key while the old one still opens them. Call with [mutex] held. */
    private suspend fun renewKeys() {
        if (_accounts.value.none { KeystoreCrypto.isOld(it.tokenEnc) }) return
        val list = _accounts.value.map { acc ->
            if (!KeystoreCrypto.isOld(acc.tokenEnc)) return@map acc
            // What is inside stays as it is, also when the app lock sealed it.
            val inner = KeystoreCrypto.decrypt(acc.tokenEnc) ?: return@map acc
            acc.copy(tokenEnc = KeystoreCrypto.encrypt(inner))
        }
        if (list == _accounts.value) return
        persist(list, context.appPrefs.data.first()[activeKey])
        _active.value?.let { s -> list.firstOrNull { it.key == s.account.key }?.let { _active.value = s.copy(account = it) } }
    }

    /** With the app lock on, seals any saved login that is still Keystore-only. Call with [mutex] held. */
    private suspend fun sealUnsealed() {
        if (!sealNow() || !vault.isOpen) return
        var changed = false
        val list = _accounts.value.map { acc ->
            val plain = KeystoreCrypto.decrypt(acc.tokenEnc) ?: return@map acc
            if (LockVault.isSealed(plain)) return@map acc
            val sealed = vault.seal(plain) ?: return@map acc
            changed = true
            acc.copy(tokenEnc = KeystoreCrypto.encrypt(sealed))
        }
        if (!changed) return
        persist(list, context.appPrefs.data.first()[activeKey])
        _active.value?.let { s -> list.firstOrNull { it.key == s.account.key }?.let { _active.value = s.copy(account = it) } }
    }

    /** The app lock was turned on: encrypt every saved login with its key too. */
    suspend fun sealTokens() = mutex.withLock {
        val list = _accounts.value.map { acc ->
            val token = tokenOf(acc) ?: return@map acc
            acc.copy(tokenEnc = storeToken(token))
        }
        persist(list, context.appPrefs.data.first()[activeKey])
        _active.value?.let { s -> list.firstOrNull { it.key == s.account.key }?.let { _active.value = s.copy(account = it) } }
    }

    /**
     * The app lock is being turned off (while unlocked): go back to Keystore-only encryption. Throws when the secure storage
     * doesn't answer now; the lock has to stay on then, or the sign-ins would be lost with it.
     */
    suspend fun unsealTokens() = mutex.withLock {
        val list = _accounts.value.map { acc ->
            // Read once: a second reading that fails would leave this one sealed without a word.
            val token = withContext(Dispatchers.Default) { unsealed(KeystoreCrypto.decryptUnlessBusy(acc.tokenEnc), vault::open) } ?: return@map acc
            acc.copy(tokenEnc = withContext(Dispatchers.Default) { KeystoreCrypto.encrypt(token) })
        }
        persist(list, context.appPrefs.data.first()[activeKey])
        _active.value?.let { s -> list.firstOrNull { it.key == s.account.key }?.let { _active.value = s.copy(account = it) } }
    }

    /**
     * "Forgot PIN?": deletes every account and what's kept for it on the phone. Tokens can't be revoked. Throws an IOException
     * when something stayed; a second try deletes that too, although the accounts are gone by then.
     */
    suspend fun forgetAllAccounts() = mutex.withLock {
        persist(emptyList(), null, removing = true)
        _active.value?.repo?.close()
        _active.value = null
        _unreadable.value = false
        deleteEverything()
        _ready.value = true
    }

    /** Once, for who signed out with an earlier version; see [cleanOldText]. Nobody can sign in meanwhile. */
    suspend fun cleanOldTextOnce(): Boolean = mutex.withLock {
        if (_unreadable.value || !_ready.value || _accounts.value.isNotEmpty()) return@withLock false
        cleanOldText(context.appPrefs, ::hasKept, db::cleanWhenEmpty)
    }

    /** Not by account: nobody may know any more which there were. Also everything that couldn't be read. */
    private suspend fun deleteEverything() = eachInTurn(
        { db.deleteDamaged() },
        { db.deleteEverything() },
        { withContext(Dispatchers.IO) { files.deleteEverything() } },
        { context.appPrefs.edit { p -> p.asMap().keys.filter { it.name.startsWith("accounts$UNREADABLE") }.forEach { p.remove(it) } } },
        { settings.clearAllDrafts() },
    )

    /** Something that couldn't be read is still kept: whoever deletes everything is told that it goes too. */
    fun hasKept(): Boolean = db.hasKept() || context.appPrefs.hasKept()

    private fun clientFor(
        api: ServerApi,
        host: String,
        token: String?,
        userName: String = "",
        /** The Memos version the account last saw, so the client knows where that version has its API. */
        version: String? = null,
    ): MemosRemote = when (api) {
        ServerApi.V0 -> MemosV0(host, http, token)
        ServerApi.V1 -> MemosV1(host, http, token, userName, version)
        ServerApi.LOCAL -> LocalRemote()
    }

    /** Finds out which Memos API and version the server at [host] runs. */
    private suspend fun detect(host: String): Pair<ServerApi, String> {
        // Memos 0.21 answers on api/v1/status; newer servers don't have it.
        val v0 = try {
            MemosV0(host, http, null).serverVersion()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            ""
        } catch (e: kotlinx.serialization.SerializationException) {
            ""
        }
        if (v0.isNotEmpty()) return ServerApi.V0 to v0
        // Signing in looks up afresh where this server has its API ("api/v1/…" or "api/…").
        MemosV1.forgetRoutes(host)
        val v1 = MemosV1(host, http, null).serverVersion()
        if (v1.isNotEmpty()) return ServerApi.V1 to v1
        throw ApiException(str(R.string.error_not_memos_server))
    }

    private fun normalize(address: String): Pair<String, Boolean> {
        val raw = address.trim().trimEnd('/')
        val explicit = raw.startsWith("http://", true) || raw.startsWith("https://", true)
        val url = if (explicit) raw else "https://$raw"
        val parsed = url.toHttpUrlOrNull() ?: throw ApiException(str(R.string.error_bad_address))
        return parsed.toString().trimEnd('/') to explicit
    }

    /**
     * Checks the server and the access token, then saves and switches to the account.
     * An address without a scheme is tried over HTTPS only. If that fails with a connection error
     * (not a TLS/certificate error), [HttpFallbackNeeded] is thrown so the UI can ask before using
     * plain HTTP. An explicit http:// address is used as typed (the sign-in screen warns about it).
     * A server newer than the app knows throws [NewerServerException] unless [allowNewer].
     * With a password, the server makes a never-expiring token for the app; the password itself is
     * sent once and never kept.
     */
    suspend fun signIn(address: String, credentials: Credentials, label: String, allowNewer: Boolean): Account {
        val (host, explicit) = normalize(address)
        // Plain HTTP only to an address on your own network (or VPN): over the internet the password, the access
        // token and every memo would be readable on the way. Accounts added before this rule keep working.
        host.toHttpUrlOrNull()?.let { url ->
            if (!url.isHttps && !com.vknxworks.memoctrl.data.net.PrivateHosts.isPrivateHost(url.host)) {
                throw ApiException(str(R.string.error_http_public, url.host))
            }
        }
        // Only reached for an http:// address the user typed or confirmed in the "unencrypted" dialog.
        CleartextPolicy.allowServer(host)
        val (api, version) = try {
            detect(host)
        } catch (e: ApiException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.net.UnknownHostException) {
            throw e
        } catch (e: IOException) {
            // TLS and certificate failures never lead to HTTP: the server (or someone in between)
            // answered on the HTTPS port. Plain connection failures may offer HTTP, but only behind
            // the explicit "unencrypted" confirmation.
            if (explicit) throw e
            if (e.isTlsProblem()) {
                throw ApiException(
                    str(R.string.error_tls_signin, e.message ?: str(R.string.error_tls_generic)),
                )
            }
            throw HttpFallbackNeeded("http://" + host.removePrefix("https://"), e)
        }

        when (VersionPolicy.verdict(api, version)) {
            VersionPolicy.Verdict.TOO_OLD -> throw ApiException(
                str(R.string.error_too_old, version.ifBlank { str(R.string.version_unknown) }, VersionPolicy.supportedText()),
            )
            VersionPolicy.Verdict.NEWER -> if (!allowNewer) throw NewerServerException(version)
            VersionPolicy.Verdict.SUPPORTED -> Unit
        }

        var tokenId: String? = null
        val cleanToken = when (credentials) {
            is Credentials.Token -> credentials.token.trim()
            is Credentials.Password -> try {
                val issued = clientFor(api, host, null).createTokenWithPassword(
                    credentials.username.trim(),
                    credentials.password,
                    str(R.string.token_name, android.os.Build.MANUFACTURER, android.os.Build.MODEL).trim(),
                )
                tokenId = issued.id
                issued.token
            } catch (e: ApiException) {
                if (e.status == 401 || e.status == 403) {
                    throw ApiException(e.message?.takeIf { it.isNotBlank() && !e.generic } ?: str(R.string.error_wrong_password), e.status)
                }
                throw e
            }
        }
        val account = try {
            when (api) {
                ServerApi.V1 -> {
                    val client = MemosV1(host, http, cleanToken)
                    val me = client.me()
                    val user = MemosV1(host, http, cleanToken, me.name).currentUser()
                    Account(
                        host = host,
                        api = api,
                        remoteIdentifier = me.name,
                        username = me.username,
                        displayName = user.name,
                        label = label.trim(),
                        // Encrypted where it is saved, below.
                        tokenEnc = "",
                        startDateEpochSecond = me.createTime?.epochSecond ?: 0,
                        defaultVisibility = user.defaultVisibility,
                        avatarUrl = me.avatarUrl,
                        serverVersion = version,
                        acceptedVersions = if (allowNewer) listOf(version) else emptyList(),
                        tokenId = tokenId,
                    )
                }
                ServerApi.LOCAL -> throw ApiException(str(R.string.error_not_memos_server))
                ServerApi.V0 -> {
                    val me = MemosV0(host, http, cleanToken).me()
                    Account(
                        host = host,
                        api = api,
                        remoteIdentifier = me.id.toString(),
                        username = me.username ?: me.name.orEmpty(),
                        displayName = me.nickname ?: me.name.orEmpty(),
                        label = label.trim(),
                        tokenEnc = "",
                        startDateEpochSecond = me.createdTs,
                        defaultVisibility = me.defaultVisibility,
                        avatarUrl = me.avatarUrl,
                        serverVersion = version,
                        tokenId = tokenId,
                    )
                }
            }
        } catch (e: ApiException) {
            if (e.isUnauthorized) throw ApiException(str(R.string.error_token_rejected), e.status)
            throw e
        }

        return mutex.withLock {
            val existing = _accounts.value.firstOrNull { it.key == account.key }
            val merged = account.copy(tokenEnc = storeToken(cleanToken), acceptedVersions = (existing?.acceptedVersions.orEmpty() + account.acceptedVersions).distinct())
            persist(_accounts.value.filterNot { it.key == account.key } + merged, merged.key)
            activate(merged, cleanToken)
            merged
        }
    }

    private fun Throwable.isTlsProblem(): Boolean {
        var t: Throwable? = this
        while (t != null) {
            if (t is javax.net.ssl.SSLException ||
                t is java.security.cert.CertificateException ||
                t is java.security.cert.CertPathValidatorException
            ) return true
            t = t.cause
        }
        return false
    }

    /**
     * "Use without a server": switches to the local-only account, making it the first time. There's
     * one per phone; it has no login, so nothing about it is encrypted with the app lock.
     */
    suspend fun useWithoutServer(): Account = mutex.withLock {
        _accounts.value.firstOrNull { it.isLocal }?.let { existing ->
            persist(_accounts.value, existing.key)
            activate(existing)
            return@withLock existing
        }
        val account = Account(
            host = LocalRemote.LOCAL_HOST,
            api = ServerApi.LOCAL,
            remoteIdentifier = java.util.UUID.randomUUID().toString(),
            username = "",
            displayName = str(R.string.local_account_name),
            tokenEnc = "",
            startDateEpochSecond = Instant.now().epochSecond,
        )
        persist(_accounts.value + account, account.key)
        activate(account)
        account
    }

    /**
     * "Move memos to a server": hands every memo and attachment of the local-only account [localKey]
     * to the server account [targetKey] as new memos waiting to be uploaded, removes the now empty
     * local-only account, and switches to the server account, whose next sync uploads them.
     * Returns how many memos were moved.
     */
    suspend fun moveLocalMemos(localKey: String, targetKey: String): Int = mutex.withLock {
        val local = _accounts.value.firstOrNull { it.key == localKey && it.isLocal } ?: return@withLock 0
        val target = _accounts.value.firstOrNull { it.key == targetKey && !it.isLocal } ?: return@withLock 0
        // An unposted memo goes along in the server account's draft, after the one that is there already.
        val draft = settings.joinedDraft(local.key, target.key)
        // Stop the local-only account's repository first, so nothing writes to it while its memos move.
        val wasActive = _active.value?.account?.key == local.key
        if (wasActive) _active.value?.repo?.close()
        val moved = try {
            db.moveAccount(local.key, target.key) { uri -> files.copyToAccount(uri, target.key) }
        } catch (e: Throwable) {
            // Nothing moved (it's one transaction): carry on with "On this phone" as it was.
            if (wasActive) activate(local)
            throw e
        }
        if (draft != null) settings.storeDraft(target.key, draft)
        settings.clearDraft(local.key)
        // The originals, except any file that couldn't be copied: its memo still points to it.
        val stillUsed = db.getAllResources(target.key).flatMap { listOfNotNull(it.uri, it.localUri) }
        files.deleteAccountFilesExcept(local.key, stillUsed)
        persist(_accounts.value.filterNot { it.key == local.key }, target.key)
        activate(target)
        moved
    }

    suspend fun switchTo(key: String) = mutex.withLock {
        val acc = _accounts.value.firstOrNull { it.key == key } ?: return@withLock
        context.appPrefs.edit { it[activeKey] = key }
        activate(acc)
    }

    /**
     * Signs out of [key] and deletes everything kept on the phone for it: memos, attachments, draft.
     * A token the app made at password sign-in is revoked on the server too (when it can be reached), after the account is
     * gone from the phone: the other way round could leave an account that looks fine and no longer works.
     */
    suspend fun signOut(key: String): SignedOut = mutex.withLock {
        val acc = _accounts.value.firstOrNull { it.key == key }
        // Read before it goes; it is only in memory from then on.
        val token = acc?.takeIf { it.tokenId != null }?.let { tokenOf(it) }
        val remaining = _accounts.value.filterNot { it.key == key }
        val wasActive = _active.value?.account?.key == key
        val nextActive = if (wasActive) remaining.firstOrNull() else _active.value?.account
        try {
            persist(remaining, nextActive?.key, removing = true)
        } catch (_: java.io.IOException) {
            return@withLock SignedOut.NOT_SAVED
        }
        if (wasActive) {
            _active.value?.repo?.close()
            if (nextActive != null) activate(nextActive) else _active.value = null
        }
        val left = try {
            if (remaining.isEmpty()) deleteEverything()
            else {
                // The text of a memo you were changing is a draft of its own.
                val drafts = listOf(key) + runCatching { db.getAllMemosForSync(key).map { SettingsRepository.editDraft(key, it.identifier) } }.getOrDefault(emptyList())
                eachInTurn(
                    { db.deleteAccount(key) },
                    { files.deleteAccountFiles(key) },
                    { settings.clearDrafts(drafts) },
                )
            }
            false
        } catch (_: java.io.IOException) {
            true
        }
        var kept = false
        if (acc != null && token != null) acc.tokenId?.let { id ->
            kotlinx.coroutines.withTimeoutOrNull(5_000) {
                try {
                    clientFor(acc.api, acc.host, token, acc.remoteIdentifier, acc.serverVersion).revokeToken(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: TokenKeptException) {
                    kept = true
                } catch (_: Exception) {
                    // The server can't be reached or refuses: you're signed out on the phone all the same.
                }
            }
        }
        if (left) SignedOut.SOMETHING_LEFT else if (kept) SignedOut.TOKEN_KEPT else SignedOut.DONE
    }

    /** [NOT_SAVED]: still signed in, nothing changed. [SOMETHING_LEFT]: signed out, but not everything is off the phone.
     * [TOKEN_KEPT]: the server still accepts the token (see [MemosV1.revokeToken]). */
    enum class SignedOut { DONE, TOKEN_KEPT, SOMETHING_LEFT, NOT_SAVED }

    /** Remembers that the user chose to sync with a server version newer than the app knows. */
    suspend fun acceptVersion(version: String) = mutex.withLock {
        val acc = _active.value?.account ?: return@withLock
        val updated = acc.copy(acceptedVersions = (acc.acceptedVersions + version).distinct())
        replaceAccount(updated)
    }

    /**
     * Whether syncing is safe with the server's current version. Automatic syncs never ask: they
     * quietly skip a server that needs confirmation and a manual sync asks instead.
     */
    suspend fun checkSync(automatic: Boolean, allowVersion: String? = null): SyncCheck {
        // The key may only have been busy when the login was read.
        if (_active.value?.loginLost == true) mutex.withLock {
            _active.value?.takeIf { it.loginLost }?.account?.let { acc -> tokenOf(acc)?.let { activate(acc, it) } }
        }
        val session = _active.value ?: return SyncCheck.Blocked(null)
        if (session.loginLost) return SyncCheck.LoginLost
        // Nothing to check without a server; the sync itself does nothing.
        if (session.account.isLocal) return SyncCheck.Allowed
        val version = try {
            session.remote.serverVersion()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return if (automatic) SyncCheck.Blocked(null) else SyncCheck.Allowed // the sync itself reports the error
        }
        if (version != session.account.serverVersion) {
            mutex.withLock { _active.value?.account?.let { replaceAccount(it.copy(serverVersion = version)) } }
        }
        return when (VersionPolicy.verdict(session.account.api, version)) {
            VersionPolicy.Verdict.SUPPORTED -> SyncCheck.Allowed
            VersionPolicy.Verdict.TOO_OLD -> SyncCheck.Blocked(
                if (automatic) null else str(R.string.error_too_old, version, VersionPolicy.supportedText()),
            )
            VersionPolicy.Verdict.NEWER -> when {
                version in session.account.acceptedVersions || version == allowVersion -> SyncCheck.Allowed
                automatic -> SyncCheck.Blocked(null)
                else -> SyncCheck.NeedsConfirmation(
                    version,
                    str(R.string.error_newer_sync, version, VersionPolicy.supportedText()),
                )
            }
        }
    }

    /** Keeps the saved account's name, default visibility and picture in step with the server. */
    private suspend fun onUserSynced(key: String, user: User) = mutex.withLock {
        val acc = _accounts.value.firstOrNull { it.key == key } ?: return@withLock
        val updated = acc.copy(
            displayName = user.name,
            defaultVisibility = user.defaultVisibility,
            avatarUrl = user.avatarUrl,
            startDateEpochSecond = user.startDate.epochSecond,
        )
        if (updated != acc) replaceAccount(updated)
    }

    private suspend fun replaceAccount(updated: Account) {
        val list = _accounts.value.map { if (it.key == updated.key) updated else it }
        persist(list, _active.value?.account?.key)
        _active.value?.let { s -> if (s.account.key == updated.key) _active.value = s.copy(account = updated) }
    }

    private suspend fun activate(acc: Account, knownToken: String? = null) {
        _active.value?.repo?.close()
        val token = if (acc.isLocal) "" else knownToken ?: tokenOf(acc)
        if (token == null && vault.enabled && !vault.isOpen) {
            _active.value = null
            return
        }
        // Reconnects always use the saved address and scheme; never switch an https account to http.
        if (!acc.isLocal) CleartextPolicy.allowServer(acc.host)
        val remote = clientFor(acc.api, acc.host, token.orEmpty(), acc.remoteIdentifier, acc.serverVersion)
        val repo = SyncingRepository(
            db = db,
            files = files,
            remote = remote,
            accountKey = acc.key,
            initialUser = acc.toUser(),
            onUserSynced = { user -> onUserSynced(acc.key, user) },
            // Without its login a server only shows what is public, and a sync would take the rest for deleted.
            signedIn = token != null,
            drafts = settings.editDrafts(acc.key),
        )
        _active.value?.let { if (it.loginLost != (token == null)) renewed++ }
        _active.value = ActiveSession(acc, token.orEmpty(), repo, loginLost = token == null, renewed = renewed)
    }

    /**
     * Saves the accounts. Throws an IOException when that isn't possible, with nothing changed for the app. [removing]: the
     * second copy first, and it counts: an account that is still in there would come back once the first is damaged.
     */
    private suspend fun persist(list: List<Account>, activeKeyValue: String?, removing: Boolean = false) {
        val text = ApiJson.encodeToString(ListSerializer(Account.serializer()), list)
        if (removing && !withContext(Dispatchers.IO) { copy.write(text) }) throw java.io.IOException("the copy of the accounts can't be written")
        context.appPrefs.edit { prefs ->
            prefs[accountsKey] = text
            if (activeKeyValue != null) prefs[activeKey] = activeKeyValue else prefs.remove(activeKey)
        }
        _accounts.value = list
        if (!removing) withContext(Dispatchers.IO) { copy.write(text) }
    }
}
