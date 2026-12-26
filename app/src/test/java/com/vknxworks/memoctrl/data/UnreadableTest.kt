package com.vknxworks.memoctrl.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.stringPreferencesKey
import com.vknxworks.memoctrl.data.auth.AccountsCopy
import com.vknxworks.memoctrl.data.auth.cleanOldText
import com.vknxworks.memoctrl.data.auth.readAccounts
import com.vknxworks.memoctrl.data.db.DatabaseFiles
import com.vknxworks.memoctrl.data.files.FileStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** What can't be read is never taken for empty. */
class UnreadableTest {
    private val dir: File = Files.createTempDirectory("memo").toFile()
    private val key = stringPreferencesKey("accounts")
    private val file = File(dir, "memoctrl.preferences_pb")

    private fun withPrefs(block: suspend (SafePrefs) -> Unit) = runBlocking {
        val job = Job()
        try {
            withTimeout(20_000) { block(SafePrefs(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }, file)) }
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun asides() = dir.list()!!.filter { "unreadable" in it }.sorted()

    /** [bytes] in the settings file; then a read and a change wait, nothing is written, and [then] goes on. */
    private fun damaged(bytes: (ByteArray) -> ByteArray, then: suspend (SafePrefs, ByteArray, ByteArray) -> Unit) {
        withPrefs { it.edit { p -> p[key] = "mine" } }
        val whole = file.readBytes()
        val bad = bytes(whole).also(file::writeBytes)
        withPrefs { s ->
            val scope = CoroutineScope(Dispatchers.IO)
            val read = scope.async { s.data.first() }
            val change = scope.async { s.edit { p -> p[stringPreferencesKey("theme")] = "DARK" } }
            s.unreadable.first { it }
            assertFalse(read.isCompleted)
            assertFalse(change.isCompleted)
            assertArrayEquals(bad, file.readBytes())
            then(s, whole, bad)
            read.await()
            change.await()
            assertFalse(s.unreadable.value)
            assertEquals("DARK", s.data.first()[stringPreferencesKey("theme")])
        }
    }

    @Test fun settingsThatCanBeReadAgain() = damaged({ it.copyOf(it.size - 3) }) { s, whole, _ ->
        // In one go: a read in between would find an empty file.
        assertTrue(File(dir, "whole").apply { writeBytes(whole) }.renameTo(file))
        s.tryAgain()
        assertEquals("mine", s.data.first()[key])
    }

    @Test fun startingOverKeepsTheSettingsFile() = damaged({ it.copyOf(it.size - 3) }) { s, _, bad ->
        s.startOver()
        assertNull(s.data.first()[key])
        assertEquals(1, asides().size)
        assertArrayEquals(bad, File(dir, asides()[0]).readBytes())
    }

    @Test fun anEmptySettingsFileIsDamaged() = damaged({ ByteArray(0) }) { s, _, _ -> s.startOver() }

    @Test fun noSettingsFileIsANewApp() = withPrefs { assertNull(it.data.first()[key]) }

    @Test fun accounts() {
        val one = """[{"host":"https://memos.example.org","api":"V1","remoteIdentifier":"users/1","username":"alice","tokenEnc":"x"}]"""
        assertEquals(0, readAccounts(null, null)!!.list.size)
        assertEquals(1, readAccounts(one, null)!!.list.size)
        assertFalse(readAccounts(one, "[]")!!.fromCopy)
        // Signed out everywhere: an old copy doesn't bring the account back.
        assertEquals(0, readAccounts("[]", one)!!.list.size)
        for (gone in listOf(null, one.dropLast(4), "")) {
            val r = readAccounts(gone, one)!!
            assertTrue(r.fromCopy)
            assertEquals("alice", r.list.single().username)
        }
        assertNull(readAccounts(one.dropLast(4), null))
        assertNull(readAccounts(one.dropLast(4), "{"))
        assertEquals(0, readAccounts(null, "{")!!.list.size)
    }

    @Test fun theCopyOfTheAccounts() {
        val f = File(dir, "accounts.json")
        val one = """[{"host":"https://memos.example.org","api":"V1","remoteIdentifier":"users/1","username":"alice","tokenEnc":"x"}]"""
        assertNull(AccountsCopy(f).read())
        assertTrue(AccountsCopy(f).write(one))
        f.writeText(one.dropLast(3))
        assertEquals(one, AccountsCopy(f).read())
        AccountsCopy(f).write("[]")
        assertEquals("[]", AccountsCopy(f).read())
        assertTrue(dir.listFiles()!!.none { "alice" in it.readText() })
    }

    private val db = File(dir, "memoctrl.db")
    private fun damage(text: String) = listOf("", "-wal", "-shm").forEach { File(db.path + it).writeText(text + it) }

    @Test fun aDamagedDatabaseIsCopiedOnceAndThenMakesRoom() {
        damage("one")
        val kept = DatabaseFiles(db).keep()!!
        // The next start, after SQLite moved "-wal" into the damaged file: the copy from before that counts.
        File(db.path + "-wal").delete()
        assertEquals(kept, DatabaseFiles(db).keep())
        assertTrue(db.exists())
        DatabaseFiles(db).makeRoom()
        assertEquals(listOf("one", "one-shm", "one-wal"), asides().map { File(dir, it).readText() })
        assertEquals(asides(), dir.list()!!.sorted())
        // A second damage never takes the place of the first.
        damage("two")
        DatabaseFiles(db).makeRoom()
        assertEquals(setOf("one", "two"), asides().map { File(dir, it).readText().take(3) }.toSet())
        assertEquals(6, asides().size)
        assertTrue(DatabaseFiles(db).hasKept())
        DatabaseFiles(db).deleteKept()
        assertFalse(DatabaseFiles(db).hasKept())
        assertEquals(0, dir.list()!!.size)
    }

    @Test fun withoutRoomForACopyTheFilesThemselvesAreKept() {
        damage("one")
        // The name of the note is taken by a folder, so the copy can't be finished.
        File(db.path + ".damaged").mkdirs()
        File(db.path + ".damaged/x").writeText("x")
        assertNull(DatabaseFiles(db).keep())
        assertEquals(0, asides().size)
        DatabaseFiles(db).makeRoom()
        assertFalse(db.exists())
        assertEquals(listOf("one", "one-shm", "one-wal"), asides().map { File(dir, it).readText() })
    }

    @Test fun readableAfterAll() {
        damage("one")
        val first = DatabaseFiles(db).keep()!!
        DatabaseFiles(db).readAgain()
        damage("two")
        val second = DatabaseFiles(db).keep()!!
        assertTrue(first != second && first.readText() == "one" && second.readText() == "two")
    }

    /** Opening a file with a damaged start would cost its "-wal", so it is told from the first bytes. */
    @Test fun aDamagedStartIsSeenWithoutOpening() {
        assertTrue(DatabaseFiles(db).beginsWell())
        db.writeBytes(ByteArray(0))
        assertTrue("a new database", DatabaseFiles(db).beginsWell())
        db.writeText("SQLite format 3\u0000 and the rest")
        assertTrue(DatabaseFiles(db).beginsWell())
        for (bad in listOf("SQLite format 3", "SQLite format 4\u0000 and the rest", "\u0007".repeat(100))) {
            db.writeText(bad)
            assertFalse(bad, DatabaseFiles(db).beginsWell())
        }
    }

    /** The memos are still in "-wal"; SQLite would delete it when it opens an empty or missing file. */
    @Test fun whatIsInTheWalIsKeptWhenTheFileIsEmptyShortOrGone() {
        val wal = File(db.path + "-wal")
        for ((i, bytes) in listOf(ByteArray(0), ByteArray(9) { 1 }, null).withIndex()) {
            wal.writeText("memos $i")
            if (bytes != null) db.writeBytes(bytes) else assertFalse(db.exists())
            val files = DatabaseFiles(db)
            assertFalse("$i", files.beginsWell())
            assertEquals(files.keep(), files.keep())
            assertEquals(1, dir.list()!!.count { it.endsWith("-wal") && "unreadable" in it })
            assertEquals("memos $i", wal.readText())
            files.makeRoom()
            assertEquals("memos $i", File(dir, asides().single { it.endsWith("-wal") }).readText())
            assertTrue(files.beginsWell() && !db.exists() && !wal.exists())
            files.deleteKept()
            assertEquals(0, dir.list()!!.size)
        }
    }

    /** "Forgot PIN?": a part that fails keeps none of the others, and it is said. A second try finishes it. */
    @Test fun deletingEverythingGoesOnAndReports() = runBlocking {
        val folder = File(dir, "attachments").apply { File(this, "account").mkdirs(); File(this, "account/a.txt").writeText("x") }
        val done = mutableListOf<String>()
        suspend fun all() = eachInTurn({ done += "database" }, { FileStorage.deleteFolder(folder) }, { done += "drafts" })
        val account = File(folder, "account")
        assertTrue(account.setWritable(false))
        assertFalse("the folder can still be written to", runCatching { File(account, "x").createNewFile() }.getOrDefault(false))
        assertTrue(runCatching { all() }.exceptionOrNull() is java.io.IOException)
        assertEquals(listOf("database", "drafts"), done)
        assertTrue(File(account, "a.txt").exists())
        account.setWritable(true)
        all()
        assertFalse(folder.exists())
        FileStorage.deleteFolder(folder)
    }

    @Test fun whatIsKeptIsKnown() {
        withPrefs { it.edit { p -> p[key] = "mine" }; it.data.first(); assertFalse(it.hasKept()) }
        withPrefs { it.edit { p -> p[stringPreferencesKey("accounts${UNREADABLE}1")] = "x" }; it.data.first(); assertTrue(it.hasKept()) }
        withPrefs { it.edit { p -> p.clear() }; it.data.first(); assertFalse(it.hasKept()); File(dir, file.name + ".unreadable-1").writeText("x"); assertTrue(it.hasKept()); it.deleteKept(); assertFalse(it.hasKept()) }
    }

    @Test fun severalTriesThenTheFailure() = runBlocking {
        var n = 0
        assertEquals("ok", severalTimes(5, 1) { if (++n < 3) throw java.io.IOException("busy") else "ok" })
        assertEquals(3, n)
        n = 0
        assertTrue(runCatching { severalTimes(5, 1) { n++; throw java.io.IOException("busy") } }.exceptionOrNull() is java.io.IOException)
        assertEquals(5, n)
        n = 0
        assertTrue(runCatching { severalTimes(5, 1) { n++; throw kotlinx.coroutines.CancellationException() } }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertEquals(1, n)
    }

    /** Cleaning the database file once, after an earlier version left text of deleted memos in it. */
    private val one = """[{"host":"https://memos.example.org","api":"V1","remoteIdentifier":"users/1","username":"alice","tokenEnc":"x"}]"""

    @Test fun oldTextIsCleanedOnceWhenSignedOutEverywhere() {
        var n = 0
        withPrefs { it.edit { p -> p[key] = "[]" }; assertTrue(cleanOldText(it, { false }) { n++; true }); assertFalse(cleanOldText(it, { false }) { n++; true }) }
        withPrefs { assertFalse(cleanOldText(it, { false }) { n++; true }) }
        assertEquals("not at every start", 1, n)
    }

    @Test fun oldTextIsLeftWithAnAccountOrWhenTheListSaysNothing() = withPrefs { s ->
        // A new app, one account, and three lists that can't be read.
        for (list in listOf(null, one, one.dropLast(4), "[{", "")) {
            s.edit { p -> if (list == null) p.remove(key) else p[key] = list }
            assertFalse("$list", cleanOldText(s, { false }) { error("cleaned") })
        }
        s.edit { it[key] = "[]" }
        assertFalse("something is kept", cleanOldText(s, { true }) { error("cleaned") })
        assertTrue("none of them counted as done", cleanOldText(s, { false }) { true })
    }

    @Test fun oldTextWaitsWhileTheSettingsCantBeRead() = damaged({ it.copyOf(it.size - 3) }) { s, whole, _ ->
        assertFalse(cleanOldText(s, { false }) { error("cleaned") })
        file.writeBytes(whole)
        s.tryAgain()
    }

    @Test fun oldTextIsTriedAgainUntilItWorked() = withPrefs { s ->
        s.edit { it[key] = "[]" }
        assertFalse("memos left", cleanOldText(s, { false }) { false })
        assertFalse("database busy or phone full", cleanOldText(s, { false }) { throw java.io.IOException("busy") })
        assertTrue(runCatching { cleanOldText(s, { false }) { throw kotlinx.coroutines.CancellationException() } }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertTrue(cleanOldText(s, { false }) { true })
    }
}
