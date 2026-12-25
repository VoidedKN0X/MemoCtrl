package com.vknxworks.memoctrl.data.crypto

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * A file that exists nowhere else, kept twice: [file], and a second [copy] of its last good contents. For preferences
 * there is TwicePrefs. The same file in every Ctrl app: only the package name differs.
 *
 * - The copy holds the very same bytes, so what is sealed in [file] is sealed in the copy. Keep it private and out of
 *   Android's backups (noBackupFilesDir).
 * - It is only written once [file] was read back from the disk and was [good].
 * - A file that can't be read, or can't be understood, is not an empty one: [State.UNREADABLE], never "nothing saved".
 *   Nothing is ever written over it: a [write] sets it aside first, as `<name>.unreadable-<time>`.
 * - A [write] sets aside whatever [read] didn't give out, also when it can be read again by then: what is written
 *   doesn't have its contents.
 * - Somebody else's data never comes back: write another account's with `another`, and call [wipe] at sign-out and
 *   "Forgot PIN?". Both let go of the copy and of what was set aside before anything else. With `another` nothing is set
 *   aside: the file is replaced in one step.
 *
 * [good] has to say no, not throw, and must be sure: for JSON, that all of it was understood. Its "no" doesn't tell
 * damaged from "the secure storage is busy": ask for that elsewhere, before a [write].
 *
 * Read first. Who writes without ever having read replaces a good file (one that isn't good is still set aside).
 * Off the main thread.
 */
class LastGood(private val file: File, private val copy: File, private val good: (ByteArray) -> Boolean) {
    enum class State {
        /** Nothing was ever saved, or it was wiped. */
        MISSING,
        GOOD,

        /** From the copy: [file] is damaged or gone. The last change may be missing. */
        RESCUED,

        /** Something is saved, and neither can be read now. Tell the user, and clean nothing up because of it. */
        UNREADABLE,
    }

    class Found(val state: State, val bytes: ByteArray?)

    /** Everything that is there was given out, written here or set aside: the next [write] has nothing to save first. */
    private var settled = false

    /** [read] was called, and gave out [given]. */
    private var wasRead = false
    private var given: ByteArray? = null

    /** [refresh]: also brings the copy up to date, when the app ended between the two writes. */
    @Synchronized
    fun read(refresh: Boolean = true): Found {
        val first = bytes(file)
        wasRead = true
        settled = first != null && good(first)
        given = first.takeIf { settled }
        if (settled) {
            if (refresh && bytes(copy)?.contentEquals(first) != true) keep(first!!)
            return Found(State.GOOD, first)
        }
        given = bytes(copy)?.takeIf(good)
        if (given != null) return Found(State.RESCUED, given)
        // Set aside and then not written: that isn't nothing either.
        return Found(if (file.exists() || copy.exists() || asides().isNotEmpty()) State.UNREADABLE else State.MISSING, null)
    }

    /** False when it isn't saved: then what was there still is, in its place or set aside. */
    @Synchronized
    fun write(bytes: ByteArray, another: Boolean = false): Boolean {
        if (another) {
            copy.delete()
            asides().forEach { it.delete() }
            if (copy.exists() || asides().isNotEmpty()) return false
        } else if (!settled && !settle()) {
            return false
        }
        if (runCatching { put(file, bytes) }.isFailure) return false
        val back = bytes(file)
        // The disk gave back something else: the copy is still the last good one.
        if (back == null || !back.contentEquals(bytes) || !good(back)) return false
        settled = true
        keep(back)
        return true
    }

    /** Sets aside what nobody has seen: both when neither could be read, whatever they look like now. */
    private fun settle(): Boolean {
        val first = bytes(file)
        val second = bytes(copy)
        fun seen(b: ByteArray?) = b != null && if (wasRead) given?.contentEquals(b) == true else good(b)
        val same = first != null && second != null && first.contentEquals(second)
        if (copy.exists() && !seen(second) && !same && !setAside(copy)) return false
        if (file.exists() && !seen(first) && !setAside(file)) return false
        settled = true
        return true
    }

    /** Deletes the file, its copy and everything set aside. False when something is still there. */
    @Synchronized
    fun wipe(): Boolean {
        settled = false
        wasRead = false
        given = null
        copy.delete()
        asides().forEach { it.delete() }
        file.delete()
        return !copy.exists() && !file.exists() && asides().isEmpty()
    }

    /** What was set aside, newest first. */
    fun asides(): List<File> = file.parentFile?.listFiles().orEmpty().filter { it.name.startsWith(file.name + ASIDE) }.sortedByDescending { it.lastModified() }

    private fun keep(bytes: ByteArray) {
        // An older copy is still better than none, so a failure changes nothing.
        runCatching { put(copy, bytes) }
    }

    private fun setAside(f: File): Boolean {
        var time = System.currentTimeMillis()
        fun to() = File(file.parentFile, file.name + ASIDE + time)
        while (to().exists()) time++
        return f.renameTo(to())
    }

    /** Null when it isn't there or can't be read, also not a moment later. */
    private fun bytes(f: File): ByteArray? {
        if (!f.exists()) return null
        return runCatching { f.readBytes() }.getOrElse {
            Thread.sleep(50)
            runCatching { f.readBytes() }.getOrNull()
        }
    }

    private fun put(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        try {
            FileOutputStream(tmp).use {
                it.write(bytes)
                it.fd.sync()
            }
            if (!tmp.renameTo(target)) throw IOException("can't replace ${target.name}")
        } finally {
            tmp.delete()
        }
    }

    private companion object {
        const val ASIDE = ".unreadable-"
    }
}
