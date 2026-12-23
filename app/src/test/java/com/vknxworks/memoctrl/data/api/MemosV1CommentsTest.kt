package com.vknxworks.memoctrl.data.api

import com.vknxworks.memoctrl.data.model.MemoVisibility
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comments on the two kinds of server, with the answers real servers gave (Memos 0.31.0 and 26.11.3):
 * 0.31 has "memos/{id}/comments" and keeps comments out of every list; 26.11 answers 404 there, a comment is a
 * memo with a "parent", and it comes along in the list of your own memos.
 */
class MemosV1CommentsTest {
    private class Call(val method: String, val path: String, val query: String, val body: String)

    private val calls = ArrayList<Call>()

    private fun memo(id: String, content: String, parent: String? = null) =
        """{"name":"memos/$id","creator":"users/alex","content":"$content","visibility":"PRIVATE","state":"NORMAL",""" +
            (if (parent != null) """"parent":"$parent",""" else "") +
            """"createTime":"2026-12-16T01:16:14Z","updateTime":"2026-12-16T01:16:14Z"}"""

    /** A server answering [answer] (status to JSON) for every request, remembering what was asked. */
    private fun client(answer: (Call) -> Pair<Int, String>): OkHttpClient = OkHttpClient.Builder().addInterceptor(
        Interceptor { chain ->
            val r = chain.request()
            val body = Buffer().also { r.body?.writeTo(it) }.readUtf8()
            val call = Call(r.method, r.url.encodedPath, r.url.query.orEmpty(), body)
            synchronized(calls) { calls += call }
            val (status, json) = answer(call)
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(status).message(if (status == 200) "OK" else "Not Found")
                .body(json.toResponseBody("application/json".toMediaType())).build()
        },
    ).build()

    private val notFound = 404 to """{"code":5,"message":"Not Found","details":[]}"""
    private val user = 200 to """{"name":"users/alex","username":"alex","displayName":"Alex"}"""

    /** Memos 26.11.3: everything under "api/", no ".../comments". */
    private fun newServer(c: Call): Pair<Int, String> = when {
        c.path == "/api/instance/profile" -> 200 to """{"version":"26.11.3"}"""
        c.path.startsWith("/api/v1/") -> 410 to """{"code":5,"message":"Gone"}"""
        c.path == "/api/users/alex" -> user
        c.path == "/api/memos/abc/comments" -> notFound
        c.path == "/api/memos" && c.method == "POST" -> 200 to memo("new1", "posted", parent = "memos/abc")
        c.path == "/api/memos" && c.query.contains("parent == \"memos/abc\"") ->
            200 to """{"memos":[${memo("c1", "first comment", "memos/abc")}],"nextPageToken":""}"""
        c.path == "/api/memos" ->
            200 to """{"memos":[${memo("c1", "first comment", "memos/abc")},${memo("abc", "a memo")},${memo("def", "another")}],"nextPageToken":""}"""
        else -> notFound
    }

    /** Memos 0.31.0: everything under "api/v1/", comments on their own address and never in a list. */
    private fun oldServer(c: Call): Pair<Int, String> = when {
        c.path == "/api/v1/instance/profile" -> 200 to """{"version":"0.31.0"}"""
        c.path == "/api/v1/users/alex" -> user
        c.path == "/api/v1/memos/abc/comments" && c.method == "POST" -> 200 to memo("new1", "posted", parent = "memos/abc")
        c.path == "/api/v1/memos/abc/comments" -> 200 to """{"memos":[${memo("c1", "first comment", "memos/abc")}],"nextPageToken":""}"""
        c.path == "/api/v1/memos" -> 200 to """{"memos":[${memo("abc", "a memo")},${memo("def", "another")}],"nextPageToken":""}"""
        else -> notFound
    }

    @Test fun `a newer server's comments stay out of the timeline`() = runBlocking {
        val api = MemosV1("http://new-list.test", client(::newServer), "token", "users/alex", versionHint = "26.11.3")
        assertEquals(listOf("a memo", "another"), api.listMemos().map { it.content })
    }

    @Test fun `comments are found by their parent where the comments address is gone`() = runBlocking {
        val api = MemosV1("http://new-comments.test", client(::newServer), "token", "users/alex", versionHint = "26.11.3")
        assertEquals(listOf("first comment"), api.listComments("memos/abc").map { it.content })
        // Asked once the old way; from then on straight by parent.
        calls.clear()
        api.listComments("memos/abc")
        assertTrue(calls.none { it.path.endsWith("/comments") })
    }

    @Test fun `a comment is posted as a memo with a parent where the comments address is gone`() = runBlocking {
        val api = MemosV1("http://new-post.test", client(::newServer), "token", "users/alex", versionHint = "26.11.3")
        val made = api.createComment("memos/abc", "posted", MemoVisibility.PRIVATE)
        assertEquals("posted", made.content)
        val post = calls.last { it.method == "POST" }
        assertEquals("/api/memos", post.path)
        assertTrue(post.body, post.body.contains("\"parent\":\"memos/abc\""))
    }

    @Test fun `an older server keeps its comments address and gets no parent`() = runBlocking {
        val api = MemosV1("http://old.test", client(::oldServer), "token", "users/alex", versionHint = "0.31.0")
        assertEquals(listOf("first comment"), api.listComments("memos/abc").map { it.content })
        api.createComment("memos/abc", "posted", MemoVisibility.PRIVATE)
        val post = calls.last { it.method == "POST" }
        assertEquals("/api/v1/memos/abc/comments", post.path)
        assertTrue(post.body, !post.body.contains("parent"))
        assertEquals(listOf("a memo", "another"), api.listMemos().map { it.content })
    }

    @Test fun `a missing memo on an older server still says so`() = runBlocking {
        val api = MemosV1("http://old-missing.test", client(::oldServer), "token", "users/alex", versionHint = "0.31.0")
        val error = runCatching { api.listComments("memos/nope") }.exceptionOrNull()
        assertTrue(error is ApiException && error.status == 404)
    }

    @Test fun `a server that keeps the ended token is noticed`() = runBlocking {
        for (kept in listOf(true, false)) {
            val api = MemosV1("http://revoke-$kept.test", client { c ->
                when {
                    c.method == "DELETE" -> 200 to "{}"
                    c.path == "/api/v1/auth/me" && kept -> 200 to """{"user":{"name":"users/alex","username":"alex"}}"""
                    else -> 401 to """{"message":"unauthenticated"}"""
                }
            }, "token", "users/alex", versionHint = "0.28.0")
            val end = runCatching { api.revokeToken("users/alex/personalAccessTokens/t1") }
            assertEquals(kept, end.exceptionOrNull() is TokenKeptException)
            assertEquals(!kept, end.isSuccess)
        }
    }
}
