package com.spamfilter.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.spamfilter.app.data.PortableBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BackupPanel(onRestored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var operation by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    fun run(uri: android.net.Uri?, restore: Boolean) {
        val secret = password.toCharArray()
        password = ""; confirm = ""; operation = null
        if (uri == null) { secret.fill(' '); return }
        busy = true
        message = ""
        scope.launch {
            try {
                val warning = withContext(Dispatchers.IO) {
                    if (restore) PortableBackup.restore(context.applicationContext, uri, secret)
                    else { PortableBackup.export(context.applicationContext, uri, secret); null }
                }
                message = if (restore) {
                    if (warning == null) "Ripristino completato. Riattiva il controllo online se lo desideri."
                    else "Dati ripristinati; aggiorna gli archivi CallFilter: $warning"
                } else "Backup cifrato salvato."
                if (restore) onRestored()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                message = if (restore) "Ripristino non riuscito: verifica password, integrità e compatibilità del file." else "Backup non riuscito: verifica spazio disponibile e destinazione."
            } finally { secret.fill(' '); busy = false }
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { run(it, false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { run(it, true) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardTitle("Backup e ripristino")
        Text("Salva database SQLite, liste, cronologia, impostazioni e chiavi API in un file protetto da password. Include gli archivi CallFilter presenti. Le associazioni SIM e i consensi non sono trasferiti.",
            style = MaterialTheme.typography.bodySmall)
        Button(onClick = { operation = "export" }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Crea backup cifrato") }
        OutlinedButton(onClick = { operation = "restore" }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Ripristina da backup") }
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
    }
    operation?.let { mode ->
        val restore = mode == "restore"
        AlertDialog(onDismissRequest = { operation = null; password = ""; confirm = "" },
            title = { Text(if (restore) "Ripristinare il backup?" else "Proteggi il backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (restore) "Il ripristino sostituisce le liste, la cronologia e le impostazioni del dispositivo. Crea prima un backup dei dati attuali. La ricerca online richiederà un nuovo consenso."
                        else "Scegli una password di almeno 12 caratteri. Non sarà possibile recuperarla se la dimentichi.")
                    OutlinedTextField(password, { password = it }, label = { Text("Password") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    if (!restore) OutlinedTextField(confirm, { confirm = it }, label = { Text("Conferma password") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                }
            },
            confirmButton = {
                TextButton(enabled = password.length >= 12 && (restore || password == confirm), onClick = {
                    operation = null
                    if (restore) open.launch(arrayOf("application/octet-stream", "*/*"))
                    else create.launch("SpamFilter-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ROOT).format(java.util.Date())}.sfbackup")
                }) { Text(if (restore) "Scegli file e ripristina" else "Salva file") }
            },
            dismissButton = { TextButton(onClick = { operation = null; password = ""; confirm = "" }) { Text("Annulla") } })
    }
}
