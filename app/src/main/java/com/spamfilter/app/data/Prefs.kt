package com.spamfilter.app.data
import com.spamfilter.app.domain.ProtectionProfile

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context, private val temporarySecrets: Map<String, String> = emptyMap()) {
    val appContext = context.applicationContext
    private val sp: SharedPreferences =
        appContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    init {
        if (temporarySecrets.isEmpty()) migrateCredentials()
    }

    /** Migra le vecchie chiavi in chiaro nel formato cifrato Android Keystore. */
    private fun migrateCredentials() {
        val secretKeys = listOf(
            "quietto_key", "phoneblock_token", "ipqs_key",
            "twilio_sid", "twilio_token", "captain_key", "callfilter_key"
        )
        val editor = sp.edit()
        var changed = false
        for (k in secretKeys) {
            val raw = sp.getString(k, "") ?: ""
            if (raw.isNotEmpty() && !CredentialStore.isEncrypted(raw)) {
                runCatching { CredentialStore.encrypt(appContext, raw) }.onSuccess {
                    editor.putString(k, it)
                    changed = true
                }
            }
        }
        if (changed) editor.apply()
    }

    private fun getSecret(name: String): String {
        temporarySecrets[name]?.let { return cleanKey(it) }
        val raw = sp.getString(name, "") ?: ""
        if (raw.isEmpty()) return ""
        return cleanKey(CredentialStore.decrypt(appContext, raw))
    }

    private fun setSecret(name: String, value: String) {
        val clean = cleanKey(value)
        val encrypted = runCatching { if (clean.isEmpty()) "" else CredentialStore.encrypt(appContext, clean) }.getOrNull() ?: return
        sp.edit().putString(name, encrypted).apply()
    }

    var wizardDone: Boolean
        get() = sp.getBoolean("wizard_done", false)
        set(v) = sp.edit().putBoolean("wizard_done", v).apply()

    var dismissedSuggestions: Set<String>
        get() = sp.getStringSet("dismissed_suggestions", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("dismissed_suggestions", v.toSet()).apply()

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

    var monitorOnly: Boolean
        get() = sp.getBoolean("monitor_only", false)
        set(v) = sp.edit().putBoolean("monitor_only", v).apply()

    var callbackProtection: Boolean
        get() = sp.getBoolean("callback_protection", true)
        set(v) = sp.edit().putBoolean("callback_protection", v).apply()

    var callbackAllowRepeats: Boolean
        get() = sp.getBoolean("callback_allow_repeats", true)
        set(v) = sp.edit().putBoolean("callback_allow_repeats", v).apply()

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

    fun markCustom() {
        profile = ProtectionProfile.CUSTOM.id
    }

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

    /** Controllo online: richiede consenso esplicito e attivazione. */
    var onlineLookup: Boolean
        get() = sp.getBoolean("online_lookup", false)
        set(v) = sp.edit().putBoolean("online_lookup", v).apply()

    /** Consenso esplicito all'invio del numero chiamante ai provider online. */
    var onlineConsent: Boolean
        get() = sp.getBoolean(
            "online_consent",
            // Utenti esistenti che avevano già attivato il controllo online.
            sp.contains("online_lookup") && sp.getBoolean("online_lookup", false)
        )
        set(v) = sp.edit().putBoolean("online_consent", v).apply()

    var privacyNotifications: Boolean
        get() = sp.getBoolean("privacy_notifications", false)
        set(v) = sp.edit().putBoolean("privacy_notifications", v).apply()

    var themeMode: String
        get() = sp.getString("theme_mode", "system") ?: "system"
        set(v) = sp.edit().putString("theme_mode", v).apply()

    // ---- Profilo programmato (con gestione mezzanotte) ----
    var scheduleEnabled: Boolean
        get() = sp.getBoolean("schedule_enabled", false)
        set(v) = sp.edit().putBoolean("schedule_enabled", v).apply()

    var scheduleStart: Int
        get() = sp.getInt("schedule_start", 23 * 60)
        set(v) = sp.edit().putInt("schedule_start", v.coerceIn(0, 1439)).apply()

    var scheduleEnd: Int
        get() = sp.getInt("schedule_end", 7 * 60)
        set(v) = sp.edit().putInt("schedule_end", v.coerceIn(0, 1439)).apply()

    var scheduleProfile: String
        get() = sp.getString("schedule_profile", ProtectionProfile.MONITOR.id) ?: ProtectionProfile.MONITOR.id
        set(v) = sp.edit().putString("schedule_profile", v).apply()

    var quiettoKey: String
        get() = getSecret("quietto_key")
        set(v) = setSecret("quietto_key", v)

    var phoneblockToken: String
        get() = getSecret("phoneblock_token")
        set(v) = setSecret("phoneblock_token", v)

    var ipqsKey: String
        get() = getSecret("ipqs_key")
        set(v) = setSecret("ipqs_key", v)

    var twilioSid: String
        get() = getSecret("twilio_sid")
        set(v) = setSecret("twilio_sid", v)

    var twilioToken: String
        get() = getSecret("twilio_token")
        set(v) = setSecret("twilio_token", v)

    var captainKey: String
        get() = getSecret("captain_key")
        set(v) = setSecret("captain_key", v)

    var callfilterKey: String
        get() = getSecret("callfilter_key")
        set(v) = setSecret("callfilter_key", v)

    /** Ultimo errore di download del database offline CallFilter (vuoto = nessun errore). */
    var callfilterOfflineLastError: String
        get() = sp.getString("callfilter_offline_error", "") ?: ""
        set(v) = sp.edit().putString("callfilter_offline_error", v.take(120)).apply()

    var callfilterOfflineCheckedAt: Long
        get() = sp.getLong("callfilter_offline_checked_at", 0L)
        set(v) = sp.edit().putLong("callfilter_offline_checked_at", v).apply()

    /** Numero di voci nell'archivio CallFilter offline (0 = non calcolato). */
    var callfilterOfflineCount: Int
        get() = sp.getInt("callfilter_offline_count", 0)
        set(v) = sp.edit().putInt("callfilter_offline_count", v).apply()

    var callfilterOfflineCountAt: Long
        get() = sp.getLong("callfilter_offline_count_at", 0L)
        set(v) = sp.edit().putLong("callfilter_offline_count_at", v).apply()

    /** URL del database offline CallFilter. Vuoto = URL predefinito. */
    var callfilterOfflineUrl: String
        get() = sp.getString("callfilter_offline_url", "") ?: ""
        set(v) = sp.edit().putString("callfilter_offline_url", v.trim()).apply()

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

    /** I servizi che possono generare costi sono disattivati di default. */
    fun isServiceEnabled(service: OnlineService): Boolean =
        sp.getBoolean("service_enabled_${service.id}", service !in PAID_SERVICES)

    fun setServiceEnabled(service: OnlineService, enabled: Boolean) {
        sp.edit().putBoolean("service_enabled_${service.id}", enabled).apply()
    }

    /** Soglia minima di rischio online per rifiutare una chiamata. */
    var minRejectRisk: String
        get() = sp.getString("min_reject_risk", "PROBABLE_SPAM") ?: "PROBABLE_SPAM"
        set(v) = sp.edit().putString("min_reject_risk", v).apply()

    /** Per i casi incerti: false = consenti, true = silenzia invece di rifiutare. */
    var uncertainSilence: Boolean
        get() = sp.getBoolean("uncertain_silence", false)
        set(v) = sp.edit().putBoolean("uncertain_silence", v).apply()

    var wifiOnlySync: Boolean
        get() = sp.getBoolean("wifi_only_sync", false)
        set(v) = sp.edit().putBoolean("wifi_only_sync", v).apply()

    // ---- Diagnostica provider ----
    fun providerRequests(id: String): Int = sp.getInt("diag_${id}_requests", 0)
    fun providerTotalMs(id: String): Long = sp.getLong("diag_${id}_total_ms", 0L)
    fun providerLastCheck(id: String): Long = sp.getLong("diag_${id}_last_check", 0L)
    fun providerFailures(id: String): Int = sp.getInt("diag_${id}_failures", 0)
    fun providerOpenUntil(id: String): Long = sp.getLong("diag_${id}_open_until", 0L)
    fun providerLastError(id: String): String = sp.getString("diag_${id}_last_error", "") ?: ""
    fun setProviderFailures(id: String, value: Int) =
        sp.edit().putInt("diag_${id}_failures", value).apply()
    fun setProviderOpenUntil(id: String, value: Long) =
        sp.edit().putLong("diag_${id}_open_until", value).apply()
    fun setProviderLastError(id: String, value: String) =
        sp.edit().putString("diag_${id}_last_error", value).apply()
    fun recordProviderCall(id: String, requests: Int, totalMs: Long, lastCheck: Long) {
        sp.edit()
            .putInt("diag_${id}_requests", requests)
            .putLong("diag_${id}_total_ms", totalMs)
            .putLong("diag_${id}_last_check", lastCheck)
            .apply()
    }

    fun currentQuiettoCount(): Int {
        val m = android.text.format.DateFormat.format("yyyy-MM", System.currentTimeMillis()).toString()
        if (quiettoMonth != m) {
            quiettoMonth = m
            quiettoCount = 0
        }
        return quiettoCount
    }

    // ---- Fonti di sincronizzazione ----
    fun reserveQuiettoRequest(): Boolean = synchronized(quotaLock) {
        val count = currentQuiettoCount()
        if (count >= QUIETTO_MONTHLY_LIMIT) false else {
            quiettoCount = count + 1
            true
        }
    }

    fun isSourceEnabled(id: String): Boolean = sp.getBoolean("source_enabled_$id", true)
    fun setSourceEnabled(id: String, enabled: Boolean) {
        sp.edit().putBoolean("source_enabled_$id", enabled).apply()
    }

    var greylistEnabled: Boolean
        get() = sp.getBoolean("greylist_enabled", false)
        set(v) = sp.edit().putBoolean("greylist_enabled", v).apply()

    fun lineMode(key: String?): String = if (key == null) "global" else sp.getString("line_mode_$key", "global") ?: "global"
    fun setLineMode(key: String, mode: String) {
        require(mode in setOf("global", "strict", "contacts"))
        sp.edit().putString("line_mode_$key", mode).apply()
    }
    fun lineLabel(key: String): String = sp.getString("line_label_$key", null)
        ?.takeIf { it.isNotBlank() } ?: com.spamfilter.app.domain.LineProtection.label(key)
    fun setLineLabel(key: String, name: String) {
        sp.edit().putString("line_label_$key", name.trim().take(40)).apply()
    }
    fun noteLine(key: String) { if (!sp.contains("line_seen_$key")) sp.edit().putBoolean("line_seen_$key", true).apply() }
    fun seenLines(): List<String> = sp.all.keys.filter { it.startsWith("line_seen_") }
        .map { it.removePrefix("line_seen_") }.filter { it.matches(Regex("[0-9a-f]{64}")) }.sorted()

    // Solo preferenze portabili; i consensi e le identità SIM restano legati al dispositivo.
    private val portableBools get() = setOf("wildcards","ignore_contacts","show_contact_name","notify_blocked",
        "block_non_contacts","block_unverified","block_foreign","protection_enabled","monitor_only",
        "callback_protection","callback_allow_repeats","quiet_hours_enabled","sms_screening","block_private",
        "silence_blocked","privacy_notifications","schedule_enabled","uncertain_silence","wifi_only_sync","greylist_enabled")
    private val portableInts get() = setOf("quiet_start","quiet_end","auto_cleanup_days","schedule_start","schedule_end","sync_hours","quietto_count")
    private val portableStrings get() = setOf("profile","theme_mode","schedule_profile","callfilter_offline_url","db_url","service_order","min_reject_risk","quietto_month","db_updated_at")
    private val secretKeys get() = setOf("quietto_key","phoneblock_token","ipqs_key","twilio_sid","twilio_token","captain_key","callfilter_key")
    private fun portableBoolean(k: String) = k in portableBools || k.matches(Regex("(source|service)_enabled_[A-Za-z0-9_.:-]{1,100}"))
    internal fun backupValues(): Map<String, Any> = buildMap {
        for ((key, value) in sp.all) {
            when {
                portableBoolean(key) && value is Boolean -> put(key, value)
                key in portableInts && value is Int -> put(key, value)
                key in portableStrings && value is String -> put(key, value)
            }
        }
        for (key in secretKeys) {
            val raw = sp.getString(key, "").orEmpty()
            val plain = getSecret(key)
            check(raw.isEmpty() || plain.isNotEmpty()) { "Una credenziale non è decifrabile sul dispositivo" }
            put(key, plain)
        }
    }
    internal fun prepareBackupValues(values: Map<String, Any>): Map<String, Any> = values.mapValues { (key, value) ->
        when {
            key in secretKeys && value is String -> if (value.isEmpty()) "" else CredentialStore.encrypt(appContext, value)
            portableBoolean(key) && value is Boolean -> value
            key in portableInts && value is Int -> value
            key in portableStrings && value is String -> value
            else -> error("Preferenza backup non valida")
        }
    }
    /** Preserve raw settings for compensation if either storage commit fails. */
    internal fun backupRestoreRollback(): () -> Unit {
        val affected: (String) -> Boolean = { key ->
            portableBoolean(key) || key in portableInts || key in portableStrings || key in secretKeys ||
                key in setOf("online_lookup", "online_consent", "pause_until", "expecting_until")
        }
        val original = sp.all.filterKeys(affected)
        return {
            val edit = sp.edit()
            sp.all.keys.filter(affected).forEach { edit.remove(it) }
            for ((key, value) in original) when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is String -> edit.putString(key, value)
            }
            check(edit.commit()) { "Ripristino impostazioni precedenti non riuscito" }
        }
    }

    internal fun restoreBackupValues(values: Map<String, Any>) {
        val edit = sp.edit()
        sp.all.keys.filter { portableBoolean(it) || it in portableInts || it in portableStrings || it in secretKeys }.forEach { edit.remove(it) }
        for ((key, value) in values) when (value) {
            is String -> edit.putString(key, value)
            is Boolean -> edit.putBoolean(key, value)
            is Int -> edit.putInt(key, value)
        }
        // Richiedi nuovamente consenso: il file non autorizza la trasmissione dei numeri.
        edit.putBoolean("online_lookup", false).putBoolean("online_consent", false)
        edit.remove("pause_until").remove("expecting_until")
        check(edit.commit()) { "Salvataggio impostazioni non riuscito" }
    }

    companion object {
        private val quotaLock = Any()
        /** URL facoltativo di un feed aggiuntivo (testo o JSON). Vuoto = nessuno. */
        const val DEFAULT_URL = ""
        const val QUIETTO_MONTHLY_LIMIT = 950
        val PAID_SERVICES = setOf(
            OnlineService.IPQUALITYSCORE,
            OnlineService.TWILIO,
            OnlineService.CAPTAINVERIFY
        )

        /** Rimuove spazi, a capo e tab introdotti copiando/incollando le chiavi. */
        fun cleanKey(value: String): String = value.filterNot { it.isWhitespace() }
    }
}
