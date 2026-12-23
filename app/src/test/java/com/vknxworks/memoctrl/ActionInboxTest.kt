package com.vknxworks.memoctrl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionInboxTest {
    private val share = PendingAction.Share("lemon", emptyList())

    @Test
    fun aShareIsHandedOnOnceEvenIfTheMainPageStartsTwice() {
        val inbox = ActionInbox()
        inbox.pending.value = share
        assertTrue(inbox.take(share))
        assertFalse(inbox.take(share))
        assertNull(inbox.pending.value)
        assertEquals(share, inbox.takeShare())
        assertNull(inbox.takeShare())
    }

    @Test
    fun aNewerShareWins() {
        val inbox = ActionInbox()
        val newer = PendingAction.Share("cedar", emptyList())
        inbox.pending.value = share
        inbox.pending.value = newer
        assertFalse(inbox.take(share))
        assertTrue(inbox.take(newer))
        assertEquals(newer, inbox.takeShare())
    }

    @Test
    fun theShortcutLeavesNoShareBehind() {
        val inbox = ActionInbox()
        inbox.pending.value = share
        inbox.take(share)
        inbox.pending.value = PendingAction.NewMemo
        assertTrue(inbox.take(PendingAction.NewMemo))
        assertNull(inbox.takeShare())
    }
}
