package com.spamfilter.app.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamfilter.app.data.CallEntry
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.RuleEntry
import com.spamfilter.app.data.Rules
import com.spamfilter.app.data.SpamRepository
import com.spamfilter.app.data.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1565C0),
                    onPrimary = Color.White,
                    secondary = Color(0xFF00897B),
                    tertiary = Color(0xFFEF6C00),
                    background = Color(0xFFF5F7FA),
                    surface = Color.White,
                    error = Color(0xFFC62828)
                )
            ) {
                MainScreen()
            }
        }
    }
}

@Composable
private fun MainScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var showWizard by remember { mutableStateOf(!prefs.wizardDone) }
    if (showWizard) {
        SetupWizard(onFinish = { showWizard = false })
        return
    }
    var tab by remember { mutableStateOf(0) }
    var refresh by remember { mutableStateOf(0) }
    val onChanged: () -> Unit = { refresh++ }
    val titles = listOf("Chiamate", "Stato", "Lista nera", "Lista bianca", "Impostazioni")
    Scaffold(
        bottomBar = {
            NavigationBar {
                val icons = listOf(
                    Icons.Filled.Phone, Icons.Filled.Check, Icons.Filled.Lock,
                    Icons.Filled.Star, Icons.Filled.Settings
                )
                for (i in titles.indices) {
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(icons[i], contentDescription = titles[i]) },
                        label = { Text(titles[i], fontSize = 10.sp) }
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> CallsScreen(refresh)
                1 -> StatusScreen(refresh, onChanged)
                2 -> ListScreen("black", refresh, onChanged)
                3 -> ListScreen("white", refresh, onChanged)
                else -> SettingsScreen(refresh, onChanged, onOpenWizard = {
                    prefs.wizardDone = false
                    showWizard = true
                })
            }
        }
    }
}

