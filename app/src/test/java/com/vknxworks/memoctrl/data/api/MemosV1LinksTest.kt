package com.vknxworks.memoctrl.data.api

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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

/** Memos only takes the whole list of links: what is written is what the server has now, with one change. */
class MemosV1LinksTest {
    private val sent = ArrayList<String>()

    private fun link(memo: String, related: String, type: String = "REFERENCE") =
        """{"memo":{"name":"memos/$memo","snippet":""},"relatedMemo":{"name":"memos/$related","snippet":""},"type":"$type"}"""

    private fun answer(vararg links: String, next: String = "") = """{"relations":[${links.joinToString()}],"nextPageToken":"$next"}"""

    /** A server whose list of links is [list], which gets the page token asked for. */
    private fun api(name: String, status: Int = 200, list: (String) -> String): MemosV1 = MemosV1(
        "http://$name.test",
        OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                val r = chain.request()
                val patch = r.method == "PATCH"
                if (patch) synchronized(sent) { sent += Buffer().also { r.body!!.writeTo(it) }.readUtf8() }
                val json = if (patch) "{}" else list(r.url.queryParameter("pageToken").orEmpty())
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(if (patch) 200 else status).message("made up")
                    .body(json.toResponseBody("application/json".toMediaType())).build()
            },
        ).build(),
        "token", "users/alex", versionHint = "0.31.0",
    )

    private fun written(body: String) = Regex(""""relatedMemo":\{"name":"memos/(\w+)"""").findAll(body).map { it.groupValues[1] }.toList()

    private fun refused(api: MemosV1) = runBlocking {
        for (on in listOf(true, false)) assertTrue(runCatching { api.changeReference("memos/abc", "memos/a", on) }.exceptionOrNull() is ApiException)
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun `a link made elsewhere stays`() = runBlocking {
        val api = api("links") { answer(link("abc", "a"), link("abc", "b"), link("other", "abc"), link("c1", "abc", "COMMENT")) }
        api.changeReference("memos/abc", "memos/c", on = true)
        api.changeReference("memos/abc", "memos/a", on = false)
        assertEquals(listOf(listOf("a", "b", "c"), listOf("b")), sent.map(::written))
    }

    @Test fun `the first link and the last one`() = runBlocking {
        api("first") { answer() }.changeReference("memos/abc", "memos/a", on = true)
        api("last") { answer(link("abc", "a")) }.changeReference("memos/abc", "memos/a", on = false)
        assertEquals(listOf(listOf("a"), emptyList()), sent.map(::written))
        assertTrue(sent.last(), sent.last().contains(""""relations":[]"""))
    }

    @Test fun `nothing is sent when nothing changes`() = runBlocking {
        val api = api("same") { answer(link("abc", "a")) }
        api.changeReference("memos/abc", "memos/a", on = true)
        api.changeReference("memos/abc", "memos/b", on = false)
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun `every page is read first`() = runBlocking {
        api("pages") { if (it == "") answer(link("abc", "a"), next = "2") else answer(link("abc", "b")) }.changeReference("memos/abc", "memos/c", on = true)
        assertEquals(listOf("a", "b", "c"), written(sent.single()))
    }

    @Test fun `a list that goes on after the last page read is not written back`() =
        refused(api("long") { answer(*Array(200) { i -> link("abc", "m$i") }, next = "more") })

    @Test fun `an answer without the list is not written back`() {
        refused(api("none") { """{"nextPageToken":""}""" })
        refused(api("null") { """{"relations":null}""" })
        refused(api("empty") { "" })
        refused(api("second-page") { if (it == "") answer(link("abc", "a"), next = "2") else "{}" })
    }

    @Test fun `a link that can't be read is not dropped`() {
        refused(api("nameless") { answer(link("abc", "a"), """{"memo":{"name":"memos/abc"},"type":"REFERENCE"}""") })
        refused(api("new-kind") { answer(link("abc", "a"), link("abc", "b", "QUOTE")) })
    }

    @Test fun `a refused read writes nothing`() {
        refused(api("forbidden", 403) { """{"message":"no"}""" })
        refused(api("broken", 500) { """{"message":"no"}""" })
    }

    @Test fun `two changes at once are both kept`() = runBlocking {
        val api = api("two") { synchronized(sent) { answer(*(sent.lastOrNull()?.let(::written) ?: listOf("a")).map { link("abc", it) }.toTypedArray()) } }
        listOf("b", "c", "d").map { async(kotlinx.coroutines.Dispatchers.Default) { api.changeReference("memos/abc", "memos/$it", on = true) } }.awaitAll()
        assertEquals(setOf("a", "b", "c", "d"), written(sent.last()).toSet())
    }
}
