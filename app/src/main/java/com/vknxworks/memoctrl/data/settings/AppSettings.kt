package com.vknxworks.memoctrl.data.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.str
import java.io.IOException
import com.vknxworks.memoctrl.data.UNREADABLE
import com.vknxworks.memoctrl.data.api.ApiJson
import com.vknxworks.memoctrl.data.appPrefs
import com.vknxworks.memoctrl.data.lock.LockVault
import com.vknxworks.memoctrl.data.sync.EditDrafts
import com.vknxworks.memoctrl.data.model.MemoLocation
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex

enum class ThemeChoice(@StringRes val label: Int) {
    SYSTEM(R.string.theme_system),
    DARK(R.string.theme_dark),
    LIGHT(R.string.theme_light),
    BLACK(R.string.theme_black),
}

/** How a memo in a list opens in the editor, besides its menu. */
enum class EditGesture(@StringRes val label: Int) {
    NONE(R.string.edit_gesture_none),
    SINGLE(R.string.edit_gesture_tap),
    DOUBLE(R.string.edit_gesture_double),
    LONG(R.string.edit_gesture_long),
}

/** When the app lock asks again after you leave the app. */
enum class LockTimeout(@StringRes val label: Int, val millis: Long) {
    IMMEDIATELY(R.string.lock_again_immediately, 0L),
    MINUTE_1(R.string.lock_again_1m, 60_000L),
    MINUTES_5(R.string.lock_again_5m, 5 * 60_000L),
    MINUTES_15(R.string.lock_again_15m, 15 * 60_000L),
    HOUR_1(R.string.lock_again_1h, 60 * 60_000L),
    RESTART(R.string.lock_again_restart, -1L),
}

/** How often MemoCtrl syncs in the background (besides when you open it). */
enum class SyncInterval(@StringRes val label: Int, val minutes: Long) {
    OFF(R.string.sync_interval_off, 0L),
    MINUTES_15(R.string.sync_interval_15m, 15L),
    MINUTES_30(R.string.sync_interval_30m, 30L),
    HOUR_1(R.string.sync_interval_1h, 60L),
    HOURS_6(R.string.sync_interval_6h, 360L),
}

data class AppSettings(
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val dynamicColor: Boolean = false,
    val editGesture: EditGesture = EditGesture.NONE,
    /** Save every change as you type, and sync it in the background. */
    val autosave: Boolean = false,
    val searchIncludesArchived: Boolean = false,
    val appLock: Boolean = false,
    val lockTimeout: LockTimeout = LockTimeout.IMMEDIATELY,
    /** Load pictures that memos link from other websites. Off: they show as a link instead. */
    val externalImages: Boolean = false,
    /** "Hide in screenshots": FLAG_SECURE on every window (also blanks the recent-apps preview). */
    val hideScreenshots: Boolean = false,
    /** "Hide in recent apps": the recent-apps view shows a blank card. Screenshots still work. */
    val hideRecents: Boolean = false,
    /** Periodic background sync. Off until you pick an interval. */
    val syncInterval: SyncInterval = SyncInterval.OFF,
    /** Background sync only on Wi-Fi (or another unmetered network). */
    val syncWifiOnly: Boolean = false,
    /** Background sync only while the phone charges. */
    val syncCharging: Boolean = false,
    /** A notification when a background sync fails. */
    val syncFailureNotice: Boolean = false,
    /** Stay connected to the server while the app is open, and sync as soon as something changes there. */
    val liveUpdates: Boolean = true,
    /** Ask the server for the title and description of links in a memo you open. */
    val linkPreviews: Boolean = true,
    /** Draw the map of memos with a location on OpenStreetMap's map pictures (loaded from openstreetmap.org). */
    val mapTiles: Boolean = false,
)

/**
 * An unsent new memo, kept per account until it's posted or thrown away. For changes to an existing memo, [from] is the
 * mark of the text they were made in ([com.vknxworks.memoctrl.data.sync.Seen.mark]).
 */
data class Draft(
    val content: String = "",
    val location: MemoLocation? = null,
    val from: String? = null,
    /** The pictures and files added to it, by their id on this phone. */
    val files: List<String> = emptyList(),
) {
    val isEmpty get() = content.isEmpty() && location == null && files.isEmpty()

    /** Both in one: nothing of either is lost. */
    fun and(other: Draft) = Draft(
        content = listOf(content, other.content).filter { it.isNotBlank() }.joinToString("\n\n"),
        location = location ?: other.location,
        from = from,
        files = files + other.files,
    )
}

