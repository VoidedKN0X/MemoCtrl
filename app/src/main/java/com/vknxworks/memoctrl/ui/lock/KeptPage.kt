package com.vknxworks.memoctrl.ui.lock

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext

/** What [KeptPage] needs from the app lock: is it on, and encrypting with the key that is wiped while locked. */
class PageSeal(val on: () -> Boolean, val seal: (String) -> String?, val open: (String) -> String?)

/**
 * After unlocking, the app shows the page you had open. While it is locked that page doesn't exist: nothing of it is
 * composed, and all that's kept is one text, encrypted with the vault key that locking wipes. It holds what the pages
 * keep with `rememberSaveable`: the open pages, how far you scrolled, what you typed.
 *
 * The same text is all that Android gets to keep for when it ends the app in the background, so nothing readable
 * leaves the app while the lock is on. The same in every Ctrl app; see [rememberKeptPage] and [Show].
 */
class KeptPage(
    private val lock: PageSeal,
    private val pack: (Map<String, List<Any?>>) -> String?,
    private val unpack: (String) -> Map<String, List<Any?>>?,
    kept: String? = null,
) {
    var kept: String? = kept
        private set
    private var page: SaveableStateRegistry? = null

    /** Writes down where you are. While locked there is no page, and what was written down stays. */
    fun keep() {
        val state = page?.performSave() ?: return
        val text = runCatching { pack(state) }.getOrNull()?.takeIf { it.length <= MAX_CHARS }
        kept = when {
            text == null -> null
            lock.on() -> lock.seal(text)?.let { SEALED + it }
            else -> PLAIN + text
        }
    }

    /** The app locks: call this while the vault key is still there. */
    fun locked() {
        keep()
        page = null
    }

    /** "Forgot PIN?": nothing is remembered. */
    fun forget() {
        page = null
        kept = null
    }

    /** The state for the pages that are about to show. [fresh]: something else asked for a page, start on the first one. */
    fun show(fresh: Boolean, canBeSaved: (Any) -> Boolean): SaveableStateRegistry {
        val restored = if (fresh) null else kept?.let(::read)
        kept = null
        return SaveableStateRegistry(restored, canBeSaved).also { page = it }
    }

    private fun read(text: String): Map<String, List<Any?>>? = runCatching {
        when {
            text.startsWith(SEALED) -> lock.open(text.removePrefix(SEALED))
            // Written before the lock was turned on: not used with the lock on.
            text.startsWith(PLAIN) && !lock.on() -> text.removePrefix(PLAIN)
            else -> null
        }?.let(unpack)
    }.getOrNull()

    companion object {
        /** The page of the open window, for the app lock. */
        var current: KeptPage? = null
            internal set

        private const val SEALED = "s"
        private const val PLAIN = "p"

        /** Android allows about 1 MB for everything an app leaves behind; more than this isn't kept. */
        const val MAX_CHARS = 300_000
    }
}

/** Call this at the top of the lock's gate, before anything that can leave the screen. */
@Composable
fun rememberKeptPage(lock: PageSeal): KeptPage {
    val context = LocalContext.current.applicationContext
    val stamp = remember { installStamp(context) }
    fun make(kept: String?) = KeptPage(lock, { packPage(it, stamp) }, { unpackPage(it, stamp, context.classLoader) }, kept)
    // Bytes, because Android writes text with two for each character.
    val saver = Saver<KeptPage, ByteArray>(
        save = { it.keep(); it.kept.orEmpty().toByteArray(Charsets.ISO_8859_1) },
        restore = { make(it.toString(Charsets.ISO_8859_1).ifEmpty { null }) },
    )
    val page = rememberSaveable(saver = saver) { make(null) }
    DisposableEffect(page) {
        KeptPage.current = page
        onDispose { if (KeptPage.current === page) KeptPage.current = null }
    }
    return page
}

/** Shows [content], the app's pages, as they were before locking. Only call it while unlocked. */
@Composable
fun KeptPage.Show(fresh: Boolean, content: @Composable () -> Unit) {
    val outer = LocalSaveableStateRegistry.current
    val state = remember(this) { show(fresh) { outer?.canBeSaved(it) ?: true } }
    CompositionLocalProvider(LocalSaveableStateRegistry provides state, content = content)
}

/** Another version of the app may not understand what this one wrote. */
private fun installStamp(context: Context): Long =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)

private const val STAMP = "kept_page_stamp"

private fun packPage(state: Map<String, List<Any?>>, stamp: Long): String {
    val bundle = Bundle()
    bundle.putLong(STAMP, stamp)
    // As Compose itself does it: the lists hold more than Parcelables, and Android writes them all the same.
    @Suppress("UNCHECKED_CAST")
    state.forEach { (key, values) -> bundle.putParcelableArrayList(key, ArrayList(values) as ArrayList<Parcelable?>) }
    val parcel = Parcel.obtain()
    try {
        bundle.writeToParcel(parcel, 0)
        return Base64.encodeToString(parcel.marshall(), Base64.NO_WRAP)
    } finally {
        parcel.recycle()
    }
}

private fun unpackPage(text: String, stamp: Long, loader: ClassLoader): Map<String, List<Any?>>? {
    val bytes = Base64.decode(text, Base64.NO_WRAP)
    val parcel = Parcel.obtain()
    try {
        parcel.unmarshall(bytes, 0, bytes.size)
        parcel.setDataPosition(0)
        val bundle = parcel.readBundle(loader) ?: return null
        if (bundle.getLong(STAMP) != stamp) return null
        @Suppress("DEPRECATION")
        return bundle.keySet().filter { it != STAMP }.associateWith { bundle.getParcelableArrayList<Parcelable>(it).orEmpty() }
    } finally {
        parcel.recycle()
    }
}
