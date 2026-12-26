package com.vknxworks.memoctrl.data.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile

/** The app's own storage couldn't take what came in: it's full, say. The connection was fine. */
class WriteFailedException(cause: Throwable) : IOException(cause)

/** There isn't enough space to replace a file safely. Nothing of it was touched. */
class NoRoomException : IOException()

/** The file picked in Android's file page, as far as [Saving] needs it. */
internal interface Picked {
    /** Its size, null when that isn't known. */
    fun size(): Long?
    /** True only when it's known to be empty. */
    fun isEmpty(): Boolean
    /** Opens it for writing. What was in it is gone from here on. */
    fun open(): OutputStream
    /** Deletes it; true when it's gone. */
    fun delete(): Boolean
    /** Deletes it only when it's empty; false when an empty one may still be there. */
    fun deleteIfEmpty(): Boolean
}

/**
 * Saves something that takes a while to make in a picked file. A new, empty file is written directly. One that already
 * holds something is only opened when everything is ready in the app's own storage; from then on it is written to the
 * end, also when the job is cancelled meanwhile.
 *
 * [room] is the free space of the app's storage.
 */
internal class Saving<T : Any>(private val target: Picked, private val room: () -> Long, private val waiting: () -> Waiting) {
    /** Set once the file is whole, also when [run] is cancelled right after that. */
    var result: T? = null
        private set
    /** The picked file held something and is still as it was. */
    var untouched = false
        private set
    /** Something unfinished may still be there. */
    var leftover = false
        private set

    /**
     * [make] writes to what it gets by calling its argument with the size, or -1 when that isn't known; it closes that
     * itself. [check] can still refuse what was made, before a file that holds something is replaced.
     */
    suspend fun run(check: (T) -> Unit = {}, make: suspend ((Long) -> OutputStream) -> T): T {
        val io = Dispatchers.IO
        var begun = false
        var replaces = false
        try {
            replaces = withContext(io) { !target.isEmpty() }
            if (!replaces) return make { target.open().also { begun = true } }.also { result = it }
            val old = withContext(io) { target.size() } ?: 0L
            withContext(io) { ownStorage(waiting) }.use { ready ->
                val made = ownStorage {
                    make { length ->
                        // Needed twice: here, and for the file itself, less what the old one gives back.
                        if (length >= 0 && 2 * length - old > room()) throw NoRoomException()
                        ready.sink
                    }
                }
                check(made)
                currentCoroutineContext().ensureActive()
                withContext(NonCancellable + io) {
                    if (ready.length - old > room()) throw NoRoomException()
                    val out = target.open()
                    begun = true
                    out.use(ready::copyTo)
                    result = made
                }
                return made
            }
        } finally {
            if (result == null) withContext(NonCancellable + io) {
                untouched = replaces && !begun
                leftover = !(if (begun) runCatching { target.delete() }.getOrDefault(false) else target.deleteIfEmpty())
            }
        }
    }

    private inline fun <R> ownStorage(block: () -> R): R = try {
        block()
    } catch (e: WriteFailedException) {
        throw NoRoomException()
    }
}

/**
 * Where something waits until it's whole. The file has no name any more once it's open, so nothing of it stays, also
 * when Android ends the app.
 */
internal class Waiting(dir: File) : AutoCloseable {
    private val file = own { File.createTempFile("waiting", null, dir.apply { mkdirs() }).let { f -> RandomAccessFile(f, "rw").also { f.delete() } } }

    val length: Long get() = file.length()

    /** Closing it changes nothing; the file is there until [close]. */
    val sink: OutputStream = object : OutputStream() {
        override fun write(b: Int) = own { file.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) = own { file.write(b, off, len) }
    }

    fun copyTo(out: OutputStream) {
        file.seek(0)
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = file.read(buffer)
            if (n < 0) return
            out.write(buffer, 0, n)
        }
    }

    override fun close() = file.close()

    private inline fun <R> own(block: () -> R): R = try {
        block()
    } catch (e: IOException) {
        throw WriteFailedException(e)
    }
}