class SettingsRepository(private val context: Context, scope: CoroutineScope) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic_color")
        val editGesture = stringPreferencesKey("edit_gesture")
        val autosave = booleanPreferencesKey("autosave")
        val searchArchived = booleanPreferencesKey("search_includes_archived")
        val appLock = booleanPreferencesKey("app_lock")
        val lockTimeout = stringPreferencesKey("lock_timeout")
        val externalImages = booleanPreferencesKey("external_images")
        val hideScreenshots = booleanPreferencesKey("hide_screenshots")
        val hideRecents = booleanPreferencesKey("hide_recents")
        val syncInterval = stringPreferencesKey("sync_interval")
        val syncWifiOnly = booleanPreferencesKey("sync_wifi_only")
        val syncCharging = booleanPreferencesKey("sync_charging")
        val syncFailureNotice = booleanPreferencesKey("sync_failure_notice")
        val liveUpdates = booleanPreferencesKey("live_updates")
        val linkPreviews = booleanPreferencesKey("link_previews")
        val mapTiles = booleanPreferencesKey("map_tiles")
        /** 0.1.6's single "Hide in screenshots and recent apps": turned on, it turns both switches on. */
        val legacyHideContent = booleanPreferencesKey("hide_content")
    }

    val settings: StateFlow<AppSettings> = context.appPrefs.data
        .map { it.toSettings() }
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    /** The settings file is there but can't be read; everything that needs it waits. */
    val unreadable: StateFlow<Boolean> get() = context.appPrefs.unreadable

    fun readAgain() = context.appPrefs.tryAgain()

    /** The user's own choice: the file is set aside. The accounts come back from their second copy. */
    fun startOver() = context.appPrefs.startOver()

    /** The stored settings, without [settings]' placeholder defaults at start-up. */
    val stored: Flow<AppSettings> = context.appPrefs.data.map { it.toSettings() }

    /** The saved settings, or null while they can't be read. Waits for them after a start. */
    suspend fun known(): AppSettings? = merge(stored, unreadable.filter { it }.map { null }).first()

    private fun Preferences.toSettings() = AppSettings(
        theme = enumOr(this[K.theme], ThemeChoice.SYSTEM),
        dynamicColor = this[K.dynamic] ?: false,
        editGesture = enumOr(this[K.editGesture], EditGesture.NONE),
        autosave = this[K.autosave] ?: false,
        searchIncludesArchived = this[K.searchArchived] ?: false,
        appLock = this[K.appLock] ?: false,
        lockTimeout = enumOr(this[K.lockTimeout], LockTimeout.IMMEDIATELY),
        externalImages = this[K.externalImages] ?: false,
        hideScreenshots = this[K.hideScreenshots] ?: this[K.legacyHideContent] ?: false,
        hideRecents = this[K.hideRecents] ?: this[K.legacyHideContent] ?: false,
        syncInterval = enumOr(this[K.syncInterval], SyncInterval.OFF),
        syncWifiOnly = this[K.syncWifiOnly] ?: false,
        syncCharging = this[K.syncCharging] ?: false,
        syncFailureNotice = this[K.syncFailureNotice] ?: false,
        liveUpdates = this[K.liveUpdates] ?: true,
        linkPreviews = this[K.linkPreviews] ?: true,
        mapTiles = this[K.mapTiles] ?: false,
    )

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.appPrefs.edit { p ->
            val s = transform(p.toSettings())
            p[K.theme] = s.theme.name
            p[K.dynamic] = s.dynamicColor
            p[K.editGesture] = s.editGesture.name
            p[K.autosave] = s.autosave
            p[K.searchArchived] = s.searchIncludesArchived
            p[K.appLock] = s.appLock
            p[K.lockTimeout] = s.lockTimeout.name
            p[K.externalImages] = s.externalImages
            p[K.hideScreenshots] = s.hideScreenshots
            p[K.hideRecents] = s.hideRecents
            p[K.syncInterval] = s.syncInterval.name
            p[K.syncWifiOnly] = s.syncWifiOnly
            p[K.syncCharging] = s.syncCharging
            p[K.syncFailureNotice] = s.syncFailureNotice
            p[K.liveUpdates] = s.liveUpdates
            p[K.linkPreviews] = s.linkPreviews
            p[K.mapTiles] = s.mapTiles
            p.remove(K.legacyHideContent)
        }
    }

    // ---------- Drafts ----------

    /** With the app lock on, drafts are encrypted with its key, like the server logins. Set by the container. */
    var vault: LockVault? = null

    /** Whether a draft that is saved now is encrypted with that key: not while the lock is being turned off. */
    var sealNow: () -> Boolean = { false }

    private fun draftKey(accountKey: String) = stringPreferencesKey("draft_" + hash(accountKey))

    suspend fun draft(accountKey: String): Draft = draftIfOpen(accountKey) ?: Draft()

    /**
     * What becomes [to]'s draft when the memos of [from] move there: after its own. Null when [from] has none.
     * Throws when one of the two can't be opened now.
     */
    suspend fun joinedDraft(from: String, to: String): DraftText? {
        val moving = draftIfOpen(from)
        val there = draftIfOpen(to)
        if (moving == null || there == null) throw IOException(str(R.string.error_unlock_first))
        return if (moving.isEmpty) null else draftText(there.and(moving))
    }

    /** Null when there is a draft that can't be opened now, because the app is locked. */
    private suspend fun draftIfOpen(accountKey: String): Draft? {
        val stored = context.appPrefs.data.first()[draftKey(accountKey)] ?: return Draft()
        val raw = (if (LockVault.isSealed(stored)) vault?.open(stored) else stored) ?: return null
        return parseDraft(raw) ?: Draft()
    }

    private val editLock = Mutex()

    /** The changes to memos of [accountKey] that were kept aside. */
    fun editDrafts(accountKey: String): EditDrafts = object : EditDrafts {
        override val lock = editLock
        override suspend fun read(memoId: String) = draftIfOpen(editDraft(accountKey, memoId))
        override suspend fun clear(memoId: String) = clearDraft(editDraft(accountKey, memoId))
    }

    private fun parseDraft(raw: String): Draft? =
        runCatching { ApiJson.decodeFromString(StoredDraft.serializer(), raw) }.getOrNull()?.let { Draft(it.content, it.location, it.from, it.files) }

    suspend fun saveDraft(accountKey: String, draft: Draft) = storeDraft(accountKey, draftText(draft))

    /**
     * [draft] as it is stored: [plain], empty when there's nothing to keep, or [sealed], encrypted with the app lock's key
     * while that was still there. Which of the two is saved is decided where it is saved.
     */
    class DraftText internal constructor(internal val plain: String, internal val sealed: String?)

    fun draftText(draft: Draft): DraftText {
        if (draft.isEmpty) return DraftText("", null)
        val plain = ApiJson.encodeToString(StoredDraft.serializer(), StoredDraft(draft.content, draft.location, draft.from, draft.files))
        return DraftText(plain, vault?.takeIf { it.enabled }?.seal(plain))
    }

    suspend fun storeDraft(accountKey: String, draft: DraftText) {
        context.appPrefs.edit { p ->
            // Asked here: the lock may have been turned off since the draft was encrypted, and its key is gone then.
            // Locked without having been encrypted before, it can't be kept.
            val text = if (draft.plain.isEmpty() || !sealNow()) draft.plain else vault?.seal(draft.plain) ?: draft.sealed ?: return@edit
            // A draft that is there but can't be read isn't "no draft": it is kept beside the new one.
            p[draftKey(accountKey)]?.takeIf { !LockVault.isSealed(it) && parseDraft(it) == null }
                ?.let { p[stringPreferencesKey(draftKey(accountKey).name + UNREADABLE + System.currentTimeMillis())] = it }
            if (text.isEmpty()) p.remove(draftKey(accountKey)) else p[draftKey(accountKey)] = text
        }
    }

    /** Drafts encrypted with a key that is gone can't be read by anyone any more. */
    suspend fun clearSealedDrafts() {
        context.appPrefs.edit { p ->
            p.asMap().keys.filter { it.name.startsWith("draft_") }.map { stringPreferencesKey(it.name) }
                .filter { k -> p[k]?.let(LockVault::isSealed) == true }.forEach { p.remove(it) }
        }
    }

    /** The app lock is being turned off: its key goes, so the drafts can't stay encrypted with it. */
    suspend fun unsealDrafts() {
        context.appPrefs.edit { p ->
            p.asMap().keys.filter { it.name.startsWith("draft_") }.forEach { k ->
                val key = stringPreferencesKey(k.name)
                p[key]?.takeIf(LockVault::isSealed)?.let { vault?.open(it) }?.let { p[key] = it }
            }
        }
    }

    /** The lock couldn't be turned off after all: the drafts are encrypted with its key again. */
    suspend fun sealDrafts() {
        context.appPrefs.edit { p ->
            p.asMap().keys.filter { it.name.startsWith("draft_") }.forEach { k ->
                val key = stringPreferencesKey(k.name)
                p[key]?.takeIf { !LockVault.isSealed(it) }?.let { vault?.seal(it) }?.let { p[key] = it }
            }
        }
    }

    suspend fun clearDraft(accountKey: String) {
        context.appPrefs.edit { it.remove(draftKey(accountKey)) }
    }

    /** Signing out: the drafts under these names, also the ones that couldn't be read and were kept beside them. */
    suspend fun clearDrafts(names: List<String>) {
        val keys = names.map { draftKey(it).name }.toSet()
        context.appPrefs.edit { p ->
            p.asMap().keys.filter { it.name.substringBefore(UNREADABLE) in keys }.forEach { p.remove(it) }
        }
    }

    /** Every draft of every account, including unsaved edits kept when the app lock closed the editor. */
    suspend fun clearAllDrafts() {
        withContext(Dispatchers.IO) { context.appPrefs.deleteKept() }
        context.appPrefs.edit { p ->
            p.asMap().keys.filter { it.name.startsWith("draft_") }.forEach { p.remove(it) }
        }
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    companion object {
        /** The name of the draft with unsaved changes to memo [memoId]. */
        fun editDraft(accountKey: String, memoId: String) = "$accountKey|edit:$memoId"

        fun hash(s: String): String =
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }
}

@kotlinx.serialization.Serializable
private data class StoredDraft(val content: String = "", val location: MemoLocation? = null, val from: String? = null, val files: List<String> = emptyList())
