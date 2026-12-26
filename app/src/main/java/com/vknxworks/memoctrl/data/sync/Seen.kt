package com.vknxworks.memoctrl.data.sync

import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.model.RemoteMemo
import java.security.MessageDigest

/** A memo as whoever changes it last read or saved it: a [mark] of its text, and the ids of the files known there. */
data class Seen(val mark: String, val files: Set<String> = emptySet()) {
    /** Another device wrote something else in it since: [now] is neither what was seen nor what is saved here. */
    fun overtaken(now: String, new: String): Boolean = now.isNotBlank() && mark(now).let { it != mark && it != mark(new) }

    companion object {
        fun of(memo: MemoEntity) = Seen(mark(memo.content), memo.resources.mapTo(HashSet()) { it.identifier })

        /** The same for the same text. Line ends and the space around it don't count: a server may change those by itself. */
        fun mark(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.replace("\r\n", "\n").trim().toByteArray()).joinToString("") { "%02x".format(it) }

        /**
         * Whether the text of [theirs], the server's version of a memo that was changed here to [here], has to become a
         * memo of its own. [before]: the [mark] of the server's text as this phone last knew it, null when it doesn't know.
         */
        fun losesText(theirs: RemoteMemo, here: String, before: String?): Boolean =
            theirs.content.isNotBlank() && mark(theirs.content).let { it != mark(here) && it != before }
    }
}
