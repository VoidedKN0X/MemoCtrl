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
        assertTrue(Seen.losesText(there("there"), "here", OnServer(listOf(Seen.mark("before")))))
        // Only its time changed: that text is the one this phone sent, or read before the change here.
        assertFalse(Seen.losesText(there("before "), "here", OnServer(listOf(Seen.mark("before")))))
        assertFalse(Seen.losesText(there("here\r\n"), "here", null))
        assertFalse(Seen.losesText(there(""), "here", null))
    }

    @Test fun `a new memo whose answer got lost doesn't come back as a second one`() {
        // Sent as new, taken without an answer; then only who can see it was changed there, and its text here.
        val noted = OnServer().sending("milk")
        assertFalse(Seen.losesText(there("milk"), "milk and bread", noted))
        assertTrue(Seen.losesText(there("milk, two"), "milk and bread", noted))
    }

    @Test fun `the mark says nothing about the text`() {
        assertEquals(64, Seen.mark("a").length)
        assertFalse(Seen.mark("secret").contains("secret"))
    }

    @Test fun `a text sent from here whose answer got lost doesn't come back as a second memo`() {
        val sent = OnServer(listOf(Seen.mark("before"))).sending("X").sending("X and").sending("X and Y")
        for (t in listOf("before", "X", "X and", "X and Y\n")) assertFalse(t, Seen.losesText(there(t), "X and Y and Z", sent))
        assertTrue(Seen.losesText(there("elsewhere"), "X and Y and Z", sent))
        // Answered: what the server says is the only one it has.
        val now = sent.answered("X and Y", sent)
        assertEquals(listOf(Seen.mark("X and Y")), now.texts)
        assertTrue(Seen.losesText(there("X"), "X and Y and Z", now))
    }

    @Test fun `the first known text stays, however often it is tried`() {
        val many = (1..500).fold(OnServer(listOf(Seen.mark("before")))) { o, n -> o.sending("text $n") }
        assertEquals(100, many.texts.size)
        assertFalse(Seen.losesText(there("before"), "new", many))
        assertFalse(Seen.losesText(there("text 500"), "new", many))
    }

    @Test fun `a file taken out while the answer was on its way stays out`() {
        val sent = OnServer(removed = setOf("a"))
        assertEquals(setOf("b"), sent.copy(removed = setOf("a", "b")).answered("x", sent).removed)
    }

    @Test fun `the stricter one of two`() {
        val (private, space, protected, public) = listOf(MemoVisibility.PRIVATE, MemoVisibility.SPACE, MemoVisibility.PROTECTED, MemoVisibility.PUBLIC)
        assertEquals(private, Seen.stricter(public, private))
        assertEquals(protected, Seen.stricter(protected, public))
        assertEquals(space, Seen.stricter(protected, space))
        assertEquals(public, Seen.stricter(public, public))
    }

    @Test fun `made private elsewhere, a change of the text here leaves it private`() {
        val (private, protected, public) = listOf(MemoVisibility.PRIVATE, MemoVisibility.PROTECTED, MemoVisibility.PUBLIC)
        val s = Seen("", visibility = public)
        assertEquals(private, s.visibility(new = public, now = private))
        // Chosen here, not changed elsewhere.
        assertEquals(protected, s.visibility(new = protected, now = public))
        // Both chose.
        assertEquals(private, s.visibility(new = protected, now = private))
        assertEquals(public, Seen("").visibility(new = public, now = private))
    }
}
