package com.spamfilter.app.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamfilter.app.SyncScheduler
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.ServiceTestResult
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
    var ignoreContacts by remember { mutableStateOf(prefs.ignoreContacts) }
    var showName by remember { mutableStateOf(prefs.showContactName) }
    var notify by remember { mutableStateOf(prefs.notifyBlocked) }
    var blockNonContacts by remember { mutableStateOf(prefs.blockNonContacts) }
    var blockUnverified by remember { mutableStateOf(prefs.blockUnverified) }
    var blockForeign by remember { mutableStateOf(prefs.blockForeign) }
    var hours by remember { mutableStateOf(prefs.syncHours.toString()) }
    var url by remember { mutableStateOf(prefs.dbUrl) }
    var pendingContactSetting by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResults by remember { mutableStateOf<List<ServiceTestResult>?>(null) }
    val scope = rememberCoroutineScope()

    fun applyContactSetting(key: String) {
        when (key) {
            "ignore" -> {
                prefs.ignoreContacts = true
                ignoreContacts = true
            }
            "showname" -> {
                prefs.showContactName = true
                showName = true
            }
            "blocknon" -> {
                prefs.blockNonContacts = true
                blockNonContacts = true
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
        item {
            AppCard {
                Column {
                    CardTitle("Protezione")
                    Spacer(Modifier.height(4.dp))
                    SettingSwitch(
                        "Parametri avanzati (jolly *)",
                        wildcards,
                        "Consente * nelle regole, es. +39333*"
                    ) {
                        wildcards = it
                        prefs.wildcards = it
                    }
                    SettingSwitch(
                        "Ignora contatti",
                        ignoreContacts,
                        "Non bloccare mai i numeri presenti in rubrica"
                    ) { checked ->
                        onContactToggle("ignore", checked) {
                            prefs.ignoreContacts = false
                            ignoreContacts = false
                        }
                    }
                    SettingSwitch(
                        "Mostra nome contatti",
                        showName,
                        "Recupera il nome dalla rubrica durante la chiamata"
                    ) { checked ->
                        onContactToggle("showname", checked) {
                            prefs.showContactName = false
                            showName = false
                        }
                    }
                    SettingSwitch(
                        "Blocca tutto tranne i contatti",
                        blockNonContacts,
                        "Rifiuta ogni numero non presente in rubrica"
                    ) { checked ->
                        onContactToggle("blocknon", checked) {
                            prefs.blockNonContacts = false
                            blockNonContacts = false
                        }
                    }
                    SettingSwitch(
                        "Blocca numeri non verificati (STIR/SHAKEN)",
                        blockUnverified,
                        "Richiede Android 11+ e supporto dell'operatore"
                    ) {
                        blockUnverified = it
                        prefs.blockUnverified = it
                    }
                    SettingSwitch(
                        "Blocca chiamate dall'estero",
                        blockForeign,
                        "Rifiuta i numeri con prefisso internazionale non italiano"
                    ) {
                        blockForeign = it
                        prefs.blockForeign = it
                    }
                    SettingSwitch(
                        "Notifica i blocchi",
                        notify,
                        "Mostra una notifica per ogni chiamata bloccata"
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
            AppCard {
                Column {
                    CardTitle("Controllo online")
                    Spacer(Modifier.height(4.dp))
                    SettingSwitch(
                        "Controllo online attivo",
                        online,
                        "Per i numeri non in locale: Quietto, PhoneBlock, Tellows e altri"
                    ) {
                        online = it
                        prefs.onlineLookup = it
                    }
                    Spacer(Modifier.height(8.dp))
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
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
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
            AppCard {
                Column {
                    CardTitle("Database")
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
                }
            }
        }

        item {
            AppCard {
                Column {
                    CardTitle("Dati e configurazione")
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
