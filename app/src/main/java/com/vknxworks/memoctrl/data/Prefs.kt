package com.vknxworks.memoctrl.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val Context.rawDataStore: DataStore<Preferences> by preferencesDataStore(name = "memoctrl")

@Volatile private var prefs: SafePrefs? = null
private val lock = Any()

/** The app's settings, saved accounts and drafts. */
val Context.appPrefs: SafePrefs
    get() = prefs ?: synchronized(lock) {
        prefs ?: applicationContext.let { c -> SafePrefs(c.rawDataStore, File(c.filesDir, "datastore/memoctrl.preferences_pb")) }.also { prefs = it }
    }

/** In the name of an entry that is kept because it couldn't be read: "accounts_unreadable_<time>", "draft_<hash>_unreadable_<time>". */
const val UNREADABLE = "_unreadable_"

/** "<name>.unreadable-<time>" in the same folder, never the name of a file that is there already. */
fun asideFor(file: File, now: LocalDateTime = LocalDateTime.now()): File {
    val name = file.name + ".unreadable-" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
    return generateSequence(1) { it + 1 }.map { File(file.parentFile, if (it == 1) name else "$name-$it") }.first { !it.exists() }
}

/**
 * The settings file, for which "can't be read" is never "empty". While it can't be read, everyone who wants
 * something from it waits, nothing is written, and [unreadable] tells the first screen to say so. The file is only
 * set aside, never deleted, and only when the user chose to start over.
 */
class SafePrefs(private val store: DataStore<Preferences>, private val file: File) {
    private val _unreadable = MutableStateFlow(false)
    val unreadable: StateFlow<Boolean> = _unreadable.asStateFlow()

    private val tries = MutableStateFlow(0)
    @Volatile private var wasRead = false
    @Volatile private var last: Preferences? = null

    private fun setAsides() = file.parentFile?.listFiles { f -> f.name.startsWith(file.name + ".unreadable-") }.orEmpty()

    /** What was read last holds something that couldn't be read, or a settings file was set aside. */
    fun hasKept(): Boolean = last?.asMap()?.keys.orEmpty().any { UNREADABLE in it.name } || setAsides().isNotEmpty()

    val data: Flow<Preferences> = flow {
        // The settings always hold something; an empty file is one that lost its contents, not one without settings.
        if (!wasRead && file.exists() && file.length() == 0L) throw CorruptionException("empty")
        emitAll(store.data)
    }.let { source ->
        flow {
            var again = false
            // Taken before each read, so that a "Try again" during a read that fails isn't missed.
            var seen = tries.value
            emitAll(
                source.onStart { seen = tries.value }.onEach { wasRead = true; last = it; again = false; _unreadable.value = false }.retryWhen { e, _ ->
                    if (e !is IOException) return@retryWhen false
                    // Once more by itself: a read can fail for a moment.
                    if (!again) { again = true; delay(150); return@retryWhen true }
                    _unreadable.value = true
                    tries.first { it != seen }
                    true
                },
            )
        }
    }

    suspend fun edit(change: suspend (MutablePreferences) -> Unit) {
        if (!wasRead) data.first()
        store.edit(change)
    }

    fun tryAgain() = tries.update { it + 1 }

    /** The user's own choice: the file that can't be read is set aside and the settings start empty. */
    fun startOver() {
        if (_unreadable.value && file.exists() && !file.renameTo(asideFor(file))) throw IOException("rename")
        tryAgain()
    }

    /** "Forgot PIN?" deletes everything on the phone, so the files set aside before too. */
    fun deleteKept() {
        setAsides().forEach { if (!it.delete() && it.exists()) throw java.io.IOException("can't delete ${it.name}") }
    }
}
