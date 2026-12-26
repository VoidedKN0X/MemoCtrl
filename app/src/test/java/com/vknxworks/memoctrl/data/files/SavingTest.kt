package com.vknxworks.memoctrl.data.files

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files

class SavingTest {
    private val old = ByteArray(300) { 7 }
    private val new = ByteArray(200_000) { it.toByte() }

    /** A picked file in memory; opening it empties it, as Android does. */
    private class Memory(var bytes: ByteArray?, val onOpen: () -> Unit = {}, val onWrite: () -> Unit = {}) : Picked {
        var opened = 0
        override fun size() = bytes?.size?.toLong()
        override fun isEmpty() = bytes?.size == 0
        override fun open(): OutputStream {
            onOpen()
            opened++
            bytes = ByteArray(0)
            return object : OutputStream() {
                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                override fun write(b: ByteArray, off: Int, len: Int) { onWrite(); bytes = bytes!! + b.copyOfRange(off, off + len) }
            }
        }
        override fun delete(): Boolean { bytes = null; return true }
        override fun deleteIfEmpty(): Boolean { if (isEmpty()) bytes = null; return true }
    }

    private val dir = Files.createTempDirectory("saving").toFile()
    private fun saving(file: Memory, room: Long = Long.MAX_VALUE) = Saving<Int>(file, { room }, { Waiting(dir) })
    private fun whole(length: Long = -1): suspend ((Long) -> OutputStream) -> Int = { open -> open(length).use { it.write(new) }; 1 }
    private fun fails(s: Saving<Int>, check: (Int) -> Unit = {}, make: suspend ((Long) -> OutputStream) -> Int) =
        runBlocking { runCatching { s.run(check, make) }.exceptionOrNull() }

    @Test fun aNewFileIsWrittenDirectly() {
        val file = Memory(ByteArray(0))
        val s = saving(file, room = 0)
        assertEquals(null, fails(s, make = whole(new.size.toLong())))
        assertArrayEquals(new, file.bytes)
        assertEquals(1, s.result)
    }

    @Test fun aNewFileThatFailsGoesAgain() {
        for (make in listOf<suspend ((Long) -> OutputStream) -> Int>({ throw IOException("no answer") }, { open -> open(-1).write(1); throw IOException("gone") })) {
            val file = Memory(ByteArray(0))
            val s = saving(file)
            assertTrue(fails(s, make = make) is IOException)
            assertEquals(null, file.bytes)
            assertFalse(s.untouched)
        }
    }

    @Test fun anOlderFileIsReplacedOnlyWhenAllIsThere() {
        val file = Memory(old)
        assertEquals(null, fails(saving(file)) { open -> open(-1).use { it.write(new) }; assertArrayEquals(old, file.bytes); 1 })
        assertArrayEquals(new, file.bytes)
        assertEquals(1, file.opened)
        // Nothing with a name waits in the app's storage.
        assertEquals(0, dir.list()!!.size)
    }

    @Test fun anOlderFileStaysWhenSomethingFails() {
        fun stays(message: String, room: Long = Long.MAX_VALUE, check: (Int) -> Unit = {}, make: suspend ((Long) -> OutputStream) -> Int): Throwable? {
            val file = Memory(old)
            val s = saving(file, room)
            val e = fails(s, check, make)
            assertArrayEquals(message, old, file.bytes)
            assertEquals(message, 0, file.opened)
            assertTrue(message, s.untouched && s.result == null)
            return e
        }
        assertFalse(stays("no answer") { throw IOException("no answer") } is NoRoomException)
        assertFalse(stays("broken off") { open -> open(-1).write(1); throw IOException("gone") } is NoRoomException)
        assertTrue(stays("refused", check = { throw IllegalStateException("holes") }, make = whole()) is IllegalStateException)
        assertTrue(stays("said to be too big", room = new.size + 10L, make = whole(new.size.toLong())) is NoRoomException)
        assertTrue(stays("turned out too big", room = 1000, make = whole()) is NoRoomException)
        assertTrue(stays("own storage full") { throw WriteFailedException(IOException("ENOSPC")) } is NoRoomException)
        // A size that isn't known isn't an empty file.
        val unknown = object : Picked by Memory(old) { override fun size(): Long? = null; override fun isEmpty() = false; override fun open(): OutputStream = throw AssertionError() }
        assertTrue(runBlocking { runCatching { Saving<Int>(unknown, { 0 }, { Waiting(dir) }).run(make = whole()) }.exceptionOrNull() } is NoRoomException)
    }

    @Test fun aFileThatCantBeOpenedIsntAboutSpace() {
        val file = Memory(old, onOpen = { throw IOException("read-only") })
        val s = saving(file)
        val e = fails(s, make = whole())
        assertTrue(e is IOException && e !is NoRoomException && e !is WriteFailedException)
        assertArrayEquals(old, file.bytes)
        assertTrue(s.untouched)
    }

    /** Cancelled at [at]: what the file holds afterwards, and whether it counts as saved. */
    private fun cancelled(whileMaking: Boolean): Pair<ByteArray?, Saving<Int>> = runBlocking {
        lateinit var job: kotlinx.coroutines.Job
        val file = Memory(old, onWrite = { if (!whileMaking) job.cancel() })
        val s = saving(file)
        var ended: Throwable? = null
        job = launch(kotlinx.coroutines.Dispatchers.Default, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                s.run { open -> open(-1).use { it.write(new) }; if (whileMaking) job.cancel(); 1 }
            } catch (e: Throwable) {
                ended = e
                throw e
            }
        }
        job.start()
        job.join()
        assertTrue(ended is CancellationException)
        file.bytes to s
    }

    @Test fun cancelBeforeTheFileIsTouchedKeepsTheOldOne() {
        val (bytes, s) = cancelled(whileMaking = true)
        assertArrayEquals(old, bytes)
        assertTrue(s.untouched)
    }

    @Test fun cancelWhileItIsReplacedLetsItFinish() {
        val (bytes, s) = cancelled(whileMaking = false)
        assertArrayEquals(new, bytes)
        assertEquals(1, s.result)
        assertFalse(s.untouched)
    }

    @Test fun aCopyThatBreaksLeavesNoHalfFile() {
        val file = Memory(old, onWrite = { throw IOException("full") })
        val s = saving(file)
        assertTrue(fails(s, make = whole()) is IOException)
        assertEquals(null, file.bytes)
        assertFalse(s.untouched || s.leftover)
    }
}
