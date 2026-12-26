package com.vknxworks.memoctrl.ui.nav

import androidx.compose.runtime.collectAsState
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.container
import com.vknxworks.memoctrl.data.db.MemoDatabase
import com.vknxworks.memoctrl.ui.components.ConfirmDialog
import com.vknxworks.memoctrl.ui.components.CtrlButton
import com.vknxworks.memoctrl.ui.components.CtrlSecondaryButton
import com.vknxworks.memoctrl.ui.components.friendlyMessage
import com.vknxworks.memoctrl.ui.lock.AppLock
import com.vknxworks.memoctrl.ui.lock.findActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The memos on the phone can't be read. A new database only when the user asks for it, and never over the old one. */
@Composable
fun MemosUnreadableScreen(problem: MemoDatabase.Problem) {
    val c = LocalContext.current.container
    val local = c.sessions.active.collectAsState().value?.account?.isLocal == true
    UnreadableScreen(
        title = R.string.memos_unreadable_title,
        body = stringResource(if (problem.damaged) R.string.memos_unreadable_body else R.string.memos_unreadable_now),
        tryAgain = { c.db.check(expected = c.sessions.accounts.value.isNotEmpty()) },
        start = R.string.memos_unreadable_new.takeIf { problem.damaged },
        startBody = if (local) R.string.memos_unreadable_new_local else R.string.memos_unreadable_new_body,
        startOver = { c.startNewDatabase() },
    )
}

@Composable
fun AccountsUnreadableScreen() {
    val c = LocalContext.current.container
    UnreadableScreen(
        title = R.string.accounts_unreadable_title,
        body = stringResource(R.string.accounts_unreadable_body),
        tryAgain = { c.sessions.readAgain() },
        start = R.string.accounts_unreadable_new,
        startBody = R.string.accounts_unreadable_new_body,
        startOver = { c.sessions.startWithoutAccounts() },
    )
}

@Composable
fun SettingsUnreadableScreen() {
    val context = LocalContext.current
    val c = context.container
    UnreadableScreen(
        title = R.string.settings_unreadable_title,
        body = stringResource(R.string.settings_unreadable_body),
        tryAgain = { c.settings.readAgain() },
        start = R.string.settings_unreadable_new,
        startBody = R.string.settings_unreadable_new_body,
        // Whether the lock was being set up is in this file too, so the phone's owner confirms it.
        asOwner = true,
        startOver = { withContext(Dispatchers.IO) { c.settings.startOver() } },
    )
}

@Composable
private fun UnreadableScreen(
    @StringRes title: Int,
    body: String,
    tryAgain: suspend () -> Unit,
    @StringRes start: Int?,
    @StringRes startBody: Int,
    asOwner: Boolean = false,
    startOver: suspend () -> Unit,
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.friendlyMessage()
            } finally {
                busy = false
            }
        }
    }
    BackHandler { activity?.moveTaskToBack(true) }
    // Takes every touch: the pages are still under it.
    Surface(Modifier.fillMaxSize().pointerInput(Unit) {}, color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(32.dp), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 400.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.error)
                Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
                val still = stringResource(R.string.unreadable_still)
                CtrlButton(
                    stringResource(R.string.unreadable_try_again),
                    onClick = { run { tryAgain(); kotlinx.coroutines.delay(600); error = still } },
                    Modifier.fillMaxWidth(),
                    enabled = !busy,
                )
                if (start != null) CtrlSecondaryButton(stringResource(start), onClick = { asking = true }, Modifier.fillMaxWidth(), enabled = !busy)
            }
        }
    }
    if (asking && start != null) ConfirmDialog(stringResource(start), stringResource(startBody), stringResource(start), onDismiss = { asking = false }) {
        asking = false
        if (asOwner && AppLock.screenLockSet(context)) {
            activity?.let { a -> AppLock.screenLockAuthenticate(a, onCancel = {}, title = start) { e -> if (e == null) run(startOver) else error = e } }
        } else run(startOver)
    }
}
