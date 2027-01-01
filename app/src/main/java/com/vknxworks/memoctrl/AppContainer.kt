package com.vknxworks.memoctrl

import android.content.Context
import android.net.Uri
import com.vknxworks.memoctrl.data.api.NO_SESSION_AUTH
import com.vknxworks.memoctrl.data.auth.SessionManager
import com.vknxworks.memoctrl.data.auth.SyncCheck
import com.vknxworks.memoctrl.data.db.MemoDatabase
import com.vknxworks.memoctrl.data.files.FileStorage
import com.vknxworks.memoctrl.data.lock.LockVault
import com.vknxworks.memoctrl.data.lock.SealNow
import com.vknxworks.memoctrl.data.net.CleartextPolicy
import com.vknxworks.memoctrl.data.net.ClientCertificate
import com.vknxworks.memoctrl.data.net.RedirectGuard
import com.vknxworks.memoctrl.data.settings.SettingsRepository
import com.vknxworks.memoctrl.data.sync.BackgroundSync
import com.vknxworks.memoctrl.data.sync.SyncingRepository
import com.vknxworks.memoctrl.ui.lock.AppLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** How long a closing editor waits for a recording to be copied into the app. */
private const val ARRIVING_MS = 20_000L

/** Something another app or a shortcut asked the app to open. */
sealed interface PendingAction {
    data object NewMemo : PendingAction
    data class Share(val text: String, val images: List<Uri>) : PendingAction
}

