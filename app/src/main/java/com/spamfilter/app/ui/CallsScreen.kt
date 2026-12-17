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
    var period by rememberSaveable { mutableIntStateOf(3) }
    var outcomeFilter by rememberSaveable { mutableStateOf("all") }
    var unknownOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var stats by remember { mutableStateOf(Stats(0, 0, 0)) }
    var calls by remember { mutableStateOf<List<CallEntry>>(emptyList()) }
    var unknownNumbers by remember { mutableStateOf<Set<String>>(emptySet()) }
    var localRefresh by remember { mutableIntStateOf(0) }
    var hasCallLog by remember {
        mutableStateOf(hasPermission(ctx, Manifest.permission.READ_CALL_LOG))
    }
    var loaded by remember { mutableStateOf(false) }
    var verify by remember { mutableStateOf<VerifyState?>(null) }
    var adding by remember { mutableStateOf(false) }
    var showManualInput by remember { mutableStateOf(false) }
    var manualNumber by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val callLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCallLog = granted
        if (!granted) {
            Toast.makeText(ctx, "Permesso cronologia chiamate non concesso", Toast.LENGTH_SHORT).show()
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
        val since = if (days == 0) 0L else System.currentTimeMillis() - days * 24L * 3600_000L
        val res = withContext(Dispatchers.IO) {
            val db = Db.get(ctx)
            db.importFromCallLog(ctx)
            val list = db.getCalls(500)
            val hasContacts = hasPermission(ctx, Manifest.permission.READ_CONTACTS)
            val unknown = if (hasContacts) {
                list.asSequence()
                    .map { it.number }
                    .distinct()
                    .filter { num -> num.isBlank() || ContactUtils.name(ctx, num) == null }
                    .toSet()
            } else {
                list.asSequence()
                    .filter { it.name.isBlank() }
                    .map { it.number }
                    .toSet()
            }
            Triple(db.stats(since), list, unknown)
        }
        stats = res.first
        calls = res.second
        unknownNumbers = res.third
        loaded = true
    }

    val spamSources = remember(calls, localRefresh) {
        val db = Db.get(ctx)
        calls.associate { it.number to Rules.lookupSpam(db, it.number) }
    }

    val suggestionPrefix = remember(calls) {
        calls.filter { it.outcome == "blocked" && it.number.length >= 6 }
            .map { it.number.filter { c -> c.isDigit() }.take(6) }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.takeIf { it.value >= 3 }
            ?.key
    }

    val visible = remember(calls, query, outcomeFilter, period, unknownOnly, unknownNumbers) {
        val since = if (days == 0) 0L else System.currentTimeMillis() - days * 24L * 3600_000L
        val q = query.trim()
        calls.filter { c ->
            c.ts >= since &&
                (!unknownOnly || c.number in unknownNumbers) &&
                (q.isEmpty() || c.number.contains(q, true) || c.name.contains(q, true) ||
                    (c.reason?.contains(q, true) == true)) &&
                when (outcomeFilter) {
                    "blocked" -> c.outcome == "blocked"
                    "allowed" -> c.outcome != "blocked"
                    else -> true
                }
        }
    }

    fun reportSpam(number: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                Db.get(ctx).addRule(number, "Segnalato dall'utente", "black")
            }
            Toast.makeText(ctx, "Numero aggiunto alla lista nera", Toast.LENGTH_SHORT).show()
            localRefresh++
            onChanged()
        }
    }

    fun startVerify(number: String) {
        verify = VerifyState(number = number, loading = true, onlineEnabled = prefs.onlineLookup)
        scope.launch {
            val verdict = withContext(Dispatchers.IO) {
                OnlineLookup.clearCached(ctx, number)
                Rules.lookupFree(ctx, number)
            }
            val current = verify
            if (current != null && current.number == number && current.loading) {
                verify = current.copy(loading = false, verdict = verdict)
                if (verdict != null) {
                    // Segna il numero come spam nel database locale, così l'icona
                    // si aggiorna e le chiamate future vengono riconosciute.
                    withContext(Dispatchers.IO) {
                        val key = Rules.keyFor(number)
                        if (key != null && key.length >= 5) {
                            Db.get(ctx).mergeSpam(mapOf(key to verdict.take(80)))
                            SpamRepository.invalidate()
                        }
                    }
                    localRefresh++
                    onChanged()
                }
            }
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
            Toast.makeText(ctx, "Aggiunto alla lista nera: $verdict", Toast.LENGTH_SHORT).show()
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
                    "Chiamate", stats.total, MaterialTheme.colorScheme.secondary, Modifier.weight(1f),
                    icon = Icons.Filled.Call
                )
                StatCard(
                    "Rifiutate", stats.blocked, MaterialTheme.colorScheme.error, Modifier.weight(1f),
                    icon = Icons.Filled.Clear
                )
                StatCard(
                    "Consentite", stats.allowed, MaterialTheme.colorScheme.primary, Modifier.weight(1f),
                    icon = Icons.Filled.CheckCircle
                )
            }
        }
        if (!suggestionPrefix.isNullOrBlank()) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Suggerimento", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                "Molti blocchi dal prefisso $suggestionPrefix*. Vuoi bloccare tutto il prefisso?",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    Db.get(ctx).addRule("$suggestionPrefix*", "Suggerito da SpamFilter", "black")
                                }
                                Toast.makeText(ctx, "Prefisso aggiunto alla lista nera", Toast.LENGTH_SHORT).show()
                                localRefresh++
                                onChanged()
                            }
                        }) { Text("Blocca") }
                    }
                }
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = period == 0, onClick = { period = 0 }, label = { Text("Oggi") })
                FilterChip(selected = period == 1, onClick = { period = 1 }, label = { Text("7 giorni") })
                FilterChip(selected = period == 2, onClick = { period = 2 }, label = { Text("30 giorni") })
                FilterChip(selected = period == 3, onClick = { period = 3 }, label = { Text("Tutte") })
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Cerca numero o nome") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Cancella ricerca")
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
                    label = { Text("Tutte") }
                )
                FilterChip(
                    selected = outcomeFilter == "blocked",
                    onClick = { outcomeFilter = "blocked" },
                    label = { Text("Rifiutate") }
                )
                FilterChip(
                    selected = outcomeFilter == "allowed",
                    onClick = { outcomeFilter = "allowed" },
                    label = { Text("Consentite") }
                )
                FilterChip(
                    selected = unknownOnly,
                    onClick = { unknownOnly = !unknownOnly },
                    label = { Text("Solo sconosciuti") }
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
                Text("Verifica un numero")
            }
        }
        if (!hasCallLog) {
            item {
                AppCard {
                    Column {
                        Text(
                            "Cronologia di sistema",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Consenti l'accesso alla cronologia chiamate per importare le chiamate recenti.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = {
                            callLogLauncher.launch(Manifest.permission.READ_CALL_LOG)
                        }) { Text("Consenti accesso") }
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
                    "Cronologia chiamate",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                StatusPill("${visible.size} risultati", MaterialTheme.colorScheme.secondary)
            }
        }
        if (visible.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.Call,
                    title = if (loaded) "Nessuna chiamata trovata" else "Caricamento...",
                    subtitle = if (loaded) {
                        if (query.isNotBlank() || outcomeFilter != "all" || unknownOnly) {
                            "Prova a modificare i filtri o il periodo selezionato."
                        } else {
                            "Le chiamate ricevute e bloccate appariranno qui."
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
                    onReportSpam = { reportSpam(call.number) }
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    if (showManualInput) {
        AlertDialog(
            onDismissRequest = { showManualInput = false },
            title = { Text("Verifica un numero") },
            text = {
                Column {
                    Text(
                        "Controlla un numero nel database locale e, se attivo, nei servizi online.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualNumber,
                        onValueChange = { value ->
                            manualNumber = value.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(24)
                        },
                        label = { Text("Numero di telefono") },
                        placeholder = { Text("es. +393331234567") },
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
                ) { Text("Verifica") }
            },
            dismissButton = {
                TextButton(onClick = { showManualInput = false }) { Text("Annulla") }
            }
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
                        v.loading -> "Verifica in corso"
                        v.verdict != null -> "Numero segnalato"
                        else -> "Nessun segnale di spam"
                    }
                )
            },
            text = {
                if (v.loading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Controllo di ${v.number}...", fontSize = 14.sp)
                    }
                } else if (v.verdict != null) {
                    Text("${v.number}\n\n${v.verdict}", fontSize = 14.sp)
                } else {
                    Text(
                        buildString {
                            append("Il numero ${v.number} non risulta segnalato nel database locale.")
                            if (!v.onlineEnabled) {
                                append(" Il controllo online è disattivato nelle impostazioni.")
                            } else {
                                append(" Nessuna segnalazione trovata nemmeno nei servizi online.")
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
                    ) { Text("Aggiungi a lista nera") }
                } else if (v.loading) {
                    TextButton(onClick = { verify = null }) { Text("Annulla") }
                } else {
                    TextButton(onClick = { verify = null }) { Text("Chiudi") }
                }
            },
            dismissButton = {
                if (!v.loading && v.verdict != null) {
                    TextButton(onClick = { verify = null }) { Text("Chiudi") }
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
    onReportSpam: () -> Unit
) {
    val hasName = call.name.isNotBlank()
    val numberText = call.number.ifBlank { "Numero privato" }
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current
    val copyNumber = {
        val toCopy = call.number.ifBlank { numberText }
        clipboard.setText(AnnotatedString(toCopy))
        Toast.makeText(ctx, "Numero copiato", Toast.LENGTH_SHORT).show()
    }
    val flagged = call.outcome == "blocked" || !call.reason.isNullOrBlank() || !spamSource.isNullOrBlank()
    val color = if (flagged) MaterialTheme.colorScheme.error else OutcomeColor(call.outcome)

    val rejected = call.outcome == "blocked"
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
                        formatDate(call.ts),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    outcomeLabel(call.outcome),
                    color,
                    icon = if (rejected) Icons.Filled.Clear else null
                )
            }
            if (rejected) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Rifiutata automaticamente da SpamFilter",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error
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
                        "Fonte: $spamSource",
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
                    TextButton(onClick = onVerify, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("Verifica numero", fontSize = 12.sp)
                    }
                    TextButton(onClick = onReportSpam, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("Segnala spam", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
