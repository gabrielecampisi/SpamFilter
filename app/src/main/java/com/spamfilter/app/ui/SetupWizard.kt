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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.spamfilter.app.R
import com.spamfilter.app.worker.SyncScheduler
import com.spamfilter.app.worker.SyncWorker
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.SpamRepository
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val WIZ_STEPS = 7

@Composable
fun SetupWizard(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val roleManager = remember { ctx.getSystemService(RoleManager::class.java) }
    val scope = rememberCoroutineScope()
    val vm: SetupViewModel = viewModel()

    var step by vm.bind({ it.step }) { s, v -> s.copy(step = v) }
    var notifGranted by vm.bind({ it.notifGranted }) { s, v -> s.copy(notifGranted = v) }
    var contactsGranted by vm.bind({ it.contactsGranted }) { s, v -> s.copy(contactsGranted = v) }
    var roleHeld by vm.bind({ it.roleHeld }) { s, v -> s.copy(roleHeld = v) }
    var batteryOk by vm.bind({ it.batteryOk }) { s, v -> s.copy(batteryOk = v) }

    LaunchedEffect(Unit) { vm.refresh() }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.refresh() }
    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.refresh() }
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { vm.refresh() }
    val batteryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { vm.refresh() }

    var busy by vm.bind({ it.busy }) { s, v -> s.copy(busy = v) }
    var dbMessage by vm.bind({ it.dbMessage }) { s, v -> s.copy(dbMessage = v) }
    var dbOk by vm.bind({ it.dbOk }) { s, v -> s.copy(dbOk = v) }
    var online by vm.bind({ it.online }) { s, v -> s.copy(online = v) }
    var quietto by vm.bind({ it.quietto }) { s, v -> s.copy(quietto = v) }
    var phoneblock by vm.bind({ it.phoneblock }) { s, v -> s.copy(phoneblock = v) }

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
                    stringResource(R.string.ui_configurazione_guidata),
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    stringResource(R.string.wiz_step, step + 1, WIZ_STEPS),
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
                    WizardTitle(stringResource(R.string.ui_permessi))
                    WizardText(stringResource(R.string.ui_servono_per_mostrare_le_notifiche_dei_blocchi_e_))
                    Spacer(Modifier.height(10.dp))
                    WizardCheckCard(
                        icon = Icons.Filled.Notifications,
                        title = stringResource(R.string.ui_notifiche),
                        desc = stringResource(R.string.ui_avvisi_quando_una_chiamata_viene_bloccata),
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
                        title = stringResource(R.string.ui_contatti),
                        desc = stringResource(R.string.ui_riconosci_i_numeri_in_rubrica_e_mostrane_il_nome),
                        granted = contactsGranted,
                        onAction = {
                            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    )
                }
                2 -> {
                    WizardTitle(stringResource(R.string.ui_app_predefinita))
                    WizardText(
                        stringResource(R.string.ui_imposta_spamfilter_come_app_di_filtro_chiamate_p) +
                            stringResource(R.string.ui_solo_cosi_android_gli_permette_di_controllare_e_)
                    )
                    Spacer(Modifier.height(14.dp))
                    AppCard {
                        Column {
                            WizardCheckCardContent(
                                icon = Icons.Filled.Lock,
                                title = stringResource(R.string.ui_filtro_chiamate),
                                desc = stringResource(R.string.ui_spamfilter_controlla_le_chiamate_in_arrivo),
                                granted = roleHeld,
                                grantedText = stringResource(R.string.ui_spamfilter_e_l_app_predefinita_per_il_filtro_chi)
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
                                                ctx.getString(R.string.wiz_role_error, t.message),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(stringResource(R.string.ui_imposta_app_predefinita)) }
                            }
                        }
                    }
                }
                3 -> {
                    WizardTitle(stringResource(R.string.ui_batteria))
                    WizardText(
                        stringResource(R.string.ui_android_chiude_le_app_in_background_per_risparmi) +
                            stringResource(R.string.ui_consenti_a_spamfilter_di_lavorare_sempre_cosi_il)
                    )
                    Spacer(Modifier.height(14.dp))
                    AppCard {
                        Column {
                            WizardCheckCardContent(
                                icon = Icons.Filled.Warning,
                                title = stringResource(R.string.ui_risparmio_batteria),
                                desc = stringResource(R.string.ui_autorizza_spamfilter_a_restare_attivo_in_backgro),
                                granted = batteryOk,
                                grantedText = stringResource(R.string.ui_risparmio_batteria_disattivato_per_spamfilter)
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
                                ) { Text(stringResource(R.string.ui_disattiva_risparmio_batteria)) }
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
                                ) { Text(stringResource(R.string.ui_apri_impostazioni_batteria)) }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    WizardText(
                        stringResource(R.string.ui_su_alcuni_telefoni_xiaomi_huawei_samsung_control) +
                            stringResource(R.string.ui_nelle_impostazioni_del_telefono),
                        small = true
                    )
                }
                4 -> {
                    WizardTitle(stringResource(R.string.ui_database_spam_italiano))
                    WizardText(
                        stringResource(R.string.ui_spamfilter_scarica_i_numeri_segnalati_da_fonti_i) +
                            stringResource(R.string.ui_forum_callfilter_michiama_whoseno_hocall_chi_mi_) +
                            stringResource(R.string.ui_puoi_scaricarlo_anche_dopo_dalla_scheda_stato)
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
                                        dbMessage = ctx.getString(R.string.ui_download_in_corso_puo_richiedere_qualche_minuto)
                                        SyncScheduler.enqueueNow(ctx)
                                        while (busy) {
                                            val infos = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    WorkManager.getInstance(ctx)
                                                        .getWorkInfosForUniqueWork(SyncScheduler.MANUAL_NAME).get()
                                                }.getOrNull().orEmpty()
                                            }
                                            val info = infos.maxByOrNull { it.runAttemptCount }
                                            if (info == null) {
                                                delay(500)
                                                continue
                                            }
                                            val progress = info.progress.getString(SyncWorker.KEY_PROGRESS)
                                            if (!progress.isNullOrBlank()) dbMessage = progress
                                            if (info.state.isFinished) {
                                                busy = false
                                                if (info.state == WorkInfo.State.SUCCEEDED) {
                                                    dbOk = true
                                                    dbMessage = if (prefs.dbUpdatedAt.isNotBlank())
                                                        ctx.getString(R.string.wiz_db_updated, formatCount(prefs.dbCount), prefs.dbUpdatedAt)
                                                    else ctx.getString(R.string.wiz_db_updated_plain, formatCount(prefs.dbCount))
                                                } else if (info.state == WorkInfo.State.CANCELLED) {
                                                    dbOk = false
                                                    dbMessage = ctx.getString(R.string.ui_download_annullato)
                                                } else {
                                                    dbOk = false
                                                    dbMessage = ctx.getString(R.string.ui_download_non_riuscito_puoi_riprovare_dalla_sched)
                                                }
                                            } else {
                                                delay(500)
                                            }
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
                                    Text(stringResource(R.string.ui_download))
                                } else {
                                    Text(stringResource(R.string.ui_scarica_database_italiano))
                                }
                            }
                            DownloadProgressPanel()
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
                    WizardTitle(stringResource(R.string.ui_servizi_online))
                    WizardText(
                        stringResource(R.string.ui_per_i_numeri_non_presenti_nel_database_locale_sp) +
                            stringResource(R.string.ui_quietto_phoneblock_e_tellows_durante_la_chiamata)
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
                                        stringResource(R.string.ui_controllo_online_attivo),
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        stringResource(R.string.ui_puoi_disattivarlo_in_qualsiasi_momento),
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
                        label = stringResource(R.string.ui_api_key_quietto_facoltativa),
                        value = quietto,
                        onChange = {
                            quietto = it
                            prefs.quiettoKey = it
                        }
                    )
                    ExternalLink(
                        stringResource(R.string.ui_ottieni_la_chiave_su_quietto_it_1_000_ricerche_g),
                        "https://quietto.it/api/dashboard"
                    )
                    Spacer(Modifier.height(8.dp))
                    SecretField(
                        label = stringResource(R.string.ui_token_phoneblock_facoltativo),
                        value = phoneblock,
                        onChange = {
                            phoneblock = it
                            prefs.phoneblockToken = it
                        }
                    )
                    WizardText(
                        stringResource(R.string.ui_phoneblock_funziona_anche_senza_token),
                        small = true
                    )
                    ExternalLink(
                        stringResource(R.string.ui_crea_il_token_nelle_impostazioni_phoneblock),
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
                            stringResource(R.string.ui_tutto_pronto),
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.ui_spamfilter_e_configurato_le_chiamate_spam_vengon) +
                                stringResource(R.string.ui_automaticamente_e_registrate_nella_scheda_chiama),
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        AppCard {
                            Column {
                                WizardBullet(stringResource(R.string.ui_stato_protezione_scheda_stato))
                                WizardBullet(stringResource(R.string.ui_lista_nera_e_bianca_con_jolly))
                                WizardBullet(stringResource(R.string.ui_impostazioni_frequenza_notifiche_servizi_online))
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
                TextButton(onClick = { finish() }) { Text(stringResource(R.string.ui_salta)) }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) {
                    OutlinedButton(onClick = { step-- }) { Text(stringResource(R.string.ui_indietro)) }
                    Spacer(Modifier.width(8.dp))
                }
                if (step < WIZ_STEPS - 1) {
                    Button(onClick = { step++ }) { Text(stringResource(R.string.ui_avanti)) }
                } else {
                    Button(onClick = { finish() }) { Text(stringResource(R.string.ui_inizia)) }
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
            stringResource(R.string.ui_benvenuto_in_spamfilter),
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.ui_blocca_le_chiamate_spam_prima_che_il_telefono_sq) +
                stringResource(R.string.ui_italiano_e_i_servizi_online_quietto_e_phoneblock),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        Spacer(Modifier.height(18.dp))
        AppCard {
            Column {
                val items = listOf(
                    stringResource(R.string.ui_permessi_per_notifiche_e_contatti),
                    stringResource(R.string.ui_app_predefinita_per_il_filtro_chiamate),
                    stringResource(R.string.ui_risparmio_batteria_disattivato),
                    stringResource(R.string.ui_database_spam_italiano),
                    stringResource(R.string.ui_servizi_online_facoltativi)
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
            grantedText = stringResource(R.string.ui_concesso),
            action = if (!granted) {
                {
                    Button(
                        onClick = onAction,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text(stringResource(R.string.ui_consenti), fontSize = 12.sp) }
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
