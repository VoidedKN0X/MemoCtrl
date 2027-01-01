package com.vknxworks.memoctrl.data

import com.vknxworks.memoctrl.data.settings.Draft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftTest {
    @Test
    fun twoDraftsBecomeOne() {
        fun d(text: String, vararg files: String) = Draft(content = text, files = files.toList())
        assertEquals(d("a\n\nb", "1", "2"), d("a", "1").and(d("b", "2")))
        assertEquals(d("b", "1"), d("", "1").and(d("b")))
        assertEquals(d("b", "2"), d("").and(d("b", "2")))
        assertEquals(d("a"), d("a").and(d(" ")))
        assertTrue(d("").isEmpty && !d("", "1").isEmpty)
    }
}
