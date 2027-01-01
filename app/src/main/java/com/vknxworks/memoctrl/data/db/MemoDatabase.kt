package com.vknxworks.memoctrl.data.db

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteOpenHelper
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.data.severalTimes
import com.vknxworks.memoctrl.data.api.ApiJson
import com.vknxworks.memoctrl.str
import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.sync.OnServer
import com.vknxworks.memoctrl.data.sync.PendingCreate
import com.vknxworks.memoctrl.data.model.MemoLocation
import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.ResourceEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

private const val NAME = "memoctrl.db"

/** [id]: the server's for an attachment, or the one it was [sent] with when no answer came: the server may have it. */
class PendingDelete(val id: String, val sent: Boolean)

/** Every table, what points to another one first. */
private val ALL = listOf("pending_uploads", "pending_creates", "pending_deletes", "on_server", "resources", "memos")

/** The memos on this phone can't be read now; the first screen says so. */
class MemosUnreadableException : java.io.IOException(str(R.string.memos_unreadable_title))

/**
 * The memos and attachments kept on the phone, for every signed-in account. Plain SQLite, so the app
 * works offline and nothing needs a code generator. Every write bumps [changes], which screens watch.
 */
class MemoDatabase private constructor(context: Context, private val onDamage: Damage) : SQLiteOpenHelper(context, NAME, null, 1, onDamage) {
    constructor(context: Context) : this(context, Damage(DatabaseFiles(context.getDatabasePath(NAME))))

    /** Why the memos can't be read. With [damaged] it's the file; otherwise only a read that failed. */
    data class Problem(val damaged: Boolean)

    /** Called by SQLite in place of Android's own handler, which deletes a damaged database. This one never does. */
    private class Damage(val files: DatabaseFiles) : DatabaseErrorHandler {
        val problem = MutableStateFlow<Problem?>(null)

        override fun onCorruption(db: SQLiteDatabase) {
            // Damage found while it is open: copied before it closes, as closing can still move "-wal" into the damaged file.
            files.keep()
            problem.value = Problem(damaged = true)
            runCatching { db.close() }
        }
    }

    /** Set while the memos can't be read. Nothing is read, written or synced meanwhile. */
    val problem: StateFlow<Problem?> = onDamage.problem.asStateFlow()

    /** Goes up when a new database takes the place of a damaged one: the pages start over. */
    private val _generation = MutableStateFlow(0)
    val generation: StateFlow<Int> = _generation.asStateFlow()

    /**
     * Whether the database opens and its tables are known. [expected] tells that there are accounts, so that a file
     * without anything in it is one that lost its contents.
     */
    suspend fun check(expected: Boolean): Boolean = withContext(Dispatchers.IO) {
        val file = java.io.File(dbPath)
        if (expected && file.exists() && file.length() == 0L) {
            onDamage.files.keep()
            onDamage.problem.value = Problem(damaged = true)
            return@withContext false
        }
        try {
            opened().rawQuery("SELECT count(*) FROM memos", null).use { it.moveToFirst() }
            if (onDamage.problem.value != null) {
                onDamage.files.readAgain()
                onDamage.problem.value = null
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is SQLiteDatabaseCorruptException) onDamage.files.keep()
            onDamage.problem.value = Problem(damaged = e is SQLiteDatabaseCorruptException || onDamage.problem.value?.damaged == true)
            false
        }
    }

    /** The user's own choice: the damaged database is kept under another name and an empty one takes its place. */
    suspend fun startNew() = withContext(Dispatchers.IO) {
        if (onDamage.problem.value?.damaged != true) return@withContext
        close()
        onDamage.files.makeRoom()
    }

    /** Everything on the phone is being deleted, so a damaged database and its copies are too. */
    suspend fun deleteDamaged() = withContext(Dispatchers.IO) {
        if (onDamage.problem.value?.damaged == true) {
            close()
            onDamage.files.makeRoom()
            onDamage.problem.value = null
        }
        onDamage.files.deleteKept()
    }

