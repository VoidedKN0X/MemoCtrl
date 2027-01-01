package com.vknxworks.memoctrl.data.sync

import android.net.Uri
import androidx.core.net.toUri
import com.vknxworks.memoctrl.data.api.AccessTokenInvalidException
import com.vknxworks.memoctrl.data.api.LoginLostException
import com.vknxworks.memoctrl.data.api.ApiException
import com.vknxworks.memoctrl.data.api.MemosRemote
import com.vknxworks.memoctrl.data.api.NoAnswerException
import com.vknxworks.memoctrl.data.db.MemoDatabase
import com.vknxworks.memoctrl.data.db.PendingDelete
import com.vknxworks.memoctrl.data.files.FileStorage
import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.model.MemoLocation
import com.vknxworks.memoctrl.data.model.MemoLocationChange
import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.RemoteMemo
import com.vknxworks.memoctrl.data.model.RemoteResource
import com.vknxworks.memoctrl.data.model.ResourceEntity
import com.vknxworks.memoctrl.data.model.SyncStatus
import com.vknxworks.memoctrl.data.model.User
import com.vknxworks.memoctrl.util.extractTags
import com.vknxworks.memoctrl.util.hasTag
import com.vknxworks.memoctrl.util.rewriteTag
import com.vknxworks.memoctrl.data.api.LocalRemote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.UUID
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.str

/**
 * Offline-first memos for one account. Every change is written to the phone first and pushed to the
 * server right after (or a moment later while autosave is typing); a full sync pulls the server's
 * memos and merges both sides. When both sides changed the same memo, yours stays in it and the other
 * text becomes a second memo, so nothing is lost.
 */
