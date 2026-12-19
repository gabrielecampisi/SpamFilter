package com.spamfilter.app.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamfilter.app.R
import androidx.compose.ui.res.stringResource
import com.spamfilter.app.data.CallEntry
import com.spamfilter.app.data.CallerInfo
import com.spamfilter.app.data.ContactUtils
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.data.SpamRepository
import com.spamfilter.app.data.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class VerifyState(
    val number: String,
    val loading: Boolean,
    val verdict: String? = null,
    val onlineEnabled: Boolean = true
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallsScreen(refresh: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val callsViewModel: CallsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val callsState by callsViewModel.state.collectAsState()
    val stats = callsState.stats
    val calls = callsState.calls
    val unknownNumbers = callsState.unknownNumbers
    var period by rememberSaveable { mutableIntStateOf(3) }
    var outcomeFilter by rememberSaveable { mutableStateOf("all") }
    var unknownOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var localRefresh by remember { mutableIntStateOf(0) }
    var hasCallLog by remember {
        mutableStateOf(hasPermission(ctx, Manifest.permission.READ_CALL_LOG))
    }
    val loaded = !callsState.loading
    var verify by remember { mutableStateOf<VerifyState?>(null) }
    var adding by remember { mutableStateOf(false) }
    var showManualInput by remember { mutableStateOf(false) }
    var manualNumber by rememberSaveable { mutableStateOf("") }
    val pageSize = callsState.pageSize
    var detailCall by remember { mutableStateOf<CallEntry?>(null) }
    var detailData by remember { mutableStateOf<com.spamfilter.app.data.NumberDetail?>(null) }
    var confirmDial by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val callLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCallLog = granted
        if (!granted) {
            Toast.makeText(ctx, ctx.getString(R.string.ui_permesso_cronologia_chiamate_non_concesso), Toast.LENGTH_SHORT).show()
        }
        localRefresh++
    }

    val days = when (period) {
        0 -> 1
        1 -> 7
        2 -> 30
        else -> 0 // tutte
    }

    LaunchedEffect(refresh, period, localRefresh, hasCallLog) {
        callsViewModel.load(ctx, days)
    }

    var spamSources by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }
    LaunchedEffect(calls, localRefresh) {
        spamSources = withContext(Dispatchers.IO) {
            val db = Db.get(ctx)
            calls.map { it.number }.distinct().associateWith { Rules.lookupSpam(db, it) }
        }
    }

    val suggestionPrefix = remember(calls) {
        calls.filter { (it.outcome == "blocked" || it.outcome == "silenced") && it.number.length >= 6 }
            .map { it.number.filter { c -> c.isDigit() }.take(6) }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.takeIf { it.value >= 3 }
            ?.key
    }

    var dismissedSuggestions by remember { mutableStateOf(prefs.dismissedSuggestions) }

    val visible = remember(calls, query, outcomeFilter, period, unknownOnly, unknownNumbers) {
        val since = if (days == 0) 0L else System.currentTimeMillis() - days * 24L * 3600_000L
        val q = query.trim()
        calls.filter { c ->
            c.ts >= since &&
                (!unknownOnly || c.number in unknownNumbers) &&
                (q.isEmpty() || c.number.contains(q, true) || c.name.contains(q, true) ||
                    (c.reason?.contains(q, true) == true)) &&
                when (outcomeFilter) {
                    "blocked" -> c.outcome == "blocked" || c.outcome == "silenced"
                    "allowed" -> c.outcome != "blocked" && c.outcome != "silenced"
                    else -> true
                }
        }
    }

    fun reportSpam(number: String) {
        callsViewModel.reportSpam(ctx, number) {
            Toast.makeText(ctx, ctx.getString(R.string.ui_numero_aggiunto_alla_lista_nera), Toast.LENGTH_SHORT).show()
            localRefresh++
            onChanged()
        }
    }

    fun startVerify(number: String) {
        verify = VerifyState(number = number, loading = true, onlineEnabled = prefs.onlineLookup)
        scope.launch {
            val verdict = withContext(Dispatchers.IO) {
                // Verifica manuale: aggiornamento forzato della reputazione, senza usare la cache.
                val res = OnlineLookup.lookupBlocking(ctx, number, prefs, 5000, forceRefresh = true)
                res?.takeIf {
                    it.risk.order >= com.spamfilter.app.data.reputation.ReputationRisk.SUSPECTED.order
                }?.primaryReason ?: Rules.lookupSpam(Db.get(ctx), number)
            }
            val current = verify
            if (current != null && current.number == number && current.loading) {
                verify = current.copy(loading = false, verdict = verdict)
                // La consultazione non modifica le liste personali né promuove un sospetto a blocco permanente.
                localRefresh++
                onChanged()
            }
        }
    }

    fun reportNotSpam(number: String) {
        callsViewModel.reportNotSpam(ctx, number) {
            Toast.makeText(ctx, ctx.getString(R.string.ui_numero_consentito_per_sempre_lista_bianca), Toast.LENGTH_SHORT).show()
            localRefresh++
            onChanged()
        }
    }

    LaunchedEffect(detailCall?.id, localRefresh) {
        val call = detailCall
        detailData = if (call == null) null else withContext(Dispatchers.IO) {
            Db.get(ctx).numberDetail(call.number)
        }
    }

    fun addVerdictToBlacklist(number: String, verdict: String) {
        if (adding) return
        adding = true
        scope.launch {
            withContext(Dispatchers.IO) {
                Db.get(ctx).addRule(number, verdict.take(80), "black")
            }
            adding = false
            verify = null
            Toast.makeText(ctx, ctx.getString(R.string.calls_added_black_verdict, verdict), Toast.LENGTH_SHORT).show()
            localRefresh++
            onChanged()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard(
                    stringResource(R.string.ui_chiamate), stats.total, MaterialTheme.colorScheme.secondary, Modifier.weight(1f),
                    icon = Icons.Filled.Call
                )
                StatCard(
                    stringResource(R.string.stats_blocked), stats.blocked, MaterialTheme.colorScheme.error, Modifier.weight(1f),
                    icon = Icons.Filled.Clear
                )
                StatCard(
                    stringResource(R.string.stats_allowed), stats.allowed, MaterialTheme.colorScheme.primary, Modifier.weight(1f),
                    icon = Icons.Filled.CheckCircle
                )
            }
        }
        if (!suggestionPrefix.isNullOrBlank() && suggestionPrefix !in dismissedSuggestions) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.ui_suggerimento), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                stringResource(R.string.calls_prefix_suggestion, suggestionPrefix),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            val updated = dismissedSuggestions + suggestionPrefix
                            dismissedSuggestions = updated
                            prefs.dismissedSuggestions = updated
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.ui_chiudi))
                        }
                        Button(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    Db.get(ctx).addRule("$suggestionPrefix*", ctx.getString(R.string.calls_label_suggested), "black")
                                }
                                Toast.makeText(ctx, ctx.getString(R.string.ui_prefisso_aggiunto_alla_lista_nera), Toast.LENGTH_SHORT).show()
                                localRefresh++
                                onChanged()
                            }
                        }) { Text(stringResource(R.string.ui_blocca)) }
                    }
                }
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = period == 0, onClick = { period = 0 }, label = { Text(stringResource(R.string.home_today)) })
                FilterChip(selected = period == 1, onClick = { period = 1 }, label = { Text("7 giorni") })
                FilterChip(selected = period == 2, onClick = { period = 2 }, label = { Text("30 giorni") })
                FilterChip(selected = period == 3, onClick = { period = 3 }, label = { Text(stringResource(R.string.ui_tutte)) })
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.ui_cerca_numero_o_nome)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.ui_cancella_ricerca))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = outcomeFilter == "all",
                    onClick = { outcomeFilter = "all" },
                    label = { Text(stringResource(R.string.ui_tutte)) }
                )
                FilterChip(
                    selected = outcomeFilter == "blocked",
                    onClick = { outcomeFilter = "blocked" },
                    label = { Text(stringResource(R.string.stats_blocked)) }
                )
                FilterChip(
                    selected = outcomeFilter == "allowed",
                    onClick = { outcomeFilter = "allowed" },
                    label = { Text(stringResource(R.string.stats_allowed)) }
                )
                FilterChip(
                    selected = unknownOnly,
                    onClick = { unknownOnly = !unknownOnly },
                    label = { Text(stringResource(R.string.ui_solo_sconosciuti)) }
                )
            }
        }
        item {
            OutlinedButton(
                onClick = {
                    manualNumber = ""
                    showManualInput = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.ui_verifica_un_numero))
            }
        }
        if (!hasCallLog) {
            item {
                AppCard {
                    Column {
                        Text(
                            stringResource(R.string.ui_cronologia_di_sistema),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.ui_consenti_l_accesso_alla_cronologia_chiamate_per_),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = {
                            callLogLauncher.launch(Manifest.permission.READ_CALL_LOG)
                        }) { Text(stringResource(R.string.ui_consenti_accesso)) }
                    }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.ui_cronologia_chiamate),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(stringResource(R.string.calls_results_count, visible.size), MaterialTheme.colorScheme.secondary)
            }
        }
        if (visible.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.Call,
                    title = if (loaded) stringResource(R.string.ui_nessuna_chiamata_trovata) else stringResource(R.string.home_loading),
                    subtitle = if (loaded) {
                        if (query.isNotBlank() || outcomeFilter != "all" || unknownOnly) {
                            stringResource(R.string.ui_prova_a_modificare_i_filtri_o_il_periodo_selezio)
                        } else {
                            stringResource(R.string.ui_le_chiamate_ricevute_e_bloccate_appariranno_qui)
                        }
                    } else null
                )
            }
        } else {
            items(visible, key = { it.id }) { call ->
                CallCard(
                    call = call,
                    spamSource = spamSources[call.number],
                    callerInfo = CallerInfo.info(call.number),
                    onVerify = { startVerify(call.number) },
                    onReportSpam = { reportSpam(call.number) },
                    onNotSpam = { reportNotSpam(call.number) },
                    onOpenDetail = { detailCall = call }
                )
            }
            if (calls.size >= pageSize && visible.size >= pageSize) {
                item {
                    OutlinedButton(
                        onClick = { callsViewModel.loadMore(ctx, days) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_carica_altre_chiamate)) }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    if (showManualInput) {
        AlertDialog(
            onDismissRequest = { showManualInput = false },
            title = { Text(stringResource(R.string.ui_verifica_un_numero)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.ui_controlla_un_numero_nel_database_locale_e_se_att),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualNumber,
                        onValueChange = { value ->
                            manualNumber = value.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(24)
                        },
                        label = { Text(stringResource(R.string.ui_numero_di_telefono)) },
                        placeholder = { Text(stringResource(R.string.ui_es_393331234567)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = Rules.digits(manualNumber).length >= 6,
                    onClick = {
                        val n = manualNumber.trim()
                        showManualInput = false
                        startVerify(n)
                    }
                ) { Text(stringResource(R.string.ui_verifica)) }
            },
            dismissButton = {
                TextButton(onClick = { showManualInput = false }) { Text(stringResource(R.string.ui_annulla)) }
            }
        )
    }

    val dc = detailCall
    if (dc != null) {
        val info = detailData
        var rep by remember(dc.number) { mutableStateOf<String?>(null) }
        LaunchedEffect(dc.number, localRefresh) { rep = withContext(Dispatchers.IO) { Db.get(ctx).lookupSpam(dc.number) } }
        AlertDialog(
            onDismissRequest = { detailCall = null },
            title = { Text(dc.number.ifBlank { stringResource(R.string.ui_numero_privato) }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val name = info?.name?.takeIf { it.isNotBlank() } ?: dc.name
                    dc.lineKey?.let { Text(Prefs(ctx).lineLabel(it), fontSize = 13.sp) }
                    dc.actualOutcome?.let { Text("Esito telefonata: " + outcomeLabel(ctx, it), fontSize = 13.sp) }
                    if (name.isNotBlank()) Text(stringResource(R.string.calls_detail_name, name), fontSize = 13.sp)
                    CallerInfo.info(dc.number)?.let { Text(stringResource(R.string.calls_detail_area, it), fontSize = 13.sp) }
                    Text(stringResource(R.string.calls_detail_reputation, rep ?: stringResource(R.string.calls_no_reports_db)), fontSize = 13.sp)
                    if (info != null) {
                        Text(stringResource(R.string.calls_detail_received, info.calls), fontSize = 13.sp)
                        Text(stringResource(R.string.calls_detail_blocked_silenced, info.blocked, info.silenced), fontSize = 13.sp)
                        Text(stringResource(R.string.calls_detail_allowed, info.allowed), fontSize = 13.sp)
                        if (info.firstSeen > 0) {
                            Text(stringResource(R.string.calls_detail_first_seen, formatDate(ctx, info.firstSeen)), fontSize = 12.sp)
                            Text(stringResource(R.string.calls_detail_last_seen, formatDate(ctx, info.lastSeen)), fontSize = 12.sp)
                        }
                        if (!info.lastReason.isNullOrBlank()) {
                            Text(stringResource(R.string.calls_detail_last_reason, info.lastReason), fontSize = 12.sp)
                        }
                        if (info.sources.isNotEmpty()) {
                            Text(
                                stringResource(R.string.ui_fonti) + info.sources.joinToString("; ") { "${it.first}: ${it.second}" }.take(220),
                                fontSize = 12.sp
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.calls_detail_origin, when (dc.source) { "import" -> stringResource(R.string.calls_source_system); "service" -> stringResource(R.string.calls_source_filter); else -> stringResource(R.string.calls_source_unknown) }),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (dc.number.isNotBlank()) {
                            TextButton(onClick = {
                                detailCall = null
                                startVerify(dc.number)
                            }) { Text(stringResource(R.string.ui_verifica), fontSize = 12.sp) }
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        Db.get(ctx).addRule(dc.number, ctx.getString(R.string.calls_label_user_report), "black")
                                        Db.get(ctx).removePersonalRulesByNumber(dc.number)
                                        Db.get(ctx).addRule(dc.number, ctx.getString(R.string.calls_label_user_report), "black")
                                    }
                                    Toast.makeText(ctx, ctx.getString(R.string.ui_aggiunto_alla_lista_nera), Toast.LENGTH_SHORT).show()
                                    localRefresh++
                                    onChanged()
                                }
                            }) { Text(stringResource(R.string.lists_black), fontSize = 12.sp) }
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        Db.get(ctx).removePersonalRulesByNumber(dc.number)
                                        Db.get(ctx).addRule(dc.number, ctx.getString(R.string.calls_label_false_positive), "white")
                                    }
                                    Toast.makeText(ctx, ctx.getString(R.string.ui_aggiunto_alla_lista_bianca), Toast.LENGTH_SHORT).show()
                                    localRefresh++
                                    onChanged()
                                }
                            }) { Text(stringResource(R.string.ui_non_e_spam), fontSize = 12.sp) }
                            TextButton(onClick = {
                                scope.launch {
                                    val n = withContext(Dispatchers.IO) {
                                        Db.get(ctx).removePersonalRulesByNumber(dc.number)
                                    }
                                    Toast.makeText(ctx, ctx.getString(R.string.calls_removed_rules, n), Toast.LENGTH_SHORT).show()
                                    localRefresh++
                                    onChanged()
                                }
                            }) { Text(stringResource(R.string.ui_rimuovi_liste), fontSize = 12.sp) }
                            TextButton(onClick = {
                                val clipboard = ctx.getSystemService(android.content.ClipboardManager::class.java)
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("numero", dc.number))
                                Toast.makeText(ctx, ctx.getString(R.string.ui_numero_copiato), Toast.LENGTH_SHORT).show()
                            }) { Text(stringResource(R.string.ui_copia), fontSize = 12.sp) }
                            TextButton(onClick = {
                                val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(android.content.Intent.EXTRA_TEXT, dc.number)
                                }
                                ctx.startActivity(android.content.Intent.createChooser(share, ctx.getString(R.string.ui_condividi_numero)))
                            }) { Text(stringResource(R.string.ui_condividi), fontSize = 12.sp) }
                            TextButton(onClick = { confirmDial = dc.number }) { Text(stringResource(R.string.ui_chiama), fontSize = 12.sp) }
                        }
                    }
                }
            },
            confirmButton = {
                if (dc.id > 0) {
                    TextButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { Db.get(ctx).deleteCall(dc.id) }
                            detailCall = null
                            Toast.makeText(ctx, ctx.getString(R.string.ui_chiamata_eliminata), Toast.LENGTH_SHORT).show()
                            localRefresh++
                            onChanged()
                        }
                    }) { Text(stringResource(R.string.ui_elimina_chiamata), color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = {
                TextButton(onClick = { detailCall = null }) { Text(stringResource(R.string.ui_chiudi)) }
            }
        )
    }

    val dialNumber = confirmDial
    if (dialNumber != null) {
        AlertDialog(
            onDismissRequest = { confirmDial = null },
            title = { Text(stringResource(R.string.ui_aprire_il_dialer)) },
            text = { Text(stringResource(R.string.calls_dialer_confirm_text, dialNumber), fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    val n = dialNumber
                    confirmDial = null
                    try {
                        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + android.net.Uri.encode(n))))
                    } catch (_: Throwable) {
                        Toast.makeText(ctx, ctx.getString(R.string.ui_dialer_non_disponibile), Toast.LENGTH_SHORT).show()
                    }
                }) { Text(stringResource(R.string.ui_apri)) }
            },
            dismissButton = { TextButton(onClick = { confirmDial = null }) { Text(stringResource(R.string.ui_annulla)) } }
        )
    }

    val v = verify
    if (v != null) {
        AlertDialog(
            onDismissRequest = { verify = null },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = if (!v.loading && v.verdict != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    when {
                        v.loading -> stringResource(R.string.ui_verifica_in_corso)
                        v.verdict != null -> stringResource(R.string.ui_numero_segnalato)
                        else -> stringResource(R.string.ui_nessun_segnale_di_spam)
                    }
                )
            },
            text = {
                if (v.loading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.calls_verify_progress, v.number), fontSize = 14.sp)
                    }
                } else if (v.verdict != null) {
                    Text("${v.number}\n\n${v.verdict}", fontSize = 14.sp)
                } else {
                    Text(
                        buildString {
                            append(stringResource(R.string.calls_verify_not_local, v.number))
                            if (!v.onlineEnabled) {
                                append(stringResource(R.string.ui_il_controllo_online_e_disattivato_nelle_impostaz))
                            } else {
                                append(stringResource(R.string.ui_nessuna_segnalazione_trovata_nemmeno_nei_servizi))
                            }
                        },
                        fontSize = 14.sp
                    )
                }
            },
            confirmButton = {
                if (!v.loading && v.verdict != null) {
                    TextButton(
                        enabled = !adding,
                        onClick = { addVerdictToBlacklist(v.number, v.verdict) }
                    ) { Text(stringResource(R.string.ui_aggiungi_a_lista_nera)) }
                } else if (v.loading) {
                    TextButton(onClick = { verify = null }) { Text(stringResource(R.string.ui_annulla)) }
                } else {
                    TextButton(onClick = { verify = null }) { Text(stringResource(R.string.ui_chiudi)) }
                }
            },
            dismissButton = {
                if (!v.loading && v.verdict != null) {
                    TextButton(onClick = { verify = null }) { Text(stringResource(R.string.ui_chiudi)) }
                }
            }
        )
    }
}

