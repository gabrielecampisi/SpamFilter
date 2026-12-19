package com.spamfilter.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class DownloadPhase { QUEUED, DOWNLOADING, VERIFYING, COMPLETE, FAILED }

data class DownloadItem(
    val id: String,
    val name: String,
    val phase: DownloadPhase = DownloadPhase.QUEUED,
    val bytes: Long = 0,
    val total: Long = -1,
    val error: String? = null
) {
    val progress: Float? get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else null
}

/** Process-wide state: every screen sees the same individual transfers. */
object DownloadMonitor {
    private val transfers = MutableStateFlow<Map<String, DownloadItem>>(emptyMap())
    val state = transfers.asStateFlow()

    fun queue(id: String, name: String) = transfers.update { it + (id to DownloadItem(id, name)) }
    fun progress(id: String, bytes: Long = 0, total: Long = -1) = transfers.update { map ->
        val item = map[id] ?: return@update map
        map + (id to item.copy(phase = DownloadPhase.DOWNLOADING, bytes = bytes, total = total))
    }
    fun verifying(id: String) = transfers.update { map ->
        val item = map[id] ?: return@update map
        map + (id to item.copy(phase = DownloadPhase.VERIFYING))
    }
    fun failPending(ids: Collection<String>, error: String) = transfers.update { map ->
        map.mapValues { (id, item) ->
            if (id in ids && item.phase in setOf(DownloadPhase.QUEUED, DownloadPhase.DOWNLOADING, DownloadPhase.VERIFYING))
                item.copy(phase = DownloadPhase.FAILED, error = error)
            else item
        }
    }

    fun finish(id: String, ok: Boolean, error: String? = null) = transfers.update { map ->
        val item = map[id] ?: return@update map
        map + (id to item.copy(phase = if (ok) DownloadPhase.COMPLETE else DownloadPhase.FAILED, error = error))
    }
}
