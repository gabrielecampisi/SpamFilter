package com.spamfilter.app.ui

import android.content.Intent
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.RuleEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun normalizeRuleNumber(raw: String): String =
    raw.trim().filter { it.isDigit() || it == '*' || it == '+' }

@Composable
fun ListScreen(list: String, refresh: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val isBlack = list == "black"
    val listTitle = if (isBlack) "Lista nera" else "Lista bianca"
    val addTarget = if (isBlack) "alla lista nera" else "alla lista bianca"
    var rules by remember { mutableStateOf<List<RuleEntry>>(emptyList()) }
    var number by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val ruleFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    Toast.makeText(ctx, "Impossibile leggere il file selezionato", Toast.LENGTH_SHORT).show()
                } else {
                    importText = text
                }
            }
        }
    }

    suspend fun load(): List<RuleEntry> = withContext(Dispatchers.IO) { Db.get(ctx).getRules(list) }

    LaunchedEffect(refresh) { rules = load() }

    fun addRule() {
        val v = normalizeRuleNumber(number)
        if (v.isEmpty() || v.none { it.isDigit() }) {
            Toast.makeText(ctx, "Inserisci un numero valido", Toast.LENGTH_SHORT).show()
            return
        }
        if (v.contains('*') && !prefs.wildcards) {
            Toast.makeText(
                ctx,
                "Jolly (*) disattivati: attivali in Impostazioni > Parametri avanzati",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val lbl = label.trim()
        scope.launch {
            withContext(Dispatchers.IO) { Db.get(ctx).addRule(v, lbl, list) }
            number = ""
            label = ""
            rules = load()
            Toast.makeText(ctx, "Aggiunto $addTarget", Toast.LENGTH_SHORT).show()
            onChanged()
        }
    }

    val visible = remember(rules, query) {
        val q = query.trim()
        if (q.isEmpty()) rules
        else rules.filter { it.number.contains(q, true) || it.label.contains(q, true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                if (isBlack) {
                    "Numeri e prefissi bloccati automaticamente. Usa * come jolly, es. +39333*"
                } else {
                    "Numeri sempre consentiti, anche se segnalati. Usa * come jolly, es. +39333*"
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
        }
        item {
            AppCard {
                Column {
                    Text("Aggiungi regola", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = number,
                        onValueChange = { number = it },
                        label = { Text("Numero o prefisso") },
                        placeholder = { Text("es. +393331234567") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Etichetta (opzionale)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { addRule() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Aggiungi") }
                        OutlinedButton(onClick = {
                            importText = ""
                            showImport = true
                        }) { Text("Importa") }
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
                    "Regole (${rules.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        if (rules.isEmpty()) {
                            Toast.makeText(ctx, "Nessuna regola da esportare", Toast.LENGTH_SHORT).show()
                        } else {
                            val csv = rules.joinToString("\n") { r ->
                                if (r.label.contains(',') || r.label.contains('"')) {
                                    "${r.number},\"${r.label.replace("\"", "\"\"")}\""
                                } else {
                                    "${r.number},${r.label}"
                                }
                            }
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, csv)
                                putExtra(Intent.EXTRA_SUBJECT, listTitle)
                            }
                            try {
                                ctx.startActivity(Intent.createChooser(intent, "Esporta $listTitle"))
                            } catch (_: Throwable) {
                                Toast.makeText(ctx, "Nessuna app disponibile per l'esportazione", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Esporta", fontSize = 12.sp)
                }
            }
        }
        if (rules.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cerca nelle regole") },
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
        }
        if (visible.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.Search,
                    title = if (rules.isEmpty()) "Nessuna regola" else "Nessun risultato",
                    subtitle = if (rules.isEmpty()) {
                        "Aggiungi un numero o importa un elenco di regole."
                    } else {
                        "Nessuna regola corrisponde alla ricerca."
                    }
                )
            }
        } else {
            items(visible, key = { it.id }) { rule ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    shadowElevation = 1.dp
                ) {
                    Row(
                        Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                rule.number,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (rule.label.isNotEmpty()) {
                                Text(
                                    rule.label,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { Db.get(ctx).removeRule(rule.id) }
                                rules = load()
                                Toast.makeText(ctx, "Regola eliminata", Toast.LENGTH_SHORT).show()
                                onChanged()
                            }
                        }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Elimina regola",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(4.dp)) }
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { if (!importing) showImport = false },
            title = { Text("Importa regole") },
            text = {
                Column {
                    Text(
                        "Incolla una regola per riga nel formato numero,etichetta oppure carica un file CSV/TXT.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        placeholder = { Text("+393331234567,Spam") },
                        minLines = 5,
                        maxLines = 8,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        enabled = !importing,
                        onClick = { ruleFileLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Carica da file CSV/TXT") }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = importText.isNotBlank() && !importing,
                    onClick = {
                        val parsed = ArrayList<Pair<String, String>>()
                        var skipped = 0
                        for (raw in importText.lines()) {
                            val line = raw.trim()
                            if (line.isEmpty() || line.startsWith("#")) continue
                            val parts = line.split(',', ';', '\t')
                            val num = normalizeRuleNumber(parts.firstOrNull() ?: "")
                            val lbl = parts.drop(1).joinToString(",").trim().take(80)
                            if (num.isEmpty() || num.none { it.isDigit() } ||
                                (num.contains('*') && !prefs.wildcards)
                            ) {
                                skipped++
                                continue
                            }
                            parsed.add(num to lbl)
                        }
                        if (parsed.isEmpty()) {
                            Toast.makeText(
                                ctx,
                                "Nessuna regola valida nel testo incollato",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            importing = true
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    val db = Db.get(ctx)
                                    for ((n, l) in parsed) db.addRule(n, l, list)
                                }
                                importing = false
                                showImport = false
                                importText = ""
                                rules = load()
                                val msg = buildString {
                                    append("Importate ${parsed.size} regole")
                                    if (skipped > 0) append(" ($skipped ignorate)")
                                }
                                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                onChanged()
                            }
                        }
                    }
                ) { Text(if (importing) "Importazione..." else "Importa") }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = { showImport = false }) {
                    Text("Annulla")
                }
            }
        )
    }
}
