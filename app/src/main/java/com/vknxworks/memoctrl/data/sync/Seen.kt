package com.vknxworks.memoctrl.data.sync

import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.RemoteMemo
import java.security.MessageDigest

/**
 * A memo as whoever changes it last read or saved it: a [mark] of its text, the ids of the files known there, and who can
 * see it (null when that isn't being changed).
 */
data class Seen(val mark: String, val files: Set<String> = emptySet(), val visibility: MemoVisibility? = null) {
    /** Who can see it when [new] is saved here and it is [now] by now: a choice that wasn't touched here doesn't undo another device's. */
    fun visibility(new: MemoVisibility, now: MemoVisibility): MemoVisibility = when {
        visibility == null || now == visibility -> new
        new == visibility -> now
        else -> stricter(new, now)
    }

    /** Another device wrote something else in it since: [now] is neither what was seen nor what is saved here. */
    fun overtaken(now: String, new: String): Boolean = now.isNotBlank() && mark(now).let { it != mark && it != mark(new) }

    companion object {
        fun of(memo: MemoEntity) = Seen(mark(memo.content), memo.resources.mapTo(HashSet()) { it.identifier }, memo.visibility)

        /** The same for the same text. Line ends and the space around it don't count: a server may change those by itself. */
        fun mark(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.replace("\r\n", "\n").trim().toByteArray()).joinToString("") { "%02x".format(it) }

        /**
         * Whether the text of [theirs], the server's version of a memo that was changed here to [here], has to become a
         * memo of its own. Not when it is one of the texts in [before]: read there before the change here, or written here.
         */
        fun losesText(theirs: RemoteMemo, here: String, before: OnServer?): Boolean =
            theirs.content.isNotBlank() && mark(theirs.content).let { it != mark(here) && it !in before?.texts.orEmpty() }

        /** The one that fewer people can see. */
        fun stricter(a: MemoVisibility, b: MemoVisibility): MemoVisibility = minOf(a, b, compareBy {
            when (it) {
                MemoVisibility.PRIVATE -> 0
                MemoVisibility.SPACE -> 1
                MemoVisibility.PROTECTED -> 2
                MemoVisibility.PUBLIC -> 3
            }
        })
    }
}

/**
 * What the server can have of a memo with changes waiting here. [texts]: marks of the text it had before the change here,
 * and of every text sent since without an answer (it may have got those). [removed]: attachments of the server that were
 * taken out here.
 */
data class OnServer(val texts: List<String> = emptyList(), val removed: Set<String> = emptySet()) {
    fun sending(text: String): OnServer {
        val all = (texts + Seen.mark(text)).distinct()
        return copy(texts = if (all.size > MAX) all.take(1) + all.takeLast(MAX - 1) else all)
    }

    /** The server answered with [text]; [sent] is what was known when that was asked. */
    fun answered(text: String, sent: OnServer) = OnServer(listOf(Seen.mark(text)), removed - sent.removed)

    companion object {
        private const val MAX = 100
    }
}
