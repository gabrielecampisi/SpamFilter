package com.spamfilter.app.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import com.spamfilter.app.data.RuleCheck
import com.spamfilter.app.data.RuleEngine
import com.spamfilter.app.data.RuleEntry
import com.spamfilter.app.data.RuleType
import com.spamfilter.app.data.Rules
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.res.stringResource
import com.spamfilter.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


private fun parseCsvLine(line: String): List<String> {
    val delimiter = when {
        line.contains('\t') -> '\t'
        line.contains(';') -> ';'
        else -> ','
    }
    val fields = ArrayList<String>()
    val cur = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val ch = line[i]
        if (ch == '"') {
            if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                cur.append('"')
                i++
            } else {
                inQuotes = !inQuotes
            }
        } else if (ch == delimiter && !inQuotes) {
            fields.add(cur.toString())
            cur.clear()
        } else {
            cur.append(ch)
        }
        i++
    }
    fields.add(cur.toString())
    return fields
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListScreen(list: String, refresh: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val isBlack = list == "black"
    val otherList = if (isBlack) "white" else "black"
    val listTitle = if (isBlack) stringResource(R.string.lists_black) else stringResource(R.string.lists_white)
    val otherTitle = if (isBlack) stringResource(R.string.ui_lista_bianca) else stringResource(R.string.ui_lista_nera)
    val addTarget = if (isBlack) stringResource(R.string.ui_alla_lista_nera) else stringResource(R.string.ui_alla_lista_bianca)

    val vm: ListViewModel = viewModel()
    var rules by vm.bind({ it.rules }) { s, v -> s.copy(rules = v) }
    var number by vm.bind({ it.number }) { s, v -> s.copy(number = v) }
    var label by vm.bind({ it.label }) { s, v -> s.copy(label = v) }
    var query by vm.bind({ it.query }) { s, v -> s.copy(query = v) }
    var ruleType by vm.bind({ it.ruleType }) { s, v -> s.copy(ruleType = v) }
    var editingId by vm.bind({ it.editingId }) { s, v -> s.copy(editingId = v) }
    var example by vm.bind({ it.example }) { s, v -> s.copy(example = v) }
    var showImport by vm.bind({ it.showImport }) { s, v -> s.copy(showImport = v) }
    var importText by vm.bind({ it.importText }) { s, v -> s.copy(importText = v) }
    var importing by vm.bind({ it.importing }) { s, v -> s.copy(importing = v) }
    var pendingConflict by vm.bind({ it.pendingConflict }) { s, v -> s.copy(pendingConflict = v) }
    var lastDeleted by vm.bind({ it.lastDeleted }) { s, v -> s.copy(lastDeleted = v) }
    val scope = rememberCoroutineScope()

    val validation: RuleCheck = remember(ruleType, number, prefs.wildcards) {
        if (number.isBlank()) RuleCheck(false, null) else RuleEngine.validate(ruleType, number, prefs.wildcards)
    }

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
                    Toast.makeText(ctx, ctx.getString(R.string.ui_impossibile_leggere_il_file_selezionato), Toast.LENGTH_SHORT).show()
                } else {
                    importText = text
                }
            }
        }
    }

    suspend fun load(): List<RuleEntry> = withContext(Dispatchers.IO) { Db.get(ctx).getRules(list) }

    LaunchedEffect(refresh) { rules = load() }

    fun resetForm() {
        number = ""
        label = ""
        example = ""
        editingId = null
        ruleType = RuleType.EXACT
    }

    fun saveRule(pattern: String, lbl: String) {
        val currentEditing = editingId
        scope.launch {
            withContext(Dispatchers.IO) {
                val db = Db.get(ctx)
                if (currentEditing != null) db.removeRule(currentEditing)
                db.addRule(pattern, lbl, list)
            }
            pendingConflict = null
            resetForm()
            rules = load()
            Toast.makeText(ctx, if (currentEditing != null) ctx.getString(R.string.ui_regola_aggiornata) else ctx.getString(R.string.list_added, addTarget), Toast.LENGTH_SHORT).show()
            onChanged()
        }
    }

    fun tryAddRule() {
        val check = RuleEngine.validate(ruleType, number, prefs.wildcards)
        if (!check.valid || check.storedPattern == null) {
            Toast.makeText(ctx, check.message ?: ctx.getString(R.string.ui_regola_non_valida), Toast.LENGTH_SHORT).show()
            return
        }
        val pattern = check.storedPattern
        val lbl = label.trim().take(80)
        scope.launch {
            val otherRules = withContext(Dispatchers.IO) { Db.get(ctx).getRules(otherList) }
            val conflict = Rules.findConflict(pattern, otherRules, prefs.wildcards)
            if (conflict != null) {
                pendingConflict = PendingConflict(pattern, lbl, conflict, otherTitle)
            } else {
                saveRule(pattern, lbl)
            }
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
                    stringResource(R.string.ui_numeri_prefissi_e_regole_bloccati_personalmente_)
                } else {
                    stringResource(R.string.ui_numeri_prefissi_e_regole_sempre_consentiti_anche)
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
        }
        if (lastDeleted != null) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.list_deleted_format, lastDeleted!!.number),
                            modifier = Modifier.weight(1f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(onClick = {
                            val deleted = lastDeleted ?: return@TextButton
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    Db.get(ctx).addRule(deleted.number, deleted.label, list)
                                }
                                lastDeleted = null
                                rules = load()
                                Toast.makeText(ctx, ctx.getString(R.string.ui_regola_ripristinata), Toast.LENGTH_SHORT).show()
                                onChanged()
                            }
                        }) { Text(stringResource(R.string.ui_annulla)) }
                    }
                }
            }
        }
        item {
            AppCard {
                Column {
                    Text(
                        if (editingId != null) stringResource(R.string.ui_modifica_regola) else stringResource(R.string.ui_aggiungi_regola),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RuleType.values().forEach { type ->
                            FilterChip(
                                selected = ruleType == type,
                                onClick = { ruleType = type },
                                label = { Text(type.title, fontSize = 12.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = number,
                        onValueChange = { number = it },
                        label = { Text(stringResource(R.string.list_rule_field_label, ruleType.title)) },
                        placeholder = { Text(ruleType.placeholder) },
                        singleLine = true,
                        isError = number.isNotBlank() && !validation.valid,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (number.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            validation.message ?: stringResource(R.string.list_preview, validation.storedPattern ?: ""),
                            fontSize = 12.sp,
                            color = if (!validation.valid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        if (validation.valid && validation.warning != null) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                stringResource(R.string.list_warning, validation.warning ?: ""),
                                fontSize = 12.sp,
                                color = BrandAmber
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value =  example,
                        onValueChange = { example = it },
                        label = { Text(stringResource(R.string.ui_verifica_un_numero_di_esempio)) },
                        placeholder = { Text(ruleType.example) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (example.isNotBlank() && validation.valid && validation.storedPattern != null) {
                        Spacer(Modifier.height(4.dp))
                        val matches = Rules.matches(validation.storedPattern, example, prefs.wildcards)
                        Text(
                            if (matches) stringResource(R.string.ui_il_numero_di_esempio_corrisponde_alla_regola) else stringResource(R.string.ui_il_numero_di_esempio_non_corrisponde),
                            fontSize = 12.sp,
                            color = if (matches) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(stringResource(R.string.ui_etichetta_opzionale)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { tryAddRule() },
                            modifier = Modifier.weight(1f)
                        ) { Text(if (editingId != null) stringResource(R.string.ui_salva_modifica) else stringResource(R.string.ui_aggiungi)) }
                        if (editingId != null) {
                            OutlinedButton(onClick = { resetForm() }) { Text(stringResource(R.string.ui_annulla)) }
                        } else {
                            OutlinedButton(onClick = {
                                importText = ""
                                showImport = true
                            }) { Text(stringResource(R.string.ui_importa)) }
                        }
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
                    stringResource(R.string.list_rules_count, rules.size),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        if (rules.isEmpty()) {
                            Toast.makeText(ctx, ctx.getString(R.string.ui_nessuna_regola_da_esportare), Toast.LENGTH_SHORT).show()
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
                                ctx.startActivity(Intent.createChooser(intent, ctx.getString(R.string.list_export_chooser, listTitle)))
                            } catch (_: Throwable) {
                                Toast.makeText(ctx, ctx.getString(R.string.ui_nessuna_app_disponibile_per_l_esportazione), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ui_esporta), fontSize = 12.sp)
                }
            }
        }
        if (rules.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.ui_cerca_nelle_regole)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.ui_cancella_ricerca))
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
                    title = if (rules.isEmpty()) stringResource(R.string.ui_nessuna_regola) else stringResource(R.string.ui_nessun_risultato),
                    subtitle = if (rules.isEmpty()) {
                        stringResource(R.string.ui_aggiungi_un_numero_o_importa_un_elenco_di_regole)
                    } else {
                        stringResource(R.string.ui_nessuna_regola_corrisponde_alla_ricerca)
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    rule.number,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(6.dp))
                                StatusPill(RuleEngine.detectType(rule.number).title, MaterialTheme.colorScheme.secondary)
                            }
                            if (rule.label.isNotEmpty()) {
                                Text(
                                    rule.label,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                stringResource(R.string.ui_regola_personale),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            number = rule.number
                            label = rule.label
                            ruleType = RuleEngine.detectType(rule.number)
                            editingId = rule.id
                            example = ""
                        }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.ui_modifica_regola),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { Db.get(ctx).removeRule(rule.id) }
                                rules = load()
                                lastDeleted = rule
                                if (editingId == rule.id) resetForm()
                                Toast.makeText(ctx, ctx.getString(R.string.ui_regola_eliminata), Toast.LENGTH_SHORT).show()
                                onChanged()
                            }
                        }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.ui_elimina_regola),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(4.dp)) }
    }

    val conflict = pendingConflict
    if (conflict != null) {
        AlertDialog(
            onDismissRequest = { pendingConflict = null },
            title = { Text(stringResource(R.string.list_conflict_title, otherTitle)) },
            text = {
                Text(
                    stringResource(R.string.list_conflict_text, conflict.pattern, conflict.conflict.number, conflict.otherListTitle),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { saveRule(conflict.pattern, conflict.label) }) { Text(stringResource(R.string.ui_salva_comunque)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingConflict = null }) { Text(stringResource(R.string.ui_annulla)) }
            }
        )
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { if (!importing) showImport = false },
            title = { Text(stringResource(R.string.ui_importa_regole)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.ui_incolla_una_regola_per_riga_nel_formato_regola_e) +
                            stringResource(R.string.ui_il_tipo_viene_riconosciuto_dalla_sintassi),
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
                    ) { Text(stringResource(R.string.ui_carica_da_file_csv_txt)) }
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
                            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
                            val parts = parseCsvLine(line)
                            val rawPattern = parts.firstOrNull()?.trim().orEmpty()
                            if (rawPattern.isEmpty()) {
                                skipped++
                                continue
                            }
                            val type = RuleEngine.detectType(rawPattern)
                            val check = RuleEngine.validate(type, rawPattern, prefs.wildcards)
                            if (!check.valid || check.storedPattern == null) {
                                skipped++
                                continue
                            }
                            val lbl = parts.drop(1).joinToString(",").trim().take(80)
                            parsed.add(check.storedPattern to lbl)
                        }
                        if (parsed.isEmpty()) {
                            Toast.makeText(ctx, ctx.getString(R.string.ui_nessuna_regola_valida_nel_testo_incollato), Toast.LENGTH_SHORT).show()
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
                                    append(ctx.getString(R.string.list_imported, parsed.size))
                                    if (skipped > 0) append(ctx.getString(R.string.list_imported_skipped, skipped))
                                }
                                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                onChanged()
                            }
                        }
                    }
                ) { Text(if (importing) stringResource(R.string.ui_importazione) else stringResource(R.string.ui_importa)) }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = { showImport = false }) {
                    Text(stringResource(R.string.ui_annulla))
                }
            }
        )
    }
}
