package com.vknxworks.memoctrl.data

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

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

/** Tries [block] up to [times] times, with [pauseMs] in between; the last failure is thrown. */
suspend fun <T> severalTimes(times: Int, pauseMs: Long, block: suspend () -> T): T {
    repeat(times - 1) {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            delay(pauseMs)
        }
    }
    return block()
}
