package com.vknxworks.memoctrl.ui.editor

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import com.vknxworks.memoctrl.ui.components.CtrlAlertDialog
import com.vknxworks.memoctrl.ui.components.CtrlBackBar
import com.vknxworks.memoctrl.ui.components.keyboardOnItsSide
import com.vknxworks.memoctrl.ui.components.topDivider
import com.vknxworks.memoctrl.ui.theme.CtrlColors
import com.vknxworks.memoctrl.ui.theme.CtrlType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Attachment
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.vknxworks.memoctrl.ui.components.CtrlDropdownMenu
import com.vknxworks.memoctrl.ui.components.CtrlDropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vknxworks.memoctrl.AppContainer
import com.vknxworks.memoctrl.container
import com.vknxworks.memoctrl.data.model.MemoEntity
import com.vknxworks.memoctrl.data.model.MemoLocation
import com.vknxworks.memoctrl.data.model.MemoLocationChange
import com.vknxworks.memoctrl.data.model.MemoVisibility
import com.vknxworks.memoctrl.data.model.ResourceEntity
import com.vknxworks.memoctrl.data.settings.Draft
import com.vknxworks.memoctrl.data.sync.MemoGoneException
import com.vknxworks.memoctrl.data.sync.Seen
import com.vknxworks.memoctrl.data.sync.SyncingRepository
import com.vknxworks.memoctrl.ui.components.AttachmentChips
import com.vknxworks.memoctrl.ui.components.ChoiceSheet
import com.vknxworks.memoctrl.ui.components.ImageGrid
import com.vknxworks.memoctrl.ui.components.LocationRow
import com.vknxworks.memoctrl.ui.components.friendlyMessage
import com.vknxworks.memoctrl.ui.lock.AppLock
import com.vknxworks.memoctrl.ui.memos.icon
import com.vknxworks.memoctrl.ui.memos.label
import com.vknxworks.memoctrl.ui.nav.EditorRoute
import com.vknxworks.memoctrl.ui.nav.LocalNavigator
import com.vknxworks.memoctrl.ui.theme.Gutter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import java.io.File
import java.util.UUID
import androidx.compose.ui.res.stringResource
import com.vknxworks.memoctrl.R
import androidx.annotation.StringRes

private const val MAX_IMAGES = 100

/** What the editor keeps while the screen rotates or the app is in the background. */
class EditorModel : ViewModel() {
    val resources = mutableStateListOf<ResourceEntity>()

    /** The memo row autosave writes to; null until the first autosave creates it. */
    @Volatile
    var autosaveId: String? = null
    val autosaveMutex = Mutex()
    var loaded = false
    var baseline: MemoEntity? = null
    var cameraUri: Uri? = null

    /** The id of a recording that is being added while the editor closes, for the draft. */
    var coming: String? = null

    /** The memo was deleted while it was being edited, and what was typed became a new one: to be said once. */
    var savedAsNew by mutableStateOf(false)

    /** The memo as this editor last read or saved it. */
    var seen by mutableStateOf<Seen?>(null)

    /** Another device had changed the memo meanwhile, and that text became a second one: to be said once. */
    var otherKept by mutableStateOf(false)

    /** Who can see the memo, as asked for here and as it is: another device had changed that meanwhile. */
    var visibilityThere by mutableStateOf<Pair<MemoVisibility, MemoVisibility>?>(null)

    /** Saves to the memo [id]. When that one is gone meanwhile, what was typed is kept as a new memo. */
    suspend fun saveTo(
        repo: SyncingRepository, id: String, content: String, changed: List<ResourceEntity>?, visibility: MemoVisibility, location: MemoLocation?, deferPush: Boolean = false,
    ): MemoEntity = try {
        val before = seen ?: Seen(Seen.mark(content), visibility = visibility)
        val (memo, second) = repo.updateSeen(id, before, content, changed, visibility, deferPush = deferPush, location = MemoLocationChange(location))
        seen = (seen ?: before).copy(mark = Seen.mark(content), visibility = visibility)
        if (memo.visibility != visibility) visibilityThere = visibility to memo.visibility
        if (second) otherKept = true
        memo
    } catch (e: MemoGoneException) {
        val left = repo.stillHere(resources.toList())
        repo.createMemo(content, visibility, left, deferPush = deferPush, location = location).also { new ->
            autosaveId = new.identifier
            baseline = null
            seen = Seen.of(new)
            resources.clear()
            resources.addAll(left.map { it.copy(memoId = new.identifier) })
            savedAsNew = true
        }
    }

