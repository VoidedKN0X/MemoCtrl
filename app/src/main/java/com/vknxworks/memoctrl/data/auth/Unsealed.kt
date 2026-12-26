package com.vknxworks.memoctrl.data.auth

import com.vknxworks.memoctrl.data.lock.LockVault

/**
 * [plain], the saved text without the phone's encryption, also without the app lock's. Null: it can't be opened (null went in),
 * or it is sealed and the app is locked. It takes the text and not a way to read it, so that nothing is read twice.
 */
internal inline fun unsealed(plain: String?, open: (String) -> String?): String? =
    if (plain != null && LockVault.isSealed(plain)) open(plain) else plain
