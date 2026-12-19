package com.spamfilter.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.spamfilter.app.data.DownloadMonitor
import com.spamfilter.app.data.DownloadPhase
import java.util.Locale

@Composable
fun DownloadProgressPanel(onlyArchives: Boolean = false) {
    val transfers by DownloadMonitor.state.collectAsState()
    val items = transfers.values.filter { !onlyArchives || it.id.startsWith("cf_") }
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(item.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(when (item.phase) {
                        DownloadPhase.QUEUED -> "In coda"
                        DownloadPhase.DOWNLOADING -> item.progress?.let { "${(it * 100).toInt()}%" } ?: "In corso"
                        DownloadPhase.VERIFYING -> "Verifica archivio"
                        DownloadPhase.COMPLETE -> "Completato"
                        DownloadPhase.FAILED -> "Errore"
                    }, style = MaterialTheme.typography.labelMedium,
                        color = if (item.phase == DownloadPhase.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when (item.phase) {
                    DownloadPhase.DOWNLOADING -> {
                        val progress = item.progress
                        if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    DownloadPhase.VERIFYING -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    DownloadPhase.COMPLETE -> LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth())
                    else -> Unit
                }
                if (item.bytes > 0) Text(
                    String.format(Locale.getDefault(), "%.2f MB", item.bytes / 1048576.0) +
                        if (item.total > 0) String.format(Locale.getDefault(), " / %.2f MB", item.total / 1048576.0) else "",
                    style = MaterialTheme.typography.bodySmall)
                item.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
