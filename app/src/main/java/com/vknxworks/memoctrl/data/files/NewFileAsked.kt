package com.vknxworks.memoctrl.data.files

import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Remembers that Android's file page was opened for a new file. Android can end the app behind that page; when the
 * settings can't be read after that, the page that would write the file doesn't come back, and its empty file would be
 * left. Only a file asked for before the app was ended is given back by [result]: otherwise that page is still there.
 */
internal class NewFileAsked {
    private var asked = false
    private var before = false

    fun restore(state: Bundle?) {
        before = state?.getBoolean(KEY) == true
        asked = before
    }

    fun save(state: Bundle) = state.putBoolean(KEY, asked)

    /** Call it for every page that is opened for a result. */
    fun opened(intent: Intent) {
        asked = intent.action == Intent.ACTION_CREATE_DOCUMENT
        before = false
    }

    /** The new file chosen in [data], when it was asked for before the app was ended. */
    fun result(data: Intent?): Uri? {
        val uri = data?.data?.takeIf { before }
        asked = false
        before = false
        return uri
    }

    private companion object {
        const val KEY = "new_file_asked"
    }
}
