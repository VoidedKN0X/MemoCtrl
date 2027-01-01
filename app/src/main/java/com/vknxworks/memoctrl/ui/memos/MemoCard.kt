package com.vknxworks.memoctrl.ui.memos

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Color
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.vknxworks.memoctrl.ui.components.textLines
import com.vknxworks.memoctrl.ui.theme.CtrlColors
import com.vknxworks.memoctrl.ui.theme.CtrlShapes
import com.vknxworks.memoctrl.ui.theme.CtrlType
import com.vknxworks.memoctrl.util.extractTags
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PinDrop
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vknxworks.memoctrl.container
import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.sync.Seen
import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.RemoteMemo
import com.vknxworks.memoctrl.data.settings.EditGesture
import com.vknxworks.memoctrl.ui.components.ActionSheet
import com.vknxworks.memoctrl.ui.components.AttachmentChips
import com.vknxworks.memoctrl.ui.components.ConfirmDialog
import com.vknxworks.memoctrl.ui.components.ImageGrid
import com.vknxworks.memoctrl.ui.components.LocationRow
import com.vknxworks.memoctrl.ui.components.Markdown
import com.vknxworks.memoctrl.ui.components.MarkdownActions
import com.vknxworks.memoctrl.ui.components.SheetAction
import com.vknxworks.memoctrl.ui.components.runTask
import com.vknxworks.memoctrl.ui.nav.LocalNavigator
import com.vknxworks.memoctrl.ui.theme.Gutter
import com.vknxworks.memoctrl.util.extractPreview
import androidx.compose.ui.res.stringResource
import com.vknxworks.memoctrl.R
import androidx.annotation.StringRes
import com.vknxworks.memoctrl.ui.components.copySensitive

// ---------- Visibility ----------

val MemoVisibility.labelRes: Int
    @StringRes get() = when (this) {
        MemoVisibility.PRIVATE -> R.string.visibility_private
        MemoVisibility.PROTECTED -> R.string.visibility_protected
        MemoVisibility.PUBLIC -> R.string.visibility_public
        MemoVisibility.SPACE -> R.string.visibility_space
    }

val MemoVisibility.label: String
    @Composable get() = stringResource(labelRes)

val MemoVisibility.description: String
    @Composable get() = stringResource(
        when (this) {
            MemoVisibility.PRIVATE -> R.string.visibility_private_desc
            MemoVisibility.PROTECTED -> R.string.visibility_protected_desc
            MemoVisibility.PUBLIC -> R.string.visibility_public_desc
            MemoVisibility.SPACE -> R.string.visibility_space_desc
        },
    )

val MemoVisibility.icon: ImageVector
    get() = when (this) {
        MemoVisibility.PRIVATE -> Icons.Outlined.Lock
        MemoVisibility.PROTECTED -> Icons.Outlined.Group
        MemoVisibility.PUBLIC -> Icons.Outlined.Public
        MemoVisibility.SPACE -> Icons.Outlined.Badge
    }

fun relativeTime(epochMillis: Long): String =
    DateUtils.getRelativeTimeSpanString(epochMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

// ---------- Cards ----------

/**
 * One memo in a list: when it was written, its text (shortened, with "Show more"), pictures,
 * attachments and location. Pinned memos get an accent outline.
 */
@Composable
fun MemoCard(
    memo: MemoEntity,
    modifier: Modifier = Modifier,
    preview: Boolean = true,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    val c = context.container
    val nav = LocalNavigator.current
    val settings by c.settings.settings.collectAsStateWithLifecycle()
    val session by c.sessions.active.collectAsStateWithLifecycle()
    val defaultVisibility = session?.account?.defaultVisibility
    var menu by remember { mutableStateOf(false) }
    val gesture = settings.editGesture
    val edit = { nav.edit(memo.identifier) }

    Surface(
        shape = CtrlShapes.Card,
        color = Color.Transparent,
        border = null,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Gutter, vertical = 5.dp),
    ) {
        Column(
            Modifier
                .combinedClickable(
                    onClick = { if (gesture == EditGesture.SINGLE) edit() else onOpen() },
                    onDoubleClick = if (gesture == EditGesture.DOUBLE) edit else null,
                    onLongClick = if (gesture == EditGesture.LONG) edit else { { menu = true } },
                )
                .padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 16.dp),
        ) {
            MemoHeader(
                time = relativeTime(memo.date.toEpochMilli()),
                pinned = memo.pinned,
                unsynced = memo.needsSync,
                visibility = memo.visibility.takeIf { it != defaultVisibility },
                onMenu = { menu = true },
            )
            Column(Modifier.padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MemoBody(memo, preview = preview, onShowMore = onOpen)
                TagChips(memo.content)
            }
        }
    }

    if (menu) MemoActionsSheet(memo, onDismiss = { menu = false })
}

