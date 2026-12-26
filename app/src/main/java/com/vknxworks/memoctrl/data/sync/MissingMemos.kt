package com.vknxworks.memoctrl.data.sync

import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.model.RemoteMemo
import kotlinx.coroutines.CancellationException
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

    /** So many that are there after all: the list is no good, and asking for every memo by itself would take long. */
    const val ENOUGH = 20
    private const val ATTEMPTS = 3
}

/** The memo isn't on the phone any more: it was deleted here or, found out by a sync, on the server. */
class MemoGoneException(message: String) : IllegalStateException(message)
