package com.spamfilter.app.ui

import android.app.role.RoleManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamfilter.app.R
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.SpamRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StatusScreen(refresh: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val roleManager = remember { ctx.getSystemService(RoleManager::class.java) }
    var active by remember { mutableStateOf(roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) }
    var busy by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(prefs.dbCount) }
    var updated by remember { mutableStateOf(prefs.dbUpdatedAt) }
    var pauseUntil by remember { mutableLongStateOf(prefs.pauseUntil) }
    var message by remember { mutableStateOf("") }
    var syncOk by remember { mutableStateOf<Boolean?>(null) }
    var daily by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var topNumbers by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var reasons by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var showPauseOptions by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun pauseFor(hours: Int) {
        val newUntil = System.currentTimeMillis() + hours * 3600_000L
        prefs.pauseUntil = newUntil
        pauseUntil = newUntil
        showPauseOptions = false
        onChanged()
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        active = roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        onChanged()
    }

    LaunchedEffect(refresh) {
        active = roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        pauseUntil = prefs.pauseUntil
        count = prefs.dbCount
        updated = prefs.dbUpdatedAt
        val loaded = withContext(Dispatchers.IO) {
            val db = Db.get(ctx)
            Triple(
                db.dailyBlockedCounts(7),
                db.topBlockedNumbers(5),
                db.statsByReason(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
            )
        }
        daily = loaded.first
        topNumbers = loaded.second
        reasons = loaded.third
    }

    val paused = pauseUntil > System.currentTimeMillis()
    val statusColor = when {
        paused -> Color(0xFFFBBF24)
        active -> BrandGreenLight
        else -> Color(0xFFF87171)
    }
    val statusTitle = when {
        paused -> "Protezione in pausa"
        active -> "Protezione attiva"
        else -> "Protezione non attiva"
    }
    val statusDesc = when {
        paused -> "Le chiamate non vengono filtrate fino alla riattivazione."
        active -> "SpamFilter è l'app di filtro chiamate predefinita."
        else -> "Imposta SpamFilter come app di filtro chiamate predefinita."
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val activeServices = prefs.serviceOrder.count { prefs.isServiceEnabled(it) }
            val onlineActive = prefs.onlineLookup && activeServices > 0
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF12263C), BrandNavy, Color(0xFF1C4750))
                        )
                    )
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shield),
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                statusTitle,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                statusDesc,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (onlineActive) BrandGreenLight else Color(0xFF94A3B8))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                !prefs.onlineLookup -> "Controllo online disattivato"
                                activeServices == 0 -> "Controllo online: nessun servizio attivo"
                                else -> "Controllo online: $activeServices servizi attivi"
                            },
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (paused) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "In pausa fino alle ${formatTime(pauseUntil)}",
                            color = Color(0xFFFBBF24),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    if (!active) {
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = statusColor,
                                contentColor = BrandNavy
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Attiva protezione", fontWeight = FontWeight.SemiBold) }
                    } else {
                        Button(
                            onClick = {
                                if (paused) {
                                    prefs.pauseUntil = 0L
                                    pauseUntil = 0L
                                    onChanged()
                                } else {
                                    showPauseOptions = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (paused) statusColor else Color.White.copy(alpha = 0.14f),
                                contentColor = if (paused) BrandNavy else Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (paused) "Riattiva protezione" else "Metti in pausa",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    CardTitle("Database spam")
                    Spacer(Modifier.height(8.dp))
                    InfoRow("Numeri nel database", formatCount(count))
                    InfoRow("Ultimo aggiornamento", updated.ifEmpty { "Mai" })
                    InfoRow("Aggiornamento automatico", "ogni ${prefs.syncHours} ore")
                    Spacer(Modifier.height(12.dp))
                    Button(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                syncOk = null
                                message = "Aggiornamento in corso..."
                                val res = SpamRepository.sync(ctx, prefs.dbUrl)
                                busy = false
                                res.onSuccess { r ->
                                    prefs.dbCount = r.count
                                    prefs.dbUpdatedAt = r.date
                                    count = r.count
                                    updated = r.date
                                    syncOk = true
                                    message = buildString {
                                        append("Database aggiornato: ${formatCount(r.count)} numeri")
                                        if (r.sources > 0) append(" da ${r.sources} fonti")
                                    }
                                    onChanged()
                                }.onFailure { e ->
                                    syncOk = false
                                    message = "Errore: ${e.message ?: "sconosciuto"}"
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
                            Text("Aggiornamento...")
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Aggiorna database")
                        }
                    }
                    if (message.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            message,
                            fontSize = 12.sp,
                            color = when (syncOk) {
                                true -> MaterialTheme.colorScheme.primary
                                false -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    val weekTotal = daily.sumOf { it.second }
                    CardTitle(
                        "Blocchi ultimi 7 giorni",
                        trailing = {
                            StatusPill("$weekTotal totali", MaterialTheme.colorScheme.primary)
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                    if (daily.isEmpty() || daily.all { it.second == 0 }) {
                        Text(
                            "Nessun blocco negli ultimi 7 giorni",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    } else {
                        val maxVal = (daily.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
                        Row(
                            Modifier.fillMaxWidth().height(132.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            daily.forEachIndexed { index, (label, c) ->
                                val isToday = index == daily.lastIndex
                                val barHeight = when {
                                    c == 0 -> 3.dp
                                    else -> (84f * c / maxVal).dp.coerceAtLeast(8.dp)
                                }
                                Column(
                                    Modifier.weight(1f).fillMaxHeight(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Bottom
                                ) {
                                    Text(
                                        if (c > 0) c.toString() else "",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 12.sp
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        Modifier
                                            .width(20.dp)
                                            .height(barHeight)
                                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                            .background(
                                                when {
                                                    isToday -> MaterialTheme.colorScheme.primary
                                                    c == 0 -> MaterialTheme.colorScheme.surfaceVariant
                                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                                }
                                            )
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        label,
                                        fontSize = 9.sp,
                                        color = if (isToday) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    CardTitle("Numeri più bloccati")
                    Spacer(Modifier.height(8.dp))
                    if (topNumbers.isEmpty()) {
                        Text(
                            "Nessun dato",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    } else {
                        topNumbers.forEachIndexed { i, (num, cnt) ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (i == 0) MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "${i + 1}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (i == 0) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    num,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                StatusPill("$cnt volte", MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    CardTitle("Motivi di blocco (30 giorni)")
                    Spacer(Modifier.height(8.dp))
                    if (reasons.isEmpty()) {
                        Text(
                            "Nessun dato",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    } else {
                        val maxReason = (reasons.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
                        reasons.forEach { (reason, cnt) ->
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 5.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        reason,
                                        modifier = Modifier.weight(1f),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        cnt.toString(),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { cnt.toFloat() / maxReason },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(4.dp)) }
    }

    if (showPauseOptions) {
        AlertDialog(
            onDismissRequest = { showPauseOptions = false },
            title = { Text("Mettere in pausa la protezione?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Durante la pausa le chiamate non vengono filtrate. Scegli la durata:",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = { pauseFor(1) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("1 ora") }
                    TextButton(
                        onClick = { pauseFor(4) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("4 ore") }
                    TextButton(
                        onClick = { pauseFor(8) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("8 ore") }
                    TextButton(
                        onClick = { pauseFor(24) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("24 ore") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPauseOptions = false }) { Text("Annulla") }
            }
        )
    }
}