class SyncingRepository(
    private val db: MemoDatabase,
    private val files: FileStorage,
    val remote: MemosRemote,
    val accountKey: String,
    initialUser: User,
    deferredPushDelayMillis: Long = 2000,
    private val onUserSynced: suspend (User) -> Unit = {},
    /** False when the saved login can't be opened: changes are kept for later and the server is left alone. */
    private val signedIn: Boolean = true,
    private val drafts: EditDrafts? = null,
) {
    private var currentUser: User = initialUser
    private val operationMutex = Mutex()
    // Errors here are shown by the sync status; an unexpected one must never crash the app.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
    private val deferred = DeferredPushScheduler(scope, deferredPushDelayMillis) { identifier ->
        if (db.getMemoById(identifier, accountKey)?.needsSync == true) enqueuePushMemo(identifier)
    }
    private var pendingDetailedError: String? = null
    private val _syncStatus = MutableStateFlow(SyncStatus())
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val askedForFiles = AskedForFiles()

    val user: User get() = currentUser

    /** A local-only account ("Use without a server"): memos only live on the phone and nothing syncs. */
    val isLocal: Boolean get() = remote is LocalRemote

    /** Whether a change still has to reach the server. Never for a local-only account. */
    private val pending: Boolean get() = !isLocal

    init {
        scope.launch {
            refreshUnsyncedCount()
            if (!isLocal && !signedIn) setSyncError(LoginLostException().message)
        }
    }

    // ---------- Reading ----------

    /** The timeline (with attachments), reloaded after every change on the phone. */
    fun observeMemos(): Flow<List<MemoEntity>> = db.changes
        .debounce(80)
        .conflate()
        .map { listMemos() }
        .flowOn(Dispatchers.IO)

    /** Archived memos, reloaded after every change. */
    fun observeArchived(): Flow<List<MemoEntity>> = db.changes
        .debounce(80)
        .conflate()
        .map { listArchivedMemos() }
        .flowOn(Dispatchers.IO)

    suspend fun listMemos(): List<MemoEntity> = db.orWait { withResources(db.getAllMemos(accountKey)) }

    suspend fun listArchivedMemos(): List<MemoEntity> = db.orWait { withResources(db.getArchivedMemos(accountKey)) }

    suspend fun getMemo(identifier: String): MemoEntity? = db.orWait { db.getMemoById(identifier, accountKey)?.let { withResources(it) } }

    suspend fun listTags(): List<String> =
        db.orWait { db.getAllMemos(accountKey) }.asSequence()
            .flatMap { extractTags(it.content).asSequence() }
            .filter { it.isNotBlank() }
            .toSortedSet()
            .toList()

    suspend fun listResources(): List<ResourceEntity> = db.orWait { db.getAllResources(accountKey) }

    /** Memos (archived ones too) that have [tag] or one of its sub-tags. */
    private suspend fun memosWithTag(tag: String): List<MemoEntity> {
        val all = db.getAllMemosForSync(accountKey)
        // Every memo's text is parsed: off the main thread.
        return withContext(Dispatchers.Default) { all.filter { !it.isDeleted && hasTag(it.content, tag) } }
    }

    /** How many memos renaming or deleting [tag] would change, for the confirmation. */
    suspend fun countMemosWithTag(tag: String): Int = memosWithTag(tag).size

    // ---------- Tags ----------

    /**
     * Renames [oldTag] to [newTag] (and its sub-tags with it), or removes it from every memo when
     * [newTag] is null. Memos has no tag of its own to rename on the servers the app supports, except
     * Memos 0.21, which can rename a tag in all its memos with one request; that's used when it can
     * be (online, and no memo with the tag has changes still waiting). Otherwise every memo is rewritten
     * here and synced like any other edit, so it works offline too. Returns how many memos changed.
     */
    suspend fun renameTag(oldTag: String, newTag: String?): Int {
        val affected = memosWithTag(oldTag)
        if (affected.isEmpty()) return 0
        // The server only renames the tag itself, not its sub-tags.
        val hasSubTags = withContext(Dispatchers.Default) {
            affected.any { m -> extractTags(m.content).any { it.startsWith("$oldTag/") } }
        }
        if (newTag != null && !isLocal && signedIn && affected.none { it.needsSync } && !hasSubTags && renameOnServer(oldTag, newTag)) {
            // The server changed the memos: fetch them. If that doesn't work now, the next sync does.
            try {
                sync()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
            return affected.size
        }
        var changed = 0
        for (memo in affected) if (rewriteTagIn(memo.identifier, oldTag, newTag)) changed++
        if (newTag == null && !isLocal && signedIn) {
            // Memos 0.21 also keeps a list of tags; take it off there too. Nothing to do on newer servers.
            scope.launch {
                operationMutex.withLock { tryRemote { remote.deleteTag(oldTag) } }
            }
        }
        return changed
    }

    private suspend fun renameOnServer(oldTag: String, newTag: String): Boolean = operationMutex.withLock {
        try {
            remote.renameTag(oldTag, newTag)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun rewriteTagIn(identifier: String, oldTag: String, newTag: String?): Boolean {
        while (true) {
            val existing = db.getMemoById(identifier, accountKey) ?: return false
            if (existing.isDeleted) return false
            val content = withContext(Dispatchers.Default) { rewriteTag(existing.content, oldTag, newTag) }
            if (content == existing.content) return false
            val updated = existing.copy(
                content = content,
                needsSync = pending,
                lastModified = nextLastModified(existing),
                resources = emptyList(),
            )
            if (change { insertMemoIfUnchanged(updated, existing.lastModified).also { if (it) beforeChange(existing) } }) break
        }
        refreshUnsyncedCount()
        enqueuePushMemo(identifier)
        return true
    }

    // ---------- Writing ----------

    suspend fun createMemo(
        content: String,
        visibility: MemoVisibility,
        resources: List<ResourceEntity>,
        deferPush: Boolean = false,
        location: MemoLocation? = null,
        /** When the memo was written, for memos brought in from a file. Now when left out. */
        date: Instant? = null,
        pinned: Boolean = false,
        archived: Boolean = false,
    ): MemoEntity {
        val now = Instant.now()
        val memo = MemoEntity(
            identifier = UUID.randomUUID().toString(),
            remoteId = null,
            accountKey = accountKey,
            content = content,
            location = location,
            date = date ?: now,
            visibility = visibility,
            pinned = pinned,
            archived = archived,
            needsSync = pending,
            isDeleted = false,
            lastModified = now,
            lastSyncedAt = null,
        )
        db.insertMemo(memo)
        resources.forEach { db.attachResourceToMemo(it, memo.identifier, accountKey) }
        refreshUnsyncedCount()
        if (deferPush) deferred.schedule(memo.identifier) else enqueuePushMemo(memo.identifier)
        return withResources(memo)
    }

    suspend fun updateMemo(
        identifier: String,
        content: String? = null,
        resources: List<ResourceEntity>? = null,
        visibility: MemoVisibility? = null,
        pinned: Boolean? = null,
        deferPush: Boolean = false,
        location: MemoLocationChange? = null,
    ): MemoEntity = update(identifier, content, resources, visibility, pinned, deferPush, location, null).first

    /**
     * [updateMemo] for a text that was written from what is in [seen]. What another device wrote in the memo since isn't
     * lost: that text becomes a memo of its own, and files that came with it stay. True when there is such a second memo.
     */
    suspend fun updateSeen(
        identifier: String,
        seen: Seen,
        content: String,
        resources: List<ResourceEntity>? = null,
        visibility: MemoVisibility? = null,
        deferPush: Boolean = false,
        location: MemoLocationChange? = null,
    ): Pair<MemoEntity, Boolean> {
        val kept = resources?.let { mine ->
            val ids = mine.mapTo(HashSet()) { it.identifier }
            mine + db.getMemoResources(identifier, accountKey).filter { it.identifier !in seen.files && it.identifier !in ids }
        }
        val (memo, second) = update(identifier, content, kept, visibility, null, deferPush, location, seen)
        second?.let { enqueuePushMemo(it) }
        return memo to (second != null)
    }

    /** The memo as it is now, and the id of the second one with the text that would have been lost. */
    private suspend fun update(
        identifier: String,
        content: String?,
        resources: List<ResourceEntity>?,
        visibility: MemoVisibility?,
        pinned: Boolean?,
        deferPush: Boolean,
        location: MemoLocationChange?,
        seen: Seen?,
    ): Pair<MemoEntity, String?> {
        var updated: MemoEntity
        var second: MemoEntity?
        // Compare-and-set, so a push landing between the read and the write (it records the server id)
        // isn't overwritten with the stale copy, which would create the memo on the server again.
        do {
            val existing = db.getMemoById(identifier, accountKey) ?: throw MemoGoneException(str(R.string.error_memo_gone))
            updated = existing.copy(
                content = content ?: existing.content,
                location = if (location != null) location.value else existing.location,
                visibility = visibility?.let { seen?.visibility(it, existing.visibility) ?: it } ?: existing.visibility,
                pinned = pinned ?: existing.pinned,
                needsSync = pending,
                isDeleted = false,
                lastModified = nextLastModified(existing),
                resources = emptyList(),
            )
            // (Its files stay with the first one.)
            second = existing.takeIf { seen?.overtaken(it.content, updated.content) == true }?.let { secondMemo(it) }
        } while (!change { insertMemoIfUnchanged(updated, existing.lastModified).also { if (it) { beforeChange(existing); second?.let(::insertMemo) } } })

        if (resources != null) {
            val keep = resources.mapTo(HashSet()) { it.identifier }
            val sent = change {
                val out = getMemoResources(identifier, accountKey).filter { it.identifier !in keep }
                val ids = out.mapNotNull { sentAs(it) }
                ids.forEach { putPendingDelete(PendingDelete(it, sent = true), accountKey) }
                out.forEach { deleteResource(it) }
                takenOut(identifier, out)
                ids
            }
            if (sent.isNotEmpty()) enqueueDeletes()
            resources.forEach { db.attachResourceToMemo(it, identifier, accountKey) }
        }

        refreshUnsyncedCount()
        if (deferPush) deferred.schedule(identifier) else enqueuePushMemo(identifier)
        return withResources(updated) to second?.identifier
    }

    /** Remembers what the server has of [memo], as it was read, when this is the first change to it since it was in step. */
    private fun MemoDatabase.Batch.beforeChange(memo: MemoEntity) {
        if (!memo.needsSync && memo.remoteId != null) putOnServer(memo.identifier, OnServer(listOf(Seen.mark(memo.content))))
    }

    /** Remembers that these were taken out of the memo here: a change on another device doesn't bring them back. */
    private fun MemoDatabase.Batch.takenOut(memoId: String, resources: List<ResourceEntity>) {
        val ids = resources.mapNotNull { it.remoteId }
        if (ids.isEmpty()) return
        val there = getOnServer(memoId) ?: OnServer()
        putOnServer(memoId, there.copy(removed = there.removed + ids))
    }

    /** A new memo with what is in [memo], to be sent. Not pinned: one of the two is enough. */
    private fun secondMemo(memo: MemoEntity) = memo.copy(
        identifier = UUID.randomUUID().toString(),
        remoteId = null,
        pinned = false,
        needsSync = pending,
        isDeleted = false,
        lastModified = Instant.now(),
        lastSyncedAt = null,
        resources = emptyList(),
    )

    suspend fun flushPendingPush(identifier: String) = deferred.flush(identifier)

    suspend fun deleteMemo(identifier: String) {
        val memo = db.getMemoById(identifier, accountKey) ?: return
        if (isLocal) {
            // Nothing to tell a server: gone for good straight away, with its files.
            deferred.cancel(identifier)
            permanentlyDeleteMemo(identifier)
            return
        }
        change {
            beforeChange(memo)
            insertMemo(memo.copy(isDeleted = true, needsSync = true, lastModified = nextLastModified(memo)))
        }
        refreshUnsyncedCount()
        deferred.cancel(identifier)
        enqueuePushMemo(identifier)
    }

    suspend fun archiveMemo(identifier: String) = setArchived(identifier, true)

    suspend fun restoreMemo(identifier: String) = setArchived(identifier, false)

    private suspend fun setArchived(identifier: String, archived: Boolean) {
        val memo = db.getMemoById(identifier, accountKey) ?: return
        change {
            beforeChange(memo)
            insertMemo(memo.copy(archived = archived, needsSync = pending, lastModified = nextLastModified(memo)))
        }
        refreshUnsyncedCount()
        enqueuePushMemo(identifier)
    }

    /** Keeps a copy of a picked file on the phone and uploads it with its memo (or right away if it has none). */
    suspend fun createResource(filename: String, type: MediaType?, contentUri: Uri, memoIdentifier: String? = null, id: String = UUID.randomUUID().toString()): ResourceEntity {
        val uri = files.saveFile(accountKey, contentUri, id + "_" + filename)
        val resource = ResourceEntity(
            identifier = id,
            remoteId = null,
            accountKey = accountKey,
            date = Instant.now(),
            filename = filename,
            uri = uri.toString(),
            localUri = uri.toString(),
            mimeType = type?.toString(),
            memoId = memoIdentifier?.takeIf { db.getMemoById(it, accountKey) != null },
        )
        db.insertResource(resource)
        if (resource.memoId != null) {
            changeFiles(resource.memoId, null)
            enqueuePushMemo(resource.memoId)
        } else {
            enqueuePushResource(resource.identifier)
        }
        refreshUnsyncedCount()
        return resource
    }

    suspend fun deleteResource(identifier: String) {
        var there: PendingDelete? = null
        val resource = change {
            getResourceById(identifier, accountKey)?.also { r ->
                there = r.remoteId?.let { PendingDelete(it, sent = false) } ?: sentAs(r)?.let { PendingDelete(it, sent = true) }
                there?.let { putPendingDelete(it, accountKey) }
                deleteResource(r)
            }
        } ?: return
        val memoId = resource.memoId
        if (!memoId.isNullOrBlank()) {
            changeFiles(memoId, resource)
        }
        if (there != null) enqueueDeletes()
        if (!memoId.isNullOrBlank()) enqueuePushMemo(memoId)
        refreshUnsyncedCount()
    }

    /** The attachments of a memo changed: it has to be sent. [out]: the one that was taken out. */
    private suspend fun changeFiles(memoId: String, out: ResourceEntity?) = change {
        val memo = getMemoById(memoId, accountKey) ?: return@change
        beforeChange(memo)
        if (out != null) takenOut(memoId, listOf(out))
        insertMemo(memo.copy(needsSync = pending, lastModified = nextLastModified(memo)))
    }

    /** Keeps a downloaded server file as the attachment's copy on the phone, so it opens offline next time. */
    suspend fun cacheResourceFile(identifier: String, downloaded: File): ResourceEntity? {
        val resource = db.getResourceById(identifier, accountKey) ?: return null
        existingLocalFile(resource)?.let { return resource }
        val canonical = downloaded.inputStream().use {
            files.saveFile(accountKey, it, "${resource.identifier}_${resource.filename}")
        }.toString()
        val updated = resource.copy(
            uri = if (resource.remoteId == null && resource.uri.toUri().scheme == "file") canonical else resource.uri,
            localUri = canonical,
        )
        change {
            insertResource(updated)
            gone += resource
        }
        return updated
    }

    // ---------- Sync ----------

    /** Pulls everything from the server and pushes what changed here. Throws when it didn't fully work. */
    suspend fun sync() {
        if (isLocal) return
        if (!signedIn) throw LoginLostException()
        operationMutex.withLock {
            setSyncing(true)
            pendingDetailedError = null
            try {
                syncInternal()
                setSyncError(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                setSyncError(e.message ?: str(R.string.error_sync_failed))
                throw e
            } finally {
                refreshUnsyncedCount()
                setSyncing(false)
            }
        }
    }

    private suspend fun syncInternal() {
        refreshCurrentUser()
        // (When that fails again it was said before, and the memos sync all the same.)
        if (!deleteTakenOut()) pendingDetailedError = null

        // Both lists are asked for at the same time; the result is the same list in the same order.
        val remoteMemos = coroutineScope {
            val normal = async { remote.listMemos() }
            val archived = async { remote.listArchivedMemos() }
            normal.await() + archived.await()
        }
        val remoteById = remoteMemos.associateBy { remoteMemoId(it) }

        var firstError: String? = null
        fun recordFailure() {
            if (firstError == null) firstError = consumeDetailedError() ?: str(R.string.error_some_memos)
        }

        // New memos that were sent without an answer, before the server's copy would be taken for a memo from elsewhere.
        takeOver(db.getPendingCreates(accountKey), remoteMemos)

        val localByRemoteId = db.getAllMemosForSync(accountKey).mapNotNull { m -> m.remoteId?.let { it to m } }.toMap()

        // The server's memos are merged in groups: everything that only needs the phone's own database
        // (new and changed memos from the server, memos that are already the same) is read and written
        // for a whole group on one thread and committed together. Memos that need the server (a push, a
        // delete there, a conflict) are done right after their group, one at a time as before.
        try {
            for (group in remoteMemos.chunked(SYNC_BATCH_SIZE)) {
                val waiting = ArrayList<RemoteMemo>()
                change(announce = false) {
                    for (remoteMemo in group) {
                        if (mergeLocally(this, remoteMemo, localByRemoteId) != null) waiting += remoteMemo
                    }
                }
                if (waiting.isEmpty()) continue
                // Waiting for the server can take a while: let the lists show what's merged so far.
                db.announceHeldBack()
                for (remoteMemo in waiting) if (!mergeWithServer(remoteMemo, localByRemoteId)) recordFailure()
            }
        } finally {
            // One reload of the lists for everything the groups wrote, also when the sync stopped halfway.
            db.announceHeldBack()
        }

        val missing = ArrayList<MemoEntity>()
        for (snapshot in db.getAllMemosForSync(accountKey)) {
            // This list was read a moment ago. A memo that is on the server's list, got its server id
            // after that list was fetched, or has nothing waiting needs nothing here (the same checks as
            // below); only the others are read again, since a push in this loop can take seconds.
            if (snapshot.remoteId != null) {
                if (remoteById.containsKey(snapshot.remoteId) || !localByRemoteId.containsKey(snapshot.remoteId)) continue
            } else if (!snapshot.isDeleted && !snapshot.needsSync) {
                continue
            }
            val local = db.getMemoById(snapshot.identifier, accountKey) ?: continue
            if (local.remoteId != null && remoteById.containsKey(local.remoteId)) continue
            // A conflict copy (or a push running alongside) can get a server id after the server list
            // was fetched. Missing from that list doesn't mean it was deleted on the server.
            if (local.remoteId != null && !localByRemoteId.containsKey(local.remoteId)) continue

            if (local.remoteId != null) {
                // It was on the server before and isn't in its list any more.
                missing += local
                continue
            }

            when {
                local.isDeleted -> deleteIfUnchanged(local)
                local.needsSync -> if (!pushLocalMemo(local.identifier, forceCreate = true, looked = true)) recordFailure()
            }
        }

        val left = MissingMemos.settle(missing, remote::findMemo, object : MissingMemos.Phone {
            override suspend fun read(identifier: String) = db.getMemoById(identifier, accountKey)
            override suspend fun hasUnsent(memo: MemoEntity) = memo.needsSync || db.getMemoResources(memo.identifier, accountKey).any { it.remoteId == null }
            override suspend fun delete(memo: MemoEntity) = removeGone(memo)
            override suspend fun merge(memo: MemoEntity, onServer: RemoteMemo) {
                if (!mergeWithServer(onServer, mapOf(remoteMemoId(onServer) to memo))) recordFailure()
            }
            override suspend fun sendAsNew(memo: MemoEntity) {
                // Its files usually went with it on the server.
                if (!sendGoneFilesAgain(memo, asNew = true) || !pushLocalMemo(memo.identifier, forceCreate = true)) recordFailure()
            }
        })
        if (left != null) throw ApiException(str(R.string.error_list_incomplete))

        firstError?.let { throw ApiException(it) }
    }

    /** Merges one of the server's memos, with the requests that takes. False when one of them failed. */
    private suspend fun mergeWithServer(remoteMemo: RemoteMemo, localByRemoteId: Map<String, MemoEntity>): Boolean {
        // Read and decided right before the request: autosave keeps writing during a sync.
        val needed = change { mergeLocally(this, remoteMemo, localByRemoteId) } ?: return true
        val local = needed.local
        return when (needed.step) {
            ServerStep.DELETE_ON_SERVER ->
                tryRemote { gone { remote.deleteMemo(remoteMemoId(remoteMemo)) } }.also { if (it) deleteIfUnchanged(local) }
            ServerStep.PUSH -> pushLocalMemo(local.identifier)
            ServerStep.CONFLICT -> keepBoth(local, remoteMemo)
        }
    }

    private enum class ServerStep { DELETE_ON_SERVER, PUSH, CONFLICT }

    /** What merging [local] with the server's version still needs from the server. */
    private class NeedsServer(val local: MemoEntity, val step: ServerStep)

    /**
     * Merges one memo from the server's list with the phone's copy as far as that needs no request:
     * takes over the server's version, or marks the memo as synced when both are the same. Returns null
     * when that was all, or what has to be done with the server (nothing is written in that case).
     */
    private fun mergeLocally(batch: MemoDatabase.Batch, remoteMemo: RemoteMemo, localByRemoteId: Map<String, MemoEntity>): NeedsServer? {
        val remoteId = remoteMemoId(remoteMemo)
        // Read again: the snapshot can be seconds old, and autosave keeps writing during a sync.
        val local = localByRemoteId[remoteId]?.let { batch.getMemoById(it.identifier, accountKey) }

        if (local == null) {
            applyRemoteMemoIn(batch, remoteMemo)
            return null
        }

        if (local.isDeleted) {
            if (!local.needsSync) {
                applyRemoteMemoIn(batch, remoteMemo, local.identifier, expectedLastModified = local.lastModified)
                return null
            }
            if (hasRemoteChanged(local, remoteMemo) || !memoEquivalent(batch, local, remoteMemo)) {
                applyRemoteMemoIn(batch, remoteMemo, local.identifier, expectedLastModified = local.lastModified)
                return null
            }
            return NeedsServer(local, ServerStep.DELETE_ON_SERVER)
        }

        if (memoEquivalent(batch, local, remoteMemo)) {
            markSynced(batch, local, remoteMemo)
            return null
        }

        if (!local.needsSync) {
            applyRemoteMemoIn(batch, remoteMemo, local.identifier, expectedLastModified = local.lastModified)
            return null
        }
        return NeedsServer(local, if (!hasRemoteChanged(local, remoteMemo)) ServerStep.PUSH else ServerStep.CONFLICT)
    }

    private suspend fun refreshCurrentUser() {
        val user = try {
            remote.currentUser()
        } catch (e: ApiException) {
            if (e.isUnauthorized) throw AccessTokenInvalidException()
            throw e
        }
        currentUser = user
        onUserSynced(user)
    }

    /** Runs a server call, keeping its error message for the sync status. False when it failed. */
    private suspend fun tryRemote(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        if (pendingDetailedError == null) pendingDetailedError = e.message
        false
    }

    /**
     * Deletes something on the server. When Memos itself says it isn't there, that's what was wanted: the answer to an
     * earlier try got lost, or it was deleted elsewhere. (Any other 404 can come from something in between.)
     */
    private suspend fun gone(delete: suspend () -> Unit) {
        try { delete() } catch (e: ApiException) {
            if (!e.notFound) throw e
        }
    }

    /**
     * Links memos that were sent without an answer to what the server made of them ([PendingCreate.find]). The text on the
     * phone stays as it is; what was edited since is sent as a change. True when one was found.
     */
    private suspend fun takeOver(pending: List<PendingCreate>, onServer: List<RemoteMemo>): Boolean {
        if (pending.isEmpty()) return false
        val onPhone = db.getAllMemosForSync(accountKey)
        val known = onPhone.mapNotNullTo(HashSet()) { it.remoteId }
        // One that was deleted here meanwhile isn't looked for: nothing is ever deleted on the server because of a likeness.
        val deleted = onPhone.filter { it.isDeleted }.mapTo(HashSet()) { it.identifier }
        val found = PendingCreate.find(pending.filter { it.memoId !in deleted }, onServer, known)
        for ((memoId, remoteMemo) in found) {
            // Changed on the server since, on its website for example: like any memo that was changed in both places.
            val asSent = pending.first { it.memoId == memoId }.isAsSent(remoteMemo)
            repeat(MAX_RECONCILE_ATTEMPTS) {
                val current = db.getMemoById(memoId, accountKey) ?: return@repeat
                if (current.remoteId == remoteMemo.remoteId) return@repeat
                db.insertMemoIfUnchanged(
                    current.copy(remoteId = remoteMemo.remoteId, lastSyncedAt = if (asSent) remoteMemo.updatedAt ?: remoteMemo.date else Instant.EPOCH, needsSync = true, resources = emptyList()),
                    current.lastModified,
                )
            }
            if (db.getMemoById(memoId, accountKey)?.remoteId == remoteMemo.remoteId) db.clearPendingCreate(memoId)
        }
        return found.isNotEmpty()
    }

    /**
     * [looked]: the server's list was read a moment ago and what was sent without an answer isn't on it. [ask]: it wasn't,
     * so another device may have changed the memo since the last sync; the server is asked first.
     */
    private suspend fun pushLocalMemo(identifier: String, forceCreate: Boolean = false, looked: Boolean = false, ask: Boolean = false): Boolean {
        pendingDetailedError = null
        val local = db.getMemoById(identifier, accountKey) ?: return true
        val before = if (forceCreate || local.remoteId == null) db.getPendingCreates(accountKey).filter { it.memoId == identifier } else emptyList()
        if (before.isNotEmpty() && !looked && !local.isDeleted) {
            var onServer: List<RemoteMemo>? = null
            if (!tryRemote { onServer = remote.listMemos() + remote.listArchivedMemos() }) return false
            if (takeOver(before, onServer.orEmpty())) {
                // It's there. When it couldn't be linked because of an edit right now, the next push does it.
                if (db.getMemoById(identifier, accountKey)?.remoteId.let { it == null || it == local.remoteId }) return false
                val linked = db.getMemoById(identifier, accountKey) ?: return true
                val theirs = onServer.orEmpty().firstOrNull { it.remoteId == linked.remoteId }
                if (theirs != null && !linked.isDeleted && linked.lastSyncedAt == Instant.EPOCH) return keepBoth(linked, theirs)
                return pushLocalMemo(identifier, looked = true)
            }
        }

        if (ask && !forceCreate && local.remoteId != null) {
            var theirs: RemoteMemo? = null
            if (!tryRemote { theirs = remote.findMemo(local.remoteId) }) return false
            theirs?.takeIf { hasRemoteChanged(local, it) }?.let { there ->
                if (!local.isDeleted) return keepBoth(local, there)
                // Deleted here, changed there: it comes back with the new text, as in a sync.
                if (Seen.losesText(there, local.content, change { getOnServer(local.identifier) })) {
                    applyRemoteMemo(there, local.identifier, expectedLastModified = local.lastModified)
                    return true
                }
            }
        }

        if (local.isDeleted) {
            if (local.remoteId != null && !tryRemote { gone { remote.deleteMemo(local.remoteId) } }) return false
            deleteIfUnchanged(local)
            return true
        }

        // A memo made anew names its files itself: the one they were sent for before isn't there any more, and the server refuses that.
        val uploaded = ensureUploadedResources(local, if (forceCreate) null else local.remoteId)
        if (uploaded.failed > 0) {
            if (pendingDetailedError == null) pendingDetailedError = str(R.string.error_attachments_failed)
            return false
        }
        val resourceIds = uploaded.remoteIds

        if (!forceCreate && local.remoteId != null) {
            var result: RemoteMemo? = null
            // Written down first: the answer can get lost although the server has it.
            val sent = change { (getOnServer(identifier) ?: OnServer()).sending(local.content).also { putOnServer(identifier, it) } }
            var refused = false
            val ok = tryRemote {
                try {
                    result = remote.updateMemo(
                        remoteId = local.remoteId,
                        content = local.content,
                        resourceRemoteIds = resourceIds,
                        visibility = local.visibility,
                        pinned = local.pinned,
                        archived = local.archived,
                        location = if (remote.supportsLocation) MemoLocationChange(local.location) else null,
                    )
                } catch (e: ApiException) {
                    refused = e.aboutWhatWasSent
                    throw e
                }
            }
            val updated = result
            if (!ok || updated == null) {
                // It may be about a file that isn't there any more; the next try goes without it, or with a new one.
                if (refused) sendGoneFilesAgain(local, asNew = false)
                return false
            }
            change { if (getMemoById(identifier, accountKey) != null) putOnServer(identifier, (getOnServer(identifier) ?: sent).answered(updated.content, sent)) }
            reconcileServerCreatedMemo(local, updated.copy(archived = local.archived))
            return true
        }

        var created: RemoteMemo? = null
        val sending = PendingCreate(
            memoId = identifier,
            // Kept for every new try: a server that got it before refuses to make it twice.
            id = before.firstOrNull()?.id ?: PendingCreate.newId(),
            content = local.content,
            visibility = local.visibility,
            attachments = resourceIds.toSet(),
        )
        // Written down first: the app can be closed while it waits for the answer.
        db.putPendingCreate(sending)
        change { if (getMemoById(identifier, accountKey) != null) putOnServer(identifier, (getOnServer(identifier) ?: OnServer()).sending(local.content)) }
        val ok = tryRemote {
            try {
                created = remote.createMemo(
                    content = local.content,
                    visibility = local.visibility,
                    resourceRemoteIds = resourceIds,
                    createdAt = local.date,
                    location = if (remote.supportsLocation) local.location else null,
                    id = sending.id,
                )
            } catch (e: NoAnswerException) {
                throw IOException(str(R.string.error_memo_no_answer), e)
            } catch (e: ApiException) {
                // The server said no, so there is no memo; 409 says there is one with this id already. After an error of its own (or one that isn't from Memos) it isn't sure.
                if (e.status in 400..499 && e.status != 409) db.clearPendingCreate(identifier)
                // Taken by something this account can't see: another id at the next try, or the memo would never get there.
                // Asked for by itself: a list that came back empty would make it a second one.
                if (e.status == 409) {
                    val taken = try {
                        remote.findMemo(sending.id).let { it == null || it.creatorId != null && it.creatorId != currentUser.identifier }
                    } catch (x: ApiException) {
                        x.status == 403
                    } catch (x: IOException) {
                        false
                    }
                    if (taken) db.clearPendingCreate(identifier)
                }
                throw e
            } catch (e: IOException) {
                // It never went out.
                if (before.isEmpty()) db.clearPendingCreate(identifier)
                throw e
            }
        }
        var remoteMemo = created
        if (!ok || remoteMemo == null) return false
        val createdId = remoteMemoId(remoteMemo)
        val asCreated = OnServer(listOf(Seen.mark(remoteMemo.content)))
        change { if (getMemoById(identifier, accountKey) != null) putOnServer(identifier, (getOnServer(identifier) ?: asCreated).copy(texts = asCreated.texts)) }

        // A new memo can't be created pinned or archived; set those right after.
        if (local.pinned || local.archived) {
            var after: RemoteMemo? = null
            val updatedOk = tryRemote {
                after = remote.updateMemo(
                    remoteId = createdId,
                    content = local.content,
                    resourceRemoteIds = resourceIds,
                    visibility = local.visibility,
                    pinned = local.pinned,
                    archived = local.archived,
                    location = if (remote.supportsLocation) MemoLocationChange(local.location) else null,
                )
            }
            val afterMemo = after
            if (!updatedOk || afterMemo == null) {
                // Keep the server link and needsSync: the next push is an update, and it tries again.
                reconcileServerCreatedMemo(local, remoteMemo, keepLocal = true)
                db.clearPendingCreate(identifier)
                return false
            }
            remoteMemo = afterMemo.copy(remoteId = createdId, archived = local.archived)
        }
        reconcileServerCreatedMemo(local, remoteMemo)
        db.clearPendingCreate(identifier)
        return true
    }

    /**
     * The memo was changed here and, as [theirs], on another device. What is here stays in it, also because an editor may
     * still be open on it. The other text becomes a second memo, and files that came with it stay with the first one.
     */
    private suspend fun keepBoth(memo: MemoEntity, theirs: RemoteMemo): Boolean {
        val remoteId = remoteMemoId(theirs)
        val updatedAt = theirs.updatedAt ?: theirs.date
        repeat(MAX_RECONCILE_ATTEMPTS) {
            val local = db.getMemoById(memo.identifier, accountKey) ?: return true
            if (local.isDeleted) return false
            val there = change { getOnServer(local.identifier) }
            val second = if (Seen.losesText(theirs, local.content, there)) {
                secondMemo(local.copy(content = theirs.content, location = theirs.location, date = theirs.date, visibility = theirs.visibility, archived = theirs.archived))
            } else {
                null
            }
            val written = change {
                val linked = local.copy(
                    remoteId = remoteId, lastSyncedAt = updatedAt, needsSync = true, lastModified = nextLastModified(local), resources = emptyList(),
                    // Never seen by more people than either side wants.
                    visibility = Seen.stricter(local.visibility, theirs.visibility),
                )
                if (!insertMemoIfUnchanged(linked, local.lastModified)) return@change false
                second?.let(::insertMemo)
                val here = getMemoResources(local.identifier, accountKey).mapNotNullTo(HashSet()) { it.remoteId }
                // Read again here: something can have been taken out since.
                val out = getOnServer(local.identifier)?.removed.orEmpty()
                putOnServer(local.identifier, OnServer(listOf(Seen.mark(theirs.content)), out))
                theirs.resources.filter { remoteResourceId(it) !in here && remoteResourceId(it) !in out }.forEach { insertResource(fromServer(it, local.identifier)) }
                true
            }
            if (!written) return@repeat
            if (second != null) SecondMemos.made(accountKey)
            val first = pushLocalMemo(local.identifier)
            return (second == null || pushLocalMemo(second.identifier, forceCreate = true)) && first
        }
        return false
    }

    /** An attachment of the server that isn't on the phone yet. */
    private fun fromServer(res: RemoteResource, memoId: String) = ResourceEntity(
        identifier = UUID.randomUUID().toString(),
        remoteId = remoteResourceId(res),
        accountKey = accountKey,
        date = res.date,
        filename = res.filename,
        uri = res.uri,
        localUri = null,
        mimeType = res.mimeType,
        memoId = memoId,
    )

    private suspend fun reconcileServerCreatedMemo(pushed: MemoEntity, remoteMemo: RemoteMemo, keepLocal: Boolean = false) {
        // Each write only happens if the row is unchanged since it was read, so an edit landing in
        // between (autosave writes on every keystroke) is never overwritten; it tries again instead.
        repeat(MAX_RECONCILE_ATTEMPTS) {
            val current = db.getMemoById(pushed.identifier, accountKey) ?: return
            val written = if (keepLocal || current.lastModified != pushed.lastModified) {
                // Edited here while the push was on its way: keep the local text, record the server link.
                db.insertMemoIfUnchanged(
                    current.copy(
                        remoteId = remoteMemoId(remoteMemo),
                        lastSyncedAt = remoteMemo.updatedAt ?: remoteMemo.date,
                        needsSync = true,
                    ),
                    current.lastModified,
                )
            } else {
                applyRemoteMemo(remoteMemo, pushed.identifier, keepPendingResources = true, expectedLastModified = pushed.lastModified)
            }
            if (written) return
        }
        if (!keepLocal) applyRemoteMemo(remoteMemo, pushed.identifier, keepPendingResources = true)
    }

    /**
     * Files of a memo that the server doesn't have any more, because it was deleted on another device: a memo that names one
     * is refused. One with a copy on this phone is sent again as a new file; without a copy there is nothing left of it.
     * Asked once for the memo as it is now. False when the server couldn't be asked.
     */
    private suspend fun sendGoneFilesAgain(memo: MemoEntity, asNew: Boolean): Boolean {
        val identifier = memo.identifier
        val files = db.getMemoResources(identifier, accountKey)
        // [asNew]: the memo was deleted there after all, and its files with it since the last time.
        val state = listOf(asNew, memo.lastModified, files.map { it.remoteId })
        if (!askedForFiles.isNew(identifier, state)) return true
        for (r in files) {
            val remoteId = r.remoteId ?: continue
            var there: Boolean? = null
            if (!tryRemote { there = remote.hasResource(remoteId) }) return false
            if (there != false) continue
            val copy = existingLocalFile(r)?.toUri()?.toString()
            change { if (copy != null) insertResource(r.copy(remoteId = null, uri = copy, localUri = copy)) else deleteResource(r) }
        }
        askedForFiles.done(identifier, state)
        return true
    }

    private data class Uploaded(val remoteIds: List<String>, val failed: Int)

    private suspend fun ensureUploadedResources(memo: MemoEntity, forMemo: String?): Uploaded {
        val ids = ArrayList<String>()
        var failed = 0
        for (r in db.getMemoResources(memo.identifier, accountKey)) {
            val rid = ensureUploadedResource(r, forMemo)?.remoteId
            if (rid != null) ids += rid
            // (One that was taken out meanwhile isn't missing.)
            else if (r.remoteId == null && db.getResourceById(r.identifier, accountKey) != null) failed++
        }
        return Uploaded(ids, failed)
    }

    private suspend fun ensureUploadedResource(resource: ResourceEntity, memoRemoteId: String?): ResourceEntity? {
        if (resource.remoteId != null) return resource
        val file = existingLocalFile(resource) ?: return null
        var uploaded: RemoteResource? = null
        val before = db.getPendingUpload(resource.identifier)
        val id = before ?: PendingCreate.newId().also { db.putPendingUpload(resource.identifier, it) }
        tryRemote {
            // Sent before without an answer: it may be there.
            if (before != null) uploaded = remote.findResource(before)
            if (uploaded == null) uploaded = remote.createResource(
                filename = resource.filename,
                type = resource.mimeType?.toMediaTypeOrNull(),
                contentLength = file.length(),
                openInputStream = { file.inputStream() },
                memoRemoteId = memoRemoteId,
                id = id,
            )
        }
        val done = uploaded ?: return null
        val remoteId = remoteResourceId(done)
        val kept = db.recordResourceUpload(resource.identifier, accountKey, remoteId, done.uri)
        db.clearPendingUpload(resource.identifier)
        // Taken out here while it was on its way.
        if (kept == null && scope.isActive) {
            change { putPendingDelete(PendingDelete(remoteId, sent = false), accountKey) }
            deleteTakenOut()
        }
        return kept
    }

    /**
     * Writes [remoteMemo] over the local row. With [expectedLastModified] it only writes if the row
     * still has that lastModified, and returns false when it skipped the write for that reason.
     */
    private suspend fun applyRemoteMemo(
        remoteMemo: RemoteMemo,
        preferredLocalIdentifier: String? = null,
        keepPendingResources: Boolean = false,
        expectedLastModified: Instant? = null,
    ): Boolean = change { applyRemoteMemoIn(this, remoteMemo, preferredLocalIdentifier, keepPendingResources, expectedLastModified) }

    /** [applyRemoteMemo] inside a batch: the memo and its attachments are read and written in one go. */
    private fun applyRemoteMemoIn(
        db: MemoDatabase.Batch,
        remoteMemo: RemoteMemo,
        preferredLocalIdentifier: String? = null,
        keepPendingResources: Boolean = false,
        expectedLastModified: Instant? = null,
    ): Boolean {
        val remoteId = remoteMemoId(remoteMemo)
        val current = db.getMemoByRemoteId(remoteId, accountKey)
            ?: preferredLocalIdentifier?.let { db.getMemoById(it, accountKey) }
        val localId = current?.identifier ?: UUID.randomUUID().toString()
        val updatedAt = remoteMemo.updatedAt ?: remoteMemo.date

        val entity = MemoEntity(
            identifier = localId,
            remoteId = remoteId,
            accountKey = accountKey,
            content = remoteMemo.content,
            location = remoteMemo.location,
            date = remoteMemo.date,
            visibility = remoteMemo.visibility,
            pinned = remoteMemo.pinned,
            archived = remoteMemo.archived,
            needsSync = false,
            isDeleted = false,
            lastModified = updatedAt,
            lastSyncedAt = updatedAt,
        )
        if (current != null && expectedLastModified != null) {
            if (!db.insertMemoIfUnchanged(entity, expectedLastModified)) return false
        } else {
            db.insertMemo(entity)
        }

        val currentResources = db.getMemoResources(localId, accountKey)
        val remoteIds = remoteMemo.resources.mapTo(HashSet()) { remoteResourceId(it) }
        currentResources.forEach { r ->
            if (keepPendingResources && r.remoteId == null) return@forEach
            if (r.remoteId !in remoteIds) db.deleteResource(r)
        }
        remoteMemo.resources.forEach { res ->
            val rid = remoteResourceId(res)
            val existing = currentResources.firstOrNull { it.remoteId == rid }
            val existingLocal = existing?.localUri
            val existingUri = existing?.uri
            val keptLocal = when {
                existingLocal != null && fileOf(existingLocal)?.exists() == true -> existingLocal
                existingUri != null && fileOf(existingUri)?.exists() == true -> existingUri
                else -> null
            }
            db.insertResource(
                ResourceEntity(
                    identifier = existing?.identifier ?: UUID.randomUUID().toString(),
                    remoteId = rid,
                    accountKey = accountKey,
                    date = res.date,
                    filename = res.filename,
                    uri = res.uri,
                    localUri = keptLocal,
                    mimeType = res.mimeType,
                    memoId = localId,
                ),
            )
        }
        return true
    }

    private fun markSynced(db: MemoDatabase.Batch, local: MemoEntity, remoteMemo: RemoteMemo) {
        val synced = local.copy(
            remoteId = remoteMemoId(remoteMemo),
            date = remoteMemo.date,
            needsSync = false,
            isDeleted = false,
            archived = remoteMemo.archived,
            lastSyncedAt = remoteMemo.updatedAt ?: remoteMemo.date,
            resources = emptyList(),
        )
        // Nothing to write when the row already says all of that (most memos, on most syncs). Times are
        // stored in milliseconds, so that's how they're compared. `local` was read in this same batch.
        if (synced.remoteId == local.remoteId &&
            synced.date.toEpochMilli() == local.date.toEpochMilli() &&
            !local.needsSync &&
            !local.isDeleted &&
            synced.archived == local.archived &&
            synced.lastSyncedAt?.toEpochMilli() == local.lastSyncedAt?.toEpochMilli()
        ) {
            return
        }
        // Skipped if the row was edited after `local` was read: it keeps needsSync and gets pushed.
        db.insertMemoIfUnchanged(synced, local.lastModified)
    }

    private fun memoEquivalent(db: MemoDatabase.Batch, local: MemoEntity, remote: RemoteMemo): Boolean {
        if (this.remote.supportsLocation && local.location != remote.location) return false
        if (local.content != remote.content) return false
        if (local.pinned != remote.pinned) return false
        if (local.visibility != remote.visibility) return false
        if (local.archived != remote.archived) return false
        val localSig = db.getMemoResources(local.identifier, accountKey).map { it.remoteId ?: "local:${it.localUri ?: it.uri}" }.sorted()
        val remoteSig = remote.resources.map { it.remoteId }.sorted()
        return localSig == remoteSig
    }

    private fun hasRemoteChanged(local: MemoEntity, remote: RemoteMemo): Boolean {
        val remoteUpdated = remote.updatedAt ?: remote.date
        val lastSynced = local.lastSyncedAt ?: return true
        return remoteUpdated.toEpochMilli() != lastSynced.toEpochMilli()
    }

    private suspend fun pushLocalResource(identifier: String): Boolean {
        pendingDetailedError = null
        val local = db.getResourceById(identifier, accountKey) ?: return true
        val ensured = ensureUploadedResource(local, null)
        if (ensured?.remoteId == null) {
            if (db.getResourceById(identifier, accountKey) == null) return pendingDetailedError == null
            if (pendingDetailedError == null) pendingDetailedError = str(R.string.error_attachments_failed)
            return false
        }
        return true
    }

    private fun enqueuePushMemo(identifier: String) = enqueue(str(R.string.error_push_memo)) { pushLocalMemo(identifier, ask = true) }

    private fun enqueuePushResource(identifier: String) = enqueue(str(R.string.error_push_attachment)) { pushLocalResource(identifier) }

    private fun enqueueDeletes() = enqueue(str(R.string.error_delete_attachment)) { deleteTakenOut() }

    /**
     * Deletes the attachments on the server that were taken out here, also ones that were sent without an answer. What the
     * server couldn't be told now is tried again with the next sync. False when something is left.
     */
    private suspend fun deleteTakenOut(): Boolean {
        var all = true
        for (d in db.getPendingDeletes(accountKey)) {
            val done = tryRemote {
                val remoteId = if (d.sent) remote.findResource(d.id)?.let(::remoteResourceId) else d.id
                if (remoteId != null && !db.batch { isRemoteUsed(remoteId, accountKey) }) gone { remote.deleteResource(remoteId) }
            }
            if (done) db.forgetDelete(d.id) else all = false
        }
        return all
    }

    private fun enqueue(defaultError: String, block: suspend () -> Boolean) {
        if (isLocal) return
        if (!signedIn) {
            scope.launch { refreshUnsyncedCount() }
            return
        }
        scope.launch {
            operationMutex.withLock {
                setSyncing(true)
                try {
                    if (block()) setSyncError(null) else setSyncError(consumeDetailedError() ?: defaultError)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    setSyncError(e.message ?: defaultError)
                } finally {
                    refreshUnsyncedCount()
                    setSyncing(false)
                }
            }
        }
    }

    // Strictly after the stored value, so a compare-and-set on lastModified sees every local write
    // even when two land in the same millisecond.
    private fun nextLastModified(existing: MemoEntity): Instant {
        val now = Instant.ofEpochMilli(System.currentTimeMillis())
        val minimum = existing.lastModified.plusMillis(1)
        return if (now.isBefore(minimum)) minimum else now
    }

    private suspend fun refreshUnsyncedCount() {
        val count = db.countUnsyncedMemos(accountKey)
        _syncStatus.update { it.copy(unsyncedCount = count) }
    }

    private fun setSyncing(syncing: Boolean) = _syncStatus.update { it.copy(syncing = syncing) }

    private fun setSyncError(message: String?) = _syncStatus.update { it.copy(errorMessage = message) }

    private fun consumeDetailedError(): String? = pendingDetailedError.also { pendingDetailedError = null }

    private suspend fun withResources(memo: MemoEntity): MemoEntity =
        memo.copy(resources = db.getMemoResources(memo.identifier, accountKey))

    private suspend fun withResources(memos: List<MemoEntity>): List<MemoEntity> {
        if (memos.isEmpty()) return memos
        val byMemo = db.getResourcesByMemo(accountKey)
        return memos.map { it.copy(resources = byMemo[it.identifier].orEmpty()) }
    }

    /** Deletes [memo] from the phone with its files, unless it changed since it was read. False when it stays. */
    private suspend fun deleteIfUnchanged(memo: MemoEntity): Boolean {
        return change { deleteMemoIfUnchanged(memo) }
    }

    /** The server doesn't have [memo] any more. Changes to it that the app lock kept aside become a new memo first. */
    private suspend fun removeGone(memo: MemoEntity): Boolean {
        if (memo.isDeleted || drafts == null) return deleteIfUnchanged(memo)
        return drafts.lock.withLock {
            val settled = MissingMemos.keepDraft(memo, { drafts.read(memo.identifier) }, { drafts.clear(memo.identifier) }, ::filesOf) { draft, files ->
                createMemo(draft.content, memo.visibility, files, location = draft.location)
            }
            settled && deleteIfUnchanged(memo)
        }
    }

    /** What of [resources] is still on the phone after their memo went, to put them in a new one. */
    suspend fun stillHere(resources: List<ResourceEntity>): List<ResourceEntity> = resources.mapNotNull { r ->
        db.getResourceById(r.identifier, accountKey) ?: r.copy(remoteId = null).takeIf { existingLocalFile(r) != null }
    }

    /** The files with these ids that are on the phone. */
    suspend fun filesOf(ids: List<String>): List<ResourceEntity> = ids.mapNotNull { db.getResourceById(it, accountKey) }

    private suspend fun permanentlyDeleteMemo(identifier: String) {
        change { deleteMemo(identifier, accountKey) }
    }

    private fun fileOf(uri: String): File? {
        val u = uri.toUri()
        if (u.scheme != "file") return null
        // Only files MemoCtrl wrote itself count; a file:// address from anywhere else is ignored.
        return u.path?.let(::File)?.takeIf { files.isOwnFile(it) }
    }

    private fun existingLocalFile(resource: ResourceEntity): File? =
        (resource.localUri?.let(::fileOf) ?: fileOf(resource.uri))?.takeIf { it.exists() }

    /**
     * Every change to memos and attachments together. The files of attachments that went are deleted only after the rows
     * are on storage: a change that couldn't be written (storage full) leaves both as they were.
     */
    private suspend fun <T> change(announce: Boolean = true, block: MemoDatabase.Batch.() -> T): T {
        lateinit var gone: List<ResourceEntity>
        val result = db.batch(announce) {
            gone = this.gone
            block()
        }
        if (gone.isNotEmpty()) db.batch { gone.forEach { dropFile(this, it) } }
        return result
    }

    /**
     * Deletes the file of an attachment that is gone from the database (or has another file now). The only place that does
     * it: the file stays as long as another attachment has it, which may still have to be sent.
     */
    private fun dropFile(db: MemoDatabase.Batch, resource: ResourceEntity) {
        val address = resource.localUri ?: resource.uri
        val uri = address.toUri()
        if (uri.scheme == "file" && !db.isFileUsed(address)) files.deleteFile(uri)
    }

    private fun remoteMemoId(memo: RemoteMemo): String =
        memo.remoteId.takeIf { it.isNotBlank() } ?: throw IllegalStateException(str(R.string.error_memo_no_id))

    private fun remoteResourceId(resource: RemoteResource): String =
        resource.remoteId.takeIf { it.isNotBlank() } ?: throw IllegalStateException(str(R.string.error_attachment_no_id))

    fun close() = scope.cancel()

    companion object {
        private const val MAX_RECONCILE_ATTEMPTS = 5

        /** How many of the server's memos are merged per commit to storage. */
        private const val SYNC_BATCH_SIZE = 50
    }
}

/**
 * Coalesces pushes per memo: every [schedule] restarts a short wait and only the last one pushes.
 * [flush] pushes right away, [cancel] drops the waiting push.
 */
class DeferredPushScheduler(
    private val scope: CoroutineScope,
    private val delayMillis: Long,
    private val push: suspend (String) -> Unit,
) {
    private val jobs = mutableMapOf<String, Job>()
    private val lock = Any()

    fun schedule(identifier: String) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            delay(delayMillis)
            push(identifier)
        }
        synchronized(lock) { jobs.put(identifier, job)?.cancel() }
        job.invokeOnCompletion { synchronized(lock) { if (jobs[identifier] === job) jobs.remove(identifier) } }
        job.start()
    }

    fun cancel(identifier: String) {
        synchronized(lock) { jobs.remove(identifier) }?.cancel()
    }

    suspend fun flush(identifier: String) {
        cancel(identifier)
        push(identifier)
    }
}