@Composable
fun MemoHeader(
    time: String,
    pinned: Boolean,
    unsynced: Boolean,
    visibility: MemoVisibility?,
    author: String? = null,
    onMenu: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = if (onMenu == null) 10.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(time.uppercase(), style = CtrlType.Mono.copy(letterSpacing = 0.06.em), color = CtrlColors.Muted, maxLines = textLines(1), overflow = TextOverflow.Ellipsis)
        if (author != null) {
            Spacer(Modifier.width(10.dp))
            Text("@$author", style = CtrlType.Mono, color = CtrlColors.AccentText, maxLines = textLines(1), overflow = TextOverflow.Ellipsis)
        }
        if (pinned) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Outlined.PushPin, stringResource(R.string.pinned), Modifier.size(16.dp), tint = CtrlColors.AccentText)
        }
        if (visibility != null) {
            Spacer(Modifier.width(8.dp))
            Icon(visibility.icon, visibility.label, Modifier.size(16.dp), tint = CtrlColors.Muted)
        }
        if (unsynced) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Outlined.CloudOff, stringResource(R.string.not_synced), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.weight(1f))
        if (onMenu != null) {
            IconButton(onClick = onMenu) {
                Icon(Icons.Outlined.MoreVert, stringResource(R.string.more), Modifier.size(20.dp), tint = CtrlColors.Muted)
            }
        }
    }
}

