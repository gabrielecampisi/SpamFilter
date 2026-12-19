package com.spamfilter.app.ui

import android.Manifest
import com.spamfilter.app.R
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spamfilter.app.data.CallEntry
import com.spamfilter.app.data.ContactUtils
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CallsUiState(
    val loading: Boolean = true,
    val calls: List<CallEntry> = emptyList(),
    val stats: Stats = Stats(0, 0, 0),
    val unknownNumbers: Set<String> = emptySet(),
    val pageSize: Int = 300
)

class CallsViewModel : ViewModel() {
    private val _state = MutableStateFlow(CallsUiState())
    val state: StateFlow<CallsUiState> = _state.asStateFlow()

    fun load(context: Context, days: Int, pageSize: Int = _state.value.pageSize) {
        val app = context.applicationContext
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                val db = Db.get(app)
                db.importFromCallLog(app)
                val list = db.getCalls(pageSize)
                val hasContacts = app.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
                    PackageManager.PERMISSION_GRANTED
                val unknown = if (hasContacts) {
                    list.asSequence().map { it.number }.distinct()
                        .filter { num -> num.isBlank() || ContactUtils.name(app, num) == null }
                        .toSet()
                } else {
                    list.asSequence().filter { it.name.isBlank() }.map { it.number }.toSet()
                }
                val since = if (days == 0) 0L else System.currentTimeMillis() - days * 24L * 3600_000L
                Triple(db.stats(since), list, unknown)
            }
            _state.value = _state.value.copy(
                loading = false,
                stats = res.first,
                calls = res.second,
                unknownNumbers = res.third,
                pageSize = pageSize
            )
        }
    }

    fun loadMore(context: Context, days: Int) {
        load(context, days, _state.value.pageSize + 300)
    }

    fun reportSpam(context: Context, number: String, onDone: () -> Unit) {
        val app = context.applicationContext
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                Db.get(app).addRule(number, app.getString(R.string.calls_label_user_report), "black")
            }
            onDone()
        }
    }

    fun reportNotSpam(context: Context, number: String, onDone: () -> Unit) {
        val app = context.applicationContext
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                Db.get(app).addRule(number, app.getString(R.string.calls_label_user_exception), "white")
            }
            onDone()
        }
    }
}
