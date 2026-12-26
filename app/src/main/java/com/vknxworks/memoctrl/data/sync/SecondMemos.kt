package com.vknxworks.memoctrl.data.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Accounts where the text of another device became a second memo while a change was sent, and nobody was told yet.
 * Kept apart from the session, which closes when the app locks: it is said after the unlock.
 */
object SecondMemos {
    private val _waiting = MutableStateFlow(emptySet<String>())
    val waiting: StateFlow<Set<String>> = _waiting.asStateFlow()

    fun made(account: String) = _waiting.update { it + account }

    /** True once for what is waiting for [account]; not while the app is [locked], then it stays for later. */
    fun sayNow(account: String, locked: Boolean): Boolean {
        if (locked || account !in _waiting.value) return false
        _waiting.update { it - account }
        return true
    }
}

/**
 * Whether the server was already asked for the files of a memo it refuses. Once is enough as long as nothing about the memo
 * changed: a memo that is refused for another reason would otherwise cost a request for every file at every sync.
 */
class AskedForFiles {
    private val asked = java.util.concurrent.ConcurrentHashMap<String, List<Any?>>()

    fun isNew(memo: String, state: List<Any?>): Boolean = asked[memo] != state

    /** All files were answered for. */
    fun done(memo: String, state: List<Any?>) { asked[memo] = state }
}