/** The text, pictures, files and location of a memo. Task checkboxes can be ticked right here. */
@Composable
fun MemoBody(memo: MemoEntity, preview: Boolean, onShowMore: (() -> Unit)? = null, selectable: Boolean = false) {
    val context = LocalContext.current
    val c = context.container
    val nav = LocalNavigator.current
    val session by c.sessions.active.collectAsStateWithLifecycle()
    val (text, cut) = remember(memo.content, preview) { if (preview) extractPreview(memo.content) else memo.content to false }
    val actions = remember(memo.identifier, memo.content) {
        MarkdownActions(
            onCheckbox = { checked, start, end -> toggleTask(c, memo, checked, start, end) },
            onTag = { nav.tag(it) },
        )
    }
    if (text.isNotBlank()) {
        Markdown(text, serverUrl = session?.account?.host, actions = actions, selectable = selectable)
    }
    // Easter egg: a memo that is just "42" gets the question it answers.
    if (memo.content.trim() == "42") {
        Text(
            stringResource(R.string.egg_42),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (cut && onShowMore != null) {
        Text(
            stringResource(R.string.show_more),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(onClick = onShowMore).padding(vertical = 2.dp),
        )
    }
    ImageGrid(memo.resources.filter { it.isImage })
    AttachmentChips(memo.resources.filterNot { it.isImage })
    memo.location?.let { LocationRow(it) }
}

/** A new text for a memo that had the text [old] on the screen; says so when another device had changed it. */
private suspend fun changeText(c: com.vknxworks.memoctrl.AppContainer, repo: com.vknxworks.memoctrl.data.sync.SyncingRepository, id: String, old: String, new: String) {
    if (repo.updateSeen(id, Seen(Seen.mark(old)), new).second) android.widget.Toast.makeText(c.context, R.string.editor_other_kept, android.widget.Toast.LENGTH_LONG).show()
}

/** Ticks or unticks a "- [ ]" task: only the box itself changes in the memo's text. */
private fun toggleTask(c: com.vknxworks.memoctrl.AppContainer, memo: MemoEntity, checked: Boolean, start: Int, end: Int) {
    val content = toggledTaskText(memo.content, checked, start, end) ?: return
    c.runTask { changeText(c, c.repo, memo.identifier, memo.content, content) }
}

/** [content] with the task box at [start] until [end] ticked or unticked, or null when that isn't a box. */
fun toggledTaskText(content: String, checked: Boolean, start: Int, end: Int): String? {
    if (start < 0 || end > content.length || start >= end) return null
    val box = content.substring(start, end)
    val replaced = if (checked) box.replace("[ ]", "[x]") else box.replace("[x]", "[ ]").replace("[X]", "[ ]")
    if (replaced == box) return null
    return content.replaceRange(start, end, replaced)
}

/** The ⋮ menu of a memo. */
@Composable
fun MemoActionsSheet(memo: MemoEntity, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val nav = LocalNavigator.current
    var deleting by remember { mutableStateOf(false) }
    if (deleting) {
        ConfirmDialog(
            stringResource(R.string.delete_memo_title),
            stringResource(R.string.delete_memo_body),
            stringResource(R.string.delete),
            onDismiss = { deleting = false; onDismiss() },
        ) {
            deleting = false
            onDismiss()
            c.runTask { c.repo.deleteMemo(memo.identifier) }
        }
        return
    }
    val remoteUrl = memo.remoteId?.let { id -> c.sessions.active.collectAsState().value?.remote?.memoUrl(id) }
    val actions = buildList {
        if (memo.archived) {
            add(SheetAction(stringResource(R.string.restore), Icons.Outlined.Restore) { c.runTask { c.repo.restoreMemo(memo.identifier) } })
        } else {
            add(
                if (memo.pinned) SheetAction(stringResource(R.string.unpin), Icons.Outlined.PinDrop) { c.runTask { c.repo.updateMemo(memo.identifier, pinned = false) } }
                else SheetAction(stringResource(R.string.pin_to_top), Icons.Outlined.PushPin) { c.runTask { c.repo.updateMemo(memo.identifier, pinned = true) } },
            )
            add(SheetAction(stringResource(R.string.edit), Icons.Outlined.Edit) { nav.edit(memo.identifier) })
            add(SheetAction(stringResource(R.string.share), Icons.Outlined.Share) { shareText(context, memo.content) })
            add(SheetAction(stringResource(R.string.copy_text), Icons.Outlined.ContentCopy) { copyText(context, memo.content) })
            if (remoteUrl != null) add(SheetAction(stringResource(R.string.share_link), Icons.Outlined.Link) { shareText(context, remoteUrl) })
            add(SheetAction(stringResource(R.string.archive), Icons.Outlined.Archive) { c.runTask { c.repo.archiveMemo(memo.identifier) } })
        }
        add(SheetAction(stringResource(R.string.delete), Icons.Outlined.Delete, destructive = true) { deleting = true })
    }
    ActionSheet(
        title = memo.content.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(80) ?: stringResource(R.string.memo),
        subtitle = relativeTime(memo.date.toEpochMilli()),
        actions = actions,
        onDismiss = { if (!deleting) onDismiss() },
    )
}

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    com.vknxworks.memoctrl.ui.lock.AppLock.expectReturn()
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

fun copyText(context: Context, text: String) {
    // Marked sensitive: the clipboard preview and keyboards' clipboard history don't show your memo.
    // Android shows its own "Copied" confirmation.
    copySensitive(context, context.getString(R.string.memo), text)
}

/**
 * A memo someone shared on the server, in Explore. Tapping it opens it with its comments and reactions.
 * Its task boxes can be ticked when the server lets you change the memo (it's yours, or you're an
 * administrator); otherwise they show as read-only.
 */
@Composable
fun ExploreCard(memo: RemoteMemo, serverUrl: String?, onChanged: (RemoteMemo) -> Unit = {}, onOpen: (() -> Unit)? = null) {
    Surface(
        shape = CtrlShapes.Card,
        color = Color.Transparent,
        border = null,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 5.dp),
    ) {
        Column(
            Modifier.then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier).padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MemoHeader(
                time = relativeTime(memo.date.toEpochMilli()),
                pinned = false,
                unsynced = false,
                visibility = memo.visibility,
                author = memo.creator?.name?.takeIf { it.isNotBlank() },
            )
            RemoteMemoBody(memo, serverUrl, onChanged)
        }
    }
}