    /** Saves the text as a memo row right away (autosave). Creates the row the first time. */
    suspend fun autosave(repo: SyncingRepository, content: String, visibility: MemoVisibility, location: MemoLocation?): MemoEntity =
        autosaveMutex.withLock {
            withContext(NonCancellable) {
                val id = autosaveId
                if (id == null) {
                    repo.createMemo(content, visibility, resources.toList(), deferPush = true, location = location).also { autosaveId = it.identifier; seen = Seen.of(it) }
                } else {
                    saveTo(repo, id, content, null, visibility, location, deferPush = true)
                }
            }
        }

    suspend fun flushAutosave(repo: SyncingRepository, content: String, visibility: MemoVisibility, location: MemoLocation?) {
        autosave(repo, content, visibility, location)
        withContext(NonCancellable) { autosaveId?.let { repo.flushPendingPush(it) } }
    }

    suspend fun discardEmptyAutosave(repo: SyncingRepository) = autosaveMutex.withLock {
        withContext(NonCancellable) {
            val id = autosaveId ?: return@withContext
            repo.deleteMemo(id)
            autosaveId = null
        }
    }

    /** Copies a picked file into the app and links it to the memo. */
    suspend fun upload(context: Context, repo: SyncingRepository, uri: Uri, memoId: String?, id: String = UUID.randomUUID().toString()) = autosaveMutex.withLock {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)
        val ext = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(c::getString) else null
            }
        }.getOrNull() ?: ("attachment_${UUID.randomUUID().toString().take(8)}" + (ext?.let { ".$it" } ?: ""))
        val resource = withContext(kotlinx.coroutines.Dispatchers.IO) {
            repo.createResource(name, mime?.toMediaTypeOrNull(), uri, memoId ?: autosaveId, id)
        }
        // Known here: taken out again before saving, it doesn't come back as one from another device.
        seen = seen?.let { it.copy(files = it.files + resource.identifier) }
        if (resources.none { it.identifier == id }) resources.add(resource)
    }
}

/**
 * Writing and editing memos: Markdown with a formatting bar, tasks, tags, pictures, files, the
 * camera, a location and who can see it. New memos keep a draft until posted; with autosave on,
 * every change is saved and synced as you type.
 */
