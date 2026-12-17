package com.spamfilter.app.data

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var wizardDone: Boolean
        get() = sp.getBoolean("wizard_done", false)
        set(v) = sp.edit().putBoolean("wizard_done", v).apply()

    var wildcards: Boolean
        get() = sp.getBoolean("wildcards", true)
        set(v) = sp.edit().putBoolean("wildcards", v).apply()

    var ignoreContacts: Boolean
        get() = sp.getBoolean("ignore_contacts", false)
        set(v) = sp.edit().putBoolean("ignore_contacts", v).apply()

    var showContactName: Boolean
        get() = sp.getBoolean("show_contact_name", true)
        set(v) = sp.edit().putBoolean("show_contact_name", v).apply()

    var notifyBlocked: Boolean
        get() = sp.getBoolean("notify_blocked", true)
        set(v) = sp.edit().putBoolean("notify_blocked", v).apply()

    var blockNonContacts: Boolean
        get() = sp.getBoolean("block_non_contacts", false)
        set(v) = sp.edit().putBoolean("block_non_contacts", v).apply()

    var blockUnverified: Boolean
        get() = sp.getBoolean("block_unverified", false)
        set(v) = sp.edit().putBoolean("block_unverified", v).apply()

    var blockForeign: Boolean
        get() = sp.getBoolean("block_foreign", false)
        set(v) = sp.edit().putBoolean("block_foreign", v).apply()

    var onlineLookup: Boolean
        get() = sp.getBoolean("online_lookup", true)
        set(v) = sp.edit().putBoolean("online_lookup", v).apply()

    var quiettoKey: String
        get() = sp.getString("quietto_key", "") ?: ""
        set(v) = sp.edit().putString("quietto_key", v.trim()).apply()

    var phoneblockToken: String
        get() = sp.getString("phoneblock_token", "") ?: ""
        set(v) = sp.edit().putString("phoneblock_token", v.trim()).apply()

    var ipqsKey: String
        get() = sp.getString("ipqs_key", "") ?: ""
        set(v) = sp.edit().putString("ipqs_key", v.trim()).apply()

    var twilioSid: String
        get() = sp.getString("twilio_sid", "") ?: ""
        set(v) = sp.edit().putString("twilio_sid", v.trim()).apply()

    var twilioToken: String
        get() = sp.getString("twilio_token", "") ?: ""
        set(v) = sp.edit().putString("twilio_token", v.trim()).apply()

    var captainKey: String
        get() = sp.getString("captain_key", "") ?: ""
        set(v) = sp.edit().putString("captain_key", v.trim()).apply()

    var quiettoCount: Int
        get() = sp.getInt("quietto_count", 0)
        set(v) = sp.edit().putInt("quietto_count", v).apply()

    var quiettoMonth: String
        get() = sp.getString("quietto_month", "") ?: ""
        set(v) = sp.edit().putString("quietto_month", v).apply()

    var pauseUntil: Long
        get() = sp.getLong("pause_until", 0L)
        set(v) = sp.edit().putLong("pause_until", v).apply()

    var syncHours: Int
        get() = sp.getInt("sync_hours", 6).coerceIn(1, 48)
        set(v) = sp.edit().putInt("sync_hours", v.coerceIn(1, 48)).apply()

    var dbUrl: String
        get() = sp.getString("db_url", DEFAULT_URL) ?: DEFAULT_URL
        set(v) = sp.edit().putString("db_url", v.trim()).apply()

    var dbUpdatedAt: String
        get() = sp.getString("db_updated_at", "") ?: ""
        set(v) = sp.edit().putString("db_updated_at", v).apply()

    var dbCount: Int
        get() = sp.getInt("db_count", 0)
        set(v) = sp.edit().putInt("db_count", v).apply()

    companion object {
        /** URL facoltativo di un feed aggiuntivo (testo o JSON). Vuoto = nessuno. */
        const val DEFAULT_URL = ""
    }
}
