package com.vknxworks.memoctrl.data.sync

import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.model.ResourceEntity
import com.vknxworks.memoctrl.data.model.RemoteMemo
import com.vknxworks.memoctrl.data.settings.Draft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import java.io.IOException

/**
 * Memos that the phone has from the server and that aren't in the server's list. That alone doesn't mean they were
 * deleted: a server that is just starting, or something in between, can answer with an empty or a short list. So each one is
 * asked for by itself, and only one that Memos says isn't there goes from the phone.
 */
internal object MissingMemos {
    interface Phone {
        /** The memo as it is now; null when it's gone from the phone. */
        suspend fun read(identifier: String): MemoEntity?

        /** Something of [memo] never reached the server: an edit, or an attachment. */
        suspend fun hasUnsent(memo: MemoEntity): Boolean

        /** Deletes [memo] with its files. False when it changed since it was read, or something of it still has to be sent. */
        suspend fun delete(memo: MemoEntity): Boolean

        /** The server has it after all: merged like one from the list. */
        suspend fun merge(memo: MemoEntity, onServer: RemoteMemo)

        /** The server doesn't have it any more, and what was changed here isn't lost: sent as a new memo. */
        suspend fun sendAsNew(memo: MemoEntity)
    }

    /** What couldn't be settled: [error] is why the server couldn't be asked, or null when its list is just too short. */
    class Left(val error: IOException?)

    /** Null when all of [missing] are settled. Otherwise the ones that weren't stay on the phone as they are. */
    suspend fun settle(missing: List<MemoEntity>, ask: suspend (String) -> RemoteMemo?, phone: Phone): Left? {
        var there = 0
        for (memo in missing) {
            val remoteId = memo.remoteId ?: continue
            if (there >= ENOUGH) return Left(null)
            val onServer = try {
                ask(remoteId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                return Left(e)
            }
            if (onServer != null && onServer.parent.isNullOrBlank()) {
                there++
                phone.merge(memo, onServer.copy(remoteId = remoteId))
                continue
            }
            // Not there, or there as a comment, which is shown under its memo and not kept on the phone.
            for (attempt in 1..ATTEMPTS) {
                // Read again: autosave keeps writing while the server is asked.
                val now = phone.read(memo.identifier)?.takeIf { it.remoteId == remoteId } ?: break
                val unsent = phone.hasUnsent(now)
                when {
                    onServer != null && unsent -> phone.merge(now, onServer.copy(remoteId = remoteId))
                    unsent && !now.isDeleted -> phone.sendAsNew(now)
                    phone.delete(now) -> Unit
                    else -> continue
                }
                break
            }
        }
        return null
    }

    /**
     * Before [memo] goes: what was changed in it and kept aside when the app locked becomes a new memo, and only then the
     * draft goes. False when there is a draft that can't be opened now: the memo has to stay until it can. [files] gives the
     * draft's added files that are still on the phone; one that the server never got is kept like a change.
     */
    suspend fun keepDraft(
        memo: MemoEntity, read: suspend () -> Draft?, clear: suspend () -> Unit, files: suspend (List<String>) -> List<ResourceEntity>, create: suspend (Draft, List<ResourceEntity>) -> Unit,
    ): Boolean {
        val draft = read() ?: return false
        val added = files(draft.files)
        val unsent = added.any { it.remoteId == null }
        if (draft.content.isBlank() && !unsent) return true
        if (draft.content != memo.content || draft.location != memo.location || unsent) create(draft, added)
        clear()
        return true
    }

    /** So many that are there after all: the list is no good, and asking for every memo by itself would take long. */
    const val ENOUGH = 20
    private const val ATTEMPTS = 3
}

/** Changes to memos that were kept aside when the app lock closed the editor, by the memo's id on the phone. */
interface EditDrafts {
    /** Held while a memo goes and while a draft is kept, so that no draft is left for a memo that isn't there. */
    val lock: Mutex

    /** An empty draft when there is none; null when there is one that can't be opened now. */
    suspend fun read(memoId: String): Draft?
    suspend fun clear(memoId: String)
}

/** The memo isn't on the phone any more: it was deleted here or, found out by a sync, on the server. */
class MemoGoneException(message: String) : IllegalStateException(message)