/** The text, tags, pictures, files and location of a memo that comes straight from the server. */
@Composable
fun RemoteMemoBody(memo: RemoteMemo, serverUrl: String?, onChanged: (RemoteMemo) -> Unit, selectable: Boolean = false) {
    val nav = LocalNavigator.current
    val c = LocalContext.current.container
    val canTick = rememberCanChange(memo)
    val actions = remember(memo.remoteId, memo.content, canTick) {
        MarkdownActions(
            onCheckbox = if (!canTick) null else { checked, start, end ->
                val content = toggledTaskText(memo.content, checked, start, end)
                if (content != null) c.runTask {
                    val repo = c.repo
                    val local = c.db.getMemoByRemoteId(memo.remoteId, repo.accountKey)
                    // Your own memo that is also on the phone: changed there first and synced, like in your timeline.
                    if (local != null && !local.isDeleted) changeText(c, repo, local.identifier, memo.content, content)
                    else repo.remote.updateMemo(memo.remoteId, content = content)
                    onChanged(memo.copy(content = content))
                }
            },
            onTag = { nav.tag(it) },
        )
    }
    if (memo.content.isNotBlank()) Markdown(memo.content, serverUrl = serverUrl, actions = actions, selectable = selectable)
    TagChips(memo.content)
    val asEntities = remember(memo.resources) {
        memo.resources.map { r ->
            com.vknxworks.memoctrl.data.model.ResourceEntity(
                identifier = r.remoteId,
                remoteId = r.remoteId,
                accountKey = "",
                date = r.date,
                filename = r.filename,
                uri = r.uri,
                mimeType = r.mimeType,
            )
        }
    }
    ImageGrid(asEntities.filter { it.isImage }, serverUrl = serverUrl)
    AttachmentChips(asEntities.filterNot { it.isImage })
    memo.location?.let { LocationRow(it) }
}

/**
 * Whether the server lets the signed-in user change [memo]: Memos allows that for the memo's author and
 * for administrators only. Until that is known (one request, once per account) the answer is no.
 */
@Composable
fun rememberCanChange(memo: RemoteMemo): Boolean {
    val c = LocalContext.current.container
    val session by c.sessions.active.collectAsStateWithLifecycle()
    val s = session ?: return false
    val mine = memo.creatorId != null && memo.creatorId == s.account.remoteIdentifier
    if (mine) return true
    val admin by androidx.compose.runtime.produceState(false, s.remote) {
        value = runCatching { s.remote.isAdmin() }.getOrDefault(false)
    }
    return admin
}

/** A memo's #tags as small chips (9dp corners, mono); tapping one opens that tag. */
@Composable
fun TagChips(content: String, modifier: Modifier = Modifier) {
    val tags = remember(content) { extractTags(content).toList() }
    if (tags.isEmpty()) return
    val nav = LocalNavigator.current
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { tag ->
            Text(
                "#$tag",
                style = CtrlType.Mono.copy(fontWeight = FontWeight.Medium),
                color = CtrlColors.AccentText,
                maxLines = textLines(1),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .clip(CtrlShapes.Chip)
                    .background(CtrlColors.ChipFill)
                    .border(1.dp, CtrlColors.ChipBorder, CtrlShapes.Chip)
                    .clickable(role = Role.Button) { nav.tag(tag) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}
