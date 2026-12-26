package com.vknxworks.memoctrl.data.sync

import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.RemoteMemo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SeenTest {
    private val seen = Seen(Seen.mark("a\nb"))

    @Test fun `only another text counts as overtaken`() {
        assertFalse(seen.overtaken("a\r\nb\n", "new"))
        assertFalse(seen.overtaken("new ", "new"))
        assertFalse(seen.overtaken(" ", "new"))
        assertTrue(seen.overtaken("a\nc", "new"))
    }

    @Test fun `after saving, the next change goes on from its own text`() {
        assertTrue(seen.overtaken("there", "here"))
        assertFalse(seen.copy(mark = Seen.mark("here")).overtaken("here", "here."))
    }

    private fun there(text: String) =
        RemoteMemo(remoteId = "memos/1", content = text, date = Instant.EPOCH, pinned = false, visibility = MemoVisibility.PRIVATE, resources = emptyList())

    @Test fun `the server's text is kept unless it is known or the same`() {
        assertTrue(Seen.losesText(there("there"), "here", null))
        assertTrue(Seen.losesText(there("there"), "here", Seen.mark("before")))
        // Only its time changed: that text is the one this phone sent, or read before the change here.
        assertFalse(Seen.losesText(there("before "), "here", Seen.mark("before")))
        assertFalse(Seen.losesText(there("here\r\n"), "here", null))
        assertFalse(Seen.losesText(there(""), "here", null))
    }

    @Test fun `the mark says nothing about the text`() {
        assertEquals(64, Seen.mark("a").length)
        assertFalse(Seen.mark("secret").contains("secret"))
    }
}