@Composable
private fun CallCard(
    call: CallEntry,
    spamSource: String? = null,
    callerInfo: String? = null,
    onVerify: () -> Unit,
    onReportSpam: () -> Unit,
    onNotSpam: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val hasName = call.name.isNotBlank()
    val numberText = call.number.ifBlank { stringResource(R.string.ui_numero_privato) }
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current
    val copyNumber = {
        val toCopy = call.number.ifBlank { numberText }
        clipboard.setText(AnnotatedString(toCopy))
        Toast.makeText(ctx, ctx.getString(R.string.ui_numero_copiato), Toast.LENGTH_SHORT).show()
    }
    val rejected = call.outcome == "blocked" || call.outcome == "silenced"
    val flagged = rejected || !call.reason.isNullOrBlank() || !spamSource.isNullOrBlank()
    val color = when {
        call.outcome == "silenced" -> BrandAmber
        flagged -> MaterialTheme.colorScheme.error
        else -> OutcomeColor(call.outcome)
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        border = if (rejected) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)) else null
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (flagged) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.size(20.dp)
                        )
                    } else if (hasName) {
                        Text(
                            call.name.trim().take(1).uppercase(),
                            color = color,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    } else {
                        Icon(
                            Icons.Filled.Call,
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    // Se il nome è disponibile va in primo piano, il numero come sottotitolo.
                    Text(
                        if (hasName) call.name else numberText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.pointerInput(call.number) {
                            detectTapGestures(onLongPress = { copyNumber() })
                        }
                    )
                    if (hasName) {
                        Text(
                            numberText,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.pointerInput(call.number) {
                                detectTapGestures(onLongPress = { copyNumber() })
                            }
                        )
                    }
                    if (!callerInfo.isNullOrBlank()) {
                        Text(
                            callerInfo,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        formatDate(ctx, call.ts),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    outcomeLabel(ctx, call.outcome),
                    color,
                    icon = if (rejected) Icons.Filled.Clear else null
                )
            }
            if (rejected) {
                Spacer(Modifier.height(6.dp))
                Text(
                    if (call.outcome == "silenced") stringResource(R.string.ui_silenziata_da_spamfilter) else stringResource(R.string.ui_rifiutata_automaticamente_da_spamfilter),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = color
                )
            } else if (!call.reason.isNullOrBlank() && call.reason.startsWith("Monitoraggio")) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.ui_registrata_in_modalita_monitoraggio),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = BrandAmber
                )
            }
            if (!call.reason.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        call.reason,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            } else if (!spamSource.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        stringResource(R.string.calls_detail_source, spamSource),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
            if (call.number.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onOpenDetail, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(stringResource(R.string.ui_dettagli), fontSize = 12.sp)
                    }
                    TextButton(onClick = onVerify, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(stringResource(R.string.ui_verifica), fontSize = 12.sp)
                    }
                    TextButton(onClick = onReportSpam, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(stringResource(R.string.ui_segnala_spam), fontSize = 12.sp)
                    }
                    TextButton(onClick = onNotSpam, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(stringResource(R.string.ui_non_e_spam), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
