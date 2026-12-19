package com.spamfilter.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.domain.LineProtection

@Composable
fun LineProtectionPanel(onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var grey by remember { mutableStateOf(prefs.greylistEnabled) }
    var lineRefresh by remember { mutableIntStateOf(0) }
    val lines = remember(lineRefresh) { prefs.seenLines() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CardTitle("Greylist intelligente")
        SettingSwitch("Gestisci i numeri sospetti", grey,
            "Silenzia la prima chiamata con evidenze sospette sotto la soglia e blocca una nuova chiamata sospetta entro 24 ore. Gli spam già riconosciuti restano bloccati.") {
            grey = it
            prefs.greylistEnabled = it
            onChanged()
        }
        HorizontalDivider()
        CardTitle("Protezione Dual SIM")
        Text("Le linee compaiono dopo una chiamata inoltrata da Android. Le impostazioni specifiche aggiungono protezione a quella globale; nessuna categoria viene esclusa.",
            style = MaterialTheme.typography.bodySmall)
        if (lines.isEmpty()) Text("Nessuna linea rilevata. Il filtro globale vale per tutte le chiamate.", style = MaterialTheme.typography.bodyMedium)
        lines.forEach { key ->
            var selected by remember(key, lineRefresh) { mutableStateOf(prefs.lineMode(key)) }
            var name by remember(key, lineRefresh) { mutableStateOf(prefs.lineLabel(key)) }
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nome della linea") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { prefs.setLineLabel(key, name); onChanged() }) { Text("Salva nome") }
            val choices = listOf("global" to "Globale", "strict" to "Più rigorosa", "contacts" to "Solo contatti")
            Column {
                choices.forEach { (id, label) ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected == id, onClick = { selected = id; prefs.setLineMode(key, id); onChanged() })
                        Text(label)
                    }
                }
            }
        }
        TextButton(onClick = { lineRefresh++ }) { Text("Aggiorna linee rilevate") }
    }
}
