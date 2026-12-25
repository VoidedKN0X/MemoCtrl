package com.vknxworks.memoctrl.data.sync

import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.RemoteMemo
import com.vknxworks.memoctrl.data.model.RemoteResource
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/** Which memo on the server is the one that was sent without an answer. */
class PendingCreateTest {
    private fun sent(id: String = "a", text: String = "milk", files: Set<String> = emptySet()) = PendingCreate(id, "f00$id", text, MemoVisibility.PRIVATE, files)
    private fun there(id: String, text: String = "milk", seen: MemoVisibility = MemoVisibility.PRIVATE, files: List<String> = emptyList()) =
        RemoteMemo(
            remoteId = id, content = text, date = Instant.EPOCH, pinned = false, visibility = seen, archived = false,
            updatedAt = null, creatorId = "users/1", parent = null, resources = files.map { RemoteResource(it, Instant.EPOCH, "f", "u", null) },
        )
    private fun find(pending: List<PendingCreate>, server: List<RemoteMemo>, known: Set<String> = emptySet()) =
        PendingCreate.find(pending, server, known).mapValues { it.value.remoteId }

    @Test fun onlyTheIdCounts() {
        val two = listOf(sent("a"), sent("b"))
        // The same text, on a server that gave it an id of its own or written on the website: another memo.
        assertEquals(emptyMap<String, String>(), find(two, listOf(there("memos/1"), there("memos/2"))))
        assertEquals(mapOf("b" to "memos/f00b"), find(two, listOf(there("memos/1"), there("memos/f00b"))))
        assertEquals(mapOf("a" to "memos/f00a|x", "b" to "memos/f00b"), find(two, listOf(there("memos/f00b"), there("memos/f00a|x"))))
        // Already on the phone.
        assertEquals(emptyMap<String, String>(), find(two, listOf(there("memos/f00b")), known = setOf("memos/f00b")))
        // Changed on the website meanwhile: still this memo.
        assertEquals(mapOf("a" to "memos/f00a"), find(two, listOf(there("memos/f00a", text = "milk and eggs"))))
    }

    @Test fun changedSinceItWasSent() {
        assertEquals(true, sent().isAsSent(there("memos/f00a")))
        for (other in listOf(there("memos/f00a", text = "milk "), there("memos/f00a", seen = MemoVisibility.PUBLIC), there("memos/f00a", files = listOf("attachments/1"))))
            assertEquals(other.toString(), false, sent().isAsSent(other))
    }

    @Test fun idsAreWhatMemosTakes() {
        val id = PendingCreate.newId()
        assertEquals(true, Regex("[0-9a-f]{32}").matches(id) && id != PendingCreate.newId())
    }
}
