package com.vknxworks.memoctrl

import kotlinx.coroutines.flow.MutableStateFlow

/** What another app or a shortcut asked for, handed on exactly once: to the main page, and a share then to its editor. */
class ActionInbox {
    val pending = MutableStateFlow<PendingAction?>(null)
    private var share: PendingAction.Share? = null

    /**
     * Whether the main page may act on [action]: true only once. That page can start twice after unlocking, and then
     * opened two editors, an empty one on top of the shared text.
     */
    fun take(action: PendingAction): Boolean {
        if (!pending.compareAndSet(action, null)) return false
        share = action as? PendingAction.Share
        return true
    }

    /** The share for the editor that is just opening, once. */
    fun takeShare(): PendingAction.Share? = share.also { share = null }
}
