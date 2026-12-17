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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamfilter.app.R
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

    var step by rememberSaveable { mutableIntStateOf(0) }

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
            if (prefs.dbCount > 0) "Numeri già presenti nel database: ${formatCount(prefs.dbCount)}" else ""
        )
    }
    var dbOk by remember { mutableStateOf<Boolean?>(null) }
    var online by remember { mutableStateOf(prefs.onlineLookup) }
    var quietto by remember { mutableStateOf(prefs.quiettoKey) }
    var phoneblock by remember { mutableStateOf(prefs.phoneblockToken) }

    fun finish() {
        prefs.wizardDone = true
        onFinish()
    }

    BackHandler(enabled = step > 0) { step-- }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .imePadding()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(BrandNavy)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = BrandGreenLight,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Configurazione guidata",
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    "Passaggio ${step + 1} di $WIZ_STEPS",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.75f)
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (step + 1) / WIZ_STEPS.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50)),
                color = BrandGreenLight,
                trackColor = Color.White.copy(alpha = 0.22f)
            )
        }

        Column(
            Modifier
                .weight(1f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            when (step) {
                0 -> WelcomeStep()
                1 -> {
                    WizardTitle("Permessi")
                    WizardText("Servono per mostrare le notifiche dei blocchi e riconoscere i contatti.")
                    Spacer(Modifier.height(10.dp))
                    WizardCheckCard(
                        icon = Icons.Filled.Notifications,
                        title = "Notifiche",
                        desc = "Avvisi quando una chiamata viene bloccata",
                        granted = notifGranted,
                        onAction = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    WizardCheckCard(
                        icon = Icons.Filled.Person,
                        title = "Contatti",
                        desc = "Riconosci i numeri in rubrica e mostrane il nome",
                        granted = contactsGranted,
                        onAction = {
                            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    )
                }
                2 -> {
                    WizardTitle("App predefinita")
                    WizardText(
                        "Imposta SpamFilter come app di filtro chiamate predefinita. " +
                            "Solo così Android gli permette di controllare e rifiutare le chiamate in arrivo."
                    )
                    Spacer(Modifier.height(14.dp))
                    AppCard {
                        Column {
                            WizardCheckCardContent(
                                icon = Icons.Filled.Lock,
                                title = "Filtro chiamate",
                                desc = "SpamFilter controlla le chiamate in arrivo",
                                granted = roleHeld,
                                grantedText = "SpamFilter è l'app predefinita per il filtro chiamate."
                            )
                            if (!roleHeld) {
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        try {
                                            roleLauncher.launch(
                                                roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                                            )
                                        } catch (t: Throwable) {
                                            Toast.makeText(
                                                ctx,
                                                "Ruolo non disponibile: ${t.message}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Imposta app predefinita") }
                            }
                        }
                    }
                }
                3 -> {
                    WizardTitle("Batteria")
                    WizardText(
                        "Android chiude le app in background per risparmiare batteria. " +
                            "Consenti a SpamFilter di lavorare sempre, così il filtro resta attivo."
                    )
                    Spacer(Modifier.height(14.dp))
                    AppCard {
                        Column {
                            WizardCheckCardContent(
                                icon = Icons.Filled.Warning,
                                title = "Risparmio batteria",
                                desc = "Autorizza SpamFilter a restare attivo in background",
                                granted = batteryOk,
                                grantedText = "Risparmio batteria disattivato per SpamFilter."
                            )
                            if (!batteryOk) {
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        try {
                                            batteryLauncher.launch(
                                                Intent(
                                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                                    Uri.parse("package:${ctx.packageName}")
                                                )
                                            )
                                        } catch (_: Throwable) {
                                            try {
                                                ctx.startActivity(
                                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                )
                                            } catch (_: Throwable) {
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Disattiva risparmio batteria") }
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            batteryLauncher.launch(
                                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                            )
                                        } catch (_: Throwable) {
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Apri impostazioni batteria") }
                            }
                        }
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
                            "forum CallFilter, Michiama, WhoseNo, HoCall, Chi mi ha chiamato e altre. " +
                            "Puoi scaricarlo anche dopo, dalla scheda Stato."
                    )
                    Spacer(Modifier.height(14.dp))
                    AppCard {
                        Column {
                            Button(
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        dbOk = null
                                        dbMessage = "Download in corso... può richiedere qualche minuto"
                                        val res = SpamRepository.sync(ctx, prefs.dbUrl)
                                        busy = false
                                        res.onSuccess { r ->
                                            prefs.dbCount = r.count
                                            prefs.dbUpdatedAt = r.date
                                            dbOk = true
                                            dbMessage = buildString {
                                                append("Database aggiornato: ${formatCount(r.count)} numeri")
                                                if (r.sources > 0) append(" da ${r.sources} fonti")
                                            }
                                        }.onFailure { e ->
                                            dbOk = false
                                            dbMessage = "Errore: ${e.message ?: "sconosciuto"}"
                                        }
                                    }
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
                                    Text("Download...")
                                } else {
                                    Text("Scarica database italiano")
                                }
                            }
                            if (dbMessage.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    dbMessage,
                                    fontSize = 13.sp,
                                    color = when (dbOk) {
                                        true -> MaterialTheme.colorScheme.primary
                                        false -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
                5 -> {
                    WizardTitle("Servizi online")
                    WizardText(
                        "Per i numeri non presenti nel database locale, SpamFilter interroga " +
                            "Quietto, PhoneBlock e Tellows durante la chiamata."
                    )
                    Spacer(Modifier.height(10.dp))
                    AppCard {
                        Column {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Controllo online attivo",
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        "Puoi disattivarlo in qualsiasi momento",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = online, onCheckedChange = {
                                    online = it
                                    prefs.onlineLookup = it
                                })
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SecretField(
                        label = "API key Quietto (facoltativa)",
                        value = quietto,
                        onChange = {
                            quietto = it
                            prefs.quiettoKey = it
                        }
                    )
                    ExternalLink(
                        "Ottieni la chiave su quietto.it (1.000 ricerche gratuite/mese)",
                        "https://quietto.it/api/dashboard"
                    )
                    Spacer(Modifier.height(8.dp))
                    SecretField(
                        label = "Token PhoneBlock (facoltativo)",
                        value = phoneblock,
                        onChange = {
                            phoneblock = it
                            prefs.phoneblockToken = it
                        }
                    )
                    WizardText(
                        "PhoneBlock funziona anche senza token.",
                        small = true
                    )
                    ExternalLink(
                        "Crea il token nelle impostazioni PhoneBlock",
                        "https://phoneblock.net/phoneblock/settings"
                    )
                }
                else -> {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier
                                .size(84.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "Tutto pronto",
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "SpamFilter è configurato. Le chiamate spam vengono rifiutate " +
                                "automaticamente e registrate nella scheda Chiamate.",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        AppCard {
                            Column {
                                WizardBullet("Stato protezione: scheda Stato")
                                WizardBullet("Lista nera e bianca con jolly *")
                                WizardBullet("Impostazioni: frequenza, notifiche, servizi online")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (step < WIZ_STEPS - 1) {
                TextButton(onClick = { finish() }) { Text("Salta") }
            } else {
                Spacer(Modifier.width(1.dp))
            }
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
}

@Composable
private fun WelcomeStep() {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_shield),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(50.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Benvenuto in SpamFilter",
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Blocca le chiamate spam prima che il telefono squilli, usando il database " +
                "italiano e i servizi online Quietto e PhoneBlock.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        Spacer(Modifier.height(18.dp))
        AppCard {
            Column {
                val items = listOf(
                    "Permessi per notifiche e contatti",
                    "App predefinita per il filtro chiamate",
                    "Risparmio batteria disattivato",
                    "Database spam italiano",
                    "Servizi online facoltativi"
                )
                items.forEachIndexed { i, text ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${i + 1}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(text, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardCheckCard(
    icon: ImageVector,
    title: String,
    desc: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    AppCard {
        WizardCheckCardContent(
            icon = icon,
            title = title,
            desc = desc,
            granted = granted,
            grantedText = "Concesso",
            action = if (!granted) {
                {
                    Button(
                        onClick = onAction,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("Consenti", fontSize = 12.sp) }
                }
            } else null
        )
    }
}

@Composable
private fun WizardCheckCardContent(
    icon: ImageVector,
    title: String,
    desc: String,
    granted: Boolean,
    grantedText: String,
    action: (@Composable () -> Unit)? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    if (granted) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (granted) Icons.Filled.CheckCircle else icon,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                if (granted) grantedText else desc,
                fontSize = 12.sp,
                color = if (granted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (action != null) {
            Spacer(Modifier.width(8.dp))
            action()
        }
    }
}

@Composable
private fun WizardBullet(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 14.sp)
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
        color = if (small) Color.Gray else MaterialTheme.colorScheme.onSurface
    )
    if (!small) Spacer(Modifier.height(6.dp))
}
