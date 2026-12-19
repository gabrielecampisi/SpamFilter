package com.spamfilter.app.domain

import android.telecom.PhoneAccountHandle
import java.security.MessageDigest

/** Stable on the same device/account; never use the raw account identifier in the history. */
object LineProtection {
    fun key(handle: PhoneAccountHandle?): String? = handle?.let {
        key(it.componentName.flattenToString(), it.id)
    }
    fun key(component: String, account: String): String =
        MessageDigest.getInstance("SHA-256").digest("$component\u0000$account".toByteArray())
            .joinToString("") { "%02x".format(it) }
    fun label(key: String) = "Linea " + key.take(6).uppercase()

    /** Line options only strengthen protection; they never bypass a global spam rule. */
    fun restrict(global: Boolean, mode: String, option: String): Boolean =
        global || mode == "strict" && option in setOf("foreign", "unverified", "private") ||
            mode == "contacts" && option == "noncontacts"
}
