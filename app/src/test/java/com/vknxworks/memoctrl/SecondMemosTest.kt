package com.vknxworks.memoctrl

import com.vknxworks.memoctrl.data.api.ApiException
import com.vknxworks.memoctrl.data.sync.AskedForFiles
import com.vknxworks.memoctrl.data.sync.SecondMemos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecondMemosTest {
    @Test fun `it is said once, for its own account, and not over the lock`() {
        SecondMemos.made("alice")
        assertFalse(SecondMemos.sayNow("alice", locked = true))
        assertFalse(SecondMemos.sayNow("bob", locked = false))
        assertTrue(SecondMemos.sayNow("alice", locked = false))
        assertFalse(SecondMemos.sayNow("alice", locked = false))
    }

    @Test fun `files are asked for once as long as the memo stays the same`() {
        val asked = AskedForFiles()
        val state = listOf(false, 1L, listOf("a", "b"))
        assertTrue(asked.isNew("memo", state))
        // The server couldn't answer for all of them: not done, so asked again.
        assertTrue(asked.isNew("memo", state))
        asked.done("memo", state)
        assertFalse(asked.isNew("memo", listOf(false, 1L, listOf("a", "b"))))
        assertTrue(asked.isNew("other", state))
        assertTrue(asked.isNew("memo", listOf(false, 2L, listOf("a", "b"))))
        assertTrue(asked.isNew("memo", listOf(false, 1L, listOf(null, "b"))))
        // Deleted on the server since: its files can have gone with it.
        assertTrue(asked.isNew("memo", listOf(true, 1L, listOf("a", "b"))))
    }

    @Test fun `only a refusal of what was sent is about its files`() {
        val about = listOf(0, 302, 400, 401, 403, 404, 429, 500).filter { ApiException("no", it).aboutWhatWasSent }
        assertEquals(listOf(400, 404, 500), about)
    }
}
