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

    var protectionEnabled: Boolean
        get() = sp.getBoolean("protection_enabled", true)
        set(v) = sp.edit().putBoolean("protection_enabled", v).apply()

    var callbackProtection: Boolean
        get() = sp.getBoolean("callback_protection", true)
        set(v) = sp.edit().putBoolean("callback_protection", v).apply()

    var expectingUntil: Long
        get() = sp.getLong("expecting_until", 0L)
        set(v) = sp.edit().putLong("expecting_until", v).apply()

    var quietHoursEnabled: Boolean
        get() = sp.getBoolean("quiet_hours_enabled", false)
        set(v) = sp.edit().putBoolean("quiet_hours_enabled", v).apply()

    var quietStart: Int
        get() = sp.getInt("quiet_start", 22 * 60)
        set(v) = sp.edit().putInt("quiet_start", v).apply()

    var quietEnd: Int
        get() = sp.getInt("quiet_end", 7 * 60)
        set(v) = sp.edit().putInt("quiet_end", v).apply()

    var profile: String
        get() = sp.getString("profile", "recommended") ?: "recommended"
        set(v) = sp.edit().putString("profile", v).apply()

    var autoCleanupDays: Int
        get() = sp.getInt("auto_cleanup_days", 0)
        set(v) = sp.edit().putInt("auto_cleanup_days", v).apply()

    var smsScreening: Boolean
        get() = sp.getBoolean("sms_screening", true)
        set(v) = sp.edit().putBoolean("sms_screening", v).apply()

    var blockPrivate: Boolean
        get() = sp.getBoolean("block_private", false)
        set(v) = sp.edit().putBoolean("block_private", v).apply()

    var silenceBlocked: Boolean
        get() = sp.getBoolean("silence_blocked", false)
        set(v) = sp.edit().putBoolean("silence_blocked", v).apply()

    var onlineLookup: Boolean
        get() = sp.getBoolean("online_lookup", true)
        set(v) = sp.edit().putBoolean("online_lookup", v).apply()

    var quiettoKey: String
        get() = cleanKey(sp.getString("quietto_key", "") ?: "")
        set(v) = sp.edit().putString("quietto_key", cleanKey(v)).apply()

    var phoneblockToken: String
        get() = cleanKey(sp.getString("phoneblock_token", "") ?: "")
        set(v) = sp.edit().putString("phoneblock_token", cleanKey(v)).apply()

    var ipqsKey: String
        get() = cleanKey(sp.getString("ipqs_key", "") ?: "")
        set(v) = sp.edit().putString("ipqs_key", cleanKey(v)).apply()

    var twilioSid: String
        get() = cleanKey(sp.getString("twilio_sid", "") ?: "")
        set(v) = sp.edit().putString("twilio_sid", cleanKey(v)).apply()

    var twilioToken: String
        get() = cleanKey(sp.getString("twilio_token", "") ?: "")
        set(v) = sp.edit().putString("twilio_token", cleanKey(v)).apply()

    var captainKey: String
        get() = cleanKey(sp.getString("captain_key", "") ?: "")
        set(v) = sp.edit().putString("captain_key", cleanKey(v)).apply()

    var callfilterKey: String
        get() = cleanKey(sp.getString("callfilter_key", "") ?: "")
        set(v) = sp.edit().putString("callfilter_key", cleanKey(v)).apply()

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

    var serviceOrder: List<OnlineService>
        get() {
            val raw = sp.getString("service_order", "") ?: ""
            val saved = raw.split(',')
                .mapNotNull { OnlineService.fromId(it) }
                .distinct()
            return saved + OnlineService.defaultOrder.filter { it !in saved }
        }
        set(v) = sp.edit().putString(
            "service_order",
            v.distinct().joinToString(",") { it.id }
        ).apply()

    fun isServiceEnabled(service: OnlineService): Boolean =
        sp.getBoolean("service_enabled_${service.id}", true)

    fun setServiceEnabled(service: OnlineService, enabled: Boolean) {
        sp.edit().putBoolean("service_enabled_${service.id}", enabled).apply()
    }

    companion object {
        /** URL facoltativo di un feed aggiuntivo (testo o JSON). Vuoto = nessuno. */
        const val DEFAULT_URL = ""

        /** Rimuove spazi, a capo e tab introdotti copiando/incollando le chiavi. */
        fun cleanKey(value: String): String = value.filterNot { it.isWhitespace() }
    }
}
