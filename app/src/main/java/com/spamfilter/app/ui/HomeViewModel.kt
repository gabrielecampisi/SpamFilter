package com.spamfilter.app.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spamfilter.app.data.CallEntry
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.domain.ProtectionStateEvaluator
import com.spamfilter.app.domain.ProtectionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

data class HomeUiState(
    val loading: Boolean = true,
    val protectionStatus: ProtectionStatus? = null,
    val protectionTitle: String = "",
    val protectionDescription: String = "",
    val warnings: List<String> = emptyList(),
    val paused: Boolean = false,
    val todayAnalyzed: Int = 0,
    val todayBlocked: Int = 0,
    val todaySilenced: Int = 0,
    val dbCount: Int = 0,
    val offlineCount: Int = 0,
    val updated: String = "",
    val enabledServices: Int = 0,
    val recent: List<CallEntry> = emptyList(),
    val dbUpdating: Boolean = false,
    val dbProgress: Float? = null,
    val dbProgressText: String = "",
    val dbUpdateMessage: String? = null
)

class HomeViewModel : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    fun load(context: Context) {
        val app = context.applicationContext
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                val prefs = Prefs(app)
                val db = Db.get(app)
                val now = System.currentTimeMillis()
                val roleManager = app.getSystemService(RoleManager::class.java)
                val hasRole = roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
                val hasContacts = app.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
                    PackageManager.PERMISSION_GRANTED
                val hasNotifications = Build.VERSION.SDK_INT < 33 ||
                    app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                val dbCount = db.spamCount()
                val offlineCount = if (prefs.isServiceEnabled(com.spamfilter.app.data.OnlineService.CALLFILTER)) {
                    com.spamfilter.app.data.providers.CallFilterOfflineDb.recordCount(app)
                } else 0
                val enabledServices = prefs.serviceOrder.count { prefs.isServiceEnabled(it) }
                val input = ProtectionStateEvaluator.screenInput(
                    prefs, hasRole, hasContacts, hasNotifications, dbCount, enabledServices
                )
                val ps = ProtectionStateEvaluator.evaluate(input, now)
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val today = db.detailedStats(cal.timeInMillis)
                HomeUiState(
                    loading = false,
                    protectionStatus = ps.status,
                    protectionTitle = ps.title,
                    protectionDescription = ps.description,
                    warnings = ps.warnings,
                    paused = prefs.pauseUntil > now,
                    todayAnalyzed = today.analyzed,
                    todayBlocked = today.blocked,
                    todaySilenced = today.silenced,
                    dbCount = dbCount,
                    offlineCount = offlineCount,
                    updated = prefs.dbUpdatedAt,
                    enabledServices = enabledServices,
                    recent = db.getCalls(5)
                )
            }
            _state.update { current -> data.copy(dbUpdating = current.dbUpdating, dbProgress = current.dbProgress, dbProgressText = current.dbProgressText, dbUpdateMessage = current.dbUpdateMessage) }
        }
    }

    fun togglePause(context: Context) {
        val prefs = Prefs(context.applicationContext)
        val now = System.currentTimeMillis()
        prefs.pauseUntil = if (prefs.pauseUntil > now) 0L else now + 3600_000L
        load(context)
    }

    /**
     * Aggiornamento manuale dalla Home: database locale (feed) + database
     * offline CallFilter (completo e delta). Mostra l'avanzamento.
     */
    fun updateDatabases(context: Context, onDone: () -> Unit) {
        if (_state.value.dbUpdating) return
        val app = context.applicationContext
        val network = app.getSystemService(android.net.ConnectivityManager::class.java)
        if (Prefs(app).wifiOnlySync && network?.isActiveNetworkMetered != false) {
            _state.update { it.copy(dbUpdateMessage = "Aggiornamento disponibile solo su una rete non a consumo") }
            return
        }
        _state.value = _state.value.copy(
            dbUpdating = true,
            dbProgress = null,
            dbProgressText = app.getString(com.spamfilter.app.R.string.home_db_progress_local),
            dbUpdateMessage = null
        )
        viewModelScope.launch {
            try {
                val message = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val prefs = Prefs(app)
                        val feed = async { com.spamfilter.app.data.SpamRepository.sync(app, prefs.dbUrl) }
                        val archives = if (prefs.isServiceEnabled(com.spamfilter.app.data.OnlineService.CALLFILTER)) async {
                            com.spamfilter.app.data.providers.CallFilterOfflineDb.updatePair(app)
                        } else null
                        val result = feed.await()
                        val archive = archives?.await()
                        val parts = mutableListOf(if (result.isSuccess) "Database locale aggiornato" else "Database locale: aggiornamento non riuscito")
                        if (archive != null) {
                            prefs.callfilterOfflineCheckedAt = System.currentTimeMillis()
                            prefs.callfilterOfflineLastError = (archive.error ?: archive.deltaError).orEmpty()
                            if (archive.mainUpdated) {
                                com.spamfilter.app.service.OfflineDbNotifier.cancel(app)
                                parts.add(if (archive.deltaUpdated) "CallFilter aggiornato" else "CallFilter completo aggiornato; delta non disponibile")
                            } else parts.add("CallFilter: ${archive.error ?: "errore"}")
                        }
                        parts.joinToString(" · ")
                    }
                }
                _state.update { it.copy(dbUpdateMessage = message) }
            } finally {
                _state.update { it.copy(dbUpdating = false) }
                load(app)
                onDone()
            }
        }
    }
}