/** Manual dependency container; one per process. */
class AppContainer(val context: Context) {
    // An unexpected error in background work (a full disk, a broken settings file) must never crash the
    // app; the work just stops. Nothing is logged: errors can carry memo text or server addresses.
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })

    private val connectionPool = ConnectionPool()

    // Built the first time something talks to a server (signing in, opening the saved account, loading
    // a picture), which is on a background thread, instead of on the main thread while the app starts:
    // setting up TLS reads the phone's trusted certificates.
    val http: OkHttpClient by lazy {
        val (ssl, trust) = ClientCertificate.sslContext(context, connectionPool)
        OkHttpClient.Builder()
            .connectionPool(connectionPool)
            .sslSocketFactory(ssl.socketFactory, trust)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                var request = chain.request().newBuilder()
                    .header("User-Agent", "MemoCtrl/${BuildConfig.VERSION_NAME} (Android)")
                    .build()
                // Pictures and attachments of private memos need the token too. It is only ever added
                // for the signed-in server's own address.
                val session = sessions.active.value
                val anonymous = request.header(NO_SESSION_AUTH) != null
                if (anonymous) request = request.newBuilder().removeHeader(NO_SESSION_AUTH).build()
                // Sign-in and server checks never get another account's token, even on the same server.
                if (!anonymous && session != null && !session.loginLost && request.header("Authorization") == null && sameOrigin(request.url, session.account.host)) {
                    request = request.newBuilder().header("Authorization", "Bearer ${session.token}").build()
                }
                chain.proceed(request)
            }
            // Plain HTTP only to the user's own server (after they chose it), and never via a redirect
            // from an HTTPS request.
            .addNetworkInterceptor(CleartextPolicy.interceptor)
            // The token, cookies and request bodies never follow a redirect to another server.
            .addNetworkInterceptor(RedirectGuard.interceptor)
            .build()
    }

    val settings = SettingsRepository(context, appScope)
    val db = MemoDatabase(context)
    val files = FileStorage(context)

    /** The app lock's PIN, fingerprint key and the key that encrypts server logins while locked. */
    val vault = LockVault(context, "memoctrl").also { settings.vault = it }

    /** Whether a login or a draft that is saved now is sealed with the lock. Not while the lock is being turned off. */
    private val sealNow = SealNow { vault.enabled }.also { settings.sealNow = { it() } }
    val sessions = SessionManager(context, { http }, db, files, settings, vault, { sealNow() }, appScope)

    /** The server's event stream while the app is open, so changes made elsewhere show up right away. */
    val live = com.vknxworks.memoctrl.data.sync.LiveUpdates(
        scope = appScope,
        session = sessions.active,
        enabled = settings.stored.map { it.liveUpdates },
        sync = { syncInBackground() },
    )

    /** Turns the app lock on: the PIN encrypts the server logins from now on. */
    // These run to the end even when the PIN screen that started them closes halfway (it does, as soon
    // as the lock state changes), so the logins are never left half sealed or the lock half removed.
    suspend fun enableLock(pin: String): Unit = withContext(NonCancellable) {
        // Unlocked first, so the lock screen doesn't flash up while the PIN is being saved.
        AppLock.markUnlocked()
        withContext(Dispatchers.Default) { vault.setUp(pin) }
        settings.update { it.copy(appLock = true) }
        sessions.sealTokens()
    }

    /** Turns the app lock off (after the PIN was confirmed): logins go back to Keystore-only encryption. */
    suspend fun disableLock(): Unit = withContext(NonCancellable) {
        // Still on: sealed again at once. What can't be saved now either is sealed at a next save.
        sealNow.turnOff(vault, sealAgain = {
            runCatching { settings.update { it.copy(appLock = true) } }
            runCatching { sessions.sealTokens() }
            runCatching { settings.sealDrafts() }
        }) {
            sessions.unsealTokens()
            settings.unsealDrafts()
            settings.update { it.copy(appLock = false) }
        }
    }

    /** "Forgot PIN?": the logins can't be decrypted any more, so sign out everywhere and start over.
     * Throws when something is still on the phone: the lock stays on then, and this can be done again. */
    suspend fun forgetEverything(): Unit = withContext(NonCancellable) {
        // A ZIP export or import of an account that is about to be signed out stops here.
        zipTasks.cancel()
        zipTasks.discardPlan()
        withContext(Dispatchers.Main) { com.vknxworks.memoctrl.ui.lock.KeptPage.current?.forget() }
        sessions.forgetAllAccounts()
        settings.update { it.copy(appLock = false) }
        // Last: a lock that couldn't be taken off stays closed.
        vault.disable()
        AppLock.markUnlocked()
    }

    /**
     * The key behind the PIN can't be used any more and the fingerprint doesn't open the lock either. Unlike "Forgot
     * PIN?" the memos stay: they aren't encrypted with that key. The logins and drafts were, and can't be read any more.
     * The lock stays on, so a new PIN is asked for right after. Ended halfway, either this can be done again or a new
     * PIN is asked for at the next start; no step touches a memo.
     */
    suspend fun resetLostLock(): Unit = withContext(NonCancellable) {
        withContext(Dispatchers.Main) { com.vknxworks.memoctrl.ui.lock.KeptPage.current?.forget() }
        settings.update { it.copy(appLock = true) }
        vault.disable()
        AppLock.markUnlocked()
        settings.clearSealedDrafts()
        sessions.onUnlocked()
    }

    /** The user chose to go on without the damaged database, which is kept under another name. */
    suspend fun startNewDatabase(): Unit = withContext(NonCancellable) {
        zipTasks.cancel()
        zipTasks.discardPlan()
        // What is being written now stays: the pages start over with the new database.
        withContext(Dispatchers.Main) { AppLock.saveBeforeLock?.invoke() }
        db.startNew()
        db.nextGeneration()
        sessions.reopen()
    }

    /** Keeps a draft. It is encrypted right here too, because the app lock may wipe its key right after. */
    fun keepDraft(key: String, draft: com.vknxworks.memoctrl.data.settings.Draft) {
        val text = settings.draftText(draft)
        appScope.launch { settings.storeDraft(key, text) }
    }

    /** A recording that is being added to a memo whose editor closed. */
    @Volatile
    var arriving: kotlinx.coroutines.Job? = null

    /** The memo and text that last became a new memo in [keepEdit]: a closing editor asks more than once. */
    private var keptAsNew: Pair<String, String>? = null

    /** Keeps changes to the memo [memoId], or makes a new memo of them when a sync removed that one meanwhile. */
    fun keepEdit(
        repo: SyncingRepository, memoId: String, draft: com.vknxworks.memoctrl.data.settings.Draft, visibility: com.vknxworks.memoctrl.data.model.MemoVisibility,
        /** All the files the editor shows. */
        files: List<com.vknxworks.memoctrl.data.model.ResourceEntity>,
    ) {
        val text = settings.draftText(draft)
        appScope.launch {
            val drafts = settings.editDrafts(repo.accountKey)
            drafts.lock.withLock {
                settings.storeDraft(com.vknxworks.memoctrl.data.settings.SettingsRepository.editDraft(repo.accountKey, memoId), text)
                if (draft.content.isBlank() && draft.files.isEmpty()) return@withLock
                // Waited for with the draft stored and the lock held: a sync that removes the memo meanwhile waits too, and
                // then finds the recording. Adding one needs neither this lock nor the sync's.
                val late = arriving?.takeIf { job -> withTimeoutOrNull(ARRIVING_MS) { job.join() } == null }
                runCatching {
                    if (repo.getMemo(memoId) != null) return@runCatching
                    if (keptAsNew != memoId to draft.content) {
                        val left = (repo.stillHere(files) + repo.filesOf(draft.files)).distinctBy { it.identifier }
                        repo.createMemo(draft.content, visibility, left, location = draft.location)
                    }
                    keptAsNew = memoId to draft.content
                    drafts.clear(memoId)
                    // It took longer than that (a full or very slow phone): it becomes a memo of its own.
                    if (late != null) appScope.launch {
                        late.join()
                        repo.filesOf(draft.files).filter { it.memoId.isNullOrBlank() }.takeIf { it.isNotEmpty() }?.let { repo.createMemo("", visibility, it) }
                    }
                }
            }
        }
    }

    /** Locked: wipe the key from memory and close the session that holds the login. */
    fun onLocked() {
        vault.close()
        sessions.onLocked()
    }

    fun onUnlocked() {
        AppLock.markUnlocked()
        sessions.onUnlocked()
    }

    /** Memos of the signed-in account. Screens are only shown while signed in. */
    val repo: SyncingRepository
        get() = sessions.active.value?.repo ?: error("Not signed in")

    /** The memo ZIP export and import, which keep running when Settings closes or the app locks. */
    val zipTasks by lazy { com.vknxworks.memoctrl.ui.settings.MemoZipTasks(context, appScope) }

    /** Set by MainActivity for share sheets and shortcuts; the main screen consumes it. */
    val inbox = ActionInbox()

    /** What there is to say after signing out; the app says it once. */
    val signedOut = MutableStateFlow(com.vknxworks.memoctrl.data.auth.SessionManager.SignedOut.DONE)

    /** That the user has to sign in again was said once since the app started; the sync button says it again. */
    val loginLostSaid = MutableStateFlow(false)

    /** Signs out of [key]; goes on when the screen that asked is gone. */
    fun signOut(key: String) {
        appScope.launch { signedOut.value = sessions.signOut(key) }
    }

    /** The sign-in page has been showing for a moment. */
    fun cleanOldText() {
        appScope.launch { sessions.cleanOldTextOnce() }
    }

    init {
        // Photos taken for a memo and attachments opened in another app are copies in the cache; the
        // memo keeps its own. Clear the ones older than a day.
        appScope.launch(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60_000L
            for (name in listOf("camera", "open")) {
                java.io.File(context.cacheDir, name).listFiles()?.forEach { f ->
                    if (f.lastModified() < cutoff) runCatching { f.delete() }
                }
            }
            // Unpacked ZIP imports and export downloads only live as long as the process that made them; a
            // question left open or a process that died halfway left them behind (up to a few GB).
            context.cacheDir.listFiles()?.forEach { f ->
                if (f.isDirectory && (f.name.startsWith("import-") || f.name.startsWith("export-"))) runCatching { f.deleteRecursively() }
            }
        }
        // MemoCtrl no longer has home screen widgets: delete the choices (tag, pinned only, how many) an
        // earlier version saved for them.
        appScope.launch(Dispatchers.IO) { runCatching { context.deleteSharedPreferences("widgets") } }
        // Periodic background sync follows its settings (and is set up again at every start).
        appScope.launch {
            settings.stored
                .map { Triple(it.syncInterval, it.syncWifiOnly, it.syncCharging) }
                .distinctUntilChanged()
                .collect { (interval, wifi, charging) ->
                    runCatching {
                        BackgroundSync.apply(
                            context,
                            com.vknxworks.memoctrl.data.settings.AppSettings(syncInterval = interval, syncWifiOnly = wifi, syncCharging = charging),
                        )
                    }
                }
        }
    }

    /**
     * A quiet sync after start-up or coming back to the app. It skips servers whose version needs
     * confirming, and keeps errors in the sync status instead of showing a dialog.
     */
    fun syncInBackground() {
        val session = sessions.active.value ?: return
        if (session.account.isLocal || db.problem.value != null) return
        appScope.launch {
            try {
                if (sessions.checkSync(automatic = true) is SyncCheck.Allowed) session.repo.sync()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Shown by the sync badge.
            }
        }
    }

    private fun sameOrigin(url: HttpUrl, host: String): Boolean {
        val base = host.toHttpUrlOrNull() ?: return false
        return url.scheme == base.scheme && url.host.equals(base.host, ignoreCase = true) && url.port == base.port
    }
}

val Context.container: AppContainer
    get() = (applicationContext as MemoCtrlApp).container
