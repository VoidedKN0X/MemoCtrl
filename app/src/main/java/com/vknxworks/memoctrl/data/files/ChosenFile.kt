package com.vknxworks.memoctrl.data.files

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.IOException
import java.io.OutputStream

/**
 * The file chosen in Android's file page for something that wasn't written in the end. That page makes a new, empty file,
 * but an existing one can be picked there too: then it's still whole, and deleting it would lose it.
 */
internal object ChosenFile {
    /** Writes the file at [uri] with [write]. When that fails halfway the unfinished file is deleted. Off the main thread. */
    fun write(resolver: ContentResolver, uri: Uri, write: (OutputStream) -> Unit) = write(
        open = { resolver.openOutputStream(uri, "wt") },
        delete = { DocumentsContract.deleteDocument(resolver, uri) },
        untouched = { deleteIfEmpty(resolver, uri) },
        write = write,
    )

    internal fun write(open: () -> OutputStream?, delete: () -> Unit, untouched: () -> Unit, write: (OutputStream) -> Unit) {
        val out = try {
            open() ?: throw IOException("no stream")
        } catch (e: Exception) {
            untouched()
            throw e
        }
        try {
            out.use(write)
        } catch (e: Exception) {
            runCatching { delete() }
            throw e
        }
    }

    /** Only a file that is known to be empty, by its [size] and by what it gives ([firstByte], -1 at the end), may go. */
    fun mayDelete(size: Long?, firstByte: Int?): Boolean = size == 0L && firstByte == -1

    /**
     * Deletes the file at [uri] when it's empty. Call it only when nothing was written, off the main thread. False when a
     * new, empty file may still be there.
     */
    fun deleteIfEmpty(resolver: ContentResolver, uri: Uri): Boolean =
        runCatching {
            val size = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
            val first = resolver.openInputStream(uri)?.use { it.read() }
            if (mayDelete(size, first)) DocumentsContract.deleteDocument(resolver, uri) else (size ?: 0L) > 0L
        }.getOrDefault(false)
}

/** The file at [uri], for [Saving]. */
internal class PickedUri(private val resolver: ContentResolver, private val uri: Uri) : Picked {
    override fun size(): Long? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
    }.getOrNull()

    override fun isEmpty(): Boolean = runCatching { ChosenFile.mayDelete(size(), resolver.openInputStream(uri)?.use { it.read() }) }.getOrDefault(false)
    override fun open(): OutputStream = resolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")
    override fun delete(): Boolean = DocumentsContract.deleteDocument(resolver, uri)
    override fun deleteIfEmpty(): Boolean = ChosenFile.deleteIfEmpty(resolver, uri)
}
