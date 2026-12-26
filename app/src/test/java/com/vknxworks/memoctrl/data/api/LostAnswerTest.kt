package com.vknxworks.memoctrl.data.api

import com.vknxworks.memoctrl.data.model.MemoVisibility
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A server on this computer that takes a change and ends the connection without an answer. */
class LostAnswerTest {
    private val s = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val taken = CopyOnWriteArrayList<String>()
    @Volatile private var redirect: String? = null
    @Volatile private var status = "307 Temporary Redirect"
    /** What every change is answered with, "200 OK". */
    @Volatile private var answer: String? = null

    /** What every question is answered with. */
    @Volatile private var told = "200 OK" to """{"memos":[]}"""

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
                            var length = 0
                            while (true) { val h = line(i); if (h.isEmpty()) break; if (h.startsWith("Content-Length:", true)) length = h.substringAfter(':').trim().toInt() }
                            repeat(length) { i.read() }
                            fun say(head: String, body: String = "{}") { c.getOutputStream().write("HTTP/1.1 $head\r\nDate: Mon, 01 Jan 2035 00:00:00 GMT\r\nContent-Length: ${body.length}\r\n\r\n$body".toByteArray()) }
                            val to = redirect
                            if (first.startsWith("GET")) told.let { say(it.first, it.second) }
                            else {
                                taken += first.substringBeforeLast(' ')
                                val a = answer
                                if (a != null) say("200 OK", a) else if (to != null && !first.contains("/moved/")) say("$status\r\nLocation: $to") else if (to != null) say("200 OK", """{"name":"memos/1"}""") else break
                            }
                        }
                    }
                    runCatching { c.close() }
                }
            }
        }
    }

    private val address = "http://127.0.0.1:${s.localPort}"
    private val client = OkHttpClient.Builder().retryOnConnectionFailure(true).build()
    private fun api() = MemosV1(address, client, "token", "users/1", versionHint = "0.28.0")

    @Test fun aChangeWithoutAnAnswerIsSentOnce() = runBlocking {
        val api = api()
        for (what in listOf<suspend () -> Unit>(
            { api.createMemo("milk", MemoVisibility.PRIVATE, emptyList(), Instant.now()) },
            { api.createComment("memos/1", "yes", MemoVisibility.PRIVATE) },
            { MemosV0(address, client, "token").createResource("a.txt", null, 3, { "abc".byteInputStream() }) },
            { api.updateMemo("memos/1", content = "more") },
            { api.deleteMemo("memos/1") },
        )) {
            // A kept connection first: that is where a request is repeated most.
            api.listMemos()
            taken.clear()
            val e = runCatching { what() }.exceptionOrNull()
            assertEquals("$taken $e", 1, taken.size)
            assertTrue("$e", e is NoAnswerException)
        }
    }

    @Test fun aWebPageIsNoAnswerToAChange() = runBlocking {
        val api = api()
        for (page in listOf("<!DOCTYPE html><html><body>Sign in</body></html>", "OK", "null and void")) {
            answer = page
            val e = runCatching { api.deleteMemo("memos/1") }.exceptionOrNull()
            assertTrue("$page was taken for done", e != null) // The error's text needs Android, so not its type.
        }
        for (page in listOf("{}", "", "true", "null", "[]", "\"done\"", "3")) { answer = page; api.deleteMemo("memos/1") }
    }

    @Test fun aServerThatIsNotThereTookNothing() = runBlocking {
        val api = api()
        s.close()
        val e = runCatching { api.createMemo("milk", MemoVisibility.PRIVATE, emptyList(), Instant.now()) }.exceptionOrNull()
        assertTrue("$e", e is java.io.IOException && e !is NoAnswerException)
    }

    @Test fun aChangeFollowsAMoveOnTheSameServer() = runBlocking {
        redirect = "/moved/memos"
        assertEquals("memos/1", api().createMemo("milk", MemoVisibility.PRIVATE, emptyList(), Instant.now()).remoteId)
        assertEquals(listOf("POST /api/v1/memos", "POST /moved/memos"), taken.toList())
    }

    /** OkHttp asks the new address with a GET then, which answers "200 OK" with JSON although nothing was changed. */
    @Test fun aGetAfterARedirectIsNotTheChange() = runBlocking {
        redirect = "/moved/memos"
        val api = api()
        for (code in listOf("301 Moved Permanently", "302 Found", "303 See Other")) for (what in listOf<suspend () -> Unit>(
            { api.deleteMemo("memos/1") },
            { api.createMemo("milk", MemoVisibility.PRIVATE, emptyList(), Instant.now()) },
            { api.updateMemo("memos/1", content = "more") },
        )) {
            status = code
            taken.clear()
            val e = runCatching { what() }.exceptionOrNull()
            assertTrue("$code was taken for done", e != null && e !is NoAnswerException)
            assertEquals("$taken", 1, taken.size)
        }
    }

    @Test fun onlyTheMoveToHttpsOfTheSameAddressIsFollowed() {
        fun moved(a: String, b: String) = movedToHttps(a.toHttpUrl(), b.toHttpUrl())
        assertTrue(moved("http://memos.example.org/api/v1/memos/1?x=1", "https://memos.example.org/api/v1/memos/1?x=1"))
        for (to in listOf("https://memos.example.org/login", "https://memos.example.org/api/v1/memos/1", "http://memos.example.org/api/v1/memos/1?x=1", "https://sso.example.org/api/v1/memos/1?x=1")) {
            assertTrue(to, !moved("http://memos.example.org/api/v1/memos/1?x=1", to))
        }
    }

    /** Only Memos' own word that a file is gone counts: without it nothing is sent again or left out. */
    @Test fun aFileIsOnlyGoneWhenMemosSaysSo() = runBlocking {
        suspend fun asked(status: String, body: String): Boolean? { told = status to body; return api().hasResource("attachments/abc") }
        assertEquals(true, asked("200 OK", """{"name":"attachments/abc","filename":"a.jpg"}"""))
        assertEquals(false, asked("404 Not Found", """{"code":5,"message":"attachment not found"}"""))
        assertEquals(null, asked("404 Not Found", """{"code":5,"message":"Not Found"}"""))
        assertEquals(null, asked("404 Not Found", """{"message":"nothing at this address"}"""))
        assertEquals(null, asked("405 Method Not Allowed", """{"message":"not allowed"}"""))
        assertEquals(null, asked("200 OK", """{"name":"attachments/other","filename":"a.jpg"}"""))
        assertTrue(runCatching { asked("500 Internal Server Error", """{"code":13,"message":"no"}""") }.isFailure)
        assertEquals(null, MemosV0(address, client, "token").hasResource("1"))
    }

    @Test fun theIdGoesAlong() = runBlocking {
        answer = """{"name":"memos/abc"}"""
        api().createMemo("milk", MemoVisibility.PRIVATE, emptyList(), Instant.now(), id = "abc")
        api().createMemo("milk", MemoVisibility.PRIVATE, emptyList(), Instant.now())
        assertEquals(listOf("POST /api/v1/memos?memoId=abc", "POST /api/v1/memos"), taken.toList())
    }
}
