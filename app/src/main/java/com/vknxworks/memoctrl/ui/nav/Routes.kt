package com.vknxworks.memoctrl.ui.nav

import kotlinx.serialization.Serializable

// Tabs
@Serializable data object MemosRoute
@Serializable data object TagsRoute
@Serializable data object ExploreRoute
@Serializable data object SearchRoute

@Serializable data class MemoRoute(val id: String)
/** A memo read straight from the server by its server id: someone else's, or one that isn't on the phone. */
@Serializable data class SharedMemoRoute(val remoteId: String)
@Serializable data class TagRoute(val tag: String)
/**
 * The editor: a new memo when [id] is null. [share] picks up text and pictures shared from another
 * app; [text] starts a new memo with some text, like the tag of the list it was opened from.
 */
@Serializable data class EditorRoute(val id: String? = null, val share: Boolean = false, val text: String? = null)

/**
 * The editor to open for a share or the "new memo" shortcut while [top] is the editor on screen (null: another page).
 * It opens on top of an editor that's already open, whose text is there again underneath. Null: nothing to open,
 * because you're already writing a new memo.
 */
fun editorToOpen(share: Boolean, top: EditorRoute?): EditorRoute? = when {
    share -> EditorRoute(share = true)
    top == EditorRoute() -> null
    else -> EditorRoute()
}

@Serializable data object YouRoute
@Serializable data object ArchivedRoute
@Serializable data object AttachmentsRoute
@Serializable data object SettingsRoute
@Serializable data object AccountsRoute
@Serializable data object AddAccountRoute

@Serializable data object CalendarRoute
@Serializable data object PlacesRoute
@Serializable data object ViewsRoute
/** Your memos that match a saved view's [filter]. */
@Serializable data class ViewMemosRoute(val title: String, val filter: String)
