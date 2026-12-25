package com.vknxworks.memoctrl.data.auth

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.vknxworks.memoctrl.data.SafePrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

private val cleanedKey = booleanPreferencesKey("old_text_cleaned")

/**
 * Versions before 0.16.4 left text of deleted memos in the database file after signing out. Whoever has no account any
 * more would keep it for good, so [clean] writes that file anew, once. It deletes no memo and no file.
 *
 * Only when the list of accounts was read and is an empty one, as signing out leaves it: none at all is a new app, and
 * one that can't be read says nothing about whose memos there are. Never while something is [kept] that couldn't be read.
 * [clean] says false when there are memos after all. Only a cleaning that worked is remembered; otherwise the next start
 * tries again. True when it was done now.
 */
suspend fun cleanOldText(prefs: SafePrefs, kept: () -> Boolean, clean: suspend () -> Boolean): Boolean {
    if (prefs.unreadable.value) return false
    val saved = prefs.data.first()
    if (saved[cleanedKey] == true) return false
    val accounts = AccountsCopy.parse(saved[stringPreferencesKey("accounts")] ?: return false)
    if (accounts == null || accounts.isNotEmpty() || kept()) return false
    return try {
        clean().also { done -> if (done) prefs.edit { it[cleanedKey] = true } }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