@Composable
fun EditorScreen(memoId: String?, fromShare: Boolean, initialText: String?, model: EditorModel = viewModel()) {
    val context = LocalContext.current
    val c = context.container
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val session by c.sessions.active.collectAsStateWithLifecycle()
    val settings by c.settings.settings.collectAsStateWithLifecycle()
    val s = session ?: return
    val repo = s.repo
    val accountKey = s.account.key
    val autosave = settings.autosave
    val focus = remember { FocusRequester() }

    var text by rememberSaveable(stateSaver = LimitedTextSaver) { mutableStateOf(TextFieldValue("")) }
    var visibility by rememberSaveable { mutableStateOf(s.account.defaultVisibility) }
    var location by rememberSaveable(stateSaver = LocationSaver) { mutableStateOf<MemoLocation?>(null) }
    /** The row autosave made for a new memo, so that it isn't made twice when Android ended the app in between. */
    var autosaveRow by rememberSaveable { mutableStateOf<String?>(null) }
    /** [Seen.mark] of what this editor last read or saved, for when Android ends the app in between. */
    var seenMark by rememberSaveable { mutableStateOf<String?>(null) }
    var seenVisibility by rememberSaveable { mutableStateOf<MemoVisibility?>(null) }
    var initialized by remember { mutableStateOf(false) }
    // Only when the text itself came back too: a very long one doesn't, and is read again.
    var restored by rememberSaveable(stateSaver = Saver<Boolean, Boolean>(save = { it && text.text.length <= MAX_SAVED_TEXT }, restore = { it })) { mutableStateOf(false) }
    var dirty by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showLocation by remember { mutableStateOf(false) }
    var showVisibility by remember { mutableStateOf(false) }
    var showVoice by remember { mutableStateOf(false) }
    val voice = remember { Voice() }
    var showTags by remember { mutableStateOf(false) }
    var tags by remember { mutableStateOf<List<String>>(emptyList()) }
    val isEdit = memoId != null
    val usesDraft = !isEdit && !fromShare && initialText == null

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    /** Says once that the memo was deleted and the text is in a new one. */
    fun sayIfNew() {
        if (model.otherKept) {
            model.otherKept = false
            Toast.makeText(context, R.string.editor_other_kept, Toast.LENGTH_LONG).show()
        }
        if (!model.savedAsNew) return
        model.savedAsNew = false
        Toast.makeText(context, R.string.editor_saved_as_new, Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(model.savedAsNew, model.otherKept) { sayIfNew() }
    LaunchedEffect(model.seen) { model.seen?.let { seenMark = it.mark; seenVisibility = it.visibility } }
    LaunchedEffect(model.visibilityThere) {
        val (asked, now) = model.visibilityThere ?: return@LaunchedEffect
        if (visibility == asked) {
            model.seen = model.seen?.copy(visibility = now)
            visibility = now
        }
        model.visibilityThere = null
    }

    /** Where unsaved changes to an existing memo are kept when the app lock closes the editor. */
    val editDraftKey = memoId?.let { com.vknxworks.memoctrl.data.settings.SettingsRepository.editDraft(accountKey, it) }

    /** An existing memo with nothing changed: autosave must not write it back (it may be older than the phone's copy). */
    fun untouchedExisting(): Boolean {
        val base = model.baseline ?: return false
        return !dirty && text.text == base.content && visibility == base.visibility &&
            location == base.location && model.resources.size == base.resources.size
    }

    fun hasChanges(): Boolean {
        val base = model.baseline
        return text.text != (base?.content ?: "") ||
            location != base?.location ||
            visibility != (base?.visibility ?: s.account.defaultVisibility) ||
            model.resources.size != (base?.resources?.size ?: 0)
    }

    fun close() {
        exiting = true
        nav.close(EditorRoute::class)
    }

    fun submit() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                when {
                    autosave && untouchedExisting() -> Unit
                    autosave -> {
                        model.flushAutosave(repo, text.text, visibility, location)
                        if (usesDraft) c.settings.clearDraft(accountKey)
                    }
                    model.baseline != null ->
                        withContext(NonCancellable) { model.saveTo(repo, model.baseline!!.identifier, text.text, model.resources.toList(), visibility, location) }
                    else -> {
                        repo.createMemo(text.text, visibility, model.resources.toList(), location = location)
                        if (usesDraft) c.settings.clearDraft(accountKey)
                    }
                }
                sayIfNew()
                close()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                toast(e.friendlyMessage())
            } finally {
                busy = false
            }
        }
    }

    fun exit() {
        if (autosave) {
            scope.launch {
                try {
                    val row = model.autosaveId
                    // Only a row this editor created may be thrown away, never the memo being edited.
                    val ownsRow = row == null || row != memoId
                    if (ownsRow && text.text.isEmpty() && model.resources.isEmpty()) model.discardEmptyAutosave(repo)
                    else if (!untouchedExisting()) model.flushAutosave(repo, text.text, visibility, location)
                    if (usesDraft) c.settings.clearDraft(accountKey)
                    sayIfNew()
                    close()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Not saved: the text stays open, with the choice to try again or leave without it.
                    toast(e.friendlyMessage())
                    showExitDialog = true
                }
            }
            return
        }
        val empty = text.text.isBlank() && model.resources.isEmpty() && location == null
        when {
            isEdit && hasChanges() -> showExitDialog = true
            isEdit -> close()
            !empty && usesDraft -> showExitDialog = true
            !empty -> showExitDialog = true
            else -> {
                if (usesDraft) scope.launch { c.settings.clearDraft(accountKey) }
                close()
            }
        }
    }

    /** Leaves without saving: files picked in this editor are deleted again. */
    fun discard() {
        val kept = model.baseline?.resources.orEmpty().mapTo(HashSet()) { it.identifier }
        model.resources.filter { it.identifier !in kept }.forEach { r ->
            c.appScope.launch { runCatching { repo.deleteResource(r.identifier) } }
        }
        if (usesDraft) c.appScope.launch { c.settings.clearDraft(accountKey) }
        close()
    }

    /** What is kept aside, with the files that were added here. */
    fun draft(): Draft {
        val before = model.baseline?.resources.orEmpty().mapTo(HashSet()) { it.identifier }
        val files = (model.resources.map { it.identifier } + listOfNotNull(model.coming)).distinct() - before
        return Draft(text.text, location, model.seen?.mark.takeIf { memoId != null }, files)
    }

    /** The editor closes while something is recorded, or was and isn't attached yet: it is attached. */
    fun keepVoice() {
        val uri = voice.take(context) ?: return
        val id = UUID.randomUUID().toString()
        model.coming = id
        val earlier = c.arriving
        val job = c.appScope.launch(Dispatchers.Main) {
            try {
                model.upload(context, repo, uri, memoId, id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                toast(context.getString(R.string.editor_add_file_failed, e.friendlyMessage()))
            } finally {
                model.coming = null
            }
            earlier?.join()
        }
        c.arriving = job
        // (By itself: sending it may wait for a sync.)
        if (autosave) c.appScope.launch(Dispatchers.Main) {
            job.join()
            runCatching { model.flushAutosave(repo, text.text, visibility, location) }
        }
    }

    /** The lock comes on, or another editor opens on top: nothing of this one is lost. */
    fun keepAll() {
        keepVoice()
        if (autosave || !hasChanges() && model.coming == null) return
        if (memoId != null) c.keepEdit(repo, memoId, draft(), visibility, model.resources.toList()) else c.keepDraft(accountKey, draft())
    }

    fun keepDraft() {
        c.keepDraft(accountKey, draft())
        close()
    }

    // The app lock closes the editor; keep what was typed so it's there after unlocking.
    // (Autosave already wrote it.)
    val keep by rememberUpdatedState(::keepAll)
    DisposableEffect(Unit) {
        val hook = { if (!exiting && initialized) keep() }
        AppLock.saveBeforeLock = hook
        onDispose { if (AppLock.saveBeforeLock === hook) AppLock.saveBeforeLock = null }
    }

    // ---------- Pickers ----------

    fun uploadAll(uris: List<Uri>) {
        scope.launch {
            uris.take(MAX_IMAGES).forEach { uri ->
                try {
                    model.upload(context, repo, uri, memoId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    toast(context.getString(R.string.editor_add_file_failed, e.friendlyMessage()))
                }
            }
        }
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_IMAGES)) { uris ->
        if (uris.isNotEmpty()) uploadAll(uris)
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) uploadAll(listOf(uri))
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = model.cameraUri
        if (ok && uri != null) uploadAll(listOf(uri))
    }

    fun launchCamera() {
        try {
            val dir = File(context.cacheDir, "camera").also { it.mkdirs() }
            val file = File(dir, "IMG_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            model.cameraUri = uri
            AppLock.expectReturn()
            takePhoto.launch(uri)
        } catch (e: ActivityNotFoundException) {
            toast(context.getString(R.string.editor_no_camera))
        } catch (e: Exception) {
            toast(e.friendlyMessage())
        }
    }

    // ---------- Loading ----------

    LaunchedEffect(Unit) {
        // Only an editor that starts anew: one that is turned still has its files, and the draft may be older.
        val fresh = !model.loaded
        tags = runCatching { repo.listTags() }.getOrDefault(emptyList())
        if (restored && editDraftKey != null) {
            // Back after unlocking, with the text as it was: the copy kept for when that fails isn't needed.
            val unsaved = c.settings.draft(editDraftKey)
            c.settings.clearDraft(editDraftKey)
            if (repo.getMemo(memoId)?.takeIf { !it.isDeleted } == null) {
                // The memo was deleted meanwhile. What you changed can still be saved, as a new memo.
                if (model.loaded && unsaved.content.isEmpty() && unsaved.location == null) return@LaunchedEffect close()
                model.loaded = true
                model.autosaveId = null
                model.baseline = null
                val left = (repo.stillHere(model.resources.toList()) + repo.filesOf(unsaved.files)).distinctBy { it.identifier }
                model.resources.clear()
                model.resources.addAll(left)
            }
        }
        if (!model.loaded || !restored) {
            model.loaded = true
            model.autosaveId = memoId
            autosaveRow?.let { repo.getMemo(it) }?.takeIf { !it.isDeleted }?.let { own ->
                model.autosaveId = own.identifier
                model.resources.addAll(own.resources)
                model.seen = Seen.of(own).let { it.copy(mark = seenMark ?: it.mark, visibility = seenVisibility ?: it.visibility) }
            }
            val row = memoId?.let { repo.getMemo(it) }
            when {
                row != null -> {
                    model.baseline = row
                    model.resources.clear()
                    model.resources.addAll(row.resources)
                    model.seen = Seen.of(row).let { if (restored) it.copy(mark = seenMark ?: it.mark, visibility = seenVisibility ?: it.visibility) else it }
                    if (!restored) {
                        location = row.location
                        text = TextFieldValue(row.content, TextRange(row.content.length))
                        visibility = row.visibility
                        // Changes kept when the app lock closed this editor last time.
                        if (editDraftKey != null) {
                            val kept = c.settings.draft(editDraftKey)
                            if (kept.content.isNotEmpty() || kept.files.isNotEmpty()) {
                                // Files added then are still unsaved: "Discard" takes them out again.
                                model.baseline = row.copy(resources = row.resources.filter { it.identifier !in kept.files })
                                text = TextFieldValue(kept.content, TextRange(kept.content.length))
                                location = kept.location
                                kept.from?.let { from -> model.seen = model.seen?.copy(mark = from) }
                                c.settings.clearDraft(editDraftKey)
                                toast(context.getString(R.string.editor_restored))
                            }
                        }
                    }
                }
                fromShare -> {
                    val share = c.inbox.takeShare()
                    if (share != null && !restored) {
                        text = TextFieldValue(share.text, TextRange(share.text.length))
                        uploadAll(share.images)
                    }
                }
                initialText != null && !restored -> text = TextFieldValue(initialText, TextRange(initialText.length))
                usesDraft -> {
                    c.arriving?.join()
                    val draft = c.settings.draft(accountKey)
                    if (!restored) {
                        text = TextFieldValue(draft.content, TextRange(draft.content.length))
                        location = draft.location
                    }
                    if (fresh) model.resources.addAll(repo.filesOf(draft.files).filter { it.memoId.isNullOrBlank() })
                }
            }
        }
        restored = true
        initialized = true
        delay(250)
        runCatching { focus.requestFocus() }
    }

    KeepTypingWhenTurned(focus)

    // Autosave: every change is written (the newest one waits for the previous write).
    LaunchedEffect(initialized, autosave, text.text, visibility, location, model.resources.size) {
        if (!initialized || !autosave || exiting) return@LaunchedEffect
        if (model.autosaveId == null && text.text.isEmpty() && model.resources.isEmpty()) return@LaunchedEffect
        if (untouchedExisting()) return@LaunchedEffect
        dirty = true
        runCatching { model.autosave(repo, text.text, visibility, location) }
        if (model.autosaveId != memoId) autosaveRow = model.autosaveId
    }

    // Leaving the app mid-edit: push autosaved changes now, or keep the draft.
    DisposableEffect(lifecycleOwner, autosave) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !exiting && initialized) {
                if (autosave && dirty) {
                    c.appScope.launch { runCatching { model.flushAutosave(repo, text.text, visibility, location) } }
                } else if (!autosave && usesDraft) {
                    c.keepDraft(accountKey, draft())
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Closing a new memo without posting keeps it as a draft for next time. Changes to an existing memo are kept
    // too when another editor opens on top (a share), in case this one doesn't come back.
    DisposableEffect(Unit) {
        onDispose {
            if (initialized && !exiting) {
                keepVoice()
                // (Also when nothing is left of it: then the draft goes.)
                if (usesDraft && !autosave) c.keepDraft(accountKey, draft()) else if (memoId != null) keep()
            }
        }
    }

    BackHandler { exit() }

    val canSubmit = initialized && !busy && (text.text.isNotBlank() || model.resources.isNotEmpty())

    // There the bar and the two rows of buttons would leave no room for the text; they are back once the keyboard is closed.
    val onlyText = keyboardOnItsSide()

    Column(Modifier.fillMaxSize().imePadding()) {
        if (onlyText) Spacer(Modifier.statusBarsPadding()) else CtrlBackBar(
            stringResource(if (isEdit) R.string.editor_edit_title else R.string.new_memo),
            onBack = ::exit,
            backIcon = Icons.Outlined.Close,
            backLabel = stringResource(R.string.close),
        ) {
            Button(
                onClick = ::submit,
                enabled = canSubmit,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CtrlColors.Accent,
                    contentColor = CtrlColors.OnAccent,
                    disabledContainerColor = CtrlColors.Raised,
                    disabledContentColor = CtrlColors.Inactive,
                ),
                contentPadding = PaddingValues(horizontal = 18.dp),
                modifier = Modifier.padding(start = 8.dp, end = 8.dp).heightIn(min = 44.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = CtrlColors.OnAccent)
                else Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(18.dp))
                Text(stringResource(if (isEdit) R.string.save else R.string.post), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter)) {
            TextField(
                value = text,
                onValueChange = { updated ->
                    // Enter on a list item continues the list.
                    if (updated.text.length == text.text.length + 1 && updated.selection.collapsed &&
                        updated.selection.start > 0 && updated.text[updated.selection.start - 1] == '\n' &&
                        text.selection.collapsed
                    ) {
                        continueList(text)?.let {
                            text = it
                            return@TextField
                        }
                    }
                    text = updated
                },
                placeholder = { Text(stringResource(R.string.editor_placeholder)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                textStyle = MaterialTheme.typography.bodyLarge,
                shape = RoundedCornerShape(22.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = CtrlColors.Surface,
                    unfocusedContainerColor = CtrlColors.Surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = CtrlColors.AccentText,
                    focusedPlaceholderColor = CtrlColors.Muted,
                    unfocusedPlaceholderColor = CtrlColors.Muted,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp)
                    .heightIn(min = 220.dp)
                    .border(1.dp, CtrlColors.Outline, RoundedCornerShape(22.dp))
                    .focusRequester(focus),
            )
            val images = model.resources.filter { it.isImage }
            val files = model.resources.filterNot { it.isImage }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                ImageGrid(images, onRemove = { r -> removeResource(c, model, r, autosave) })
                AttachmentChips(files, onRemove = { r -> removeResource(c, model, r, autosave) })
                location?.let { LocationRow(it, onClick = { showLocation = true }) }
            }
        }

        if (!onlyText) {
            HorizontalDivider(color = CtrlColors.Divider)
            // Formatting
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                FormatText(stringResource(R.string.format_h1)) { text = applyFormat(text, MarkdownFormat.H1) }
                FormatText(stringResource(R.string.format_h2)) { text = applyFormat(text, MarkdownFormat.H2) }
                FormatText(stringResource(R.string.format_h3)) { text = applyFormat(text, MarkdownFormat.H3) }
                ToolButton(Icons.Outlined.FormatBold, stringResource(R.string.format_bold)) { text = applyFormat(text, MarkdownFormat.BOLD) }
                ToolButton(Icons.Outlined.FormatItalic, stringResource(R.string.format_italic)) { text = applyFormat(text, MarkdownFormat.ITALIC) }
                ToolButton(Icons.Outlined.FormatStrikethrough, stringResource(R.string.format_strikethrough)) { text = applyFormat(text, MarkdownFormat.STRIKETHROUGH) }
                ToolButton(Icons.Outlined.Code, stringResource(R.string.format_code)) { text = applyFormat(text, MarkdownFormat.CODE) }
                ToolButton(Icons.Outlined.FormatQuote, stringResource(R.string.format_quote)) { text = applyFormat(text, MarkdownFormat.QUOTE) }
                ToolButton(Icons.AutoMirrored.Outlined.FormatListBulleted, stringResource(R.string.format_bullets)) { text = applyFormat(text, MarkdownFormat.BULLET) }
                ToolButton(Icons.Outlined.FormatListNumbered, stringResource(R.string.format_numbers)) { text = applyFormat(text, MarkdownFormat.NUMBERED) }
            }
            // Content
            Row(
                Modifier.fillMaxWidth().background(CtrlColors.Surface).topDivider(CtrlColors.Outline).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        ToolButton(Icons.Outlined.Tag, stringResource(R.string.editor_tag)) {
                            if (tags.isEmpty()) text = replaceSelection(text, "#") else showTags = true
                        }
                        CtrlDropdownMenu(expanded = showTags, onDismissRequest = { showTags = false }) {
                            CtrlDropdownMenuItem(stringResource(R.string.editor_new_tag), onClick = {
                                showTags = false
                                text = replaceSelection(text, "#")
                            })
                            tags.forEach { t ->
                                CtrlDropdownMenuItem("#$t", onClick = {
                                    showTags = false
                                    text = replaceSelection(text, "#$t ")
                                })
                            }
                        }
                    }
                    ToolButton(Icons.Outlined.CheckBox, stringResource(R.string.editor_task)) { text = toggleTask(text) }
                    ToolButton(Icons.Outlined.Image, stringResource(R.string.editor_add_pictures)) {
                        AppLock.expectReturn()
                        pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    ToolButton(Icons.Outlined.PhotoCamera, stringResource(R.string.editor_take_photo)) { launchCamera() }
                    ToolButton(Icons.Outlined.Attachment, stringResource(R.string.editor_attach_file)) {
                        AppLock.expectReturn()
                        pickFile.launch(arrayOf("*/*"))
                    }
                    ToolButton(Icons.Outlined.Mic, stringResource(R.string.editor_voice)) { showVoice = true }
                    if (s.remote.supportsLocation) ToolButton(Icons.Outlined.LocationOn, stringResource(R.string.editor_location)) { showLocation = true }
                }
                // Who can see a memo only means something on a server.
                if (!s.account.isLocal) TextButton(onClick = { showVisibility = true }, shape = RoundedCornerShape(14.dp)) {
                    Icon(visibility.icon, null, Modifier.size(18.dp), tint = CtrlColors.AccentText)
                    Text(visibility.label.uppercase(), style = CtrlType.MonoStrong, color = CtrlColors.AccentText, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }

    if (showVoice) VoiceRecorderDialog(voice, onDismiss = { showVoice = false }) { uri -> uploadAll(listOf(uri)) }

    if (showVisibility) {
        val options = buildList {
            add(MemoVisibility.PRIVATE)
            add(MemoVisibility.PROTECTED)
            add(MemoVisibility.PUBLIC)
            if (visibility == MemoVisibility.SPACE || model.baseline?.visibility == MemoVisibility.SPACE) add(MemoVisibility.SPACE)
        }.map { it to stringResource(R.string.editor_visibility_option, it.label, stringResource(it.descriptionShort())) }
        ChoiceSheet(stringResource(R.string.editor_visibility_title), options, visibility, onDismiss = { showVisibility = false }) {
            visibility = it
            showVisibility = false
        }
    }

    if (showLocation) {
        LocationDialog(location, onConfirm = {
            location = it
            showLocation = false
        }, onDismiss = { showLocation = false })
    }

    if (showExitDialog) {
        if (isEdit) {
            CtrlAlertDialog(
                onDismissRequest = { showExitDialog = false },
                title = { Text(stringResource(R.string.editor_save_changes_title)) },
                text = { Text(stringResource(R.string.editor_save_changes_body)) },
                confirmButton = { TextButton(onClick = { showExitDialog = false; submit() }) { Text(stringResource(R.string.save)) } },
                dismissButton = {
                    TextButton(onClick = {
                        showExitDialog = false
                        discard()
                    }) { Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error) }
                },
            )
        } else {
            CtrlAlertDialog(
                onDismissRequest = { showExitDialog = false },
                title = { Text(stringResource(if (usesDraft) R.string.editor_keep_draft_title else R.string.editor_post_title)) },
                text = {
                    Text(
                        stringResource(if (usesDraft) R.string.editor_keep_draft_body else R.string.editor_post_body),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showExitDialog = false
                        if (usesDraft) keepDraft() else submit()
                    }) { Text(stringResource(if (usesDraft) R.string.editor_keep_draft else R.string.post)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showExitDialog = false
                        discard()
                    }) { Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error) }
                },
            )
        }
    }
}

