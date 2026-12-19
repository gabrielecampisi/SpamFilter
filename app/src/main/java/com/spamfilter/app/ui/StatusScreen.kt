package com.spamfilter.app.ui

import android.Manifest
import android.app.role.RoleManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.spamfilter.app.worker.SyncScheduler
import com.spamfilter.app.worker.SyncWorker
import com.spamfilter.app.R
import androidx.compose.ui.res.stringResource
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.domain.ProtectionProfile
import com.spamfilter.app.domain.ProtectionState
import com.spamfilter.app.domain.ProtectionStateEvaluator
import com.spamfilter.app.domain.ProtectionStatus
import com.spamfilter.app.data.SpamRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StatusScreen(refresh: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val statusViewModel: StatusViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val statusState by statusViewModel.state.collectAsState()
    val roleManager = remember { ctx.getSystemService(RoleManager::class.java) }
    var hasRole by remember { mutableStateOf(roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) }
    var busy by remember { mutableStateOf(false) }
    var dbCount by remember { mutableIntStateOf(prefs.dbCount) }
    var offlineCount by remember { mutableIntStateOf(0) }
    var updated by remember { mutableStateOf(prefs.dbUpdatedAt) }
    var pauseUntil by remember { mutableLongStateOf(prefs.pauseUntil) }
    var expectingUntil by remember { mutableLongStateOf(prefs.expectingUntil) }
    var message by remember { mutableStateOf("") }
    var syncOk by remember { mutableStateOf<Boolean?>(null) }
    var daily by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var topNumbers by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var reasons by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var smsSuspicious by remember { mutableIntStateOf(0) }
    var showPauseOptions by remember { mutableStateOf(false) }
    var localRefresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    fun reload() {
        hasRole = roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        pauseUntil = prefs.pauseUntil
        expectingUntil = prefs.expectingUntil
        updated = prefs.dbUpdatedAt
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reload()
                localRefresh++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pauseUntil) {
        val remaining = pauseUntil - System.currentTimeMillis()
        if (remaining > 0) {
            delay(remaining + 300)
            reload()
            localRefresh++
        }
    }
    LaunchedEffect(expectingUntil) {
        val remaining = expectingUntil - System.currentTimeMillis()
        if (remaining > 0) {
            delay(remaining + 300)
            reload()
            localRefresh++
        }
    }

    fun pauseFor(hours: Int) {
        val newUntil = System.currentTimeMillis() + hours * 3600_000L
        prefs.pauseUntil = newUntil
        pauseUntil = newUntil
        showPauseOptions = false
        onChanged()
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        reload()
        localRefresh++
        onChanged()
    }

    LaunchedEffect(busy) {
        if (!busy) return@LaunchedEffect
        while (busy) {
            val infos = withContext(Dispatchers.IO) {
                runCatching {
                    WorkManager.getInstance(ctx).getWorkInfosForUniqueWork(SyncScheduler.MANUAL_NAME).get()
                }.getOrNull().orEmpty()
            }
            val info = infos.maxByOrNull { it.runAttemptCount }
            if (info == null) {
                delay(600)
                continue
            }
            val progress = info.progress.getString(SyncWorker.KEY_PROGRESS)
            if (!progress.isNullOrBlank()) message = progress
            if (info.state.isFinished) {
                busy = false
                updated = prefs.dbUpdatedAt
                dbCount = prefs.dbCount
                when (info.state) {
                    WorkInfo.State.SUCCEEDED -> {
                        syncOk = true
                        message = ctx.getString(R.string.wiz_db_updated, formatCount(dbCount), updated)
                        localRefresh++
                        onChanged()
                    }
                    WorkInfo.State.CANCELLED -> {
                        syncOk = false
                        message = ctx.getString(R.string.ui_aggiornamento_annullato_i_dati_esistenti_non_son)
                    }
                    else -> {
                        syncOk = false
                        message = ctx.getString(R.string.ui_aggiornamento_non_riuscito_o_parziale_riprova_pi)
                    }
                }
            } else {
                delay(500)
            }
        }
    }

    LaunchedEffect(refresh, localRefresh) {
        reload()
        statusViewModel.load(ctx)
    }
    LaunchedEffect(statusState) {
        dbCount = statusState.dbCount
        offlineCount = statusState.offlineCount
        smsSuspicious = statusState.smsSuspicious
        daily = statusState.daily
        topNumbers = statusState.topNumbers
        reasons = statusState.reasons
    }

    val hasContacts = hasPermission(ctx, Manifest.permission.READ_CONTACTS)
    val hasNotifications = Build.VERSION.SDK_INT < 33 ||
        hasPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
    val input = remember(
        refresh, localRefresh, hasRole, hasContacts, hasNotifications, dbCount,
        pauseUntil, expectingUntil, prefs.protectionEnabled, prefs.monitorOnly,
        prefs.onlineLookup
    ) {
        ProtectionStateEvaluator.screenInput(
            prefs = prefs,
            hasRole = hasRole,
            hasContactsPermission = hasContacts,
            hasNotificationPermission = hasNotifications,
            dbCount = dbCount,
            enabledServices = prefs.serviceOrder.count { prefs.isServiceEnabled(it) }
        )
    }
    val state: ProtectionState = ProtectionStateEvaluator.evaluate(input, System.currentTimeMillis())
    val paused = pauseUntil > System.currentTimeMillis()
    val expectActive = expectingUntil > System.currentTimeMillis()

    val statusColor = when (state.status) {
        ProtectionStatus.ACTIVE -> BrandGreenLight
        ProtectionStatus.PAUSED, ProtectionStatus.PARTIAL, ProtectionStatus.ONLINE_ISSUES,
        ProtectionStatus.DATABASE_UNAVAILABLE -> Color(0xFFFBBF24)
        ProtectionStatus.DISABLED -> Color(0xFFCBD5E1)
        ProtectionStatus.ROLE_MISSING, ProtectionStatus.PERMISSIONS_MISSING -> Color(0xFFF87171)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF12263C), BrandNavy, Color(0xFF1C4750))
                        )
                    )
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shield),
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                state.title,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                state.description,
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.settings_test_profile, ProtectionProfile.fromId(prefs.profile).title),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (paused) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.status_paused_until, formatTime(pauseUntil)),
                            color = Color(0xFFFBBF24),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (expectActive) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.status_expecting_until, formatTime(expectingUntil)),
                            color = BrandGreenLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (state.warnings.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        state.warnings.forEach { warning ->
                            Text(
                                "• $warning",
                                color = Color(0xFFFDE68A),
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    when (state.status) {
                        ProtectionStatus.ROLE_MISSING -> {
                            Button(
                                onClick = {
                                    try {
                                        roleLauncher.launch(
                                            roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                                        )
                                    } catch (t: Throwable) {
                                        Toast.makeText(ctx, ctx.getString(R.string.wiz_role_error, t.message), Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = statusColor,
                                    contentColor = BrandNavy
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.ui_assegna_ruolo_filtro_chiamate), fontWeight = FontWeight.SemiBold) }
                        }
                        ProtectionStatus.DISABLED -> {
                            Button(
                                onClick = {
                                    prefs.protectionEnabled = true
                                    prefs.markCustom()
                                    reload()
                                    localRefresh++
                                    onChanged()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BrandGreenLight,
                                    contentColor = BrandNavy
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.ui_attiva_protezione), fontWeight = FontWeight.SemiBold) }
                        }
                        else -> {
                            Button(
                                onClick = {
                                    if (paused) {
                                        prefs.pauseUntil = 0L
                                        pauseUntil = 0L
                                        reload()
                                        localRefresh++
                                        onChanged()
                                    } else {
                                        showPauseOptions = true
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (paused) statusColor else Color.White.copy(alpha = 0.14f),
                                    contentColor = if (paused) BrandNavy else Color.White
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (paused) stringResource(R.string.home_resume) else stringResource(R.string.ui_metti_in_pausa),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    CardTitle(stringResource(R.string.home_db))
                    Spacer(Modifier.height(8.dp))
                    InfoRow(stringResource(R.string.ui_numeri_nel_database), formatCount(dbCount))
                    if (offlineCount > 0) {
                        InfoRow(stringResource(R.string.ui_numeri_archivio_callfilter), formatCount(offlineCount))
                    }
                    InfoRow(stringResource(R.string.ui_ultimo_aggiornamento), updated.ifEmpty { stringResource(R.string.ui_mai) })
                    InfoRow(stringResource(R.string.ui_aggiornamento_automatico), stringResource(R.string.status_every_hours, prefs.syncHours))
                    Spacer(Modifier.height(12.dp))
                    Button(
                        enabled = !busy,
                        onClick = {
                            if (busy) return@Button
                            busy = true
                            syncOk = null
                            message = ctx.getString(R.string.ui_aggiornamento_in_corso)
                            SyncScheduler.enqueueNow(ctx)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.ui_aggiornamento))
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.ui_aggiorna_database))
                        }
                    }
                    if (busy) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { SyncScheduler.cancelNow(ctx) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(R.string.ui_annulla_aggiornamento)) }
                    }
                    DownloadProgressPanel()
                    if (message.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            message,
                            fontSize = 12.sp,
                            color = when (syncOk) {
                                true -> MaterialTheme.colorScheme.primary
                                false -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    CardTitle(stringResource(R.string.stats_sms), trailing = { StatusPill("$smsSuspicious", BrandAmber) })
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.ui_gli_sms_sospetti_vengono_solo_segnalati_spamfilt),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        item {
            AppCard {
                Column {
                    val weekTotal = daily.sumOf { it.second }
                    CardTitle(
                        stringResource(R.string.ui_blocchi_ultimi_7_giorni),
                        trailing = { StatusPill(stringResource(R.string.status_week_total, weekTotal), MaterialTheme.colorScheme.primary) }
                    )
                    Spacer(Modifier.height(12.dp))
                    if (daily.isEmpty() || daily.all { it.second == 0 }) {
                        Text(
                            stringResource(R.string.ui_nessun_blocco_negli_ultimi_7_giorni),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    } else {
                        val maxVal = (daily.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
                        Row(
                            Modifier.fillMaxWidth().height(132.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            daily.forEachIndexed { index, (label, c) ->
                                val isToday = index == daily.lastIndex
                                val barHeight = when {
                                    c == 0 -> 3.dp
                                    else -> (84f * c / maxVal).dp.coerceAtLeast(8.dp)
                                }
                                Column(
                                    Modifier.weight(1f).fillMaxHeight(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Bottom
                                ) {
                                    Text(
                                        if (c > 0) c.toString() else "",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 12.sp
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        Modifier
                                            .width(20.dp)
                                            .height(barHeight)
                                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                            .background(
                                                when {
                                                    isToday -> MaterialTheme.colorScheme.primary
                                                    c == 0 -> MaterialTheme.colorScheme.surfaceVariant
                                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                                }
                                            )
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        label,
                                        fontSize = 9.sp,
                                        color = if (isToday) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    CardTitle(stringResource(R.string.stats_top))
                    Spacer(Modifier.height(8.dp))
                    if (topNumbers.isEmpty()) {
                        Text(stringResource(R.string.ui_nessun_dato), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    } else {
                        topNumbers.forEachIndexed { i, (num, cnt) ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (i == 0) MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "${i + 1}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (i == 0) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    num,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                StatusPill(stringResource(R.string.status_times, cnt), MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    CardTitle(stringResource(R.string.ui_motivi_di_blocco_30_giorni))
                    Spacer(Modifier.height(8.dp))
                    if (reasons.isEmpty()) {
                        Text(stringResource(R.string.ui_nessun_dato), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    } else {
                        val maxReason = (reasons.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
                        reasons.forEach { (reason, cnt) ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        reason,
                                        modifier = Modifier.weight(1f),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(cnt.toString(), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { cnt.toFloat() / maxReason },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(4.dp)) }
    }

    if (showPauseOptions) {
        AlertDialog(
            onDismissRequest = { showPauseOptions = false },
            title = { Text(stringResource(R.string.ui_mettere_in_pausa_la_protezione)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.ui_durante_la_pausa_le_chiamate_non_vengono_filtrat),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    listOf(1 to stringResource(R.string.ui_1_ora), 4 to "4 ore", 8 to "8 ore", 24 to "24 ore").forEach { (h, label) ->
                        TextButton(
                            onClick = { pauseFor(h) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(label) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPauseOptions = false }) { Text(stringResource(R.string.ui_annulla)) }
            }
        )
    }
}
