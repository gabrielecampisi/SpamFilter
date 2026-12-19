package com.spamfilter.app.ui
import com.spamfilter.app.domain.DecisionOutcome
import com.spamfilter.app.domain.ScreeningInput
import com.spamfilter.app.domain.Profiles
import com.spamfilter.app.domain.ScheduledProfile
import com.spamfilter.app.domain.ScreeningPolicy

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.unit.sp
import com.spamfilter.app.R
import com.spamfilter.app.worker.SyncScheduler
import com.spamfilter.app.worker.CallFilterOfflineScheduler
import com.spamfilter.app.data.providers.CallFilterOfflineDb
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.FeedSource
import com.spamfilter.app.data.ImportPreview
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.domain.ProtectionProfile
import com.spamfilter.app.data.Rules
import com.spamfilter.app.data.ServiceTestResult
import com.spamfilter.app.data.SourceState
import com.spamfilter.app.data.SpamImport
import com.spamfilter.app.data.SpamRepository
import com.spamfilter.app.data.reputation.ReputationRisk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.spamfilter.app.data.providers.CallFilterApkUrls
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    refresh: Int,
    onChanged: () -> Unit,
    onOpenWizard: () -> Unit,
    initialSection: Int = -1,
    onBack: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val vm: SettingsViewModel = viewModel()
    var wildcards by vm.bind({ it.wildcards }) { st, v -> st.copy(wildcards = v) }
    var online by vm.bind({ it.online }) { st, v -> st.copy(online = v) }
    var quiettoKey by vm.bind({ it.quiettoKey }) { st, v -> st.copy(quiettoKey = v) }
    var phoneblockToken by vm.bind({ it.phoneblockToken }) { st, v -> st.copy(phoneblockToken = v) }
    var ipqsKey by vm.bind({ it.ipqsKey }) { st, v -> st.copy(ipqsKey = v) }
    var twilioSid by vm.bind({ it.twilioSid }) { st, v -> st.copy(twilioSid = v) }
    var twilioToken by vm.bind({ it.twilioToken }) { st, v -> st.copy(twilioToken = v) }
    var captainKey by vm.bind({ it.captainKey }) { st, v -> st.copy(captainKey = v) }
    var callfilterKey by vm.bind({ it.callfilterKey }) { st, v -> st.copy(callfilterKey = v) }
    var callfilterOfflineUrl by vm.bind({ it.callfilterOfflineUrl }) { st, v -> st.copy(callfilterOfflineUrl = v) }
    var ignoreContacts by vm.bind({ it.ignoreContacts }) { st, v -> st.copy(ignoreContacts = v) }
    var showName by vm.bind({ it.showName }) { st, v -> st.copy(showName = v) }
    var notify by vm.bind({ it.notify }) { st, v -> st.copy(notify = v) }
    var blockNonContacts by vm.bind({ it.blockNonContacts }) { st, v -> st.copy(blockNonContacts = v) }
    var blockUnverified by vm.bind({ it.blockUnverified }) { st, v -> st.copy(blockUnverified = v) }
    var blockForeign by vm.bind({ it.blockForeign }) { st, v -> st.copy(blockForeign = v) }
    var smsScreening by vm.bind({ it.smsScreening }) { st, v -> st.copy(smsScreening = v) }
    var protectionEnabled by vm.bind({ it.protectionEnabled }) { st, v -> st.copy(protectionEnabled = v) }
    var monitorOnly by vm.bind({ it.monitorOnly }) { st, v -> st.copy(monitorOnly = v) }
    var callbackProtection by vm.bind({ it.callbackProtection }) { st, v -> st.copy(callbackProtection = v) }
    var callbackAllowRepeats by vm.bind({ it.callbackAllowRepeats }) { st, v -> st.copy(callbackAllowRepeats = v) }
    var profile by vm.bind({ it.profile }) { st, v -> st.copy(profile = v) }
    var expectingUntil by vm.bind({ it.expectingUntil }) { st, v -> st.copy(expectingUntil = v) }
    var quietHoursEnabled by vm.bind({ it.quietHoursEnabled }) { st, v -> st.copy(quietHoursEnabled = v) }
    var quietStartText by vm.bind({ it.quietStartText }) { st, v -> st.copy(quietStartText = v) }
    var quietEndText by vm.bind({ it.quietEndText }) { st, v -> st.copy(quietEndText = v) }
    var autoCleanupDays by vm.bind({ it.autoCleanupDays }) { st, v -> st.copy(autoCleanupDays = v) }
    var showProtectionTest by vm.bind({ it.showProtectionTest }) { st, v -> st.copy(showProtectionTest = v) }
    var selectedSection by vm.bind({ it.selectedSection }) { st, v -> st.copy(selectedSection = v) }
    var showProfileInfo by vm.bind({ it.showProfileInfo }) { st, v -> st.copy(showProfileInfo = v) }
    var blockPrivate by vm.bind({ it.blockPrivate }) { st, v -> st.copy(blockPrivate = v) }
    var silenceBlocked by vm.bind({ it.silenceBlocked }) { st, v -> st.copy(silenceBlocked = v) }
    var hours by vm.bind({ it.hours }) { st, v -> st.copy(hours = v) }
    var url by vm.bind({ it.url }) { st, v -> st.copy(url = v) }
    var pendingContactSetting by vm.bind({ it.pendingContactSetting }) { st, v -> st.copy(pendingContactSetting = v) }
    var confirmClear by vm.bind({ it.confirmClear }) { st, v -> st.copy(confirmClear = v) }
    var clearing by vm.bind({ it.clearing }) { st, v -> st.copy(clearing = v) }
    var testing by vm.bind({ it.testing }) { st, v -> st.copy(testing = v) }
    var importingDb by vm.bind({ it.importingDb }) { st, v -> st.copy(importingDb = v) }
    var testResults by vm.bind({ it.testResults }) { st, v -> st.copy(testResults = v) }
    var serviceOrder by vm.bind({ it.serviceOrder }) { st, v -> st.copy(serviceOrder = v) }
    var disabledServices by vm.bind({ it.disabledServices }) { st, v -> st.copy(disabledServices = v) }
    var minRejectRisk by vm.bind({ it.minRejectRisk }) { st, v -> st.copy(minRejectRisk = v) }
    var uncertainSilence by vm.bind({ it.uncertainSilence }) { st, v -> st.copy(uncertainSilence = v) }
    var wifiOnly by vm.bind({ it.wifiOnly }) { st, v -> st.copy(wifiOnly = v) }
    var sourcesVersion by vm.bind({ it.sourcesVersion }) { st, v -> st.copy(sourcesVersion = v) }
    var importPreview by vm.bind({ it.importPreview }) { st, v -> st.copy(importPreview = v) }
    var pendingDeleteSource by vm.bind({ it.pendingDeleteSource }) { st, v -> st.copy(pendingDeleteSource = v) }
    var showConsentDialog by vm.bind({ it.showConsentDialog }) { st, v -> st.copy(showConsentDialog = v) }
    var scheduleEnabled by vm.bind({ it.scheduleEnabled }) { st, v -> st.copy(scheduleEnabled = v) }
    var scheduleStartText by vm.bind({ it.scheduleStartText }) { st, v -> st.copy(scheduleStartText = v) }
    var scheduleEndText by vm.bind({ it.scheduleEndText }) { st, v -> st.copy(scheduleEndText = v) }
    var scheduleProfile by vm.bind({ it.scheduleProfile }) { st, v -> st.copy(scheduleProfile = v) }
    var privacyNotif by vm.bind({ it.privacyNotif }) { st, v -> st.copy(privacyNotif = v) }
    var themeMode by vm.bind({ it.themeMode }) { st, v -> st.copy(themeMode = v) }
    var simOpen by vm.bind({ it.simOpen }) { st, v -> st.copy(simOpen = v) }
    var simNumber by vm.bind({ it.simNumber }) { st, v -> st.copy(simNumber = v) }
    var simResult by vm.bind({ it.simResult }) { st, v -> st.copy(simResult = v) }
    var diagOpen by vm.bind({ it.diagOpen }) { st, v -> st.copy(diagOpen = v) }
    var apkWorking by vm.bind({ it.apkWorking }) { st, v -> st.copy(apkWorking = v) }
    var apkLines by vm.bind({ it.apkLines }) { st, v -> st.copy(apkLines = v) }
    val db = remember { Db.get(ctx) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(initialSection) {
        vm.update { st ->
            if (st.selectedSection == initialSection) st else st.copy(selectedSection = initialSection)
        }
    }

    fun reloadProtectionState() {
        protectionEnabled = prefs.protectionEnabled
        monitorOnly = prefs.monitorOnly
        ignoreContacts = prefs.ignoreContacts
        blockNonContacts = prefs.blockNonContacts
        blockForeign = prefs.blockForeign
        blockUnverified = prefs.blockUnverified
        blockPrivate = prefs.blockPrivate
        silenceBlocked = prefs.silenceBlocked
        callbackProtection = prefs.callbackProtection
        callbackAllowRepeats = prefs.callbackAllowRepeats
        quietHoursEnabled = prefs.quietHoursEnabled
        profile = ProtectionProfile.fromId(prefs.profile).id
    }

    fun chooseProfile(selected: ProtectionProfile) {
        Profiles.apply(selected, prefs)
        reloadProtectionState()
        onChanged()
    }

    fun markCustom() {
        profile = ProtectionProfile.CUSTOM.id
        prefs.profile = ProtectionProfile.CUSTOM.id
    }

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
                ctx.getString(R.string.ui_permesso_contatti_necessario_per_questa_opzione),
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
                ctx.getString(R.string.ui_permesso_notifiche_non_concesso_puoi_attivarlo_d),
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
                ctx.getString(R.string.ui_permesso_sms_necessario_per_questa_funzione),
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
                val preview = withContext(Dispatchers.IO) {
                    try {
                        val text = ctx.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                                // Limite di lettura: 5 MB circa.
                                val buf = CharArray(1024)
                                val sb = StringBuilder()
                                var total = 0
                                var n: Int
                                while (true) {
                                    n = reader.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > SpamImport.MAX_BYTES + 64 * 1024) break
                                    sb.append(buf, 0, n)
                                }
                                sb.toString()
                            }
                            ?: return@withContext null
                        val black = db.getRules("black").map { it.number }.toSet()
                        val white = db.getRules("white").map { it.number }.toSet()
                        SpamImport.preview(text, black, white)
                    } catch (_: Throwable) {
                        null
                    }
                }
                importingDb = false
                if (preview == null) {
                    Toast.makeText(ctx, ctx.getString(R.string.ui_impossibile_leggere_il_file_selezionato), Toast.LENGTH_SHORT).show()
                } else if (preview.validCount == 0) {
                    Toast.makeText(
                        ctx,
                        ctx.getString(R.string.settings_invalid_rows, preview.invalidRows),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    importPreview = preview
                }
            }
        }
    }

    var awaitingApkPick by remember { mutableStateOf(false) }
    var apkPending by remember { mutableStateOf<CallFilterOfflineDb.ApkAnalysis?>(null) }
    fun finishDownload(res: CallFilterOfflineDb.ApkAnalysis) {
        val lines = ArrayList<String>()
        lines.add(ctx.getString(R.string.ui_apk_url_completo, res.mainUrl ?: "-"))
        lines.add(ctx.getString(R.string.ui_apk_url_delta, res.deltaUrl ?: "-"))
        if (res.mainUpdated) {
            lines.add(ctx.getString(R.string.ui_apk_completo_scaricato))
        } else {
            lines.add(ctx.getString(R.string.ui_apk_completo_errore, res.error ?: "?"))
        }
        if (res.deltaUpdated) {
            lines.add(ctx.getString(R.string.ui_apk_delta_scaricato))
        } else if (res.mainUpdated && !res.deltaExists) {
            lines.add(ctx.getString(R.string.ui_apk_delta_assente))
        } else if (res.mainUpdated && res.deltaError != null) {
            lines.add(ctx.getString(R.string.ui_apk_delta_errore, res.deltaError))
        }
        prefs.callfilterOfflineCheckedAt = System.currentTimeMillis()
        if (res.mainUpdated) {
            prefs.callfilterOfflineLastError = ""
            CallFilterOfflineDb.recordCount(ctx)
            com.spamfilter.app.service.OfflineDbNotifier.cancel(ctx)
        } else {
            val err = res.error ?: "Errore sconosciuto"
            prefs.callfilterOfflineLastError = err
            com.spamfilter.app.service.OfflineDbNotifier.notifyUpdateFailed(ctx, err)
        }
        apkLines = lines
        apkWorking = false
        onChanged()
    }
    fun runApkAnalysis(uri: Uri?) {
        apkWorking = true
        apkLines = emptyList()
        scope.launch {
            val pickNeeded = withContext(Dispatchers.IO) {
                val resolved = if (uri == null) {
                    CallFilterApkUrls.resolve(ctx)
                } else {
                    val tmp = File(ctx.cacheDir, "picked-callfilter.apk")
                    val copied = try {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            tmp.outputStream().use { out -> input.copyTo(out) }
                        }
                        true
                    } catch (_: Throwable) {
                        false
                    }
                    if (!copied) CallFilterApkUrls.Resolved() else CallFilterApkUrls.resolveFromFile(tmp)
                }
                if (resolved.mainUrl == null) {
                    if (uri == null && resolved.baseUrl == null) {
                        return@withContext true
                    }
                    apkLines = listOf(ctx.getString(R.string.ui_apk_file_non_valido))
                    apkWorking = false
                    return@withContext false
                }
                val res = CallFilterOfflineDb.analyzeApk(ctx, resolved)
                val lines = ArrayList<String>()
                lines.add(ctx.getString(R.string.ui_apk_url_completo, res.mainUrl ?: "-"))
                lines.add(ctx.getString(R.string.ui_apk_url_delta, res.deltaUrl ?: "-"))
                lines.add(
                    ctx.getString(
                        if (res.mainExists) R.string.ui_apk_file_esiste
                        else R.string.ui_apk_file_non_esiste
                    )
                )
                apkLines = lines
                apkWorking = false
                if (res.mainExists) {
                    apkPending = res
                } else {
                    prefs.callfilterOfflineLastError = "File non trovato sul server"
                    com.spamfilter.app.service.OfflineDbNotifier.notifyUpdateFailed(ctx, prefs.callfilterOfflineLastError)
                    onChanged()
                }
                false
            }
            if (pickNeeded) {
                apkLines = listOf(ctx.getString(R.string.ui_apk_seleziona_file))
                apkWorking = false
                awaitingApkPick = true
            }
        }
    }
    fun confirmApkLinks(res: CallFilterOfflineDb.ApkAnalysis) {
        apkPending = null
        apkWorking = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                prefs.callfilterOfflineUrl = res.mainUrl.orEmpty()
                callfilterOfflineUrl = prefs.callfilterOfflineUrl
                CallFilterOfflineDb.downloadFromUrls(
                    ctx,
                    res.mainUrl.orEmpty(),
                    res.deltaUrl,
                    res.deltaExists
                )
            }
            finishDownload(result)
        }
    }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        awaitingApkPick = false
        if (uri == null) {
            apkLines = listOf(ctx.getString(R.string.ui_apk_nessun_file))
            apkWorking = false
        } else {
            runApkAnalysis(uri)
        }
    }

    LaunchedEffect(awaitingApkPick) {
        if (awaitingApkPick) {
            apkPickerLauncher.launch(arrayOf("*/*"))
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
                OutlinedButton(
                    onClick = { if (onBack != null) onBack() else selectedSection = -1 },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("← " + stringResource(R.string.settings_back))
                }
            }
        }
        if (selectedSection == -1) {
            item {
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.settings_hub_title), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        listOf(
                            0 to (stringResource(R.string.settings_protection) to stringResource(R.string.ui_profilo_callback_quiete_contatti)),
                            1 to (stringResource(R.string.settings_online) to stringResource(R.string.ui_servizi_chiavi_ordine)),
                            2 to (stringResource(R.string.settings_database) to stringResource(R.string.ui_aggiornamento_url_importazione)),
                            3 to (stringResource(R.string.ui_dati) to stringResource(R.string.ui_pulizia_test_versione)),
                            4 to ("Backup e ripristino" to "Archivio cifrato"),
                            5 to ("Dual SIM e greylist" to "Regole per linea e numeri sospetti")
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
                    CardTitle(stringResource(R.string.settings_protection), icon = Icons.Filled.Lock)
                    Spacer(Modifier.height(4.dp))
                    SettingSwitch(
                        stringResource(R.string.ui_protezione_attiva),
                        protectionEnabled,
                        stringResource(R.string.ui_se_disattivata_spamfilter_non_blocca_nessuna_chi),
                        info = stringResource(R.string.ui_attiva_o_disattiva_tutta_la_protezione_se_disatt)
                    ) {
                        protectionEnabled = it
                        prefs.protectionEnabled = it
                        markCustom()
                        onChanged()
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ui_profilo_di_protezione), fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { showProfileInfo = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.ui_informazioni), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ProtectionProfile.ordered.forEach { option ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = profile == option.id,
                                    onClick = { chooseProfile(option) }
                                )
                                Text(option.title, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }

                    SettingSwitch(
                        stringResource(R.string.ui_protezione_callback),
                        callbackProtection,
                        stringResource(R.string.ui_non_blocca_chi_ti_ha_chiamato_di_recente_o_che_h),
                        info = stringResource(R.string.ui_evita_di_bloccare_numeri_con_cui_hai_avuto_conta)
                    ) {
                        callbackProtection = it
                        prefs.callbackProtection = it
                        markCustom()
                        onChanged()
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_consenti_chiamate_ripetute),
                        callbackAllowRepeats,
                        stringResource(R.string.ui_una_seconda_chiamata_ravvicinata_da_uno_sconosci),
                        info = stringResource(R.string.ui_la_protezione_callback_consente_le_chiamate_ripe)
                    ) {
                        callbackAllowRepeats = it
                        prefs.callbackAllowRepeats = it
                        if (it) prefs.callbackProtection = true
                        callbackProtection = prefs.callbackProtection
                        markCustom()
                        onChanged()
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_solo_monitoraggio),
                        monitorOnly,
                        stringResource(R.string.ui_analizza_e_registra_le_chiamate_sospette_senza_r),
                        info = stringResource(R.string.ui_in_modalita_monitoraggio_nessuna_chiamata_viene_)
                    ) {
                        monitorOnly = it
                        prefs.monitorOnly = it
                        markCustom()
                        onChanged()
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.ui_chiamata_attesa), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Text(
                        if (expectingUntil > System.currentTimeMillis())
                            stringResource(
                                R.string.settings_expecting_until,
                                java.text.SimpleDateFormat("HH:mm", java.util.Locale.ITALIAN).format(java.util.Date(expectingUntil))
                            )
                        else stringResource(R.string.ui_disattivata),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    var expectingChoice by vm.bind({ it.expectingChoice }) { st, v -> st.copy(expectingChoice = v) }
                    val expectingOptions = listOf(
                        "off" to stringResource(R.string.settings_expecting_off),
                        "15" to stringResource(R.string.ui_15_minuti),
                        "30" to stringResource(R.string.ui_30_minuti),
                        "60" to stringResource(R.string.ui_1_ora),
                        "180" to stringResource(R.string.ui_3_ore),
                        "eod" to stringResource(R.string.ui_fino_a_fine_giornata)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        expectingOptions.forEach { (id, label) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = expectingChoice == id,
                                    onClick = {
                                        expectingChoice = id
                                        when (id) {
                                            "off" -> { expectingUntil = 0L; prefs.expectingUntil = 0L }
                                            "15" -> { expectingUntil = System.currentTimeMillis() + 15 * 60_000L; prefs.expectingUntil = expectingUntil }
                                            "30" -> { expectingUntil = System.currentTimeMillis() + 30 * 60_000L; prefs.expectingUntil = expectingUntil }
                                            "60" -> { expectingUntil = System.currentTimeMillis() + 3600_000L; prefs.expectingUntil = expectingUntil }
                                            "180" -> { expectingUntil = System.currentTimeMillis() + 3 * 3600_000L; prefs.expectingUntil = expectingUntil }
                                            "eod" -> {
                                                val cal = java.util.Calendar.getInstance().apply {
                                                    set(java.util.Calendar.HOUR_OF_DAY, 23)
                                                    set(java.util.Calendar.MINUTE, 59)
                                                    set(java.util.Calendar.SECOND, 59)
                                                }
                                                expectingUntil = cal.timeInMillis
                                                prefs.expectingUntil = expectingUntil
                                            }
                                        }
                                    }
                                )
                                Text(label, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        stringResource(R.string.ui_ore_di_quiete),
                        quietHoursEnabled,
                        stringResource(R.string.ui_blocca_gli_sconosciuti_nella_fascia_oraria_impos),
                        info = stringResource(R.string.ui_blocca_le_chiamate_da_sconosciuti_solo_negli_ora)
                    ) {
                        quietHoursEnabled = it
                        prefs.quietHoursEnabled = it
                        markCustom()
                        onChanged()
                    }
                    if (quietHoursEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = quietStartText,
                                    onValueChange = { quietStartText = it },
                                    label = { Text(stringResource(R.string.ui_inizio_hh_mm)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = quietEndText,
                                    onValueChange = { quietEndText = it },
                                    label = { Text(stringResource(R.string.ui_fine_hh_mm)) },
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
                                    Toast.makeText(ctx, ctx.getString(R.string.ui_formato_orario_non_valido), Toast.LENGTH_SHORT).show()
                                } else {
                                    prefs.quietStart = s
                                    prefs.quietEnd = e
                                    Toast.makeText(ctx, ctx.getString(R.string.ui_ore_di_quiete_salvate), Toast.LENGTH_SHORT).show()
                                }
                            }) { Text(stringResource(R.string.ui_salva), fontSize = 11.sp) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        stringResource(R.string.ui_profilo_programmato),
                        scheduleEnabled,
                        stringResource(R.string.ui_applica_un_profilo_nella_fascia_oraria_scelta_an),
                        info = stringResource(R.string.ui_usa_l_ora_locale_del_dispositivo_quindi_segue_an)
                    ) {
                        scheduleEnabled = it
                        prefs.scheduleEnabled = it
                        onChanged()
                    }
                    if (scheduleEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = scheduleStartText,
                                onValueChange = { scheduleStartText = it },
                                label = { Text(stringResource(R.string.ui_dalle_hh_mm)) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = scheduleEndText,
                                onValueChange = { scheduleEndText = it },
                                label = { Text(stringResource(R.string.ui_alle_hh_mm)) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ProtectionProfile.MONITOR,
                                ProtectionProfile.RECOMMENDED,
                                ProtectionProfile.STRICT
                            ).forEach { p ->
                                FilterChip(
                                    selected = scheduleProfile == p.id,
                                    onClick = {
                                        scheduleProfile = p.id
                                        prefs.scheduleProfile = p.id
                                        onChanged()
                                    },
                                    label = { Text(p.title, fontSize = 11.sp) }
                                )
                            }
                        }
                        Button(onClick = {
                            fun parseT(t: String): Int? {
                                val parts = t.split(":")
                                if (parts.size != 2) return null
                                val h = parts[0].toIntOrNull() ?: return null
                                val m = parts[1].toIntOrNull() ?: return null
                                if (h !in 0..23 || m !in 0..59) return null
                                return h * 60 + m
                            }
                            val s = parseT(scheduleStartText)
                            val e = parseT(scheduleEndText)
                            if (s == null || e == null) {
                                Toast.makeText(ctx, ctx.getString(R.string.ui_formato_orario_non_valido), Toast.LENGTH_SHORT).show()
                            } else {
                                prefs.scheduleStart = s
                                prefs.scheduleEnd = e
                                Toast.makeText(ctx, ctx.getString(R.string.ui_profilo_programmato_salvato), Toast.LENGTH_SHORT).show()
                            }
                        }) { Text(stringResource(R.string.ui_salva_programma), fontSize = 11.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showProtectionTest = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_test_di_protezione)) }
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        stringResource(R.string.ui_parametri_avanzati_jolly),
                        wildcards,
                        stringResource(R.string.ui_consente_nelle_regole_es_39333),
                        info = stringResource(R.string.ui_permette_di_usare_il_carattere_come_jolly_nelle_)
                    ) {
                        wildcards = it
                        prefs.wildcards = it
                        markCustom()
                        onChanged()
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_ignora_contatti),
                        ignoreContacts,
                        stringResource(R.string.ui_non_bloccare_mai_i_numeri_presenti_in_rubrica),
                        info = stringResource(R.string.ui_i_contatti_in_rubrica_non_vengono_mai_bloccati)
                    ) { checked ->
                        onContactToggle("ignore", checked) {
                            prefs.ignoreContacts = false
                            ignoreContacts = false
                            markCustom()
                        }
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_mostra_nome_contatti),
                        showName,
                        stringResource(R.string.ui_recupera_il_nome_dalla_rubrica_durante_la_chiama),
                        info = stringResource(R.string.ui_mostra_il_nome_del_contatto_quando_il_numero_e_i)
                    ) { checked ->
                        onContactToggle("showname", checked) {
                            prefs.showContactName = false
                            showName = false
                        }
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_blocca_tutto_tranne_i_contatti),
                        blockNonContacts,
                        stringResource(R.string.ui_rifiuta_ogni_numero_non_presente_in_rubrica),
                        info = stringResource(R.string.ui_blocca_tutte_le_chiamate_da_numeri_non_salvati_i)
                    ) { checked ->
                        onContactToggle("blocknon", checked) {
                            prefs.blockNonContacts = false
                            blockNonContacts = false
                            markCustom()
                        }
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_blocca_numeri_non_verificati_stir_shaken),
                        blockUnverified,
                        stringResource(R.string.ui_richiede_android_11_e_supporto_dell_operatore_no),
                        info = stringResource(R.string.ui_blocca_i_numeri_con_verifica_chiamante_fallita_s)
                    ) {
                        blockUnverified = it
                        prefs.blockUnverified = it
                        markCustom()
                        onChanged()
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_blocca_chiamate_dall_estero),
                        blockForeign,
                        stringResource(R.string.ui_rifiuta_i_numeri_con_prefisso_internazionale_non),
                        info = stringResource(R.string.ui_blocca_le_chiamate_con_prefisso_non_italiano)
                    ) {
                        blockForeign = it
                        prefs.blockForeign = it
                        markCustom()
                        onChanged()
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_blocca_numeri_privati),
                        blockPrivate,
                        stringResource(R.string.ui_rifiuta_le_chiamate_senza_numero_chiamante_quand),
                        info = stringResource(R.string.ui_android_non_inoltra_sempre_al_filtro_le_chiamate)
                    ) {
                        blockPrivate = it
                        prefs.blockPrivate = it
                        markCustom()
                        onChanged()
                    }
                    if (blockPrivate) {
                        Text(
                            stringResource(R.string.ui_limite_android_alcune_chiamate_private_non_arriv),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                        TextButton(onClick = {
                            try {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Throwable) {
                                Toast.makeText(ctx, ctx.getString(R.string.ui_impostazioni_chiamate_non_disponibili), Toast.LENGTH_SHORT).show()
                            }
                        }) { Text(stringResource(R.string.ui_apri_impostazioni_di_sistema)) }
                    }

                    SettingSwitch(
                        stringResource(R.string.ui_rilevamento_sms_spam),
                        smsScreening,
                        stringResource(R.string.ui_rileva_il_mittente_degli_sms_sospetti_e_mostra_u) +
                            stringResource(R.string.ui_non_blocca_e_non_elimina_i_messaggi),
                        info = stringResource(R.string.ui_spamfilter_non_e_l_app_sms_predefinita_puo_solo_)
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
                        stringResource(R.string.ui_silenzia_invece_di_rifiutare),
                        silenceBlocked,
                        stringResource(R.string.ui_le_chiamate_bloccate_non_squillano_ne_vibrano_ma),
                        info = stringResource(R.string.ui_silenzia_le_chiamate_bloccate_invece_di_rifiutar)
                    ) {
                        silenceBlocked = it
                        prefs.silenceBlocked = it
                        markCustom()
                        onChanged()
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_notifica_i_blocchi),
                        notify,
                        stringResource(R.string.ui_mostra_una_notifica_per_ogni_chiamata_bloccata),
                        info = stringResource(R.string.ui_mostra_una_notifica_quando_una_chiamata_viene_bl)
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
                    CardTitle(stringResource(R.string.ui_controllo_online), icon = Icons.Filled.Settings)
                    Spacer(Modifier.height(4.dp))
                    SettingSwitch(
                        stringResource(R.string.ui_controllo_online_attivo),
                        online,
                        stringResource(R.string.ui_per_i_numeri_non_in_locale_quietto_phoneblock_te),
                        info = stringResource(R.string.ui_controlla_i_numeri_sconosciuti_anche_nei_servizi)
                    ) { checked ->
                        if (checked && !prefs.onlineConsent) {
                            showConsentDialog = true
                        } else {
                            online = checked
                            prefs.onlineLookup = checked
                            onChanged()
                        }
                    }
                    Text(
                        stringResource(R.string.ui_informativa_privacy_il_solo_numero_chiamante_vie) +
                            stringResource(R.string.ui_non_vengono_inviati_nomi_rubrica_cronologia_o_sm),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 13.sp
                    )
                    if (prefs.onlineConsent) {
                        val noneText = stringResource(R.string.settings_none)
                        val enabledProviders = serviceOrder.filter { prefs.isServiceEnabled(it) }
                            .joinToString(", ") { it.title }.ifEmpty { noneText }
                        Text(
                            stringResource(R.string.settings_consent_providers, enabledProviders),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = {
                            prefs.onlineConsent = false
                            prefs.onlineLookup = false
                            online = false
                            onChanged()
                        }) { Text(stringResource(R.string.ui_revoca_consenso_online), fontSize = 11.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.ui_rischio_minimo_per_rifiutare_una_chiamata),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReputationRisk.thresholdChoices.forEach { risk ->
                            FilterChip(
                                selected = minRejectRisk == risk,
                                onClick = {
                                    minRejectRisk = risk
                                    prefs.minRejectRisk = risk.name
                                    onChanged()
                                },
                                label = { Text(risk.title, fontSize = 11.sp) }
                            )
                        }
                    }
                    SettingSwitch(
                        stringResource(R.string.ui_silenzia_i_casi_incerti),
                        uncertainSilence,
                        stringResource(R.string.ui_se_il_rischio_e_sotto_la_soglia_ma_almeno_sospet),
                        info = stringResource(R.string.ui_i_casi_incerti_vengono_silenziati_solo_se_il_ris)
                    ) {
                        uncertainSilence = it
                        prefs.uncertainSilence = it
                        onChanged()
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.ui_ordine_di_verifica_e_servizi_attivi),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        stringResource(R.string.ui_i_servizi_vengono_interrogati_dall_alto_verso_il),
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
                                stringResource(R.string.settings_service_number, index + 1, svc.title),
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
                                    contentDescription = stringResource(R.string.settings_move_up, svc.title),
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
                                    contentDescription = stringResource(R.string.settings_move_down, svc.title),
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
                        label = stringResource(R.string.ui_api_key_quietto_facoltativa_1_000_ricerche_mese),
                        value = quiettoKey,
                        onChange = { quiettoKey = it }
                    )
                    ExternalLink(
                        stringResource(R.string.ui_ottieni_la_chiave_su_quietto_it),
                        "https://quietto.it/api/dashboard"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = stringResource(R.string.ui_token_phoneblock_facoltativo),
                        value = phoneblockToken,
                        onChange = { phoneblockToken = it }
                    )
                    ExternalLink(
                        stringResource(R.string.ui_crea_il_token_nelle_impostazioni_phoneblock),
                        "https://phoneblock.net/phoneblock/settings"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = stringResource(R.string.ui_chiave_ipqualityscore_facoltativa),
                        value = ipqsKey,
                        onChange = { ipqsKey = it }
                    )
                    ExternalLink(
                        stringResource(R.string.ui_crea_un_account_ipqualityscore),
                        "https://www.ipqualityscore.com/create-account"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = stringResource(R.string.ui_account_sid_twilio_facoltativo),
                        value = twilioSid,
                        onChange = { twilioSid = it }
                    )
                    Spacer(Modifier.height(6.dp))
                    SecretField(
                        label = stringResource(R.string.ui_auth_token_twilio_facoltativo),
                        value = twilioToken,
                        onChange = { twilioToken = it }
                    )
                    ExternalLink(
                        stringResource(R.string.ui_apri_la_console_twilio),
                        "https://console.twilio.com/"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = stringResource(R.string.ui_chiave_captainverify_facoltativa),
                        value = captainKey,
                        onChange = { captainKey = it }
                    )
                    ExternalLink(
                        stringResource(R.string.ui_crea_un_account_captainverify),
                        "https://dashboard.captainverify.com/register.html"
                    )
                    Spacer(Modifier.height(4.dp))
                    SecretField(
                        label = stringResource(R.string.ui_api_key_callfilter_facoltativa),
                        value = callfilterKey,
                        onChange = { callfilterKey = it }
                    )
                    ExternalLink(
                        stringResource(R.string.ui_documentazione_api_callfilter),
                        "https://query.callfilter.app/help"
                    )
                    Text(
                        stringResource(R.string.ui_chiave_callfilter_gratuita_su_richiesta),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 14.sp
                    )
                    val cfOfflineError = remember(refresh, selectedSection) { prefs.callfilterOfflineLastError }
                    if (cfOfflineError.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.ui_avviso_callfilter_offline, cfOfflineError),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.error,
                            lineHeight = 14.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.ui_url_database_offline_callfilter),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = callfilterOfflineUrl,
                        onValueChange = { callfilterOfflineUrl = it },
                        placeholder = { Text(CallFilterOfflineDb.SOURCE_URL) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val u = callfilterOfflineUrl.trim()
                            if (u.isEmpty() || u.startsWith("https://")) {
                                prefs.callfilterOfflineUrl = u
                                callfilterOfflineUrl = prefs.callfilterOfflineUrl
                                CallFilterOfflineScheduler.refresh(ctx)
                                Toast.makeText(
                                    ctx,
                                    ctx.getString(R.string.ui_url_database_offline_salvato),
                                    Toast.LENGTH_LONG
                                ).show()
                                onChanged()
                            } else {
                                Toast.makeText(
                                    ctx,
                                    ctx.getString(R.string.ui_inserisci_un_url_valido_che_inizi_con_https),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }) { Text(stringResource(R.string.ui_salva_url)) }
                        OutlinedButton(onClick = {
                            callfilterOfflineUrl = ""
                            prefs.callfilterOfflineUrl = ""
                            CallFilterOfflineScheduler.refresh(ctx)
                            Toast.makeText(
                                ctx,
                                ctx.getString(R.string.ui_url_database_offline_salvato),
                                Toast.LENGTH_LONG
                            ).show()
                            onChanged()
                        }) { Text(stringResource(R.string.ui_predefinito)) }
                    }
                    Spacer(Modifier.height(12.dp))
                    DownloadProgressPanel(onlyArchives = true)
                    val diagnostics = remember(refresh, selectedSection, testing) {
                        if (selectedSection == 1) OnlineLookup.diagnostics(prefs) else emptyList()
                    }
                    if (diagnostics.isNotEmpty()) {
                        HorizontalDivider()
                        Spacer(Modifier.height(10.dp))
                        Text(stringResource(R.string.ui_diagnostica_servizi), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        diagnostics.forEach { d ->
                            val stato = when {
                                !d.enabled -> stringResource(R.string.ui_disattivato)
                                !d.configured -> stringResource(R.string.ui_non_configurato)
                                d.circuitOpen -> stringResource(R.string.ui_sospeso_temporaneamente)
                                d.reachable == true -> stringResource(R.string.ui_raggiungibile)
                                d.reachable == false -> stringResource(R.string.ui_non_raggiungibile)
                                else -> stringResource(R.string.ui_mai_verificato)
                            }
                            Text(
                                "${d.name}: $stato" +
                                    (if (d.requests > 0) stringResource(R.string.settings_diag_requests, d.requests, d.avgResponseMs) else "") +
                                    (d.quotaRemaining?.let { stringResource(R.string.settings_diag_quota, it) } ?: "") +
                                    (if (d.lastError.isNotEmpty()) " · ${d.lastError}" else ""),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 14.sp
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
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
                            Toast.makeText(ctx, ctx.getString(R.string.ui_servizi_online_salvati), Toast.LENGTH_SHORT).show()
                            onChanged()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_salva_servizi_online)) }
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
                            Text(stringResource(R.string.ui_test_in_corso))
                        } else {
                            Text(stringResource(R.string.ui_testa_servizio))
                        }
                    }
                }
            }
        }

        item {
            if (selectedSection != 2) return@item
            AppCard {
                Column {
                    CardTitle(stringResource(R.string.settings_database), icon = Icons.Filled.Refresh)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        enabled = !apkWorking,
                        onClick = { runApkAnalysis(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_analizza_apk_callfilter)) }
                    if (apkWorking) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.ui_apk_analisi_in_corso),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DownloadProgressPanel()
                    apkLines.forEach { line ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            line,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 14.sp
                        )
                    }
                    apkPending?.let { p ->
                        AlertDialog(
                            onDismissRequest = {
                                apkPending = null
                                apkLines = apkLines + ctx.getString(R.string.ui_apk_link_annullato)
                            },
                            title = { Text(stringResource(R.string.ui_apk_conferma_titolo)) },
                            text = {
                                Text(
                                    stringResource(
                                        R.string.ui_apk_conferma_testo,
                                        p.mainUrl ?: "-",
                                        p.deltaUrl ?: "-"
                                    )
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { confirmApkLinks(p) }) {
                                    Text(stringResource(R.string.ui_apk_conferma_si))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    apkPending = null
                                    apkLines = apkLines + ctx.getString(R.string.ui_apk_link_annullato)
                                }) {
                                    Text(stringResource(R.string.ui_apk_conferma_no))
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.ui_frequenza_aggiornamento_automatico_ore_1_48),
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
                                    ctx.getString(R.string.ui_inserisci_un_valore_tra_1_e_48),
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                prefs.syncHours = h
                                hours = prefs.syncHours.toString()
                                SyncScheduler.schedule(ctx, prefs.syncHours)
                                Toast.makeText(ctx, ctx.getString(R.string.ui_frequenza_salvata), Toast.LENGTH_SHORT).show()
                                onChanged()
                            }
                        }) { Text(stringResource(R.string.ui_salva)) }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(R.string.ui_url_feed_aggiuntivo_facoltativo_testo_o_json),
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
                                    ctx.getString(R.string.ui_url_salvato_aggiorna_il_database_dalla_scheda_st),
                                    Toast.LENGTH_LONG
                                ).show()
                                onChanged()
                            } else {
                                Toast.makeText(
                                    ctx,
                                    ctx.getString(R.string.ui_inserisci_un_url_valido_che_inizi_con_https),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }) { Text(stringResource(R.string.ui_salva_url)) }
                        OutlinedButton(onClick = {
                            url = Prefs.DEFAULT_URL
                            prefs.dbUrl = Prefs.DEFAULT_URL
                            Toast.makeText(
                                ctx,
                                ctx.getString(R.string.ui_feed_aggiuntivo_rimosso),
                                Toast.LENGTH_SHORT
                            ).show()
                            onChanged()
                        }) { Text(stringResource(R.string.ui_predefinito)) }
                    }
                    Spacer(Modifier.height(10.dp))
                    SettingSwitch(
                        stringResource(R.string.ui_aggiorna_solo_con_wi_fi),
                        wifiOnly,
                        stringResource(R.string.ui_gli_aggiornamenti_automatici_e_manuali_partono_s),
                        info = stringResource(R.string.ui_evita_il_consumo_di_dati_mobili_durante_il_downl)
                    ) {
                        wifiOnly = it
                        prefs.wifiOnlySync = it
                        SyncScheduler.schedule(ctx, prefs.syncHours)
                        onChanged()
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(R.string.ui_fonti_di_aggiornamento),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        stringResource(R.string.ui_ogni_fonte_si_puo_attivare_aggiornare_o_eliminar) +
                            stringResource(R.string.ui_eliminare_una_fonte_non_tocca_le_altre_evidenze_),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 14.sp
                    )
                    val feedSources = remember(refresh, sourcesVersion) { SpamRepository.sources(prefs) }
                    val sourceStates: Map<String, SourceState?> = remember(refresh, sourcesVersion) {
                        feedSources.associate { it.id to db.getSourceState(it.id) }
                    }
                    val sourceCounts: Map<String, Int> = remember(refresh, sourcesVersion) {
                        feedSources.associate { it.id to db.sourceEntryCount(it.id) }
                    }
                    feedSources.forEach { src ->
                        val st = sourceStates[src.id]
                        val enabled = prefs.isSourceEnabled(src.id)
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(src.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        src.description,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = enabled,
                                    onCheckedChange = { on ->
                                        prefs.setSourceEnabled(src.id, on)
                                        sourcesVersion++
                                        onChanged()
                                    }
                                )
                            }
                            val lastOk = st?.lastSuccess ?: 0L
                            val lastOkText = SimpleDateFormat("dd/MM HH:mm", Locale.ITALIAN).format(Date(lastOk))
                            val stateLine = buildString {
                                append(stringResource(R.string.settings_source_numbers, sourceCounts[src.id] ?: 0))
                                if (lastOk > 0) {
                                    append(stringResource(R.string.settings_source_last_ok, lastOkText))
                                } else append(stringResource(R.string.settings_source_never))
                                if (!st?.lastError.isNullOrBlank()) append(stringResource(R.string.settings_source_error, st!!.lastError))
                            }
                            Text(
                                stateLine,
                                fontSize = 10.sp,
                                color = if (!st?.lastError.isNullOrBlank()) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 13.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    SyncScheduler.enqueueNow(ctx, src.id)
                                    Toast.makeText(ctx, ctx.getString(R.string.settings_update_started, src.name), Toast.LENGTH_SHORT).show()
                                }) { Text(stringResource(R.string.ui_aggiorna), fontSize = 12.sp) }
                                TextButton(onClick = { pendingDeleteSource = src }) {
                                    Text(stringResource(R.string.ui_elimina_dati), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.ui_pulizia_automatica_cronologia_giorni_0_disattiva),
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
                                    Toast.makeText(ctx, ctx.getString(R.string.ui_cronologia_pulita), Toast.LENGTH_SHORT).show()
                                    onChanged()
                                }
                            } else {
                                Toast.makeText(ctx, ctx.getString(R.string.ui_pulizia_automatica_disattivata), Toast.LENGTH_SHORT).show()
                            }
                        }) { Text(stringResource(R.string.ui_applica)) }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(R.string.ui_importa_database_da_file),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        stringResource(R.string.ui_aggiunge_numeri_al_database_locale_senza_rimuove) +
                            stringResource(R.string.ui_formati_csv_txt_json_vcf_prima_di_importare_vedr),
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
                            Text(stringResource(R.string.ui_lettura_file))
                        } else {
                            Text(stringResource(R.string.ui_scegli_file_csv_txt_json_vcf))
                        }
                    }
                }
            }
        }

        item {
            if (selectedSection != 5) return@item
            AppCard { LineProtectionPanel(onChanged) }
        }
        item {
            if (selectedSection != 4) return@item
            AppCard { BackupPanel { vm.reload(); onChanged() } }
        }
        item {
            if (selectedSection != 3) return@item
            AppCard {
                Column {
                    CardTitle(stringResource(R.string.settings_data), icon = Icons.Filled.Info)
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.ui_aspetto), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("system" to stringResource(R.string.ui_sistema), "light" to stringResource(R.string.ui_chiaro), "dark" to stringResource(R.string.ui_scuro), "amoled" to stringResource(R.string.ui_amoled)).forEach { (id, label) ->
                            FilterChip(
                                selected = themeMode == id,
                                onClick = {
                                    themeMode = id
                                    prefs.themeMode = id
                                    onChanged()
                                },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SettingSwitch(
                        stringResource(R.string.ui_notifiche_discrete),
                        privacyNotif,
                        stringResource(R.string.ui_nascondi_numero_e_motivo_nella_schermata_bloccat),
                        info = stringResource(R.string.ui_il_contenuto_completo_resta_visibile_solo_dopo_l)
                    ) {
                        privacyNotif = it
                        prefs.privacyNotifications = it
                        onChanged()
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val text = withContext(Dispatchers.IO) {
                                    val black = db.getRules("black")
                                    val white = db.getRules("white")
                                    buildString {
                                        append("# SpamFilter liste personali\n[lista nera]\n")
                                        black.forEach { append("${it.number},${it.label}\n") }
                                        append("[lista bianca]\n")
                                        white.forEach { append("${it.number},${it.label}\n") }
                                    }
                                }
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, ctx.getString(R.string.ui_backup_liste_spamfilter))
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.ui_esporta_liste_personali)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_esporta_liste_personali)) }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val text = withContext(Dispatchers.IO) {
                                    val calls = db.getCalls(5000)
                                    buildString {
                                        append("data,numero,nome,esito,decisione,motivo\n")
                                        calls.forEach { c ->
                                            append("${formatDate(ctx, c.ts)},\"${c.number}\",\"${c.name.replace("\"", "'")}\",${c.outcome},${c.decision},\"${(c.reason ?: "").replace("\"", "'")}\"\n")
                                        }
                                    }
                                }
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, ctx.getString(R.string.ui_cronologia_spamfilter))
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.ui_esporta_cronologia)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_esporta_cronologia_csv)) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            simNumber = ""
                            simResult = null
                            simOpen = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_simulatore_motore_di_filtro)) }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { diagOpen = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_centro_diagnostico)) }
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(R.string.ui_svuota_cronologia_chiamate_e_cache),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenWizard,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ui_riavvia_configurazione_guidata)) }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.settings_version, versionName),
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

    if (showConsentDialog) {
        AlertDialog(
            onDismissRequest = { showConsentDialog = false },
            title = { Text(stringResource(R.string.ui_consenso_verifiche_online)) },
            text = {
                Text(
                    stringResource(R.string.settings_consent_text),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.onlineConsent = true
                    prefs.onlineLookup = true
                    online = true
                    showConsentDialog = false
                    onChanged()
                }) { Text(stringResource(R.string.ui_accetto_e_attivo)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    prefs.onlineConsent = false
                    prefs.onlineLookup = false
                    online = false
                    showConsentDialog = false
                }) { Text(stringResource(R.string.ui_rifiuto)) }
            }
        )
    }

    if (simOpen) {
        AlertDialog(
            onDismissRequest = { simOpen = false },
            title = { Text(stringResource(R.string.ui_simulatore_motore)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.ui_simula_una_decisione_locale_senza_effetti_collat),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = simNumber,
                        onValueChange = { simNumber = it.take(24) },
                        label = { Text(stringResource(R.string.ui_numero_da_simulare)) },
                        placeholder = { Text(stringResource(R.string.ui_es_393331234567)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val out = simResult
                    if (out != null) {
                        Text(out, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = simNumber.isNotBlank(),
                    onClick = {
                        val n = simNumber.trim()
                        val black = Rules.matchesAny(db.getRules("black"), n, prefs.wildcards)
                        val white = Rules.matchesAny(db.getRules("white"), n, prefs.wildcards)
                        val contact = com.spamfilter.app.data.ContactUtils.lookup(ctx, n)
                        val spam = db.lookupSpam(n)
                        val input = com.spamfilter.app.domain.ScreeningInput(
                            protectionEnabled = prefs.protectionEnabled,
                            paused = prefs.pauseUntil > System.currentTimeMillis(),
                            monitorOnly = prefs.monitorOnly,
                            ignoreContacts = prefs.ignoreContacts,
                            contactState = contact.state,
                            contactName = contact.name,
                            whiteMatched = white != null,
                            blackReason = if (black != null) ctx.getString(R.string.lists_black) else null,
                            spamLabel = spam,
                            callbackProtection = prefs.callbackProtection,
                            callWaitingActive = prefs.expectingUntil > System.currentTimeMillis(),
                            blockUnverified = prefs.blockUnverified,
                            blockForeign = prefs.blockForeign,
                            isForeign = Rules.isForeign(n),
                            blockNonContacts = prefs.blockNonContacts,
                            quietHoursEnabled = prefs.quietHoursEnabled,
                            inQuietHours = false,
                            silenceBlocked = prefs.silenceBlocked
                        )
                        val d = com.spamfilter.app.domain.ScreeningPolicy.decide(input)
                        simResult = when (d.outcome) {
                            com.spamfilter.app.domain.DecisionOutcome.BLOCK -> ctx.getString(R.string.settings_sim_blocked, d.reason ?: "-")
                            com.spamfilter.app.domain.DecisionOutcome.SILENCE -> ctx.getString(R.string.settings_sim_silenced, d.reason ?: "-")
                            com.spamfilter.app.domain.DecisionOutcome.ALLOW -> ctx.getString(R.string.settings_sim_allowed, d.reason ?: ctx.getString(R.string.settings_sim_no_rule))
                        }
                    }
                ) { Text(stringResource(R.string.ui_simula)) }
            },
            dismissButton = { TextButton(onClick = { simOpen = false }) { Text(stringResource(R.string.ui_chiudi)) } }
        )
    }

    if (diagOpen) {
        AlertDialog(
            onDismissRequest = { diagOpen = false },
            title = { Text(stringResource(R.string.ui_centro_diagnostico)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val pausedNow = prefs.pauseUntil > System.currentTimeMillis()
                    Text(stringResource(R.string.settings_diag_protection, if (prefs.protectionEnabled) stringResource(R.string.settings_yes) else stringResource(R.string.settings_no)), fontSize = 12.sp)
                    Text(stringResource(R.string.settings_diag_paused, if (pausedNow) stringResource(R.string.settings_yes) else stringResource(R.string.settings_no)), fontSize = 12.sp)
                    Text(stringResource(R.string.settings_diag_monitor, if (prefs.monitorOnly) stringResource(R.string.settings_yes) else stringResource(R.string.settings_no)), fontSize = 12.sp)
                    val hasRoleNow = ctx.getSystemService(android.app.role.RoleManager::class.java)
                        ?.isRoleHeld(android.app.role.RoleManager.ROLE_CALL_SCREENING) == true
                    Text(stringResource(R.string.settings_diag_role, if (hasRoleNow) stringResource(R.string.settings_perm_ok) else stringResource(R.string.settings_perm_missing)), fontSize = 12.sp)
                    Text(stringResource(R.string.settings_diag_contacts, if (hasPermission(ctx, Manifest.permission.READ_CONTACTS)) stringResource(R.string.settings_perm_ok) else stringResource(R.string.settings_perm_missing)), fontSize = 12.sp)
                    Text(stringResource(R.string.settings_diag_calllog, if (hasPermission(ctx, Manifest.permission.READ_CALL_LOG)) stringResource(R.string.settings_perm_ok) else stringResource(R.string.settings_perm_missing)), fontSize = 12.sp)
                    Text(stringResource(R.string.settings_diag_sms, if (hasPermission(ctx, Manifest.permission.RECEIVE_SMS)) stringResource(R.string.settings_perm_ok) else stringResource(R.string.settings_perm_missing)), fontSize = 12.sp)
                    Text(stringResource(R.string.settings_diag_online, if (prefs.onlineLookup && prefs.onlineConsent) stringResource(R.string.settings_diag_online_on) else stringResource(R.string.settings_diag_online_off)), fontSize = 12.sp)
                    Text(stringResource(R.string.settings_diag_db, formatCount(db.spamCount())), fontSize = 12.sp)
                    Text(stringResource(R.string.settings_diag_profile, ProtectionProfile.fromId(prefs.profile).title), fontSize = 12.sp)
                    val activeSched = com.spamfilter.app.domain.ScheduledProfile.activeValues(prefs)
                    if (activeSched != null) Text(stringResource(R.string.ui_profilo_programmato_attivo_ora), fontSize = 12.sp)
                    val provDiag = OnlineLookup.diagnostics(prefs)
                    val problems = provDiag.filter { it.circuitOpen || it.lastError.isNotEmpty() }
                    val suspendedText = stringResource(R.string.settings_diag_suspended)
                    Text(
                        if (problems.isEmpty()) stringResource(R.string.ui_provider_nessun_errore_recente)
                        else stringResource(
                            R.string.settings_diag_provider_problems,
                            problems.joinToString("; ") { p -> p.name + " (" + p.lastError.ifEmpty { suspendedText } + ")" }
                        ),
                        fontSize = 11.sp,
                        color = if (problems.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    val feedSources = SpamRepository.sources(prefs)
                    val feedProblems = feedSources.mapNotNull { src ->
                        val st = db.getSourceState(src.id)
                        if (st != null && st.lastError.isNotBlank())
                            stringResource(R.string.settings_diag_feed_item, src.name, st.lastError) else null
                    }
                    Text(
                        if (feedProblems.isEmpty()) stringResource(R.string.ui_fonti_nessun_errore_recente)
                        else stringResource(R.string.settings_diag_feed_problems, feedProblems.joinToString("; ")),
                        fontSize = 11.sp,
                        color = if (feedProblems.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = { TextButton(onClick = { diagOpen = false }) { Text(stringResource(R.string.ui_chiudi)) } }
        )
    }

    val previewToApply = importPreview
    if (previewToApply != null) {
        AlertDialog(
            onDismissRequest = { if (!importingDb) importPreview = null },
            title = { Text(stringResource(R.string.ui_anteprima_importazione)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.settings_preview_format, previewToApply.detectedFormat), fontSize = 13.sp)
                    Text(stringResource(R.string.settings_preview_rows, previewToApply.totalRows), fontSize = 13.sp)
                    Text(stringResource(R.string.settings_preview_valid, previewToApply.validCount), fontSize = 13.sp)
                    Text(stringResource(R.string.settings_preview_invalid, previewToApply.invalidRows), fontSize = 13.sp)
                    Text(stringResource(R.string.settings_preview_duplicates, previewToApply.duplicates), fontSize = 13.sp)
                    Text(stringResource(R.string.settings_preview_conflicts, previewToApply.conflicts.size), fontSize = 13.sp)
                    if (previewToApply.conflicts.isNotEmpty()) {
                        Text(
                            stringResource(R.string.ui_i_conflitti_vengono_ignorati_la_lista_bianca_ha_),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(stringResource(R.string.ui_fonte_importazione_manuale), fontSize = 13.sp)
                    if (previewToApply.truncated) {
                        Text(
                            stringResource(R.string.ui_file_troppo_grande_o_troppe_righe_l_importazione),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !importingDb,
                    onClick = {
                        importingDb = true
                        val preview = previewToApply
                        scope.launch {
                            val total = withContext(Dispatchers.IO) {
                                try {
                                    db.mergeSpam(
                                        preview.validEntries,
                                        source = "import",
                                        origin = "import",
                                        confidence = 0.7
                                    )
                                    SpamRepository.invalidate()
                                    val count = db.spamCount()
                                    prefs.dbCount = count
                                    count
                                } catch (_: Throwable) {
                                    -1
                                }
                            }
                            importingDb = false
                            importPreview = null
                            if (total >= 0) {
                                sourcesVersion++
                                Toast.makeText(
                                    ctx,
                                    ctx.getString(R.string.settings_import_done, formatCount(preview.validCount), formatCount(total)),
                                    Toast.LENGTH_LONG
                                ).show()
                                onChanged()
                            } else {
                                Toast.makeText(ctx, ctx.getString(R.string.ui_errore_nell_importazione), Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                ) { Text(if (importingDb) stringResource(R.string.ui_importazione) else stringResource(R.string.ui_conferma_importazione)) }
            },
            dismissButton = {
                TextButton(enabled = !importingDb, onClick = { importPreview = null }) {
                    Text(stringResource(R.string.ui_annulla))
                }
            }
        )
    }

    val deletingSource = pendingDeleteSource
    if (deletingSource != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteSource = null },
            title = { Text(stringResource(R.string.ui_eliminare_i_dati_di_questa_fonte)) },
            text = {
                Text(
                    stringResource(R.string.settings_delete_source_text, deletingSource.name),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val src = deletingSource
                    pendingDeleteSource = null
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            db.deleteSourceData(src.id)
                            SpamRepository.invalidate()
                            prefs.dbCount = db.spamCount()
                        }
                        sourcesVersion++
                        Toast.makeText(ctx, ctx.getString(R.string.ui_dati_della_fonte_eliminati), Toast.LENGTH_SHORT).show()
                        onChanged()
                    }
                }) { Text(stringResource(R.string.ui_elimina), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSource = null }) { Text(stringResource(R.string.ui_annulla)) }
            }
        )
    }

    val results = testResults
    if (results != null) {
        AlertDialog(
            onDismissRequest = { testResults = null },
            title = { Text(stringResource(R.string.ui_test_servizio)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.ui_numero_di_prova_393331234567),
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
                TextButton(onClick = { testResults = null }) { Text(stringResource(R.string.ui_chiudi)) }
            }
        )
    }

    if (showProtectionTest) {
        AlertDialog(
            onDismissRequest = { showProtectionTest = false },
            title = { Text(stringResource(R.string.ui_test_di_protezione)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val pausedNow = prefs.pauseUntil > System.currentTimeMillis()
                    Text(stringResource(R.string.settings_test_protection, if (protectionEnabled) stringResource(R.string.settings_yes) else stringResource(R.string.settings_no)))
                    Text(stringResource(R.string.settings_diag_paused, if (pausedNow) stringResource(R.string.settings_yes) else stringResource(R.string.settings_no)))
                    Text(stringResource(R.string.settings_diag_monitor, if (monitorOnly) stringResource(R.string.settings_yes) else stringResource(R.string.settings_no)))
                    Text(stringResource(R.string.settings_diag_contacts, if (hasPermission(ctx, Manifest.permission.READ_CONTACTS)) stringResource(R.string.settings_perm_ok) else stringResource(R.string.settings_perm_missing)))
                    Text(stringResource(R.string.settings_diag_calllog, if (hasPermission(ctx, Manifest.permission.READ_CALL_LOG)) stringResource(R.string.settings_perm_ok) else stringResource(R.string.settings_perm_missing)))
                    Text(stringResource(R.string.settings_diag_sms, if (hasPermission(ctx, Manifest.permission.RECEIVE_SMS)) stringResource(R.string.settings_perm_ok) else stringResource(R.string.settings_perm_missing)))
                    Text(stringResource(R.string.settings_test_notif, if (hasPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)) stringResource(R.string.settings_perm_ok) else stringResource(R.string.settings_perm_missing)))
                    Text(stringResource(R.string.settings_diag_db, formatCount(Db.get(ctx).spamCount())))
                    Text(stringResource(R.string.settings_test_profile, ProtectionProfile.fromId(profile).title))
                }
            },
            confirmButton = { TextButton(onClick = { showProtectionTest = false }) { Text(stringResource(R.string.ui_chiudi)) } }
        )
    }

    if (showProfileInfo) {
        AlertDialog(
            onDismissRequest = { showProfileInfo = false },
            title = { Text(stringResource(R.string.ui_profili_di_protezione)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ui_consigliato_blocca_spam_noto_liste_personali_e_r), fontSize = 13.sp)
                    Text(stringResource(R.string.ui_massima_protezione_come_consigliato_ma_blocca_an), fontSize = 13.sp)
                    Text(stringResource(R.string.ui_solo_contatti_blocca_tutti_i_numeri_non_presenti), fontSize = 13.sp)
                    Text(stringResource(R.string.ui_solo_monitoraggio_analizza_e_registra_le_chiamat), fontSize = 13.sp)
                    Text(stringResource(R.string.ui_disattivato_nessuna_chiamata_viene_filtrata), fontSize = 13.sp)
                    Text(stringResource(R.string.ui_personalizzato_usa_le_opzioni_cambiate_a_mano), fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showProfileInfo = false }) { Text(stringResource(R.string.ui_chiudi)) } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { if (!clearing) confirmClear = false },
            title = { Text(stringResource(R.string.ui_svuotare_i_dati)) },
            text = {
                Text(
                    stringResource(R.string.ui_verranno_eliminate_la_cronologia_delle_chiamate_) +
                        stringResource(R.string.ui_le_regole_di_lista_nera_e_bianca_non_vengono_toc),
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
                            Toast.makeText(ctx, ctx.getString(R.string.ui_cronologia_e_cache_svuotate), Toast.LENGTH_SHORT).show()
                            onChanged()
                        }
                    }
                ) {
                    Text(stringResource(R.string.ui_svuota), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(enabled = !clearing, onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.ui_annulla))
                }
            }
        )
    }
}