@StringRes
private fun MemoVisibility.descriptionShort(): Int = when (this) {
    MemoVisibility.PRIVATE -> R.string.visibility_private_short
    MemoVisibility.PROTECTED -> R.string.visibility_protected_short
    MemoVisibility.PUBLIC -> R.string.visibility_public_short
    MemoVisibility.SPACE -> R.string.visibility_space_short
}

private fun removeResource(c: AppContainer, model: EditorModel, r: ResourceEntity, autosave: Boolean) {
    model.resources.removeAll { it.identifier == r.identifier }
    // A saved memo keeps its files until it's saved without them (or right away with autosave).
    if (r.memoId == null || autosave) c.appScope.launch { runCatching { c.repo.deleteResource(r.identifier) } }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, label, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun FormatText(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.size(width = 48.dp, height = 40.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Text(label, style = CtrlType.MonoStrong, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Keeps the editor text across Android recreating the screen, but only up to [MAX_SAVED_TEXT]
 * characters: Android refuses saved state of about 1 MB and crashes the app when it's left. A longer
 * memo is still kept by its draft or autosave.
 */
private const val MAX_SAVED_TEXT = 100_000

private val LimitedTextSaver: Saver<TextFieldValue, Any> = Saver(
    save = { value -> if (value.text.length > MAX_SAVED_TEXT) null else with(TextFieldValue.Saver) { save(value) } },
    restore = { saved -> TextFieldValue.Saver.restore(saved) },
)

private val LocationSaver: Saver<MemoLocation?, Any> = Saver(
    save = { it?.let { l -> arrayListOf<Any>(l.placeholder, l.latitude, l.longitude) } },
    restore = { saved -> (saved as? List<*>)?.let { MemoLocation(it[0] as String, it[1] as Double, it[2] as Double) } },
)

/** Turning the phone moves the page to the other layout, and that closes the keyboard: if it was open, it opens again. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun KeepTypingWhenTurned(focus: FocusRequester) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val open = androidx.compose.foundation.layout.WindowInsets.isImeVisible
    val turned = androidx.compose.ui.platform.LocalConfiguration.current.orientation
    var before by remember { mutableStateOf(turned) }
    // Stays true for a moment after the keyboard closes: at a turn it closes first.
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (!open) delay(1_000)
        typing = open
    }
    LaunchedEffect(turned) {
        if (turned == before) return@LaunchedEffect
        before = turned
        if (!typing) return@LaunchedEffect
        delay(300)
        // The text box still counts as focused, but no longer gets what is typed: it has to be focused anew.
        focusManager.clearFocus(force = true)
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
}
