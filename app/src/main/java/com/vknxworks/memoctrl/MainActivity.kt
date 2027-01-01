package com.vknxworks.memoctrl

import kotlinx.coroutines.launch
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import com.vknxworks.memoctrl.ui.components.ScreenPrivacy
import com.vknxworks.memoctrl.ui.components.WindowPrivacy
import com.vknxworks.memoctrl.ui.lock.AppLock
import com.vknxworks.memoctrl.ui.lock.AppLockGate
import com.vknxworks.memoctrl.ui.nav.AppRoot
import com.vknxworks.memoctrl.ui.nav.SettingsUnreadableScreen
import com.vknxworks.memoctrl.ui.theme.MemoCtrlTheme

class MainActivity : ComponentActivity() {
    private val newFile = com.vknxworks.memoctrl.data.files.NewFileAsked()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        newFile.restore(savedInstanceState)
        // Edge to edge; the bar icons follow the phone's dark/light setting (set again below when it changes).
        enableEdgeToEdge()
        val c = container
        handledIntents = savedInstanceState?.getStringArrayList("handled_intents").orEmpty()
        if (savedInstanceState == null || isNewIntent(intent)) {
            markHandled(intent)
            handleIntent(intent)
        }
        setContent {
            val settings by c.settings.settings.collectAsStateWithLifecycle()
            // MainActivity handles uiMode changes itself, so switch the bar icons here when the phone's theme flips:
            // light icons on the dark theme, dark icons on the light one.
            val dark = isSystemInDarkTheme()
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            // "Hide in screenshots" (off by default); always on for signing in and the lock and PIN screens.
            val covered = (settings.appLock && !c.vault.enabled) || (c.vault.enabled && !AppLock.unlocked) || AppLock.request != null
            val secure = settings.hideScreenshots || covered || ScreenPrivacy.forced > 0 || c.settings.unreadable.collectAsStateWithLifecycle().value
            // "Hide in recent apps" (off by default). With the app lock on, Recents always shows a blank
            // card: a preview there would show your memos without the PIN.
            WindowPrivacy(this, secure, hideRecents = settings.hideRecents || settings.appLock || c.vault.enabled)
            MemoCtrlTheme(settings.theme, settings.dynamicColor, dark = dark) {
                // Without its settings the app can't even know how it should look or whether it was being locked.
                val noSettings by c.settings.unreadable.collectAsStateWithLifecycle()
                if (noSettings) SettingsUnreadableScreen() else AppLockGate { AppRoot() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        markHandled(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    // Intents already taken, kept across process death: a task whose process Android ended in the background comes
    // back with the intent that reopened it (a notification, a shortcut, a link) as its own, and that one must be
    // taken; one taken before the process ended must not be taken twice. Only a hash of each is kept.
    private var handledIntents: List<String> = emptyList()

    private fun intentKey(i: android.content.Intent): String {
        val raw = listOf(i.action, i.dataString, i.type, i.extras?.keySet()?.sorted()?.joinToString(",") { k -> "$k=${i.extras?.get(k)}" })
            .joinToString("|")
        return java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun isNewIntent(i: android.content.Intent?): Boolean =
        i?.action != null && i.action != android.content.Intent.ACTION_MAIN && intentKey(i) !in handledIntents

    private fun markHandled(i: android.content.Intent?) {
        if (i != null) handledIntents = (handledIntents - intentKey(i) + intentKey(i)).takeLast(10)
    }

    override fun onSaveInstanceState(outState: android.os.Bundle) {
        super.onSaveInstanceState(outState)
        newFile.save(outState)
        outState.putStringArrayList("handled_intents", ArrayList(handledIntents))
    }

    /** Turns a share or shortcut into something the main screen opens. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        // Another app can send anything: a broken extra must not crash MemoCtrl, it's just ignored.
        val action = runCatching { parseIntent(intent) }.getOrNull()
        if (action != null) container.inbox.pending.value = action
    }

    private fun parseIntent(intent: Intent): PendingAction? =
        when (intent.action) {
            ACTION_NEW_MEMO -> PendingAction.NewMemo
            Intent.ACTION_SEND -> {
                val text = listOfNotNull(
                    intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() && intent.type == "text/plain" },
                    intent.getStringExtra(Intent.EXTRA_TEXT),
                ).joinToString("\n")
                val image = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.takeIf { intent.type?.startsWith("image/") == true && isShareable(it) }
                PendingAction.Share(text, listOfNotNull(image))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val images = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                PendingAction.Share(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty(), images.filterNotNull().filter(::isShareable))
            }
            else -> null
        }

    /**
     * Only content another app actually shares: never a file path, and never a link back to MemoCtrl's
     * own files (another app could otherwise make MemoCtrl attach its own private files to a memo).
     */
    private fun isShareable(uri: Uri): Boolean {
        if (uri.scheme != "content") return false
        // "content://0@<authority>" still reaches <authority> (the number is a user id), so look past it.
        val authority = uri.authority?.substringAfterLast('@')?.takeIf { it.isNotBlank() } ?: return false
        return !authority.startsWith(packageName)
    }

    companion object {
        const val ACTION_NEW_MEMO = "com.vknxworks.memoctrl.NEW_MEMO"
    }

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        newFile.opened(intent)
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = newFile.result(data) ?: return
        val app = applicationContext
        container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // The sign-in can't be opened: that page stands in place of the whole app, so nothing is there to write the file.
            if (container.settings.known() == null || container.sessions.cantOpen()) {
                com.vknxworks.memoctrl.data.files.ChosenFile.deleteIfEmpty(app.contentResolver, uri)
            }
        }
    }
}
