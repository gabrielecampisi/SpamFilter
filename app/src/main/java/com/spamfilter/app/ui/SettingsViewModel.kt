package com.spamfilter.app.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.lifecycle.AndroidViewModel
import com.spamfilter.app.data.FeedSource
import com.spamfilter.app.data.ImportPreview
import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.ServiceTestResult
import com.spamfilter.app.data.reputation.ReputationRisk
import com.spamfilter.app.domain.ProtectionProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.properties.ReadWriteProperty

data class SettingsUiState(
    val wildcards: Boolean = false,
    val online: Boolean = false,
    val quiettoKey: String = "",
    val phoneblockToken: String = "",
    val ipqsKey: String = "",
    val twilioSid: String = "",
    val twilioToken: String = "",
    val captainKey: String = "",
    val callfilterKey: String = "",
    val callfilterOfflineUrl: String = "",
    val ignoreContacts: Boolean = false,
    val showName: Boolean = false,
    val notify: Boolean = false,
    val blockNonContacts: Boolean = false,
    val blockUnverified: Boolean = false,
    val blockForeign: Boolean = false,
    val smsScreening: Boolean = false,
    val protectionEnabled: Boolean = false,
    val monitorOnly: Boolean = false,
    val callbackProtection: Boolean = false,
    val callbackAllowRepeats: Boolean = false,
    val profile: String = ProtectionProfile.CUSTOM.id,
    val expectingUntil: Long = 0L,
    val expectingChoice: String = "off",
    val quietHoursEnabled: Boolean = false,
    val quietStartText: String = "00:00",
    val quietEndText: String = "00:00",
    val autoCleanupDays: String = "0",
    val showProtectionTest: Boolean = false,
    val selectedSection: Int = -1,
    val showProfileInfo: Boolean = false,
    val blockPrivate: Boolean = false,
    val silenceBlocked: Boolean = false,
    val hours: String = "24",
    val url: String = "",
    val pendingContactSetting: String? = null,
    val confirmClear: Boolean = false,
    val clearing: Boolean = false,
    val testing: Boolean = false,
    val importingDb: Boolean = false,
    val testResults: List<ServiceTestResult>? = null,
    val serviceOrder: List<OnlineService> = emptyList(),
    val disabledServices: Set<OnlineService> = emptySet(),
    val minRejectRisk: ReputationRisk = ReputationRisk.PROBABLE_SPAM,
    val uncertainSilence: Boolean = false,
    val wifiOnly: Boolean = false,
    val sourcesVersion: Int = 0,
    val importPreview: ImportPreview? = null,
    val pendingDeleteSource: FeedSource? = null,
    val showConsentDialog: Boolean = false,
    val scheduleEnabled: Boolean = false,
    val scheduleStartText: String = "00:00",
    val scheduleEndText: String = "00:00",
    val scheduleProfile: String = ProtectionProfile.RECOMMENDED.id,
    val privacyNotif: Boolean = false,
    val themeMode: String = "system",
    val simOpen: Boolean = false,
    val simNumber: String = "",
    val simResult: String? = null,
    val diagOpen: Boolean = false,
    val apkWorking: Boolean = false,
    val apkLines: List<String> = emptyList()
)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)

    private fun readSettings() = SettingsUiState(
            wildcards = prefs.wildcards,
            online = prefs.onlineLookup,
            quiettoKey = prefs.quiettoKey,
            phoneblockToken = prefs.phoneblockToken,
            ipqsKey = prefs.ipqsKey,
            twilioSid = prefs.twilioSid,
            twilioToken = prefs.twilioToken,
            captainKey = prefs.captainKey,
            callfilterKey = prefs.callfilterKey,
            callfilterOfflineUrl = prefs.callfilterOfflineUrl,
            ignoreContacts = prefs.ignoreContacts,
            showName = prefs.showContactName,
            notify = prefs.notifyBlocked,
            blockNonContacts = prefs.blockNonContacts,
            blockUnverified = prefs.blockUnverified,
            blockForeign = prefs.blockForeign,
            smsScreening = prefs.smsScreening,
            protectionEnabled = prefs.protectionEnabled,
            monitorOnly = prefs.monitorOnly,
            callbackProtection = prefs.callbackProtection,
            callbackAllowRepeats = prefs.callbackAllowRepeats,
            profile = ProtectionProfile.fromId(prefs.profile).id,
            expectingUntil = prefs.expectingUntil,
            quietHoursEnabled = prefs.quietHoursEnabled,
            quietStartText = "%02d:%02d".format(prefs.quietStart / 60, prefs.quietStart % 60),
            quietEndText = "%02d:%02d".format(prefs.quietEnd / 60, prefs.quietEnd % 60),
            autoCleanupDays = prefs.autoCleanupDays.toString(),
            blockPrivate = prefs.blockPrivate,
            silenceBlocked = prefs.silenceBlocked,
            hours = prefs.syncHours.toString(),
            url = prefs.dbUrl,
            serviceOrder = prefs.serviceOrder,
            disabledServices = OnlineService.values().filter { !prefs.isServiceEnabled(it) }.toSet(),
            minRejectRisk = ReputationRisk.fromId(prefs.minRejectRisk),
            uncertainSilence = prefs.uncertainSilence,
            wifiOnly = prefs.wifiOnlySync,
            scheduleEnabled = prefs.scheduleEnabled,
            scheduleStartText = "%02d:%02d".format(prefs.scheduleStart / 60, prefs.scheduleStart % 60),
            scheduleEndText = "%02d:%02d".format(prefs.scheduleEnd / 60, prefs.scheduleEnd % 60),
            scheduleProfile = prefs.scheduleProfile,
            privacyNotif = prefs.privacyNotifications,
            themeMode = prefs.themeMode
        )
    private val _state = MutableStateFlow(readSettings())
    fun reload() { _state.value = readSettings().copy(selectedSection = _state.value.selectedSection) }
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    fun update(transform: (SettingsUiState) -> SettingsUiState) {
        _state.update(transform)
    }

    @Composable
    fun <T> bind(
        selector: (SettingsUiState) -> T,
        setter: (SettingsUiState, T) -> SettingsUiState
    ): ReadWriteProperty<Any?, T> = bindState(state, { update(it) }, selector, setter)
}