@Composable
private fun CallsScreen(refresh: Int) {
    val ctx = LocalContext.current
    var period by remember { mutableStateOf(1) }
    var stats by remember { mutableStateOf(Stats(0, 0, 0)) }
    var calls by remember { mutableStateOf<List<CallEntry>>(emptyList()) }
    var localRefresh by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var onlyBlocked by remember { mutableStateOf(false) }
    val callLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { localRefresh++ }
    val scope = rememberCoroutineScope()
    LaunchedEffect(refresh, period, localRefresh) {
        val days = when (period) { 0 -> 1; 1 -> 7; else -> 30 }
        val since = System.currentTimeMillis() - days * 24L * 3600_000L
        val res = withContext(Dispatchers.IO) {
            val db = Db.get(ctx)
            db.importFromCallLog(ctx)
            Pair(db.stats(since), db.getCalls(500))
        }
        stats = res.first
        calls = res.second
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Ultime chiamate", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = period == 0, onClick = { period = 0 }, label = { Text("Oggi") })
            FilterChip(selected = period == 1, onClick = { period = 1 }, label = { Text("7 giorni") })
            FilterChip(selected = period == 2, onClick = { period = 2 }, label = { Text("30 giorni") })
        }
        Spacer(Modifier.height(8.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Chiamate: ${stats.total}", fontWeight = FontWeight.Medium)
                Text("Bloccate: ${stats.blocked}", color = Color(0xFFC62828))
                Text("Consentite: ${stats.allowed}", color = Color(0xFF2E7D32))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Button(onClick = { callLogLauncher.launch(android.Manifest.permission.READ_CALL_LOG) }) {
                Text("Consenti lettura cronologia chiamate")
            }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Cerca numero o motivo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !onlyBlocked, onClick = { onlyBlocked = false }, label = { Text("Tutte") })
            FilterChip(selected = onlyBlocked, onClick = { onlyBlocked = true }, label = { Text("Bloccate") })
        }
        Spacer(Modifier.height(8.dp))
        val visible = calls.filter { c ->
            (query.isBlank() || c.number.contains(query, true) || (c.reason?.contains(query, true) == true)) &&
                (!onlyBlocked || c.outcome == "blocked")
        }
        if (visible.isEmpty()) {
            Text("Nessuna chiamata", color = Color.Gray)
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(visible, key = { it.id }) { call ->
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (call.outcome == "blocked") "BLOCCATA" else "OK",
                                color = if (call.outcome == "blocked") Color(0xFFC62828) else Color(0xFF2E7D32),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(call.number.ifEmpty { "Numero privato" }, fontWeight = FontWeight.Medium)
                                if (call.name.isNotEmpty()) Text(call.name, fontSize = 12.sp, color = Color.Gray)
                                val status = when (call.outcome) {
                                    "blocked" -> "Bloccata"
                                    "answered" -> "Accettata"
                                    "incoming" -> "In arrivo"
                                    "outgoing" -> "In uscita"
                                    "missed" -> "Non accettata"
                                    else -> "Sconosciuto"
                                }
                                Text(status, fontSize = 12.sp, color = when (call.outcome) {
                                    "blocked" -> Color(0xFFC62828)
                                    "missed" -> Color(0xFFEF6C00)
                                    else -> Color(0xFF2E7D32)
                                })
                                if (call.reason != null) Text(call.reason, fontSize = 12.sp, color = Color(0xFFC62828))
                            }
                            Text(formatDate(call.ts), fontSize = 11.sp, color = Color.Gray)
                            if (call.number.isNotEmpty()) {
                                TextButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            Db.get(ctx).addRule(call.number, "Segnalato dall'utente", "black")
                                        }
                                        Toast.makeText(ctx, "Numero segnalato e aggiunto alla lista nera", Toast.LENGTH_SHORT).show()
                                        localRefresh++
                                    }
                                }) { Text("Segnala spam") }
                                TextButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            val verdict = Rules.lookupFree(ctx, call.number)
                                            if (verdict != null) {
                                                Db.get(ctx).addRule(call.number, verdict, "black")
                                                Toast.makeText(ctx, "Aggiunto alla lista nera: $verdict", Toast.LENGTH_LONG).show()
                                            } else {
                                                val known = Rules.isKnown(ctx, call.number)
                                                if (known) {
                                                    Toast.makeText(ctx, "Numero già presente nel database o nella rubrica", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(ctx, "Numero non identificato come spam", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            localRefresh++
                                        }
                                    }
                                }) { Text("Verifica numero") }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusScreen(refresh: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val roleManager = remember { ctx.getSystemService(RoleManager::class.java) }
    var active by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var count by remember { mutableStateOf(prefs.dbCount) }
    var updated by remember { mutableStateOf(prefs.dbUpdatedAt) }
    var paused by remember { mutableStateOf(prefs.pauseUntil > System.currentTimeMillis()) }
    var url by remember { mutableStateOf(prefs.dbUrl) }
    var message by remember { mutableStateOf("") }
    var daily by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var topNumbers by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var reasons by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { onChanged() }
    LaunchedEffect(refresh) {
        active = roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        paused = prefs.pauseUntil > System.currentTimeMillis()
        url = prefs.dbUrl
        count = prefs.dbCount
        updated = prefs.dbUpdatedAt
        withContext(Dispatchers.IO) {
            val db = Db.get(ctx)
            daily = db.dailyBlockedCounts(7)
            topNumbers = db.topBlockedNumbers(5)
            reasons = db.statsByReason(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Stato", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    when {
                        paused -> "Protezione in pausa"
                        active -> "Protezione attiva"
                        else -> "Protezione non attiva"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = when {
                        paused -> Color(0xFFEF6C00)
                        active -> Color(0xFF2E7D32)
                        else -> Color(0xFFC62828)
                    }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (active) "SpamFilter è l'app di filtro chiamate predefinita."
                    else "Imposta SpamFilter come app di filtro chiamate predefinita."
                )
                Spacer(Modifier.height(12.dp))
                if (!active) {
                    Button(onClick = {
                        try {
                            roleLauncher.launch(
                                roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                            )
                        } catch (t: Throwable) {
                            Toast.makeText(ctx, "Ruolo non disponibile: ${t.message}", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Attiva protezione") }
                } else {
                    OutlinedButton(onClick = {
                        prefs.pauseUntil = if (paused) 0L else System.currentTimeMillis() + 3600_000L
                        paused = prefs.pauseUntil > System.currentTimeMillis()
                        onChanged()
                    }) { Text(if (paused) "Riattiva protezione" else "Pausa 1 ora") }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Database spam", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                Text("Numeri: $count")
                Text("Ultimo aggiornamento: ${updated.ifEmpty { "mai" }}")
                Text("Frequenza: ogni ${prefs.syncHours} ore", fontSize = 12.sp, color = Color.Gray)
                Spacer(Modifier.height(12.dp))
                Button(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            message = "Aggiornamento in corso..."
                            val res = SpamRepository.sync(ctx, prefs.dbUrl)
                            busy = false
                            res.onSuccess { r ->
                                prefs.dbCount = r.count
                                prefs.dbUpdatedAt = r.date
                                count = r.count
                                updated = r.date
                                message = "Database aggiornato: ${r.count} numeri"
                                onChanged()
                            }.onFailure { e ->
                                message = "Errore: ${e.message}"
                            }
                        }
                    }
                ) { Text(if (busy) "Aggiornamento..." else "Aggiorna database") }
                if (message.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Statistiche 7 giorni", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(8.dp))
                if (daily.isEmpty() || daily.all { it.second == 0 }) {
                    Text("Nessun blocco negli ultimi 7 giorni", color = Color.Gray, fontSize = 13.sp)
                } else {
                    Row(
                        Modifier.fillMaxWidth().height(120.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        val max = (daily.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
                        for ((label, count) in daily) {
                            Column(
                                Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height((count.toFloat() / max * 90).dp.coerceAtLeast(2.dp))
                                        .background(Color(0xFFC62828))
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(label, fontSize = 9.sp, color = Color.Gray)
                                Text(count.toString(), fontSize = 9.sp)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Numeri più bloccati", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                if (topNumbers.isEmpty()) {
                    Text("Nessun dato", color = Color.Gray, fontSize = 13.sp)
                } else {
                    for ((num, cnt) in topNumbers) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(num, Modifier.weight(1f), fontSize = 13.sp)
                            Text("$cnt", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Motivi di blocco (30 giorni)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                if (reasons.isEmpty()) {
                    Text("Nessun dato", color = Color.Gray, fontSize = 13.sp)
                } else {
                    for ((reason, cnt) in reasons) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(reason, Modifier.weight(1f), fontSize = 13.sp)
                            Text("$cnt", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListScreen(list: String, refresh: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var rules by remember { mutableStateOf<List<RuleEntry>>(emptyList()) }
    var number by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    suspend fun load(): List<RuleEntry> = withContext(Dispatchers.IO) { Db.get(ctx).getRules(list) }

    LaunchedEffect(refresh) { rules = load() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            if (list == "black") "Lista nera" else "Lista bianca",
            fontWeight = FontWeight.Bold, fontSize = 20.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (list == "black") "Numeri e prefissi bloccati. Usa * come jolly, es. +39333*"
            else "Numeri sempre consentiti. Usa * come jolly, es. +39333*",
            fontSize = 12.sp, color = Color.Gray
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = number, onValueChange = { number = it },
            label = { Text("Numero o prefisso") }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = label, onValueChange = { label = it },
            label = { Text("Etichetta (opzionale)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val v = number.trim()
                if (v.isEmpty() || v.none { it.isDigit() }) {
                    Toast.makeText(ctx, "Inserisci un numero valido", Toast.LENGTH_SHORT).show()
                } else {
                    if (v.contains('*') && !prefs.wildcards) {
                        Toast.makeText(ctx, "Jolly disattivati nelle impostazioni", Toast.LENGTH_SHORT).show()
                    }
                    scope.launch {
                        withContext(Dispatchers.IO) { Db.get(ctx).addRule(v, label.trim(), list) }
                        number = ""
                        label = ""
                        rules = load()
                        onChanged()
                    }
                }
            }) { Text("Aggiungi") }
            OutlinedButton(onClick = {
                scope.launch {
                    rules = load()
                }
            }) { Text("Aggiorna") }
            OutlinedButton(onClick = {
                val csv = rules.joinToString("\n") { "${it.number},${it.label}" }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, csv)
                    putExtra(Intent.EXTRA_SUBJECT, if (list == "black") "Lista nera" else "Lista bianca")
                }
                ctx.startActivity(Intent.createChooser(intent, "Esporta"))
            }) { Text("Esporta") }
        }
        Spacer(Modifier.height(8.dp))
        if (rules.isEmpty()) {
            Text("Nessuna regola", color = Color.Gray)
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(rules, key = { it.id }) { rule ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(rule.number, fontWeight = FontWeight.Medium)
                            if (rule.label.isNotEmpty()) Text(rule.label, fontSize = 12.sp, color = Color.Gray)
                        }
                        TextButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { Db.get(ctx).removeRule(rule.id) }
                                rules = load()
                                onChanged()
                            }
                        }) { Text("Elimina") }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(refresh: Int, onChanged: () -> Unit, onOpenWizard: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var wildcards by remember { mutableStateOf(prefs.wildcards) }
    var online by remember { mutableStateOf(prefs.onlineLookup) }
    var quiettoKey by remember { mutableStateOf(prefs.quiettoKey) }
    var phoneblockToken by remember { mutableStateOf(prefs.phoneblockToken) }
    var ipqsKey by remember { mutableStateOf(prefs.ipqsKey) }
    var twilioSid by remember { mutableStateOf(prefs.twilioSid) }
    var twilioToken by remember { mutableStateOf(prefs.twilioToken) }
    var captainKey by remember { mutableStateOf(prefs.captainKey) }
    var ignoreContacts by remember { mutableStateOf(prefs.ignoreContacts) }
    var showName by remember { mutableStateOf(prefs.showContactName) }
    var notify by remember { mutableStateOf(prefs.notifyBlocked) }
    var blockNonContacts by remember { mutableStateOf(prefs.blockNonContacts) }
    var blockUnverified by remember { mutableStateOf(prefs.blockUnverified) }
    var blockForeign by remember { mutableStateOf(prefs.blockForeign) }
    var hours by remember { mutableStateOf(prefs.syncHours.toString()) }
    var url by remember { mutableStateOf(prefs.dbUrl) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) Toast.makeText(ctx, "Permesso contatti non concesso", Toast.LENGTH_SHORT).show()
        onChanged()
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    val scope = rememberCoroutineScope()

    fun needContactsPermission() {
        if (Build.VERSION.SDK_INT >= 23 &&
            ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Impostazioni", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f)) {
            item {
                SettingSwitch("Parametri avanzati (jolly *)", wildcards) {
                    wildcards = it
                    prefs.wildcards = it
                }
                SettingSwitch("Ignora contatti", ignoreContacts) {
                    ignoreContacts = it
                    prefs.ignoreContacts = it
                    if (it) needContactsPermission()
                }
                SettingSwitch("Mostra nome contatti", showName) {
                    showName = it
                    prefs.showContactName = it
                    if (it) needContactsPermission()
                }
                SettingSwitch("Notifica i blocchi", notify) {
                    notify = it
                    prefs.notifyBlocked = it
                    if (it && Build.VERSION.SDK_INT >= 33) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                SettingSwitch("Blocca tutto tranne i contatti", blockNonContacts) {
                    blockNonContacts = it
                    prefs.blockNonContacts = it
                    if (it) needContactsPermission()
                }
                SettingSwitch("Blocca numeri non verificati (STIR/SHAKEN)", blockUnverified) {
                    blockUnverified = it
                    prefs.blockUnverified = it
                }
                SettingSwitch("Blocca chiamate dall'estero", blockForeign) {
                    blockForeign = it
                    prefs.blockForeign = it
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SettingSwitch("Controllo online (Quietto + PhoneBlock + Tellows)", online) {
                    online = it
                    prefs.onlineLookup = it
                }
                Text("API key Quietto (facoltativa, 1.000 ricerche/mese gratuite)", fontSize = 13.sp)
                OutlinedTextField(
                    value = quiettoKey,
                    onValueChange = { quiettoKey = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("Token PhoneBlock (facoltativo, funziona anche senza)", fontSize = 13.sp)
                OutlinedTextField(
                    value = phoneblockToken,
                    onValueChange = { phoneblockToken = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("Chiave IPQualityScore (facoltativa)", fontSize = 13.sp)
                OutlinedTextField(
                    value = ipqsKey,
                    onValueChange = { ipqsKey = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("Account SID Twilio (facoltativo)", fontSize = 13.sp)
                OutlinedTextField(
                    value = twilioSid,
                    onValueChange = { twilioSid = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("Auth Token Twilio (facoltativo)", fontSize = 13.sp)
                OutlinedTextField(
                    value = twilioToken,
                    onValueChange = { twilioToken = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("Chiave CaptainVerify (facoltativa)", fontSize = 13.sp)
                OutlinedTextField(
                    value = captainKey,
                    onValueChange = { captainKey = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Button(onClick = {
                    prefs.quiettoKey = quiettoKey
                    prefs.phoneblockToken = phoneblockToken
                    prefs.ipqsKey = ipqsKey
                    prefs.twilioSid = twilioSid
                    prefs.twilioToken = twilioToken
                    prefs.captainKey = captainKey
                    quiettoKey = prefs.quiettoKey
                    phoneblockToken = prefs.phoneblockToken
                    ipqsKey = prefs.ipqsKey
                    twilioSid = prefs.twilioSid
                    twilioToken = prefs.twilioToken
                    captainKey = prefs.captainKey
                    Toast.makeText(ctx, "Servizi online salvati", Toast.LENGTH_SHORT).show()
                    onChanged()
                }) { Text("Salva servizi online") }
                Spacer(Modifier.height(12.dp))
                Text("Frequenza aggiornamento database (ore, 1-48)", fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = hours,
                        onValueChange = { hours = it.filter { ch -> ch.isDigit() }.take(2) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val h = hours.toIntOrNull() ?: 6
                        prefs.syncHours = h
                        hours = prefs.syncHours.toString()
                        com.spamfilter.app.SyncScheduler.schedule(ctx, prefs.syncHours)
                        Toast.makeText(ctx, "Frequenza salvata", Toast.LENGTH_SHORT).show()
                        onChanged()
                    }) { Text("Salva") }
                }
                Spacer(Modifier.height(12.dp))
                Text("URL feed aggiuntivo (facoltativo, testo o JSON)", fontSize = 13.sp)
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val u = url.trim()
                        if (u.startsWith("http://") || u.startsWith("https://")) {
                            prefs.dbUrl = u
                            Toast.makeText(ctx, "URL salvato. Aggiorna il database dalla scheda Stato.", Toast.LENGTH_LONG).show()
                            onChanged()
                        } else {
                            Toast.makeText(ctx, "URL non valido", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Salva URL") }
                    OutlinedButton(onClick = {
                        url = Prefs.DEFAULT_URL
                        prefs.dbUrl = Prefs.DEFAULT_URL
                        onChanged()
                    }) { Text("Predefinito") }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            Db.get(ctx).clearCalls()
                            Db.get(ctx).clearCache()
                        }
                        Toast.makeText(ctx, "Cronologia e cache svuotate", Toast.LENGTH_SHORT).show()
                        onChanged()
                    }
                }) { Text("Svuota cronologia chiamate e cache") }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { onOpenWizard() }) { Text("Riavvia configurazione guidata") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun formatDate(ts: Long): String =
    SimpleDateFormat("dd/MM HH:mm", Locale.ITALIAN).format(Date(ts))
