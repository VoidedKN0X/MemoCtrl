package com.vknxworks.memoctrl.data.auth

import com.vknxworks.memoctrl.data.api.ApiJson
import com.vknxworks.memoctrl.data.crypto.LastGood
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * A second copy of the saved accounts, for when the first can't be read. Exactly as they are in the settings, so
 * the logins in it are encrypted too. Outside every backup, like the settings.
 */
class AccountsCopy(file: File) {
    private val kept = LastGood(file, File(file.path + ".copy")) { parse(String(it)) != null }

    /** Without accounts, nothing of the ones before stays either. */
    fun write(text: String): Boolean = kept.write(text.toByteArray(), another = parse(text)?.isEmpty() == true)

    fun read(): String? = kept.read().bytes?.let { String(it) }

    companion object {
        /** The accounts in [text], or null when it can't be read. No text at all is no accounts. */
        fun parse(text: String?): List<Account>? =
            if (text == null) emptyList() else runCatching { ApiJson.decodeFromString(ListSerializer(Account.serializer()), text) }.getOrNull()
    }
}

/** What the saved accounts are, from the settings and from the second copy. */
data class AccountsRead(val list: List<Account>, val fromCopy: Boolean)

/** Null when neither can be read: that isn't "no accounts", and nothing may be written over them. */
fun readAccounts(stored: String?, copy: String?): AccountsRead? {
    val own = AccountsCopy.parse(stored)
    val second = copy?.let(AccountsCopy::parse)
    return when {
        // Signing out of the last account leaves an empty list behind, so none at all with accounts in the copy is a loss.
        stored == null && !second.isNullOrEmpty() -> AccountsRead(second, fromCopy = true)
        own != null -> AccountsRead(own, fromCopy = false)
        second != null -> AccountsRead(second, fromCopy = true)
        else -> null
    }
}
