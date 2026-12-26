package com.vknxworks.memoctrl.data.auth

import com.vknxworks.memoctrl.data.lock.LockVault
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UnsealedTest {
    private val sealed = LockVault.SEALED_PREFIX + "AAAA"

    /** The phone's secure storage: only the first [good] readings get an answer. */
    private inner class Storage(var good: Int, val holds: String?) {
        fun read(): String? { if (good-- <= 0) throw IOException("busy"); return holds }
    }

    @Test fun `one good reading is enough, also when a second one would fail`() {
        assertTrue(LockVault.isSealed(sealed))
        assertEquals("secret", unsealed(Storage(1, sealed).read()) { "secret" })
        assertEquals("plain", unsealed(Storage(1, "plain").read()) { error("not sealed") })
    }

    @Test fun `busy at once is thrown, so the lock stays on`() {
        assertThrows(IOException::class.java) { unsealed(Storage(0, sealed).read()) { "secret" } }
    }

    @Test fun `a dead key and a locked app give nothing`() {
        assertNull(unsealed(null) { "secret" })
        assertNull(unsealed(sealed) { null })
    }
}
