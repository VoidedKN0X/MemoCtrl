package com.vknxworks.memoctrl.data.sync

import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.RemoteMemo

/**
 * A new memo that was sent to the server while no answer has come (yet): it may be there. Kept with the memo from right
 * before it is sent until the server answers, so it's looked up before it is ever sent again.
 */
data class PendingCreate(
    /** The memo on this phone. */
    val memoId: String,
    /** The id the app gave it, sent along every time. This is what ties the two together. */
    val id: String,
    /** Exactly what was sent; the memo may have been edited since. */
    val content: String,
    val visibility: MemoVisibility,
    val attachments: Set<String>,
) {
    /** The server's memo is still exactly what was sent. */
    fun isAsSent(m: RemoteMemo) = m.content == content && m.visibility == visibility && m.resources.mapTo(HashSet()) { it.remoteId } == attachments

    companion object {
        /** Memos takes letters, digits and hyphens, 32 at most in some versions. */
        fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "")

        /**
         * Finds the memo the server made for each of [pending], by the phone's memo id: only the one with the very id it was
         * sent with, that isn't on the phone yet ([known]). A likeness is never enough: somebody can write the same text
         * twice, and an edit would then land on the other memo. Servers that give a memo their own id (Memos before 0.25.3)
         * can end up with two, and none is lost.
         */
        fun find(pending: List<PendingCreate>, onServer: List<RemoteMemo>, known: Set<String>): Map<String, RemoteMemo> {
            val byId = onServer.filter { it.remoteId !in known }.associateBy { it.remoteId.substringBefore('|').substringAfterLast('/') }
            return pending.mapNotNull { p -> byId[p.id]?.let { p.memoId to it } }.toMap()
        }
    }
}
