package com.spamfilter.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spamfilter.app.R
import com.spamfilter.app.domain.ProtectionStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    refresh: Int,
    onOpenActivity: () -> Unit,
    onOpenStatus: () -> Unit,
    onChanged: () -> Unit,
    viewModel: HomeViewModel = viewModel()
) {
    val ctx = LocalContext.current
    val state by viewModel.state.collectAsState()

    LaunchedEffect(refresh) { viewModel.load(ctx) }
    var quickAction by remember { mutableStateOf<String?>(null) }
    var number by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var durationHours by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val prefs = remember { com.spamfilter.app.data.Prefs(ctx) }


    val statusColor = when (state.protectionStatus) {
        ProtectionStatus.ACTIVE -> BrandGreen
        ProtectionStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
        ProtectionStatus.PAUSED, ProtectionStatus.PARTIAL,
        ProtectionStatus.DATABASE_UNAVAILABLE, ProtectionStatus.ONLINE_ISSUES -> BrandAmber
        ProtectionStatus.ROLE_MISSING, ProtectionStatus.PERMISSIONS_MISSING -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(R.drawable.ic_shield), contentDescription = null,
                        modifier = Modifier.size(60.dp).align(Alignment.CenterHorizontally), tint = statusColor)
                    if (state.loading) {
                        Text(stringResource(R.string.home_loading), fontSize = 13.sp)
                    } else {
                        Text(
                            state.protectionTitle,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = statusColor,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                        Text(
                            state.protectionDescription,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.warnings.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                stringResource(R.string.home_warnings),
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            )
                            state.warnings.forEach { w ->
                                Text("• $w", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        Text("Profilo: " + com.spamfilter.app.domain.ProtectionProfile.fromId(prefs.profile).title, style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    if (state.protectionStatus == ProtectionStatus.ROLE_MISSING || state.protectionStatus == ProtectionStatus.DISABLED) onOpenStatus()
                                    else { viewModel.togglePause(ctx); onChanged() }
                                }
                            ) {
                                Text(
                                    when (state.protectionStatus) {
                                        ProtectionStatus.ROLE_MISSING, ProtectionStatus.DISABLED -> "Configura protezione"
                                        else -> if (state.paused) stringResource(R.string.home_resume) else stringResource(R.string.home_pause)
                                    }
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenStatus,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(R.string.home_open_status)) }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard(
                    stringResource(R.string.home_analyzed),
                    state.todayAnalyzed,
                    MaterialTheme.colorScheme.secondary,
                    Modifier.weight(1f),
                    icon = Icons.Filled.Call
                )
                StatCard(
                    stringResource(R.string.home_blocked),
                    state.todayBlocked,
                    MaterialTheme.colorScheme.error,
                    Modifier.weight(1f),
                    icon = Icons.Filled.Clear
                )
                StatCard("Silenziate", state.todaySilenced, BrandAmber, Modifier.weight(1f))

            }
        }

        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardTitle("Azioni rapide")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Verifica numero", "Blocca numero", "Consenti numero", "Chiamata attesa").forEach { label ->
                            OutlinedButton(onClick = { quickAction = label; number = ""; result = null; durationHours = 0 }) { Text(label) }
                        }
                    }
                    if (prefs.expectingUntil > System.currentTimeMillis()) Text("Chiamata attesa attiva fino alle " + formatTime(prefs.expectingUntil), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CardTitle(stringResource(R.string.home_db))
                    Text(
                        stringResource(R.string.home_numbers, formatCount(state.dbCount)),
                        fontSize = 13.sp
                    )
                    if (state.offlineCount > 0) {
                        Text(
                            stringResource(R.string.home_offline_numbers, formatCount(state.offlineCount)),
                            fontSize = 13.sp
                        )
                    }
                    Text(
                        stringResource(
                            R.string.home_updated,
                            state.updated.ifBlank { stringResource(R.string.home_no_db) }
                        ),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { viewModel.updateDatabases(ctx) { onChanged() } },
                        enabled = !state.dbUpdating,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Text("  " + stringResource(R.string.home_update_db))
                    }
                    DownloadProgressPanel()
                    if (!state.dbUpdateMessage.isNullOrBlank()) {
                        Text(state.dbUpdateMessage.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardTitle(stringResource(R.string.home_recent), icon = Icons.Filled.Call)
                    if (state.recent.isEmpty()) {
                        Text(
                            stringResource(R.string.home_no_calls),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.recent.forEach { call ->
                            val color = if (call.outcome == "blocked" || call.outcome == "silenced") {
                                MaterialTheme.colorScheme.error
                            } else MaterialTheme.colorScheme.primary
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        call.name.ifBlank { call.number.ifBlank { stringResource(R.string.ui_numero_privato) } },
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        formatDate(ctx, call.ts),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    outcomeLabel(ctx, call.outcome),
                                    fontSize = 11.sp,
                                    color = color,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenActivity,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = null)
                        Spacer(Modifier.height(0.dp))
                        Text("  " + stringResource(R.string.home_open_activity))
                    }
                }
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }
    quickAction?.let { action ->
        AlertDialog(
            onDismissRequest = { if (!checking) quickAction = null },
            title = { Text(action) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (action == "Chiamata attesa") {
                        listOf(15, 30, 60, 180).forEach { duration ->
                            OutlinedButton(onClick = {
                                prefs.expectingUntil = System.currentTimeMillis() + duration * 60_000L
                                quickAction = null; onChanged()
                            }, modifier = Modifier.fillMaxWidth()) { Text("$duration minuti") }
                        }
                        TextButton(onClick = { prefs.expectingUntil = 0; quickAction = null; onChanged() }) { Text("Disattiva") }
                    } else {
                        OutlinedTextField(value = number, onValueChange = { number = it }, label = { Text("Numero di telefono") }, singleLine = true)
                        if (action != "Verifica numero") {
                            Text("Durata della regola", style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(0 to "Sempre", 1 to "1 ora", 24 to "1 giorno", 168 to "7 giorni").forEach { (hours, title) ->
                                    androidx.compose.material3.FilterChip(selected = durationHours == hours, onClick = { durationHours = hours }, label = { Text(title) })
                                }
                            }
                        }
                        result?.let { Text(it) }
                    }
                }
            },
            confirmButton = {
                if (action != "Chiamata attesa") TextButton(
                    enabled = !checking && com.spamfilter.app.domain.PhoneNumberNormalizer.toE164(number) != null,
                    onClick = {
                        checking = true
                        scope.launch {
                            val normalized = com.spamfilter.app.domain.PhoneNumberNormalizer.toE164(number) ?: number
                            val message = withContext(Dispatchers.IO) {
                                val db = com.spamfilter.app.data.Db.get(ctx)
                                if (action == "Verifica numero") {
                                    db.lookupSpam(normalized) ?: com.spamfilter.app.data.OnlineLookup.lookupBlocking(ctx, normalized, prefs, 3500, true)?.let {
                                        it.primaryReason ?: it.category.title
                                    } ?: "Nessuna segnalazione locale; verifica online non disponibile o incompleta"
                                } else {
                                    val list = if (action == "Blocca numero") "black" else "white"
                                    if (durationHours == 0) db.addRule(normalized, "", list)
                                    else db.addTemporaryRule(normalized, list, System.currentTimeMillis() + durationHours * 3600_000L)
                                    "Regola personale salvata"
                                }
                            }
                            result = message; checking = false; onChanged()
                        }
                    }
                ) { Text(if (checking) "In corso…" else "Conferma") }
            },
            dismissButton = { TextButton(onClick = { quickAction = null }, enabled = !checking) { Text("Chiudi") } }
        )
    }

}
