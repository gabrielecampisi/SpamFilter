package com.spamfilter.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StatusUiState(
    val dbCount: Int = 0,
    val offlineCount: Int = 0,
    val smsSuspicious: Int = 0,
    val daily: List<Pair<String, Int>> = emptyList(),
    val topNumbers: List<Pair<String, Int>> = emptyList(),
    val reasons: List<Pair<String, Int>> = emptyList()
)

class StatusViewModel : ViewModel() {
    private val _state = MutableStateFlow(StatusUiState())
    val state: StateFlow<StatusUiState> = _state.asStateFlow()

    fun load(context: Context) {
        val app = context.applicationContext
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                val db = Db.get(app)
                val prefs = Prefs(app)
                val now = System.currentTimeMillis()
                val count = db.spamCount()
                prefs.dbCount = count
                val offlineCount = if (prefs.isServiceEnabled(com.spamfilter.app.data.OnlineService.CALLFILTER)) {
                    com.spamfilter.app.data.providers.CallFilterOfflineDb.recordCount(app)
                } else 0
                StatusUiState(
                    dbCount = count,
                    offlineCount = offlineCount,
                    smsSuspicious = db.smsStats(now - 30L * 24 * 3600 * 1000),
                    daily = db.dailyBlockedCounts(7),
                    topNumbers = db.topBlockedNumbers(5),
                    reasons = db.statsByReason(now - 30L * 24 * 3600 * 1000)
                )
            }
            _state.value = data
        }
    }
}
