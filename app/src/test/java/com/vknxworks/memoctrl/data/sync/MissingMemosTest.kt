package com.vknxworks.memoctrl.data.sync

import com.vknxworks.memoctrl.data.api.MemosRemote
import com.vknxworks.memoctrl.data.api.MemosV0
import com.vknxworks.memoctrl.data.api.MemosV1
import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.model.ResourceEntity
import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.RemoteMemo
import com.vknxworks.memoctrl.data.settings.Draft
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Memos that the server's list left out, with a server on this computer that answers in every wrong way. */
class MissingMemosTest {
    private val s = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val asked = CopyOnWriteArrayList<String>()
    /** The answer for an address: a status line and a body. */
    @Volatile private var answer: (String) -> Pair<String, String> = { "200 OK" to "{}" }

    @After fun close() = s.close()

    private fun line(i: InputStream): String = buildString { while (true) { val c = i.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) append(c.toChar()) } }

    init {
        thread(isDaemon = true) {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching {
                        val i = BufferedInputStream(c.getInputStream())
                        while (true) {
                            val first = line(i)
                            if (first.isEmpty()) break
                            while (line(i).isNotEmpty()) Unit
                            val path = first.split(' ')[1]
                            asked += path
                            val (head, body) = answer(path)
                            c.getOutputStream().write("HTTP/1.1 $head\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n$body".toByteArray())
                        }
                    }
                    runCatching { c.close() }
                }
            }
        }
    }

    private val address = "http://127.0.0.1:${s.localPort}"
    private val v1 = MemosV1(address, OkHttpClient(), "token", "users/1", versionHint = "0.28.0")
    private val v0 = MemosV0(address, OkHttpClient(), "token")

    private val t = Instant.ofEpochSecond(1000)
    private fun memo(n: Int, needsSync: Boolean = false, deleted: Boolean = false, id: String = "memos/m$n") = MemoEntity(
        identifier = "p$n", remoteId = id, accountKey = "a", content = "text $n", location = null, date = t, visibility = MemoVisibility.PRIVATE,
        pinned = false, archived = false, needsSync = needsSync, isDeleted = deleted, lastModified = t, lastSyncedAt = t,
    )

    /** The phone's side: what is there, what was done. */
    private inner class Phone(vararg memos: MemoEntity) : MissingMemos.Phone {
        val here = memos.associateBy { it.identifier }.toMutableMap()
        val unsentPhoto = HashSet<String>()
        val done = ArrayList<String>()
        /** Runs just before a delete: somebody types. */
        var before: (() -> Unit)? = null
        override suspend fun read(identifier: String) = here[identifier]
        override suspend fun hasUnsent(memo: MemoEntity) = memo.needsSync || memo.identifier in unsentPhoto
        override suspend fun delete(memo: MemoEntity): Boolean {
            before?.also { before = null }?.invoke()
            if (here[memo.identifier] != memo) return false
            here.remove(memo.identifier); done += "deleted ${memo.identifier}"; return true
        }
        override suspend fun merge(memo: MemoEntity, onServer: RemoteMemo) { done += "merged ${memo.identifier} ${onServer.content}" }
        override suspend fun sendAsNew(memo: MemoEntity) { done += "new ${memo.identifier}" }
    }

    private fun settle(phone: Phone, api: MemosRemote = v1) = runBlocking { MissingMemos.settle(phone.here.values.toList(), { ask(api, it) }, phone) }

    /** The app's own messages need Android, which isn't here: asking for one means that it is an error. */
    private suspend fun ask(api: MemosRemote, id: String): RemoteMemo? = try {
        api.findMemo(id)
    } catch (e: UninitializedPropertyAccessException) {
        throw IOException("a message of the app", e)
    }

    private val gone = "404 Not Found" to """{"code":5,"message":"memo not found","details":[]}"""
    private fun there(path: String, extra: String = "") = "200 OK" to """{"name":"memos/${path.substringAfterLast('/')}","content":"on the server"$extra}"""

    @Test fun onlyWhatMemosSaysIsGoneGoes() {
        answer = { if (it.endsWith("m1")) gone else there(it) }
        val phone = Phone(memo(1), memo(2))
        assertNull(settle(phone))
        assertEquals(listOf("deleted p1", "merged p2 on the server"), phone.done)
    }

    @Test fun everyOtherAnswerLeavesAllAsItWas() {
        for (a in listOf(
            "200 OK" to "", "200 OK" to "{}", "200 OK" to """{"memos":[]}""", "200 OK" to "<html>Sign in</html>", "200 OK" to """{"name":"memos/other"}""", "200 OK" to """{"name":"memos/m1"}""",
            "404 Not Found" to "<html>404</html>", "404 Not Found" to "", "404 Not Found" to """{"message":"no Route matched with those values"}""",
            "404 Not Found" to """{"message":"Not Found"}""", "404 Not Found" to """{"error":"Not Found"}""", "404 Not Found" to """{"code":5,"message":"Not Found","details":[]}""", "404 Not Found" to """{"code":404,"message":"memo not found"}""",
            "403 Forbidden" to """{"code":7,"message":"permission denied"}""", "502 Bad Gateway" to "", "503 Service Unavailable" to """{"code":5,"message":"memo not found"}""",
        )) {
            answer = { a }
            val phone = Phone(memo(1), memo(2, needsSync = true), memo(3, needsSync = true, deleted = true))
            assertNotNull("$a", settle(phone)?.error)
            assertEquals("$a", emptyList<String>(), phone.done)
        }
    }

    @Test fun noAnswerAtAllLeavesAllAsItWas() {
        s.close()
        val phone = Phone(memo(1))
        assertNotNull(settle(phone)?.error)
        assertEquals(emptyList<String>(), phone.done)
    }

    @Test fun aWaitingEditOrPhotoIsSentAsNewOnlyWhenTheMemoIsGone() {
        val phone = Phone(memo(1, needsSync = true), memo(2), memo(3, needsSync = true, deleted = true), memo(4, needsSync = true))
        phone.unsentPhoto += "p2"
        answer = { if (it.endsWith("m4")) there(it) else gone }
        assertNull(settle(phone))
        assertEquals(listOf("new p1", "new p2", "deleted p3", "merged p4 on the server"), phone.done)
    }

    @Test fun aWaitingDeletionStaysUntilTheServerHasIt() {
        answer = { there(it) }
        val phone = Phone(memo(1, needsSync = true, deleted = true))
        assertNull(settle(phone))
        // Merged like one from the list: that deletes it on the server first.
        assertEquals(listOf("merged p1 on the server"), phone.done)
    }

    @Test fun whatIsTypedJustBeforeTheDeleteStays() {
        answer = { gone }
        val phone = Phone(memo(1))
        phone.before = { phone.here["p1"] = memo(1, needsSync = true).copy(content = "typed", lastModified = t.plusMillis(1)) }
        assertNull(settle(phone))
        assertEquals(listOf("new p1"), phone.done)
        assertEquals("typed", phone.here["p1"]?.content)
    }

    @Test fun aCommentIsNotKeptAsAMemo() {
        answer = { there(it, ""","parent":"memos/m9"""") }
        val phone = Phone(memo(1), memo(2, needsSync = true))
        assertNull(settle(phone))
        assertEquals(listOf("deleted p1", "merged p2 on the server"), phone.done)
    }

    @Test fun aListThatIsNoGoodIsNotAskedForMemoByMemo() {
        answer = { there(it) }
        val phone = Phone(*(1..50).map { memo(it) }.toTypedArray())
        val left = settle(phone)
        assertNotNull(left)
        assertNull(left?.error)
        assertEquals(MissingMemos.ENOUGH, phone.done.size)
        assertEquals(50, phone.here.size)
    }

    private fun keep(memo: MemoEntity, draft: Draft?, fails: Boolean = false, here: List<ResourceEntity> = emptyList()): Pair<Any?, List<String>> {
        val done = ArrayList<String>()
        val r = runCatching {
            runBlocking { MissingMemos.keepDraft(memo, { draft }, { done += "cleared" }, { ids -> here.filter { it.identifier in ids } }) { d, files -> if (fails) throw IOException("full"); done += "new ${d.content}" + files.joinToString("") { " +${it.identifier}" } } }
        }
        return r.getOrElse { "error" } to done
    }

    private fun file(id: String, remoteId: String?) =
        ResourceEntity(identifier = id, remoteId = remoteId, accountKey = "a", date = java.time.Instant.EPOCH, filename = id, uri = "", localUri = null, mimeType = null, memoId = null)

    @Test fun changesKeptByTheAppLockBecomeAMemoBeforeTheirsGoes() {
        assertEquals(true to listOf("new typed", "cleared"), keep(memo(1), Draft("typed")))
        assertEquals(true to emptyList<String>(), keep(memo(1), Draft()))
        assertEquals(true to listOf("cleared"), keep(memo(1), Draft("text 1")))
        // Can't be opened now: the memo stays, and so does the draft.
        assertEquals(false to emptyList<String>(), keep(memo(1), null))
        // A file that was added goes along. The server never got it: it is kept also when the text is as it was, or empty.
        val sent = file("a", "attachments/1"); val unsent = file("b", null)
        assertEquals(true to listOf("new typed +a", "cleared"), keep(memo(1), Draft("typed", files = listOf("a", "gone")), here = listOf(sent)))
        assertEquals(true to listOf("new text 1 +b", "cleared"), keep(memo(1), Draft("text 1", files = listOf("b")), here = listOf(unsent)))
        assertEquals(true to listOf("new  +b", "cleared"), keep(memo(1), Draft("", files = listOf("b")), here = listOf(unsent)))
        assertEquals(true to listOf("cleared"), keep(memo(1), Draft("text 1", files = listOf("a")), here = listOf(sent)))
        // The new memo couldn't be written: nothing is cleared, and the memo isn't deleted.
        assertEquals("error" to emptyList<String>(), keep(memo(1), Draft("typed"), fails = true))
    }

    @Test fun theListsThemselvesComeBackShort() = runBlocking {
        for (body in listOf("", "{}", """{"memos":[]}""")) {
            answer = { "200 OK" to body }
            assertEquals(0, v1.listMemos().size)
        }
        // The last page is missing: nothing says so.
        answer = { "200 OK" to """{"memos":[{"name":"memos/m1","content":"one"}]}""" }
        assertEquals(1, v1.listMemos().size)
        answer = { "200 OK" to "<html></html>" }
        assertTrue(runCatching { v1.listMemos() }.isFailure)
    }

    @Test fun memos021() {
        answer = { if (it.endsWith("/1")) "404 Not Found" to """{"message":"Memo not found: 1"}""" else "200 OK" to """{"id":${it.substringAfterLast('/')},"creatorId":1,"createdTs":1,"updatedTs":1,"content":"on the server"}""" }
        val phone = Phone(memo(1, id = "1"), memo(2, id = "2"))
        assertNull(settle(phone, v0))
        assertEquals(listOf("deleted p1", "merged p2 on the server"), phone.done)
        for (a in listOf("200 OK" to "", "200 OK" to "{}", "200 OK" to """{"id":1}""", "200 OK" to "[]", "404 Not Found" to """{"message":"Not Found"}""", "404 Not Found" to "<html>")) {
            answer = { a }
            val other = Phone(memo(1, id = "1"))
            assertNotNull("$a", settle(other, v0)?.error)
            assertEquals("$a", emptyList<String>(), other.done)
        }
    }
}
