package com.vknxworks.memoctrl.data.auth

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Signing out relies on this: a copy that couldn't be written says so, and still has the account. */
class AccountsCopyShutTest {
    private val dir = Files.createTempDirectory("accounts").toFile()
    private fun copy() = AccountsCopy(File(dir, "accounts.json"))

    @After fun clean() { dir.setWritable(true); dir.deleteRecursively() }

    @Test fun anAccountThatCouldntBeTakenOutIsStillThere() {
        assertTrue(copy().write("[]"))
        val before = copy().read()
        dir.setWritable(false)
        assertTrue("this folder can still be written to", runCatching { File(dir, "try").writeText("x") }.isFailure)
        assertFalse(copy().write("[ ]"))
        assertEquals(before, copy().read())
        dir.setWritable(true)
        assertTrue(copy().write("[ ]"))
        assertEquals("[ ]", copy().read())
    }
}