    /** Memos that MemoCtrl can't read are still kept: whoever deletes everything is told that they go too. */
    fun hasKept(): Boolean = onDamage.problem.value != null || onDamage.files.hasKept()

    fun nextGeneration() = _generation.update { it + 1 }

    /** For what a page shows: while the memos can't be read there is nothing to answer, so the page waits. */
    suspend fun <T> orWait(read: suspend () -> T): T = try {
        read()
    } catch (_: MemosUnreadableException) {
        awaitCancellation()
    }

    @Volatile private var beganWell = false

    /** The open database. A file that doesn't begin as one is left closed, as it is. */
    private fun opened(): SQLiteDatabase {
        if (!beganWell) {
            if (!onDamage.files.beginsWell()) throw SQLiteDatabaseCorruptException("not a database")
            beganWell = true
        }
        return writableDatabase
    }

    /** Runs [block], and never while the memos can't be read. */
    private fun <T> guarded(block: () -> T): T {
        if (onDamage.problem.value != null) throw MemosUnreadableException()
        try {
            return block()
        } catch (e: Exception) {
            if (e is SQLiteDatabaseCorruptException) {
                onDamage.files.keep()
                onDamage.problem.value = Problem(damaged = true)
            }
            // Another thread found the damage and closed the database under this one.
            if (onDamage.problem.value != null) throw MemosUnreadableException()
            throw e
        }
    }

    private val dbPath: String = context.getDatabasePath(NAME).path

    private val _changes = MutableStateFlow(0L)

