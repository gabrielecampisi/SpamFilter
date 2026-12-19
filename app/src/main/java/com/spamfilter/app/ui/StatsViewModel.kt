package com.spamfilter.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spamfilter.app.data.DetailedStats
import com.spamfilter.app.data.Db
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StatsUiState(
    val loading: Boolean = true,
    val detailed: DetailedStats = DetailedStats(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    val daily: List<Pair<String, Int>> = emptyList(),
    val topNumbers: List<Pair<String, Int>> = emptyList(),
    val reasons: List<Pair<String, Int>> = emptyList(),
    val smsSuspicious: Int = 0,
    val hourly: List<Pair<String, Int>> = emptyList(),
    val lines: List<Triple<String, Int, Int>> = emptyList()
)

class StatsViewModel : ViewModel() {
    private val _state = MutableStateFlow(StatsUiState())
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    private var job: kotlinx.coroutines.Job? = null
    fun load(context: Context, days: Int = 30) {
        val app = context.applicationContext
        job?.cancel()
        _state.value = StatsUiState()
        job = viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                val db = Db.get(app)
                val now = System.currentTimeMillis()
                val since = java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                    add(java.util.Calendar.DAY_OF_YEAR, -(days - 1))
                }.timeInMillis
                StatsUiState(
                    loading = false,
                    detailed = db.detailedStats(since),
                    daily = db.dailyBlockedCounts(days.coerceAtMost(14)),
                    topNumbers = db.topBlockedNumbers(5, since),
                    reasons = db.statsByReason(since).take(5),
                    smsSuspicious = db.smsStats(since),
                    hourly = db.hourlyBlockedCounts(since),
                    lines = db.lineStats(since)
                )
            }
            _state.value = data
        }
    }
}
