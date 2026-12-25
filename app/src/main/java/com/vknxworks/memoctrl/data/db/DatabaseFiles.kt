package com.vknxworks.memoctrl.data.db

import com.vknxworks.memoctrl.data.asideFor
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * The database's own files when SQLite says they are damaged. Android would delete them; here they are copied first
 * and only make room for a new database once that copy, or the files themselves under another name, are safe.
 * A database is three files: what was written last can still be in "-wal".
 */
class DatabaseFiles(private val db: File) {
    private val parts = listOf("", "-wal", "-shm")

    /** Names the copy of the damage that is there now, so the same damage isn't copied at every start. */
    private val note = File(db.path + ".damaged")

    private fun part(f: File, p: String) = File(f.path + p)

    /** There is something to keep. */
    private fun there() = db.exists() || part(db, "-wal").length() > 0

    /**
     * Whether the file begins as a database does. When it doesn't, it must not even be opened: SQLite then closes it again
     * by itself, and that moves what "-wal" holds into the damaged file and deletes "-wal", before anything could be copied.
     * With an empty file, or none, it deletes "-wal" at once; a new database never has one of those yet.
     */
    fun beginsWell(): Boolean {
        if (db.length() == 0L) return part(db, "-wal").length() == 0L
        val head = ByteArray(HEAD.size)
        var n = 0
        db.inputStream().use { i -> while (n < head.size) { val r = i.read(head, n, head.size - n); if (r < 0) break; n += r } }
        return n == head.size && head.contentEquals(HEAD)
    }

    /** The copy that was made of this damage, or null. */
    fun kept(): File? = runCatching { note.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
        ?.let { File(db.parentFile, it) }?.takeIf { f -> parts.any { part(f, it).exists() } }

    /** Copies the files as they are now. Null when that isn't possible, for example because the phone is full. */
    @Synchronized fun keep(): File? {
        kept()?.let { return it }
        if (!there()) return null
        val to = asideFor(db)
        return try {
            // The database itself last: a copy without its "-wal" is never taken for a whole one.
            for (p in parts.reversed()) {
                val from = part(db, p)
                if (from.exists()) copy(from, part(to, p))
            }
            write(note, to.name)
            to
        } catch (_: IOException) {
            for (p in parts) part(to, p).delete()
            null
        }
    }

    /** Makes room for a new database. The caller has closed the old one, and the user asked for it. */
    @Synchronized fun makeRoom() {
        if (keep() == null && there()) {
            // No copy, so the files themselves are kept. This needs no space.
            val to = asideFor(db)
            for (p in parts) {
                val from = part(db, p)
                if (from.exists() && !from.renameTo(part(to, p))) throw IOException("rename")
            }
        }
        for (p in parts + "-journal") part(db, p).let { if (it.exists() && !it.delete()) throw IOException("delete") }
        note.delete()
    }

    /** It can be read after all: the next damage is a new one. The copy stays. */
    @Synchronized fun readAgain() { note.delete() }

    /** A damaged database, or a copy of one, is still on the phone. */
    fun hasKept(): Boolean = note.exists() || db.parentFile?.listFiles { f -> f.name.startsWith(db.name + ".unreadable-") }.orEmpty().isNotEmpty()

    /** "Forgot PIN?" and signing out of the last account delete every memo on the phone, so these too. */
    @Synchronized fun deleteKept() {
        db.parentFile?.listFiles { f -> f.name.startsWith(db.name + ".unreadable-") }?.forEach { it.delete() }
        note.delete()
        if (hasKept()) throw java.io.IOException("a kept database can't be deleted")
    }

    private fun copy(from: File, to: File) = from.inputStream().use { i ->
        FileOutputStream(to).use { o ->
            i.copyTo(o)
            o.fd.sync()
        }
    }

    private fun write(f: File, text: String) = FileOutputStream(f).use { it.write(text.toByteArray()); it.fd.sync() }

    private companion object {
        val HEAD = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    }
}
