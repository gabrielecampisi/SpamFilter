package com.spamfilter.app.domain
import com.spamfilter.app.data.Prefs

enum class ProtectionStatus {
    ACTIVE,
    DISABLED,
    PAUSED,
    ROLE_MISSING,
    PARTIAL,
    PERMISSIONS_MISSING,
    DATABASE_UNAVAILABLE,
    ONLINE_ISSUES
}

data class ProtectionState(
    val status: ProtectionStatus,
    val title: String,
    val description: String,
    val warnings: List<String> = emptyList()
)

data class ProtectionInput(
    val protectionEnabled: Boolean,
    val monitorOnly: Boolean,
    val pauseUntil: Long,
    val hasRole: Boolean,
    val hasContactsPermission: Boolean,
    val hasNotificationPermission: Boolean,
    val dbCount: Int,
    val onlineEnabled: Boolean,
    val enabledServices: Int,
    val needsContacts: Boolean,
    val notifyBlocked: Boolean,
    val callfilterOfflineError: String = ""
)

object ProtectionStateEvaluator {
    fun evaluate(input: ProtectionInput, now: Long): ProtectionState {
        if (!input.protectionEnabled) {
            return ProtectionState(
                ProtectionStatus.DISABLED,
                "Protezione disattivata",
                "Hai disattivato la protezione. Le chiamate non vengono filtrate."
            )
        }
        if (input.pauseUntil > now) {
            return ProtectionState(
                ProtectionStatus.PAUSED,
                "Protezione in pausa",
                "Le chiamate non vengono filtrate fino alla riattivazione."
            )
        }
        if (!input.hasRole) {
            return ProtectionState(
                ProtectionStatus.ROLE_MISSING,
                "Ruolo filtro chiamate non assegnato",
                "Imposta SpamFilter come app di filtro chiamate predefinita."
            )
        }
        if (input.dbCount <= 0) {
            return ProtectionState(
                ProtectionStatus.DATABASE_UNAVAILABLE,
                "Protezione parziale",
                "Il database spam non è ancora disponibile. Scarica i dati dalle impostazioni.",
                listOf("Database spam vuoto")
            )
        }

        val permissionWarnings = ArrayList<String>()
        if (input.needsContacts && !input.hasContactsPermission) {
            permissionWarnings.add("Permesso contatti mancante: le regole sui contatti sono sospese")
        }
        if (input.notifyBlocked && !input.hasNotificationPermission) {
            permissionWarnings.add("Permesso notifiche mancante: i blocchi non vengono notificati")
        }
        if (permissionWarnings.isNotEmpty()) {
            return ProtectionState(
                ProtectionStatus.PERMISSIONS_MISSING,
                "Permessi mancanti",
                "La protezione continua, ma alcune funzioni non sono attive.",
                permissionWarnings
            )
        }

        val onlineWarnings = ArrayList<String>()
        if (input.onlineEnabled && input.enabledServices == 0) {
            onlineWarnings.add("Controllo online attivo, ma nessun servizio abilitato")
        }
        if (onlineWarnings.isNotEmpty()) {
            return ProtectionState(
                ProtectionStatus.ONLINE_ISSUES,
                "Protezione parziale",
                "La protezione locale è attiva, ma il controllo online non funziona.",
                onlineWarnings
            )
        }

        val extraWarnings = ArrayList<String>()
        if (input.callfilterOfflineError.isNotEmpty()) {
            extraWarnings.add("Database offline CallFilter non raggiungibile: ${input.callfilterOfflineError}")
        }

        return if (input.monitorOnly) {
            ProtectionState(
                ProtectionStatus.ACTIVE,
                "Monitoraggio attivo",
                "SpamFilter analizza le chiamate e le registra, senza rifiutarle.",
                extraWarnings
            )
        } else {
            ProtectionState(
                ProtectionStatus.ACTIVE,
                "Protezione attiva",
                "SpamFilter è l'app di filtro chiamate predefinita e filtra le chiamate in arrivo.",
                extraWarnings
            )
        }
    }

    fun screenInput(
        prefs: Prefs,
        hasRole: Boolean,
        hasContactsPermission: Boolean,
        hasNotificationPermission: Boolean,
        dbCount: Int,
        enabledServices: Int
    ): ProtectionInput = ProtectionInput(
        protectionEnabled = ScheduledProfile.activeValues(prefs)?.protectionEnabled ?: prefs.protectionEnabled,
        monitorOnly = ScheduledProfile.activeValues(prefs)?.monitorOnly ?: prefs.monitorOnly,
        pauseUntil = prefs.pauseUntil,
        hasRole = hasRole,
        hasContactsPermission = hasContactsPermission,
        hasNotificationPermission = hasNotificationPermission,
        dbCount = dbCount,
        onlineEnabled = prefs.onlineLookup,
        enabledServices = enabledServices,
        needsContacts = prefs.ignoreContacts || prefs.blockNonContacts || prefs.blockForeign ||
            prefs.blockUnverified || prefs.showContactName,
        notifyBlocked = prefs.notifyBlocked,
        callfilterOfflineError = if (prefs.isServiceEnabled(com.spamfilter.app.data.OnlineService.CALLFILTER)) {
            prefs.callfilterOfflineLastError
        } else ""
    )
}
