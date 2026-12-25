package com.vknxworks.memoctrl.data.crypto

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LastGoodTest {
    private val dir = Files.createTempDirectory("lastgood").toFile()
    private val file = File(dir, "list.json")
    private val copy = File(dir, "safe/list.json.copy")

    /** Good is what starts with "[" and ends with "]". */
    private fun open() = LastGood(file, copy) { val s = String(it); s.startsWith("[") && s.endsWith("]") }
    private fun LastGood.save(s: String, another: Boolean = false) = write(s.toByteArray(), another)
    private fun LastGood.text() = read().let { it.state to it.bytes?.let(::String) }

    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun nothingSavedIsMissing() {
        assertEquals(LastGood.State.MISSING to null, open().text())
        assertFalse(copy.exists())
    }

    @Test fun theCopyIsTheSame() {
        assertTrue(open().save("[one]"))
        assertEquals("[one]", copy.readText())
        assertEquals(LastGood.State.GOOD to "[one]", open().text())
        assertEquals(listOf("list.json", "safe"), dir.list()!!.sorted())
    }

    /** Cut at every length, or filled with zeros as after a power cut: never empty, never lost. */
    @Test fun aDamagedFileComesFromTheCopy() {
        for (n in 0..4) for (zero in listOf(false, true)) {
            open().save("[one]")
            file.writeText("[one]".take(n) + if (zero) "\u0000".repeat(5 - n) else "")
            val damaged = file.readText()
            val l = open()
            assertEquals(LastGood.State.RESCUED to "[one]", l.text())
            assertEquals("not touched by reading", damaged, file.readText())
            assertTrue(l.save("[one,two]"))
            assertEquals(damaged, l.asides().single().readText())
            assertEquals(LastGood.State.GOOD to "[one,two]", open().text())
            assertTrue(l.wipe())
        }
    }

    @Test fun goneIsNotEmptyEither() {
        open().save("[one]")
        file.delete()
        assertEquals(LastGood.State.RESCUED to "[one]", open().text())
    }

    @Test fun bothDamagedIsSaidAndKept() {
        open().save("[one]")
        file.writeText("[on")
        copy.writeText("[o")
        val l = open()
        assertEquals(LastGood.State.UNREADABLE to null, l.text())
        assertTrue(l.save("[new]"))
        assertEquals(setOf("[on", "[o"), l.asides().map { it.readText() }.toSet())
    }

    /** Without having read first, a write still sees what is there. */
    @Test fun writingUnreadKeepsWhatIsThere() {
        file.writeText("from a newer version")
        assertTrue(open().save("[new]"))
        assertEquals("from a newer version", open().asides().single().readText())
    }

    @Test fun theAppEndedBetweenTheTwo() {
        open().save("[one]")
        file.writeText("[two]")
        assertEquals(LastGood.State.GOOD to "[two]", open().text())
        assertEquals("[two]", copy.readText())
    }

    @Test fun nobodyElsesComesBack() {
        val l = open()
        l.save("[ann]")
        // The copy can't be written this time: rather none than Ann's.
        copy.delete()
        File(dir, "safe/list.json.copy.tmp").mkdirs()
        assertTrue(l.save("[ben]", another = true))
        file.writeText("")
        assertEquals(LastGood.State.UNREADABLE to null, open().text())
    }

    @Test fun anotherOnesCopyGoesFirst() {
        val l = open()
        l.save("[ann]")
        File(dir, "list.json.tmp").mkdirs()
        assertFalse("the file can't be written", l.save("[ben]", another = true))
        assertFalse(copy.exists())
        assertEquals(LastGood.State.GOOD to "[ann]", l.text())
    }

    @Test fun wipedIsGoneEverywhere() {
        val l = open()
        l.save("[one]")
        file.writeText("x")
        l.save("[two]")
        assertTrue(l.wipe())
        assertEquals(LastGood.State.MISSING to null, open().text())
        assertTrue(l.asides().isEmpty())
    }

    @Test fun whatIsntGoodIsNeverCopied() {
        val l = open()
        l.save("[one]")
        assertFalse(l.save("broken"))
        assertEquals("[one]", copy.readText())
        assertEquals(LastGood.State.RESCUED to "[one]", open().text())
        assertNull(LastGood(File(dir, "none"), File(dir, "none.copy")) { true }.read().bytes)
    }

    // ---- [good] says no when it is read, and yes when it is written: the key didn't answer in between

    private var answers = true
    private fun shy() = LastGood(file, copy) { answers && String(it).startsWith("[") }
    private fun LastGood.aside() = asides().map { it.readText() }.toSet()

    @Test fun whatOpensAgainByThenIsNotWrittenOver() {
        open().save("[one]")
        answers = false
        val l = shy()
        assertEquals(LastGood.State.UNREADABLE to null, l.text())
        answers = true
        assertTrue(l.save("[new]"))
        assertEquals("the same twice is kept once", listOf("[one]"), l.asides().map { it.readText() })
        assertEquals(LastGood.State.GOOD to "[new]", open().text())
    }

    @Test fun bothAreKeptWhenTheyDiffer() {
        open().save("[one]")
        file.writeText("[two]")
        answers = false
        val l = shy()
        l.read()
        answers = true
        assertTrue(l.save("[new]"))
        assertEquals(setOf("[one]", "[two]"), l.aside())
        assertTrue(l.save("[newer]"))
        assertEquals("only once", 2, l.asides().size)
    }

    /** The copy was given out, and the file itself opens by the time something is written. */
    @Test fun afterARescueTheFileIsKeptToo() {
        open().save("[one]")
        file.writeText("[two]")
        var first = true
        // Says no to the file and yes to the copy, and yes to everything later.
        val l = LastGood(file, copy) { if (first) { first = false; false } else true }
        assertEquals(LastGood.State.RESCUED to "[one]", l.text())
        assertTrue(l.save("[one,new]"))
        assertEquals(setOf("[two]"), l.aside())
    }

    /** Set aside, and then the disk is full: at the next start that isn't "nothing saved". */
    @Test fun setAsideAndNotWrittenIsStillSaid() {
        open().save("[one]")
        file.writeText("x")
        copy.writeText("y")
        val l = open()
        l.read()
        File(dir, "list.json.tmp/full").mkdirs()
        assertFalse(l.save("[new]"))
        assertEquals(LastGood.State.UNREADABLE to null, open().text())
        assertFalse("tried again: nothing more to set aside", l.save("[new]"))
        assertEquals(setOf("x", "y"), l.aside())
    }

    /** Ann's file, copy and something set aside of hers, none of them readable right now; then Ben signs in. */
    private fun annThenBen(good: (ByteArray) -> Boolean = { answers && String(it).startsWith("[") }): LastGood {
        answers = true
        open().save("[ann]")
        File(dir, "list.json.unreadable-1").writeText("[ann older]")
        answers = false
        return LastGood(file, copy, good).also { assertEquals(LastGood.State.UNREADABLE, it.read().state); answers = true }
    }

    /** At the next start it is one of the two, never both. */
    private fun only(whose: String) {
        val l = open()
        assertEquals(LastGood.State.GOOD to whose, l.text())
        assertTrue(l.asides().isEmpty())
    }

    @Test fun anotherWhoseWriteFails() {
        val l = annThenBen()
        // The app ending here, after the first step, leaves the same behind.
        File(dir, "list.json.tmp/full").mkdirs()
        assertFalse(l.save("[ben]", another = true))
        assertFalse("Ann's copy went first", copy.exists())
        only("[ann]")
        File(dir, "list.json.tmp").deleteRecursively()
        assertTrue(l.save("[ben]", another = true))
        only("[ben]")
    }

    @Test fun anotherAndTheAppEndsRightAfterTheWrite() {
        var ends = false
        val l = annThenBen { if (ends) throw OutOfMemoryError("ends here") else answers }
        ends = true
        assertTrue(runCatching { l.save("[ben]", another = true) }.isFailure)
        assertFalse("before Ben's copy", copy.exists())
        only("[ben]")
    }

    @Test fun anotherWhoseCopyCantGo() {
        val l = annThenBen()
        copy.delete()
        File(copy, "full").mkdirs()
        assertFalse(l.save("[ben]", another = true))
        assertEquals("nothing written", "[ann]", file.readText())
    }

    @Test fun anotherWhoseAsideCantGo() {
        val l = annThenBen()
        File(dir, "list.json.unreadable-2/full").mkdirs()
        assertFalse(l.save("[ben]", another = true))
        assertEquals("nothing written", "[ann]", file.readText())
    }

    @Test fun anotherOnesAsideGoesToo() {
        open().save("[ann]")
        answers = false
        val l = shy()
        l.read()
        answers = true
        assertTrue(l.save("[ben]", another = true))
        assertTrue(l.asides().isEmpty())
    }
}
