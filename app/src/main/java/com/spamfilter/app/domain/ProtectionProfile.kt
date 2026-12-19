package com.spamfilter.app.domain
import com.spamfilter.app.data.Prefs

/**
 * Profili di protezione. Ogni profilo imposta in modo deterministico
 * tutte le opzioni che gli appartengono, senza ereditare valori residui.
 */
enum class ProtectionProfile(val id: String, val title: String) {
    RECOMMENDED("recommended", "Consigliato"),
    STRICT("strict", "Massima protezione"),
    CONTACTS("contacts", "Solo contatti"),
    MONITOR("monitor", "Solo monitoraggio"),
    OFF("off", "Disattivato"),
    CUSTOM("personalizzato", "Personalizzato");

    companion object {
        fun fromId(id: String): ProtectionProfile = when (id.trim().lowercase()) {
            "recommended" -> RECOMMENDED
            "strict" -> STRICT
            "contacts" -> CONTACTS
            "monitor" -> MONITOR
            "off" -> OFF
            "custom", "personalizzato" -> CUSTOM
            else -> RECOMMENDED
        }

        val selectable: List<ProtectionProfile> =
            listOf(RECOMMENDED, STRICT, CONTACTS, MONITOR, OFF, CUSTOM)

        val ordered: List<ProtectionProfile> =
            listOf(RECOMMENDED, STRICT, CONTACTS, MONITOR, OFF, CUSTOM)
    }
}

data class ProfileValues(
    val protectionEnabled: Boolean,
    val monitorOnly: Boolean,
    val ignoreContacts: Boolean,
    val blockNonContacts: Boolean,
    val blockForeign: Boolean,
    val blockUnverified: Boolean,
    val blockPrivate: Boolean,
    val silenceBlocked: Boolean,
    val callbackProtection: Boolean,
    val callbackAllowRepeats: Boolean,
    val quietHoursEnabled: Boolean
)

object Profiles {
    fun values(profile: ProtectionProfile): ProfileValues? = when (profile) {
        ProtectionProfile.RECOMMENDED -> ProfileValues(
            protectionEnabled = true,
            monitorOnly = false,
            ignoreContacts = true,
            blockNonContacts = false,
            blockForeign = false,
            blockUnverified = false,
            blockPrivate = false,
            silenceBlocked = false,
            callbackProtection = true,
            callbackAllowRepeats = true,
            quietHoursEnabled = false
        )
        ProtectionProfile.STRICT -> ProfileValues(
            protectionEnabled = true,
            monitorOnly = false,
            ignoreContacts = true,
            blockNonContacts = false,
            blockForeign = true,
            blockUnverified = true,
            blockPrivate = true,
            silenceBlocked = false,
            callbackProtection = true,
            callbackAllowRepeats = true,
            quietHoursEnabled = false
        )
        ProtectionProfile.CONTACTS -> ProfileValues(
            protectionEnabled = true,
            monitorOnly = false,
            ignoreContacts = true,
            blockNonContacts = true,
            blockForeign = false,
            blockUnverified = false,
            blockPrivate = false,
            silenceBlocked = false,
            callbackProtection = true,
            callbackAllowRepeats = true,
            quietHoursEnabled = false
        )
        ProtectionProfile.MONITOR -> ProfileValues(
            protectionEnabled = true,
            monitorOnly = true,
            ignoreContacts = true,
            blockNonContacts = false,
            blockForeign = false,
            blockUnverified = false,
            blockPrivate = false,
            silenceBlocked = false,
            callbackProtection = true,
            callbackAllowRepeats = true,
            quietHoursEnabled = false
        )
        ProtectionProfile.OFF -> ProfileValues(
            protectionEnabled = false,
            monitorOnly = false,
            ignoreContacts = false,
            blockNonContacts = false,
            blockForeign = false,
            blockUnverified = false,
            blockPrivate = false,
            silenceBlocked = false,
            callbackProtection = false,
            callbackAllowRepeats = false,
            quietHoursEnabled = false
        )
        ProtectionProfile.CUSTOM -> null
    }

    fun apply(profile: ProtectionProfile, prefs: Prefs) {
        val v = values(profile) ?: return
        prefs.protectionEnabled = v.protectionEnabled
        prefs.monitorOnly = v.monitorOnly
        prefs.ignoreContacts = v.ignoreContacts
        prefs.blockNonContacts = v.blockNonContacts
        prefs.blockForeign = v.blockForeign
        prefs.blockUnverified = v.blockUnverified
        prefs.blockPrivate = v.blockPrivate
        prefs.silenceBlocked = v.silenceBlocked
        prefs.callbackProtection = v.callbackProtection
        prefs.callbackAllowRepeats = v.callbackAllowRepeats
        prefs.quietHoursEnabled = v.quietHoursEnabled
        prefs.profile = profile.id
    }
}