    /** Goes up after every write, so lists that show memos reload. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    init {
        // Write-ahead logging: saving a memo no longer makes the lists that are being read wait, and each
        // save is cheaper. Same database file and tables; SQLite keeps its journal in a "-wal" file beside it.
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE memos (
                identifier TEXT NOT NULL PRIMARY KEY,
                remote_id TEXT,
                account_key TEXT NOT NULL,
                content TEXT NOT NULL,
                date INTEGER NOT NULL,
                visibility TEXT NOT NULL,
                pinned INTEGER NOT NULL,
                archived INTEGER NOT NULL,
                needs_sync INTEGER NOT NULL,
                is_deleted INTEGER NOT NULL,
                last_modified INTEGER NOT NULL,
                last_synced_at INTEGER,
                location TEXT
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX memos_account ON memos(account_key)")
        db.execSQL("CREATE INDEX memos_remote ON memos(account_key, remote_id)")
        db.execSQL(
            """
            CREATE TABLE resources (
                identifier TEXT NOT NULL PRIMARY KEY,
                remote_id TEXT,
                account_key TEXT NOT NULL,
                date INTEGER NOT NULL,
                filename TEXT NOT NULL,
                uri TEXT NOT NULL,
                local_uri TEXT,
                mime_type TEXT,
                memo_id TEXT REFERENCES memos(identifier) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX resources_memo ON resources(memo_id)")
        db.execSQL("CREATE INDEX resources_account ON resources(account_key)")
        db.execSQL("CREATE INDEX resources_remote ON resources(account_key, remote_id)")
    }

    /** Made here and not by a new database version, so an older version of the app still opens the database. */
    override fun onOpen(db: SQLiteDatabase) {
        if (db.isReadOnly) return
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pending_creates (
                memo_id TEXT NOT NULL PRIMARY KEY REFERENCES memos(identifier) ON DELETE CASCADE,
                id TEXT NOT NULL,
                content TEXT NOT NULL,
                visibility TEXT NOT NULL,
                attachments TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS on_server (
                memo_id TEXT NOT NULL PRIMARY KEY REFERENCES memos(identifier) ON DELETE CASCADE,
                texts TEXT NOT NULL,
                removed TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pending_uploads (
                resource_id TEXT NOT NULL PRIMARY KEY REFERENCES resources(identifier) ON DELETE CASCADE,
                id TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pending_deletes (
                id TEXT NOT NULL PRIMARY KEY,
                account_key TEXT NOT NULL,
                sent INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    // ---------- New memos and attachments sent without an answer ----------

    /** The id an attachment was sent with before, or null when it never was. */
    suspend fun getPendingUpload(resourceId: String): String? = io {
        query("pending_uploads", arrayOf("id"), "resource_id = ?", arrayOf(resourceId), null, null, null).use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    suspend fun putPendingUpload(resourceId: String, id: String) {
        io {
            insertWithOnConflict(
                "pending_uploads", null, ContentValues().apply { put("resource_id", resourceId); put("id", id) }, SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
    }

    suspend fun clearPendingUpload(resourceId: String) {
        io { delete("pending_uploads", "resource_id = ?", arrayOf(resourceId)) }
    }

    /** Attachments that were taken out here and that the server still has to delete. */
    suspend fun getPendingDeletes(accountKey: String): List<PendingDelete> = io {
        query("pending_deletes", arrayOf("id", "sent"), "account_key = ?", arrayOf(accountKey), null, null, null).use { c ->
            buildList { while (c.moveToNext()) add(PendingDelete(c.getString(0), c.getInt(1) == 1)) }
        }
    }

    suspend fun forgetDelete(id: String) {
        io { delete("pending_deletes", "id = ?", arrayOf(id)) }
    }

    suspend fun getPendingCreates(accountKey: String): List<PendingCreate> = io {
        rawQuery("SELECT p.* FROM pending_creates p JOIN memos m ON m.identifier = p.memo_id WHERE m.account_key = ?", arrayOf(accountKey)).use { c ->
            buildList {
                while (c.moveToNext()) {
                    fun col(name: String) = c.getColumnIndexOrThrow(name)
                    add(
                        PendingCreate(
                            memoId = c.getString(col("memo_id")),
                            id = c.getString(col("id")),
                            content = c.getString(col("content")),
                            visibility = MemoVisibility.entries.firstOrNull { it.name == c.getString(col("visibility")) } ?: MemoVisibility.PRIVATE,
                            attachments = c.getString(col("attachments")).split('\n').filterTo(HashSet()) { it.isNotEmpty() },
                        ),
                    )
                }
            }
        }
    }

    suspend fun putPendingCreate(p: PendingCreate) {
        io {
            insertWithOnConflict(
                "pending_creates", null,
                ContentValues().apply {
                    put("memo_id", p.memoId)
                    put("id", p.id)
                    put("content", p.content)
                    put("visibility", p.visibility.name)
                    put("attachments", p.attachments.joinToString("\n"))
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
    }

    suspend fun clearPendingCreate(memoId: String) {
        io { delete("pending_creates", "memo_id = ?", arrayOf(memoId)) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun changed() = _changes.update { it + 1 }

    private suspend fun <T> io(block: SQLiteDatabase.() -> T): T = withContext(Dispatchers.IO) { guarded { opened().block() } }

    // ---------- Several reads and writes in one go ----------

    /** Set when a [batch] wrote something without telling the lists yet; [announceHeldBack] tells them. */
    private val heldBack = AtomicBoolean(false)

    /**
     * The reads and writes a sync does for a group of memos, without a thread switch for each one. Only
     * usable inside [batch]: everything runs on the one thread that holds the transaction (SQLite
     * transactions belong to a thread), so nothing here suspends.
     */
    inner class Batch internal constructor(private val sql: SQLiteDatabase) {
        internal var wrote = false

        /** Attachments that are gone in this batch (or have another file now); their files can go after it. */
        val gone = ArrayList<ResourceEntity>()

        fun getMemoById(identifier: String, accountKey: String): MemoEntity? =
            sql.queryMemos("identifier = ? AND account_key = ?", arrayOf(identifier, accountKey)).firstOrNull()

        fun getMemoByRemoteId(remoteId: String, accountKey: String): MemoEntity? =
            sql.queryMemos("remote_id = ? AND account_key = ?", arrayOf(remoteId, accountKey)).firstOrNull()

        fun getMemoResources(memoId: String, accountKey: String): List<ResourceEntity> =
            sql.queryResources("memo_id = ? AND account_key = ?", arrayOf(memoId, accountKey), "date ASC")

        /** What the server can have of this memo, null when that isn't known. */
        fun getOnServer(memoId: String): OnServer? =
            sql.query("on_server", arrayOf("texts", "removed"), "memo_id = ?", arrayOf(memoId), null, null, null).use { c ->
                if (!c.moveToFirst()) return@use null
                fun list(i: Int) = c.getString(i).split('\n').filter { it.isNotEmpty() }
                OnServer(list(0), list(1).toSet())
            }

        fun putOnServer(memoId: String, there: OnServer) {
            val row = ContentValues().apply {
                put("memo_id", memoId)
                put("texts", there.texts.joinToString("\n"))
                put("removed", there.removed.joinToString("\n"))
            }
            sql.insertWithOnConflict("on_server", null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }

        /** Same as [MemoDatabase.insertMemo]. */
        fun insertMemo(memo: MemoEntity) {
            sql.upsertMemo(memo)
            wrote = true
        }

        /** Same as [MemoDatabase.insertMemoIfUnchanged]. */
        fun insertMemoIfUnchanged(memo: MemoEntity, expectedLastModified: Instant): Boolean {
            val written = sql.updateMemoIfUnchanged(memo, expectedLastModified)
            if (written) wrote = true
            return written
        }

        /** An attachment has this file. More than one can: a memo's copy after a conflict has the same files. */
        fun isFileUsed(address: String): Boolean =
            sql.queryResources("local_uri = ? OR uri = ?", arrayOf(address, address)).isNotEmpty()

        fun getResourceById(identifier: String, accountKey: String): ResourceEntity? =
            sql.queryResources("identifier = ? AND account_key = ?", arrayOf(identifier, accountKey)).firstOrNull()

        /** The id an attachment was sent with, when no answer came yet: the server may have it. */
        fun sentAs(resource: ResourceEntity): String? = if (resource.remoteId != null) null
            else sql.query("pending_uploads", arrayOf("id"), "resource_id = ?", arrayOf(resource.identifier), null, null, null).use { c -> if (c.moveToFirst()) c.getString(0) else null }

        fun putPendingDelete(delete: PendingDelete, accountKey: String) {
            val row = ContentValues().apply { put("id", delete.id); put("account_key", accountKey); put("sent", if (delete.sent) 1 else 0) }
            sql.insertWithOnConflict("pending_deletes", null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }

        /** An attachment on the phone is this one of the server's. */
        fun isRemoteUsed(remoteId: String, accountKey: String): Boolean =
            sql.queryResources("remote_id = ? AND account_key = ?", arrayOf(remoteId, accountKey)).isNotEmpty()

        /**
         * Deletes [memo], when nothing about it changed since it was read and nothing of it still has to be sent.
         * False when it stays.
         */
        fun deleteMemoIfUnchanged(memo: MemoEntity): Boolean {
            val now = getMemoById(memo.identifier, memo.accountKey) ?: return true
            if (now.lastModified != memo.lastModified || now.remoteId != memo.remoteId || now.isDeleted != memo.isDeleted) return false
            val resources = getMemoResources(memo.identifier, memo.accountKey)
            if (!now.isDeleted && (now.needsSync || resources.any { it.remoteId == null })) return false
            deleteMemo(memo.identifier, memo.accountKey)
            return true
        }

        fun deleteMemo(identifier: String, accountKey: String) {
            gone += getMemoResources(identifier, accountKey)
            sql.delete("memos", "identifier = ? AND account_key = ?", arrayOf(identifier, accountKey))
            wrote = true
        }

        /** Same as [MemoDatabase.insertResource]. */
        fun insertResource(resource: ResourceEntity) {
            sql.upsertResource(resource)
            wrote = true
        }

        fun deleteResource(resource: ResourceEntity) {
            sql.delete("resources", "identifier = ?", arrayOf(resource.identifier))
            gone += resource
            wrote = true
        }
    }

    /**
     * Runs [block] on one background thread inside one transaction, so a group of rows is committed to
     * storage together instead of one commit per row. Whatever [block] wrote before it returned or threw
     * is committed either way, exactly as when every write was its own commit; an error is passed on
     * after that. Other writers (an edit being saved) wait until the block is done, so keep it short and
     * never wait for the network in it.
     *
     * With [announce] false the lists that show memos aren't told yet; call [announceHeldBack] when the
     * group of batches is done (also when it failed).
     */
    suspend fun <T> batch(announce: Boolean = true, block: Batch.() -> T): T {
        var wrote = false
        try {
            return withContext(Dispatchers.IO) {
                guarded {
                    val sql = opened()
                    val batch = Batch(sql)
                    sql.beginTransaction()
                    try {
                        batch.block()
                    } finally {
                        wrote = batch.wrote
                        try {
                            sql.setTransactionSuccessful()
                        } finally {
                            sql.endTransaction()
                        }
                    }
                }
            }
        } finally {
            if (wrote) {
                if (announce) changed() else heldBack.set(true)
            }
        }
    }

    /** Tells the lists about what batches with `announce = false` wrote. Does nothing when they wrote nothing. */
    fun announceHeldBack() {
        if (heldBack.getAndSet(false)) changed()
    }

    // ---------- Memos ----------

    /** Where each column of the memos table sits in a query's result, looked up once per query instead of per row. */
    private class MemoColumns(c: Cursor) {
        val identifier = c.getColumnIndexOrThrow("identifier")
        val remoteId = c.getColumnIndexOrThrow("remote_id")
        val accountKey = c.getColumnIndexOrThrow("account_key")
        val content = c.getColumnIndexOrThrow("content")
        val date = c.getColumnIndexOrThrow("date")
        val visibility = c.getColumnIndexOrThrow("visibility")
        val pinned = c.getColumnIndexOrThrow("pinned")
        val archived = c.getColumnIndexOrThrow("archived")
        val needsSync = c.getColumnIndexOrThrow("needs_sync")
        val isDeleted = c.getColumnIndexOrThrow("is_deleted")
        val lastModified = c.getColumnIndexOrThrow("last_modified")
        val lastSyncedAt = c.getColumnIndexOrThrow("last_synced_at")
        val location = c.getColumnIndexOrThrow("location")
    }

    private fun Cursor.toMemo(col: MemoColumns): MemoEntity = MemoEntity(
        identifier = getString(col.identifier),
        remoteId = if (isNull(col.remoteId)) null else getString(col.remoteId),
        accountKey = getString(col.accountKey),
        content = getString(col.content),
        date = Instant.ofEpochMilli(getLong(col.date)),
        visibility = runCatching { MemoVisibility.valueOf(getString(col.visibility)) }.getOrDefault(MemoVisibility.PRIVATE),
        pinned = getInt(col.pinned) != 0,
        archived = getInt(col.archived) != 0,
        needsSync = getInt(col.needsSync) != 0,
        isDeleted = getInt(col.isDeleted) != 0,
        lastModified = Instant.ofEpochMilli(getLong(col.lastModified)),
        lastSyncedAt = if (isNull(col.lastSyncedAt)) null else Instant.ofEpochMilli(getLong(col.lastSyncedAt)),
        location = (if (isNull(col.location)) null else getString(col.location))
            ?.let { runCatching { ApiJson.decodeFromString(MemoLocation.serializer(), it) }.getOrNull() },
    )

    private fun MemoEntity.values() = ContentValues().apply {
        put("identifier", identifier)
        put("remote_id", remoteId)
        put("account_key", accountKey)
        put("content", content)
        put("date", date.toEpochMilli())
        put("visibility", visibility.name)
        put("pinned", if (pinned) 1 else 0)
        put("archived", if (archived) 1 else 0)
        put("needs_sync", if (needsSync) 1 else 0)
        put("is_deleted", if (isDeleted) 1 else 0)
        put("last_modified", lastModified.toEpochMilli())
        put("last_synced_at", lastSyncedAt?.toEpochMilli())
        put("location", location?.let { ApiJson.encodeToString(MemoLocation.serializer(), it) })
    }

    private fun SQLiteDatabase.queryMemos(where: String, args: Array<String>, order: String? = null): List<MemoEntity> =
        query("memos", null, where, args, null, null, order).use { c ->
            val col = MemoColumns(c)
            buildList { while (c.moveToNext()) add(c.toMemo(col)) }
        }

    /** The timeline: not archived, not deleted, pinned first, newest first. */
    suspend fun getAllMemos(accountKey: String): List<MemoEntity> = io {
        queryMemos("account_key = ? AND archived = 0 AND is_deleted = 0", arrayOf(accountKey), "pinned DESC, date DESC")
    }

    suspend fun getArchivedMemos(accountKey: String): List<MemoEntity> = io {
        queryMemos("account_key = ? AND archived = 1 AND is_deleted = 0", arrayOf(accountKey), "date DESC")
    }

    suspend fun getAllMemosForSync(accountKey: String): List<MemoEntity> = io {
        queryMemos("account_key = ?", arrayOf(accountKey))
    }

    suspend fun countUnsyncedMemos(accountKey: String): Int = io {
        rawQuery("SELECT COUNT(*) FROM memos WHERE account_key = ? AND needs_sync = 1", arrayOf(accountKey)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    suspend fun getMemoById(identifier: String, accountKey: String): MemoEntity? = io {
        queryMemos("identifier = ? AND account_key = ?", arrayOf(identifier, accountKey)).firstOrNull()
    }

    suspend fun getMemoByRemoteId(remoteId: String, accountKey: String): MemoEntity? = io {
        queryMemos("remote_id = ? AND account_key = ?", arrayOf(remoteId, accountKey)).firstOrNull()
    }

    /** Inserts or replaces the row, keeping its attachments (a replace would cascade-delete them). */
    suspend fun insertMemo(memo: MemoEntity) {
        io { upsertMemo(memo) }
        changed()
    }

    private fun SQLiteDatabase.upsertMemo(memo: MemoEntity) {
        val v = memo.values()
        val updated = update("memos", v, "identifier = ?", arrayOf(memo.identifier))
        if (updated == 0) insertOrThrow("memos", null, v)
    }

    /**
     * Writes [memo] only if its stored row still has [expectedLastModified], i.e. nothing wrote the
     * row since the caller read it. Returns false (and writes nothing) otherwise or if the row is gone.
     */
    suspend fun insertMemoIfUnchanged(memo: MemoEntity, expectedLastModified: Instant): Boolean {
        val written = io { updateMemoIfUnchanged(memo, expectedLastModified) }
        if (written) changed()
        return written
    }

    private fun SQLiteDatabase.updateMemoIfUnchanged(memo: MemoEntity, expectedLastModified: Instant): Boolean =
        update(
            "memos",
            memo.values(),
            "identifier = ? AND account_key = ? AND last_modified = ?",
            arrayOf(memo.identifier, memo.accountKey, expectedLastModified.toEpochMilli().toString()),
        ) > 0

    suspend fun deleteMemo(identifier: String) {
        io { delete("memos", "identifier = ?", arrayOf(identifier)) }
        changed()
    }

    /**
     * Gives every memo and attachment of [fromKey] to [toKey] as new, not yet uploaded ones (no server
     * id, waiting to sync). [moveFile] copies an attachment's file and returns the copy's address.
     * Memos already deleted are dropped. Returns how many memos moved.
     */
    suspend fun moveAccount(fromKey: String, toKey: String, moveFile: (String) -> String): Int {
        val memos = io { queryMemos("account_key = ?", arrayOf(fromKey)) }
        val resources = io { queryResources("account_key = ?", arrayOf(fromKey)) }
        // Files first (copied, the originals stay until the rows are saved): a file that can't be copied
        // keeps its old address, which still works.
        val deletedIds = memos.filter { it.isDeleted }.mapTo(HashSet()) { it.identifier }
        val moved = withContext(Dispatchers.IO) {
            // Attachments of deleted memos go with their memo (the row cascades); don't copy their files.
            resources.filter { it.memoId == null || it.memoId !in deletedIds }.map { r ->
                val local = r.localUri?.let(moveFile)
                val uri = if (r.uri == r.localUri && local != null) local else moveFile(r.uri)
                r.copy(accountKey = toKey, remoteId = null, uri = uri, localUri = local)
            }
        }
        var count = 0
        io {
            beginTransaction()
            try {
                for (m in memos) {
                    // What was sent before went to another account.
                    delete("pending_creates", "memo_id = ?", arrayOf(m.identifier))
                    delete("on_server", "memo_id = ?", arrayOf(m.identifier))
                    if (m.isDeleted) {
                        delete("memos", "identifier = ?", arrayOf(m.identifier))
                        continue
                    }
                    update(
                        "memos",
                        m.copy(accountKey = toKey, remoteId = null, needsSync = true, lastSyncedAt = null).values(),
                        "identifier = ?",
                        arrayOf(m.identifier),
                    )
                    count++
                }
                for (r in moved) delete("pending_uploads", "resource_id = ?", arrayOf(r.identifier))
                for (r in moved) update("resources", r.values(), "identifier = ?", arrayOf(r.identifier))
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
        changed()
        return count
    }

    /**
     * SQLite only marks deleted rows as free: their text stays in the file and in "-wal". This writes the file anew with
     * what is left, and empties "-wal". A list that is just being read can be in the way for a moment, so it is tried
     * for about two seconds. Throws when it didn't work.
     */
    private suspend fun leaveNoText() = severalTimes(5, 400) {
        io {
            execSQL("VACUUM")
            rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use {
                if (!it.moveToFirst() || it.getInt(0) != 0) throw java.io.IOException("the deleted memos are still in the file")
            }
        }
    }

    /** Takes the text of memos deleted earlier out of the file. False, and nothing done, when there is still a memo or attachment. */
    suspend fun cleanWhenEmpty(): Boolean {
        val empty = io {
            listOf("memos", "resources", "pending_creates", "pending_uploads").all { table ->
                rawQuery("SELECT count(*) FROM $table", null).use { it.moveToFirst() && it.getInt(0) == 0 }
            }
        }
        if (empty) leaveNoText()
        return empty
    }

    /** Every memo and attachment of every account, also of accounts nobody knows any more. Throws when one stays. */
    suspend fun deleteEverything() {
        io {
            beginTransaction()
            try {
                for (table in ALL) delete(table, null, null)
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
            for (table in ALL) rawQuery("SELECT count(*) FROM $table", null).use {
                if (!it.moveToFirst() || it.getInt(0) != 0) throw java.io.IOException("$table isn't empty")
            }
        }
        leaveNoText()
        changed()
    }

    suspend fun deleteAccount(accountKey: String) {
        io {
            beginTransaction()
            try {
                delete("resources", "account_key = ?", arrayOf(accountKey))
                delete("memos", "account_key = ?", arrayOf(accountKey))
                delete("pending_deletes", "account_key = ?", arrayOf(accountKey))
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
        // The memos are gone, that stands. Writing the file anew needs room for a copy of the other accounts' memos.
        try {
            leaveNoText()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        changed()
    }

    // ---------- Attachments ----------

    private fun Cursor.toResource(): ResourceEntity = ResourceEntity(
        identifier = getString(getColumnIndexOrThrow("identifier")),
        remoteId = getStringOrNull("remote_id"),
        accountKey = getString(getColumnIndexOrThrow("account_key")),
        date = Instant.ofEpochMilli(getLong(getColumnIndexOrThrow("date"))),
        filename = getString(getColumnIndexOrThrow("filename")),
        uri = getString(getColumnIndexOrThrow("uri")),
        localUri = getStringOrNull("local_uri"),
        mimeType = getStringOrNull("mime_type"),
        memoId = getStringOrNull("memo_id"),
    )

    private fun ResourceEntity.values() = ContentValues().apply {
        put("identifier", identifier)
        put("remote_id", remoteId)
        put("account_key", accountKey)
        put("date", date.toEpochMilli())
        put("filename", filename)
        put("uri", uri)
        put("local_uri", localUri)
        put("mime_type", mimeType)
        put("memo_id", memoId)
    }

    private fun SQLiteDatabase.queryResources(where: String, args: Array<String>, order: String? = null): List<ResourceEntity> =
        query("resources", null, where, args, null, null, order).use { c ->
            buildList { while (c.moveToNext()) add(c.toResource()) }
        }

    suspend fun getMemoResources(memoId: String, accountKey: String): List<ResourceEntity> = io {
        queryResources("memo_id = ? AND account_key = ?", arrayOf(memoId, accountKey), "date ASC")
    }

    /** All attachments of an account, keyed by the memo they belong to. One query for a whole list. */
    suspend fun getResourcesByMemo(accountKey: String): Map<String, List<ResourceEntity>> = io {
        queryResources("account_key = ? AND memo_id IS NOT NULL", arrayOf(accountKey), "date ASC").groupBy { it.memoId!! }
    }

    suspend fun getAllResources(accountKey: String): List<ResourceEntity> = io {
        queryResources("account_key = ?", arrayOf(accountKey), "date DESC")
    }

    suspend fun getResourceById(identifier: String, accountKey: String): ResourceEntity? = io {
        queryResources("identifier = ? AND account_key = ?", arrayOf(identifier, accountKey)).firstOrNull()
    }

    suspend fun insertResource(resource: ResourceEntity) {
        io { upsertResource(resource) }
        changed()
    }

    private fun SQLiteDatabase.upsertResource(resource: ResourceEntity) {
        val v = resource.values()
        val updated = update("resources", v, "identifier = ?", arrayOf(resource.identifier))
        if (updated == 0) insertOrThrow("resources", null, v)
    }

    /** Links an attachment to a memo, keeping server details stored since the editor read it. */
    suspend fun attachResourceToMemo(resource: ResourceEntity, memoId: String, accountKey: String) {
        val current = getResourceById(resource.identifier, accountKey) ?: resource
        insertResource(current.copy(accountKey = accountKey, memoId = memoId))
    }

    /** Records that an attachment reached the server. Null when it was removed while uploading. */
    suspend fun recordResourceUpload(identifier: String, accountKey: String, remoteId: String, uri: String): ResourceEntity? {
        // In one go: one that is taken out meanwhile doesn't come back.
        return batch {
            getResourceById(identifier, accountKey)?.let { current ->
                current.copy(remoteId = remoteId, uri = uri, localUri = current.localUri ?: current.uri).also(::insertResource)
            }
        }
    }

    suspend fun deleteResource(identifier: String) {
        io { delete("resources", "identifier = ?", arrayOf(identifier)) }
        changed()
    }
}

private fun Cursor.getStringOrNull(column: String): String? {
    val i = getColumnIndexOrThrow(column)
    return if (isNull(i)) null else getString(i)
}

