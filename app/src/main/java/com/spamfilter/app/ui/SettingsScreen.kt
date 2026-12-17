package com.spamfilter.app.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamfilter.app.SyncScheduler
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.ServiceTestResult
import com.spamfilter.app.data.SpamImport
import com.spamfilter.app.data.SpamRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(refresh: Int, onChanged: () -> Unit, onOpenWizard: () -> Unit) {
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
    var callfilterKey by remember { mutableStateOf(prefs.callfilterKey) }
    var ignoreContacts by remember { mutableStateOf(prefs.ignoreContacts) }
    var showName by remember { mutableStateOf(prefs.showContactName) }
    var notify by remember { mutableStateOf(prefs.notifyBlocked) }
    var blockNonContacts by remember { mutableStateOf(prefs.blockNonContacts) }
    var blockUnverified by remember { mutableStateOf(prefs.blockUnverified) }
    var blockForeign by remember { mutableStateOf(prefs.blockForeign) }
    var smsScreening by remember { mutableStateOf(prefs.smsScreening) }
    var protectionEnabled by remember { mutableStateOf(prefs.protectionEnabled) }
    var callbackProtection by remember { mutableStateOf(prefs.callbackProtection) }
    var profile by remember { mutableStateOf(prefs.profile) }
    var expectingUntil by remember { mutableStateOf(prefs.expectingUntil) }
    var quietHoursEnabled by remember { mutableStateOf(prefs.quietHoursEnabled) }
    var quietStartText by remember { mutableStateOf("%02d:%02d".format(prefs.quietStart / 60, prefs.quietStart % 60)) }
    var quietEndText by remember { mutableStateOf("%02d:%02d".format(prefs.quietEnd / 60, prefs.quietEnd % 60)) }
    var autoCleanupDays by remember { mutableStateOf(prefs.autoCleanupDays.toString()) }
    var showProtectionTest by remember { mutableStateOf(false) }
    var selectedSection by remember { mutableStateOf(-1) }
    var showProfileInfo by remember { mutableStateOf(false) }
    var blockPrivate by remember { mutableStateOf(prefs.blockPrivate) }
    var silenceBlocked by remember { mutableStateOf(prefs.silenceBlocked) }
    var hours by remember { mutableStateOf(prefs.syncHours.toString()) }
    var url by remember { mutableStateOf(prefs.dbUrl) }
    var pendingContactSetting by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var importingDb by remember { mutableStateOf(false) }
    var testResults by remember { mutableStateOf<List<ServiceTestResult>?>(null) }
    var serviceOrder by remember { mutableStateOf(prefs.serviceOrder) }
    var disabledServices by remember {
        mutableStateOf(OnlineService.values().filter { !prefs.isServiceEnabled(it) }.toSet())
    }
    val scope = rememberCoroutineScope()

    fun moveService(index: Int, delta: Int) {
        val target = index + delta
        if (target !in serviceOrder.indices) return
        val list = serviceOrder.toMutableList()
        val tmp = list[index]
        list[index] = list[target]
        list[target] = tmp
        serviceOrder = list
        prefs.serviceOrder = list
        onChanged()
    }

    fun setServiceEnabled(svc: OnlineService, enabled: Boolean) {
        prefs.setServiceEnabled(svc, enabled)
        disabledServices = if (enabled) disabledServices - svc else disabledServices + svc
        onChanged()
    }

    fun applyContactSetting(key: String) {
        when (key) {
            "ignore" -> {
                prefs.ignoreContacts = true
                ignoreContacts = true
                profile = "personalizzato"
                prefs.profile = "personalizzato"
            }
            "showname" -> {
                prefs.showContactName = true
                showName = true
            }
            "blocknon" -> {
                prefs.blockNonContacts = true
                blockNonContacts = true
                profile = "personalizzato"
                prefs.profile = "personalizzato"
            }
        }
    }

    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingContactSetting
        pendingContactSetting = null
        if (granted && pending != null) {
            applyContactSetting(pending)
        } else if (!granted) {
            Toast.makeText(
                ctx,
                "Permesso contatti necessario per questa opzione",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun onContactToggle(key: String, checked: Boolean, off: () -> Unit) {
        if (!checked) {
            off()
            return
        }
        if (hasPermission(ctx, Manifest.permission.READ_CONTACTS)) {
            applyContactSetting(key)
        } else {
            pendingContactSetting = key
            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                ctx,
                "Permesso notifiche non concesso: puoi attivarlo dalle impostazioni di sistema",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            prefs.smsScreening = true
            smsScreening = true
        } else {
            Toast.makeText(
                ctx,
                "Permesso SMS necessario per questa funzione",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val dbImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !importingDb) {
            importingDb = true
            scope.launch {
                val (msg, changed) = withContext(Dispatchers.IO) {
                    try {
                        val text = ctx.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: return@withContext Pair("Impossibile leggere il file selezionato", false)
                        val entries = SpamImport.parse(text)
                        if (entries.isEmpty()) {
                            return@withContext Pair(
                                "Nessun numero valido trovato nel file. Usa righe numero,etichetta oppure JSON.",
                                false
                            )
                        }
                        val db = Db.get(ctx)
                        db.mergeSpam(entries)
                        SpamRepository.invalidate()
                        val total = db.spamCount()
                        prefs.dbCount = total
                        val msg = "Importati ${formatCount(entries.size)} numeri (totale ${formatCount(total)})"
                        Pair(msg, true)
                    } catch (e: Throwable) {
                        Pair("Errore nell'importazione: ${e.message ?: "sconosciuto"}", false)
                    }
                }
                importingDb = false
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                if (changed) onChanged()
            }
        }
    }

    val versionName = remember {
        runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (selectedSection != -1) {
            item {
                OutlinedButton(onClick = { selectedSection = -1 }, modifier = Modifier.fillMaxWidth()) {
                    Text("← Tutte le impostazioni")
                }
            }
        }
        if (selectedSection == -1) {
            item {
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Scegli una sezione", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        listOf(
                            0 to ("Protezione" to "Profilo, callback, quiete, contatti"),
                            1 to ("Online" to "Servizi, chiavi, ordine"),
                            2 to ("Database" to "Aggiornamento, URL, importazione"),
                            3 to ("Dati" to "Pulizia, test, versione")
                        ).forEach { (idx, pair) ->
                            val (title, sub) = pair
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                onClick = { selectedSection = idx }
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = when (idx) {
                                            0 -> Icons.Filled.Lock
                                            1 -> Icons.Filled.Settings
                                            2 -> Icons.Filled.Refresh
                                            else -> Icons.Filled.Info
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            if (selectedSection != 0) return@item
            AppCard {
                Column {
                    CardTitle("Protezione", icon = Icons.Filled.Lock)
                    Spacer(Modifier.height(4.dp))
                    SettingSwitch(
                        "Protezione attiva",
                        protectionEnabled,
                        "Se disattivata, SpamFilter non blocca nessuna chiamata",
                        info = "Attiva o disattiva tutta la protezione. Se disattivata, nessuna chiamata viene bloccata."
                    ) {
                        protectionEnabled = it
                        prefs.protectionEnabled = it
                        profile = "personalizzato"
                        prefs.profile = "personalizzato"
                        onChanged()
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Profilo di protezione", fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { showProfileInfo = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Info, contentDescription = "Informazioni", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            "recommended" to "Consigliato",
                            "strict" to "Strict",
                            "contacts" to "Solo contatti",
                            "off" to "Disattivato",
                            "personalizzato" to "Personalizzato"
                        ).forEach { (id, label) ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = profile == id,
                                    onClick = {
                                        profile = id
                                        prefs.profile = id
                                        when (id) {
                                            "recommended" -> {
                                                prefs.protectionEnabled = true
                                                prefs.ignoreContacts = true
                                                prefs.blockNonContacts = false
                                                prefs.blockForeign = false
                                                prefs.blockUnverified = false
                                                prefs.blockPrivate = false
                                                prefs.silenceBlocked = false
                                                prefs.callbackProtection = true
                                                protectionEnabled = true
                                                ignoreContacts = true
                                                blockNonContacts = false
                                                blockForeign = false
                                                blockUnverified = false
                                                blockPrivate = false
                                                silenceBlocked = false
                                                callbackProtection = true
                                            }
                                            "strict" -> {
                                                prefs.protectionEnabled = true
                                                prefs.ignoreContacts = true
                                                prefs.blockNonContacts = false
                                                prefs.blockForeign = true
                                                prefs.blockUnverified = true
                                                prefs.blockPrivate = true
                                                prefs.callbackProtection = true
                                                protectionEnabled = true
                                                ignoreContacts = true
                                                blockNonContacts = false
                                                blockForeign = true
                                                blockUnverified = true
                                                blockPrivate = true
                                                callbackProtection = true
                                            }
                                            "contacts" -> {
                                                prefs.protectionEnabled = true
                                                prefs.blockNonContacts = true
                                                prefs.callbackProtection = true
                                                protectionEnabled = true
                                                blockNonContacts = true
                                                callbackProtection = true
                                            }
                                            "off" -> {
                                                prefs.protectionEnabled = false
                                                protectionEnabled = false
                                            }
                                        }
                                        onChanged()
                                    }
                                )
                                Text(label, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
    
                    SettingSwitch(
                        "Protezione callback",
                        callbackProtection,
                        "Non blocca chi ti ha chiamato di recente o che hai chiamato tu",
                        info = "Evita di bloccare numeri con cui hai avuto contatti recenti."
                    ) {
                        callbackProtection = it
                        prefs.callbackProtection = it
                        profile = "personalizzato"
                        prefs.profile = "personalizzato"
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Mi aspetto una chiamata", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Text(
                        if (expectingUntil > System.currentTimeMillis())
                            "Attiva fino a ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.ITALIAN).format(java.util.Date(expectingUntil))}"
                        else "Disattivata",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    var expectingExpanded by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { expectingExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (expectingUntil > System.currentTimeMillis()) "Modifica" else "Attiva", fontSize = 11.sp)
                        }
                        DropdownMenu(expanded = expectingExpanded, onDismissRequest = { expectingExpanded = false }) {
                            DropdownMenuItem(text = { Text("Disattiva") }, onClick = {
                                expectingUntil = 0L
                                prefs.expectingUntil = 0L
                                expectingExpanded = false
                            })
                            DropdownMenuItem(text = { Text("1 ora") }, onClick = {
                                expectingUntil = System.currentTimeMillis() + 3600_000L
                                prefs.expectingUntil = expectingUntil
                                expectingExpanded = false
                            })
                            DropdownMenuItem(text = { Text("3 ore") }, onClick = {
                                expectingUntil = System.currentTimeMillis() + 3 * 3600_000L
                                prefs.expectingUntil = expectingUntil
                                expectingExpanded = false
                            })
                            DropdownMenuItem(text = { Text("Fino a mezzanotte") }, onClick = {
                                val cal = java.util.Calendar.getInstance().apply {
                                    set(java.util.Calendar.HOUR_OF_DAY, 23)
                                    set(java.util.Calendar.MINUTE, 59)
                                }
                                expectingUntil = cal.timeInMillis
                                prefs.expectingUntil = expectingUntil
                                expectingExpanded = false
                            })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        "Ore di quiete",
                        quietHoursEnabled,
                        "Blocca gli sconosciuti nella fascia oraria impostata",
                        info = "Blocca le chiamate da sconosciuti solo negli orari indicati."
                    ) {
                        quietHoursEnabled = it
                        prefs.quietHoursEnabled = it
                        profile = "personalizzato"
                        prefs.profile = "personalizzato"
                    }
                    if (quietHoursEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = quietStartText,
                                    onValueChange = { quietStartText = it },
                                    label = { Text("Inizio (HH:MM)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = quietEndText,
                                    onValueChange = { quietEndText = it },
                                    label = { Text("Fine (HH:MM)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Button(onClick = {
                                fun parse(t: String): Int? {
                                    val parts = t.split(":")
                                    if (parts.size != 2) return null
                                    val h = parts[0].toIntOrNull() ?: return null
                                    val m = parts[1].toIntOrNull() ?: return null
                                    if (h !in 0..23 || m !in 0..59) return null
                                    return h * 60 + m
                                }
                                val s = parse(quietStartText)
                                val e = parse(quietEndText)
                                if (s == null || e == null) {
                                    Toast.makeText(ctx, "Formato orario non valido", Toast.LENGTH_SHORT).show()
                                } else {
                                    prefs.quietStart = s
                                    prefs.quietEnd = e
                                    Toast.makeText(ctx, "Ore di quiete salvate", Toast.LENGTH_SHORT).show()
                                }
                            }) { Text("Salva", fontSize = 11.sp) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showProtectionTest = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Test di protezione") }
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        "Parametri avanzati (jolly *)",
                        wildcards,
                        "Consente * nelle regole, es. +39333*",
                        info = "Permette di usare il carattere * come jolly nelle regole."
                    ) {
                        wildcards = it
                        prefs.wildcards = it
                        profile = "personalizzato"
                        prefs.profile = "personalizzato"
                    }
                    SettingSwitch(
                        "Ignora contatti",
                        ignoreContacts,
                        "Non bloccare mai i numeri presenti in rubrica",
                        info = "I contatti in rubrica non vengono mai bloccati."
                    ) { checked ->
                        onContactToggle("ignore", checked) {
                            prefs.ignoreContacts = false
                            ignoreContacts = false
                            profile = "personalizzato"
                            prefs.profile = "personalizzato"
                        }
                    }
                    SettingSwitch(
                        "Mostra nome contatti",
                        showName,
                        "Recupera il nome dalla rubrica durante la chiamata",
                        info = "Mostra il nome del contatto quando il numero è in rubrica."
                    ) { checked ->
                        onContactToggle("showname", checked) {
                            prefs.showContactName = false
                            showName = false
                        }
                    }
                    SettingSwitch(
                        "Blocca tutto tranne i contatti",
                        blockNonContacts,
                        "Rifiuta ogni numero non presente in rubrica",
                        info = "Blocca tutte le chiamate da numeri non salvati in rubrica."
                    ) { checked ->
                        onContactToggle("blocknon", checked) {
                            prefs.blockNonContacts = false
                            blockNonContacts = false
                            profile = "personalizzato"
                            prefs.profile = "personalizzato"
                        }
                    }
                    SettingSwitch(
                        "Blocca numeri non verificati (STIR/SHAKEN)",
                        blockUnverified,
                        "Richiede Android 11+ e supporto dell'operatore. Non blocca i contatti in rubrica",
                        info = "Blocca i numeri con verifica chiamante fallita (STIR/SHAKEN)."
                    ) {
                        blockUnverified = it
                        prefs.blockUnverified = it
                        profile = "personalizzato"
                        prefs.profile = "personalizzato"
                    }
                    SettingSwitch(
                        "Blocca chiamate dall'estero",
                        blockForeign,
                        "Rifiuta i numeri con prefisso internazionale non italiano. Non blocca i contatti in rubrica",
                        info = "Blocca le chiamate con prefisso non italiano."
                    ) {
                        blockForeign = it
                        prefs.blockForeign = it
                        profile = "personalizzato"
                        prefs.profile = "personalizzato"
                    }
                    SettingSwitch(
                        "Blocca numeri privati",
                        blockPrivate,
                        "Rifiuta le chiamate senza numero chiamante (anonime)",
                        info = "Blocca le chiamate da numero privato."
                    ) {
                        blockPrivate = it
                        prefs.blockPrivate = it
                        profile = "personalizzato"
                        prefs.profile = "personalizzato"
                    }

                    SettingSwitch(
                        "Blocca SMS spam",
                        smsScreening,
                        "Controlla il mittente degli SMS in arrivo e blocca quelli nel database spam. " +
                            "L'SMS può restare nell'app Messaggi del telefono, ma viene segnalato",
                        info = "Blocca gli SMS provenienti da numeri spam noti."
                    ) { checked ->
                        if (!checked) {
                            prefs.smsScreening = false
                            smsScreening = false
                        } else if (hasPermission(ctx, Manifest.permission.RECEIVE_SMS)) {
                            prefs.smsScreening = true
                            smsScreening = true
                        } else {
                            smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                        }
                    }
                    SettingSwitch(
                        "Silenzia invece di rifiutare",
                        silenceBlocked,
                        "Le chiamate bloccate non squillano né vibrano, ma non vengono rifiutate",
                        info = "Silenzia le chiamate bloccate invece di rifiutarle."
                    ) {
                        silenceBlocked = it
                        prefs.silenceBlocked = it
                        profile = "personalizzato"
                        prefs.profile = "personalizzato"
                    }
                    SettingSwitch(
                        "Notifica i blocchi",
                        notify,
                        "Mostra una notifica per ogni chiamata bloccata",
                        info = "Mostra una notifica quando una chiamata viene bloccata."
                    ) { checked ->
                        notify = checked
                        prefs.notifyBlocked = checked
                        if (checked && Build.VERSION.SDK_INT >= 33 &&
                            !hasPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                        ) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }
            }
        }

        item {
            if (selectedSection != 1) return@item
            AppCard {
                Column {
                    CardTitle("Controllo online", icon = Icons.Filled.Settings)
                    Spacer(Modifier.height(4.dp))
                    SettingSwitch(
                        "Controllo online attivo",
                        online,
                        "Per i numeri non in locale: Quietto, PhoneBlock, Tellows e altri",
                        info = "Controlla i numeri sconosciuti anche nei servizi online."
                    ) {
                        online = it
                        prefs.onlineLookup = it
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Ordine di verifica e servizi attivi",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "I servizi vengono interrogati dall'alto verso il basso. Usa le frecce per cambiare l'ordine e l'interruttore per abilitarli o disabilitarli.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 14.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    serviceOrder.forEachIndexed { index, svc ->
                        val enabled = svc !in disabledServices
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${index + 1}. ${svc.title}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (enabled) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { moveService(index, -1) },
                                enabled = index > 0,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowUp,
                                    contentDescription = "Sposta su ${svc.title}",
                                    tint = if (index > 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                )
                            }
                            IconButton(
                                onClick = { moveService(index, 1) },
                                enabled = index < serviceOrder.lastIndex,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowDown,
                                    contentDescription = "Sposta giù ${svc.title}",
                                    tint = if (index < serviceOrder.lastIndex)
                                        MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                )
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { setServiceEnabled(svc, it) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    SecretField(
                        label = "API key Quietto (facoltativa, 1.000 ricerche/mese)",
                        value = quiettoKey,
                        onChange = { quiettoKey = it }
                    )
                    ExternalLink(
                        "Ottieni la chiave su quietto.it",
                        "https://quietto.it/api/dashboard"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = "Token PhoneBlock (facoltativo)",
                        value = phoneblockToken,
                        onChange = { phoneblockToken = it }
                    )
                    ExternalLink(
                        "Crea il token nelle impostazioni PhoneBlock",
                        "https://phoneblock.net/phoneblock/settings"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = "Chiave IPQualityScore (facoltativa)",
                        value = ipqsKey,
                        onChange = { ipqsKey = it }
                    )
                    ExternalLink(
                        "Crea un account IPQualityScore",
                        "https://www.ipqualityscore.com/create-account"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = "Account SID Twilio (facoltativo)",
                        value = twilioSid,
                        onChange = { twilioSid = it }
                    )
                    Spacer(Modifier.height(6.dp))
                    SecretField(
                        label = "Auth Token Twilio (facoltativo)",
                        value = twilioToken,
                        onChange = { twilioToken = it }
                    )
                    ExternalLink(
                        "Apri la console Twilio",
                        "https://console.twilio.com/"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = "Chiave CaptainVerify (facoltativa)",
                        value = captainKey,
                        onChange = { captainKey = it }
                    )
                    ExternalLink(
                        "Crea un account CaptainVerify",
                        "https://dashboard.captainverify.com/register.html"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = "API key CallFilter (facoltativa)",
                        value = callfilterKey,
                        onChange = { callfilterKey = it }
                    )
                    ExternalLink(
                        "Documentazione API CallFilter",
                        "https://api.callfilter.app/apis-readme.html"
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            prefs.quiettoKey = quiettoKey
                            prefs.phoneblockToken = phoneblockToken
                            prefs.ipqsKey = ipqsKey
                            prefs.twilioSid = twilioSid
                            prefs.twilioToken = twilioToken
                            prefs.captainKey = captainKey
                            prefs.callfilterKey = callfilterKey
                            quiettoKey = prefs.quiettoKey
                            phoneblockToken = prefs.phoneblockToken
                            ipqsKey = prefs.ipqsKey
                            twilioSid = prefs.twilioSid
                            twilioToken = prefs.twilioToken
                            captainKey = prefs.captainKey
                            callfilterKey = prefs.callfilterKey
                            Toast.makeText(ctx, "Servizi online salvati", Toast.LENGTH_SHORT).show()
                            onChanged()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Salva servizi online") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        enabled = !testing,
                        onClick = {
                            testing = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    OnlineLookup.testServices(
                                        prefs = prefs,
                                        quiettoKey = quiettoKey,
                                        phoneblockToken = phoneblockToken,
                                        ipqsKey = ipqsKey,
                                        twilioSid = twilioSid,
                                        twilioToken = twilioToken,
                                        captainKey = captainKey
                                    )
                                }
                                testing = false
                                testResults = res
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (testing) {
                            CircularProgressIndicator(
                                modifier = Modifier.width(18.dp).height(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Test in corso...")
                        } else {
                            Text("Testa servizio")
                        }
                    }
                }
            }
        }

        item {
            if (selectedSection != 2) return@item
            AppCard {
                Column {
                    CardTitle("Database", icon = Icons.Filled.Refresh)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Frequenza aggiornamento automatico (ore, 1-48)",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = hours,
                            onValueChange = { hours = it.filter { ch -> ch.isDigit() }.take(2) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            val h = hours.toIntOrNull()
                            if (h == null || h !in 1..48) {
                                Toast.makeText(
                                    ctx,
                                    "Inserisci un valore tra 1 e 48",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                prefs.syncHours = h
                                hours = prefs.syncHours.toString()
                                SyncScheduler.schedule(ctx, prefs.syncHours)
                                Toast.makeText(ctx, "Frequenza salvata", Toast.LENGTH_SHORT).show()
                                onChanged()
                            }
                        }) { Text("Salva") }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "URL feed aggiuntivo (facoltativo, testo o JSON)",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val u = url.trim()
                            if (u.startsWith("https://")) {
                                prefs.dbUrl = u
                                Toast.makeText(
                                    ctx,
                                    "URL salvato. Aggiorna il database dalla scheda Stato.",
                                    Toast.LENGTH_LONG
                                ).show()
                                onChanged()
                            } else {
                                Toast.makeText(
                                    ctx,
                                    "Inserisci un URL valido che inizi con https://",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }) { Text("Salva URL") }
                        OutlinedButton(onClick = {
                            url = Prefs.DEFAULT_URL
                            prefs.dbUrl = Prefs.DEFAULT_URL
                            Toast.makeText(
                                ctx,
                                "Feed aggiuntivo rimosso",
                                Toast.LENGTH_SHORT
                            ).show()
                            onChanged()
                        }) { Text("Predefinito") }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Pulizia automatica cronologia (giorni, 0 = disattivata)",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = autoCleanupDays,
                            onValueChange = { autoCleanupDays = it.filter { ch -> ch.isDigit() }.take(3) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            val d = autoCleanupDays.toIntOrNull() ?: 0
                            prefs.autoCleanupDays = d
                            if (d > 0) {
                                scope.launch {
                                    withContext(Dispatchers.IO) { Db.get(ctx).deleteCallsOlderThan(d) }
                                    Toast.makeText(ctx, "Cronologia pulita", Toast.LENGTH_SHORT).show()
                                    onChanged()
                                }
                            } else {
                                Toast.makeText(ctx, "Pulizia automatica disattivata", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("Applica") }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Importa database da file",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Aggiunge numeri al database locale senza rimuovere quelli esistenti. " +
                            "Formati: CSV/TXT (una riga numero,etichetta) oppure JSON.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        enabled = !importingDb,
                        onClick = { dbImportLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (importingDb) {
                            CircularProgressIndicator(
                                modifier = Modifier.width(18.dp).height(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Importazione...")
                        } else {
                            Text("Scegli file CSV/TXT/JSON")
                        }
                    }
                }
            }
        }

        item {
            if (selectedSection != 3) return@item
            AppCard {
                Column {
                    CardTitle("Dati e configurazione", icon = Icons.Filled.Info)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Svuota cronologia chiamate e cache",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenWizard,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Riavvia configurazione guidata") }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "SpamFilter $versionName",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item { Spacer(Modifier.height(4.dp)) }
    }

    val results = testResults
    if (results != null) {
        AlertDialog(
            onDismissRequest = { testResults = null },
            title = { Text("Test servizio") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Numero di prova: +393331234567",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    results.forEach { r ->
                        val color = when (r.ok) {
                            true -> MaterialTheme.colorScheme.primary
                            false -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = when (r.ok) {
                                    true -> Icons.Filled.CheckCircle
                                    false -> Icons.Filled.Warning
                                    else -> Icons.Filled.Info
                                },
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.width(18.dp).height(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(r.detail, fontSize = 12.sp, color = color)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { testResults = null }) { Text("Chiudi") }
            }
        )
    }

    if (showProtectionTest) {
        AlertDialog(
            onDismissRequest = { showProtectionTest = false },
            title = { Text("Test di protezione") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Protezione attiva: ${if (protectionEnabled) "Sì" else "No"}")
                    Text("Permesso contatti: ${if (hasPermission(ctx, Manifest.permission.READ_CONTACTS)) "OK" else "Mancante"}")
                    Text("Permesso cronologia: ${if (hasPermission(ctx, Manifest.permission.READ_CALL_LOG)) "OK" else "Mancante"}")
                    Text("Permesso SMS: ${if (hasPermission(ctx, Manifest.permission.RECEIVE_SMS)) "OK" else "Mancante"}")
                    Text("Permesso notifiche: ${if (hasPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)) "OK" else "Mancante"}")
                    Text("Numeri nel database: ${formatCount(Db.get(ctx).spamCount())}")
                    Text("Profilo: $profile")
                }
            },
            confirmButton = { TextButton(onClick = { showProtectionTest = false }) { Text("Chiudi") } }
        )
    }

    if (showProfileInfo) {
        AlertDialog(
            onDismissRequest = { showProfileInfo = false },
            title = { Text("Profili di protezione") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Consigliato: blocca solo spam noto, liste nere e regole. Non blocca contatti.", fontSize = 13.sp)
                    Text("Strict: come Consigliato, ma blocca anche estero, numeri non verificati e numeri privati.", fontSize = 13.sp)
                    Text("Solo contatti: blocca tutti i numeri non presenti in rubrica.", fontSize = 13.sp)
                    Text("Disattivato: nessuna chiamata viene bloccata.", fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showProfileInfo = false }) { Text("Chiudi") } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { if (!clearing) confirmClear = false },
            title = { Text("Svuotare i dati?") },
            text = {
                Text(
                    "Verranno eliminate la cronologia delle chiamate e la cache dei controlli online. " +
                        "Le regole di lista nera e bianca non vengono toccate.",
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !clearing,
                    onClick = {
                        clearing = true
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                val db = Db.get(ctx)
                                db.clearCalls()
                                db.clearCache()
                            }
                            clearing = false
                            confirmClear = false
                            Toast.makeText(ctx, "Cronologia e cache svuotate", Toast.LENGTH_SHORT).show()
                            onChanged()
                        }
                    }
                ) {
                    Text("Svuota", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(enabled = !clearing, onClick = { confirmClear = false }) {
                    Text("Annulla")
                }
            }
        )
    }
}
