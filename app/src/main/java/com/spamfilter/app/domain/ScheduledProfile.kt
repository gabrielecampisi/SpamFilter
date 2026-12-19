package com.spamfilter.app.domain
import com.spamfilter.app.data.Prefs

import java.util.Calendar

/**
 * Profilo programmato con ora locale del dispositivo.
 * Gestisce correttamente le fasce che attraversano la mezzanotte
 * e segue l'ora legale perché usa l'ora locale di Calendar.
 */
object ScheduledProfile {
    fun isActive(nowMinutes: Int, startMinutes: Int, endMinutes: Int): Boolean {
        if (startMinutes == endMinutes) return false
        val now = ((nowMinutes % 1440) + 1440) % 1440
        val start = ((startMinutes % 1440) + 1440) % 1440
        val end = ((endMinutes % 1440) + 1440) % 1440
        return if (start < end) {
            now in start until end
        } else {
            now >= start || now < end
        }
    }

    fun currentMinutes(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    /** Valori del profilo attivo in questo momento, oppure null se nessun profilo è programmato. */
    fun activeValues(prefs: Prefs, nowMinutes: Int = currentMinutes()): ProfileValues? {
        if (!prefs.scheduleEnabled) return null
        if (!isActive(nowMinutes, prefs.scheduleStart, prefs.scheduleEnd)) return null
        val profile = ProtectionProfile.fromId(prefs.scheduleProfile)
        return Profiles.values(profile)
    }
}
