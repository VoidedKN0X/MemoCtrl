package com.vknxworks.memoctrl.data

import java.io.IOException
import kotlinx.coroutines.CancellationException

/** Does each of [parts], also when one before it failed, and only then throws an IOException. For deleting everything. */
suspend fun eachInTurn(vararg parts: suspend () -> Unit) {
    var failed: Exception? = null
    for (part in parts) try {
        part()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (failed == null) failed = e
    }
    failed?.let { throw IOException("not everything could be deleted", it) }
}
