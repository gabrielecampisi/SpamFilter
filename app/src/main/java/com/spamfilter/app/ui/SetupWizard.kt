package com.spamfilter.app.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.SpamRepository
import kotlinx.coroutines.launch

private const val WIZ_STEPS = 7

@Composable
fun SetupWizard(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val roleManager = remember { ctx.getSystemService(RoleManager::class.java) }
    val powerManager = remember { ctx.getSystemService(PowerManager::class.java) }
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(0) }

    var notifGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var contactsGranted by remember {
        mutableStateOf(
            ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var roleHeld by remember {
        mutableStateOf(roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING))
    }
    var batteryOk by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(ctx.packageName))
    }

    fun refresh() {
        notifGranted = Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        contactsGranted = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        roleHeld = roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        batteryOk = powerManager.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refresh() }
    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refresh() }
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refresh() }
    val batteryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refresh() }

    var busy by remember { mutableStateOf(false) }
    var dbMessage by remember {
        mutableStateOf(
            if (prefs.dbCount > 0) "Numeri nel database: ${prefs.dbCount}" else ""
        )
    }
    var online by remember { mutableStateOf(prefs.onlineLookup) }
    var quietto by remember { mutableStateOf(prefs.quiettoKey) }
    var phoneblock by remember { mutableStateOf(prefs.phoneblockToken) }

    fun finish() {
        prefs.wizardDone = true
        onFinish()
    }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Configurazione guidata", fontSize = 13.sp, color = Color.Gray)
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { (step + 1) / WIZ_STEPS.toFloat() },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text("Passaggio ${step + 1} di $WIZ_STEPS", fontSize = 12.sp, color = Color.Gray)
        Spacer(Modifier.height(16.dp))

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (step) {
                0 -> {
                    WizardTitle("Benvenuto in SpamFilter")
                    WizardText(
                        "SpamFilter blocca le chiamate spam prima che il telefono squilli. " +
                            "Controlla i numeri in arrivo con il database italiano e con i servizi " +
                            "online Quietto e PhoneBlock."
                    )
                    Spacer(Modifier.height(12.dp))
                    WizardText("In pochi passaggi configuriamo tutto:")
                    Spacer(Modifier.height(6.dp))
                    WizardText("• Permessi per notifiche e contatti")
                    WizardText("• App predefinita per il filtro chiamate")
                    WizardText("• Risparmio batteria disattivato")
                    WizardText("• Download del database spam italiano")
                    WizardText("• Servizi online (facoltativi)")
                }
                1 -> {
                    WizardTitle("Permessi")
                    WizardText("Servono per mostrare le notifiche dei blocchi e riconoscere i contatti.")
                    Spacer(Modifier.height(12.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Notifiche", fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(6.dp))
                            if (notifGranted) {
                                Text("Concesso", color = Color(0xFF2E7D32))
                            } else {
                                Button(onClick = {
                                    if (Build.VERSION.SDK_INT >= 33) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }) { Text("Consenti notifiche") }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Contatti", fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(6.dp))
                            if (contactsGranted) {
                                Text("Concesso", color = Color(0xFF2E7D32))
                            } else {
                                Button(onClick = {
                                    contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }) { Text("Consenti contatti") }
                            }
                        }
                    }
                }
                2 -> {
                    WizardTitle("App predefinita")
                    WizardText(
                        "Imposta SpamFilter come app di filtro chiamate predefinita. " +
                            "Solo così Android gli permette di controllare e rifiutare le chiamate in arrivo."
                    )
                    Spacer(Modifier.height(14.dp))
                    if (roleHeld) {
                        Text("SpamFilter è l'app predefinita per il filtro chiamate.", color = Color(0xFF2E7D32))
                    } else {
                        Button(onClick = {
                            try {
                                roleLauncher.launch(
                                    roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                                )
                            } catch (t: Throwable) {
                                Toast.makeText(ctx, "Ruolo non disponibile: ${t.message}", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("Imposta app predefinita") }
                    }
                }
                3 -> {
                    WizardTitle("Batteria")
                    WizardText(
                        "Android chiude le app in background per risparmiare batteria. " +
                            "Consenti a SpamFilter di lavorare sempre, così il filtro resta attivo."
                    )
                    Spacer(Modifier.height(14.dp))
                    if (batteryOk) {
                        Text("Risparmio batteria disattivato per SpamFilter.", color = Color(0xFF2E7D32))
                    } else {
                        Button(onClick = {
                            try {
                                batteryLauncher.launch(
                                    Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${ctx.packageName}")
                                    )
                                )
                            } catch (_: Throwable) {
                                try {
                                    ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                } catch (_: Throwable) {
                                }
                            }
                        }) { Text("Disattiva risparmio batteria") }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            try {
                                batteryLauncher.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            } catch (_: Throwable) {
                            }
                        }) { Text("Apri impostazioni batteria") }
                    }
                    Spacer(Modifier.height(10.dp))
                    WizardText(
                        "Su alcuni telefoni (Xiaomi, Huawei, Samsung) controlla anche l'avvio automatico " +
                            "nelle impostazioni del telefono.",
                        small = true
                    )
                }
                4 -> {
                    WizardTitle("Database spam italiano")
                    WizardText(
                        "SpamFilter scarica i numeri segnalati da fonti italiane accessibili: " +
                            "forum CallFilter, Michiama, WhoseNo, HoCall e Chi mi ha chiamato. " +
                            "Puoi scaricarlo anche dopo, dalla scheda Stato."
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                dbMessage = "Download in corso... può richiedere qualche minuto"
                                val res = SpamRepository.sync(ctx, prefs.dbUrl)
                                busy = false
                                res.onSuccess { r ->
                                    prefs.dbCount = r.count
                                    prefs.dbUpdatedAt = r.date
                                    dbMessage = "Database aggiornato: ${r.count} numeri"
                                }.onFailure { e ->
                                    dbMessage = "Errore: ${e.message}"
                                }
                            }
                        }
                    ) { Text(if (busy) "Download..." else "Scarica database italiano") }
                    if (dbMessage.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(dbMessage, fontSize = 13.sp)
                    }
                }
                5 -> {
                    WizardTitle("Servizi online")
                    WizardText(
                        "Per i numeri non presenti nel database locale, SpamFilter interroga " +
                            "Quietto, PhoneBlock e Tellows durante la chiamata."
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Controllo online attivo", Modifier.weight(1f))
                        Switch(checked = online, onCheckedChange = {
                            online = it
                            prefs.onlineLookup = it
                        })
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = quietto,
                        onValueChange = {
                            quietto = it
                            prefs.quiettoKey = it
                        },
                        label = { Text("API key Quietto (facoltativa)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    WizardText(
                        "Quietto: 1.000 ricerche gratuite al mese. Chiave da quietto.it/api/dashboard.",
                        small = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = phoneblock,
                        onValueChange = {
                            phoneblock = it
                            prefs.phoneblockToken = it
                        },
                        label = { Text("Token PhoneBlock (facoltativo)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    WizardText(
                        "PhoneBlock funziona anche senza token. Il token si crea su phoneblock.net.",
                        small = true
                    )
                }
                else -> {
                    WizardTitle("Tutto pronto")
                    WizardText(
                        "SpamFilter è configurato. Le chiamate spam vengono rifiutate " +
                            "automaticamente e registrate nella scheda Chiamate."
                    )
                    Spacer(Modifier.height(12.dp))
                    WizardText("• Stato protezione: scheda Stato")
                    WizardText("• Lista nera e bianca: con jolly *")
                    WizardText("• Impostazioni: frequenza, notifiche, servizi online")
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { finish() }) { Text("Salta") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) {
                    OutlinedButton(onClick = { step-- }) { Text("Indietro") }
                    Spacer(Modifier.width(8.dp))
                }
                if (step < WIZ_STEPS - 1) {
                    Button(onClick = { step++ }) { Text("Avanti") }
                } else {
                    Button(onClick = { finish() }) { Text("Inizia") }
                }
            }
        }
    }
}

@Composable
private fun WizardTitle(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun WizardText(text: String, small: Boolean = false) {
    Text(
        text,
        fontSize = if (small) 12.sp else 15.sp,
        color = if (small) Color.Gray else Color.Unspecified
    )
    if (!small) Spacer(Modifier.height(6.dp))
}
