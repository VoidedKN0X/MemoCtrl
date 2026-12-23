package com.vknxworks.memoctrl.ui.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is remembered of the open page over a lock, and when it isn't. */
class KeptPageTest {
    /** Stands in for the vault: text can only be sealed and opened with the key, which locking wipes. */
    private class Vault(var on: Boolean = true) {
        var key: Int? = 7
        val seal = PageSeal(
            on = { on },
            seal = { plain -> key?.let { k -> plain.map { it + k }.joinToString("") } },
            open = { sealed -> key?.let { k -> sealed.map { it - k }.joinToString("") } },
        )
    }

    private fun page(vault: Vault, kept: String? = null) = KeptPage(
        vault.seal,
        pack = { it.entries.joinToString(";") { (k, v) -> "$k=${v.first()}" } },
        unpack = { text -> check('=' in text); text.split(";").associate { it.substringBefore("=") to listOf(it.substringAfter("=")) } },
        kept = kept,
    )

    private fun KeptPage.open(fresh: Boolean = false, value: String? = null) =
        show(fresh) { true }.also { s -> value?.let { v -> s.registerProvider("page") { v } } }

    @Test
    fun theOpenPageComesBackAfterUnlocking() {
        val vault = Vault()
        val page = page(vault)
        page.open(value = "memo 12")
        page.locked()
        vault.key = null
        vault.key = 7
        assertEquals("memo 12", page.open().consumeRestored("page"))
    }

    @Test
    fun nothingReadableIsKeptWithTheLockOn() {
        val vault = Vault()
        val page = page(vault)
        page.open(value = "made-up text")
        page.keep()
        assertFalse(page.kept!!.contains("made-up"))
        page.locked()
        assertFalse(page.kept!!.contains("made-up"))
    }

    @Test
    fun savingAgainWhileLockedKeepsWhatWasKept() {
        val vault = Vault()
        val page = page(vault)
        page.open(value = "memo 12")
        page.locked()
        val kept = page.kept
        vault.key = null
        page.keep()
        assertEquals(kept, page.kept)
    }

    @Test
    fun comesBackAfterAndroidEndedTheAppWhileLocked() {
        val vault = Vault()
        val before = page(vault)
        before.open(value = "memo 12")
        before.keep()
        before.locked()
        val after = page(Vault(), kept = before.kept)
        assertEquals("memo 12", after.open().consumeRestored("page"))
    }

    @Test
    fun whatNoPageAskedForYetIsKeptOverTheNextLock() {
        val vault = Vault()
        val page = page(vault)
        page.open(value = "memo 12")
        page.locked()
        page.open()
        page.locked()
        assertEquals("memo 12", page.open().consumeRestored("page"))
    }

    @Test
    fun aShareOrShortcutStartsOnTheFirstPage() {
        val vault = Vault()
        val page = page(vault)
        page.open(value = "memo 12")
        page.locked()
        assertNull(page.open(fresh = true).consumeRestored("page"))
        page.locked()
        assertNull(page.open().consumeRestored("page"))
    }

    @Test
    fun forgotPinForgetsThePage() {
        val vault = Vault()
        val page = page(vault)
        page.open(value = "memo 12")
        page.locked()
        page.forget()
        assertNull(page.kept)
        assertNull(page.open().consumeRestored("page"))
    }

    @Test
    fun anotherKeyOrBrokenTextGivesTheFirstPage() {
        val vault = Vault()
        val page = page(vault)
        page.open(value = "memo 12")
        page.locked()
        vault.key = 9
        assertNull(page.open().consumeRestored("page"))
        assertNull(page(Vault(), kept = "sx").open().consumeRestored("page"))
        assertNull(page(Vault(), kept = "?").open().consumeRestored("page"))
    }

    @Test
    fun withoutTheLockThePageIsKeptAsAndroidDoes() {
        val vault = Vault(on = false)
        val before = page(vault)
        before.open(value = "memo 12")
        before.keep()
        assertEquals("memo 12", page(vault, kept = before.kept).open().consumeRestored("page"))
        // Turned on since: a readable copy isn't used.
        assertNull(page(Vault(), kept = before.kept).open().consumeRestored("page"))
    }

    @Test
    fun tooMuchIsNotKept() {
        val vault = Vault()
        val page = page(vault)
        page.open(value = "x".repeat(KeptPage.MAX_CHARS))
        page.keep()
        assertNull(page.kept)
        page.open(value = "short")
        page.keep()
        assertNotNull(page.kept)
        assertTrue(page.kept!!.length < 100)
    }
}
