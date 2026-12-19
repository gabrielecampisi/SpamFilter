package com.spamfilter.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spamfilter.app.R

@Composable
fun StatsScreen(
    refresh: Int,
    viewModel: StatsViewModel = viewModel()
) {
    val ctx = LocalContext.current
    val state by viewModel.state.collectAsState()

    var days by rememberSaveable { mutableIntStateOf(30) }
    LaunchedEffect(refresh, days) { viewModel.load(ctx, days) }

    val d = state.detailed
    val totalAction = d.blocked + d.silenced
    val ratio = if (d.analyzed > 0) {
        "%.1f%%".format(totalAction * 100.0 / d.analyzed)
    } else "0%"
    val maxDaily = (state.daily.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 30, 90).forEach { value ->
                    FilterChip(selected = days == value, onClick = { days = value }, label = { Text("$value giorni") })
                }
            }
        }
        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CardTitle(stringResource(R.string.stats_title, days))
                    if (state.loading) {
                        Text(stringResource(R.string.stats_loading), fontSize = 13.sp)
                    } else {
                        InfoRow(stringResource(R.string.stats_analyzed), formatCount(d.analyzed))
                        InfoRow(stringResource(R.string.stats_blocked), formatCount(d.blocked))
                        InfoRow(stringResource(R.string.stats_silenced), formatCount(d.silenced))
                        InfoRow(stringResource(R.string.stats_allowed), formatCount(d.allowed))
                        InfoRow(stringResource(R.string.stats_imported), formatCount(d.imported))
                        if (d.analyzed > 0) {
                            Row(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp))) {
                                listOf(d.blocked to MaterialTheme.colorScheme.error, d.silenced to MaterialTheme.colorScheme.tertiary, d.allowed to MaterialTheme.colorScheme.primary).forEach { (count, color) ->
                                    if (count > 0) Box(Modifier.weight(count.toFloat()).height(16.dp).background(color))
                                }
                            }
                            Text("Bloccate · silenziate · consentite", style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.stats_ratio, ratio),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            stringResource(R.string.stats_note),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CardTitle("Ultimi ${days.coerceAtMost(14)} giorni")
                    if (state.daily.isEmpty()) {
                        Text(
                            stringResource(R.string.stats_empty),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.daily.forEach { (day, count) ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(day, fontSize = 11.sp, modifier = Modifier.width(42.dp))
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth((count.toFloat() / maxDaily).coerceIn(0f, 1f))
                                            .height(14.dp)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(count.toString(), fontSize = 11.sp, modifier = Modifier.width(28.dp))
                            }
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CardTitle(stringResource(R.string.stats_top))
                    if (state.topNumbers.isEmpty()) {
                        Text(
                            stringResource(R.string.stats_empty),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.topNumbers.forEach { (number, count) ->
                            InfoRow(number, count.toString())
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CardTitle(stringResource(R.string.stats_reasons))
                    if (state.reasons.isEmpty()) {
                        Text(
                            stringResource(R.string.stats_empty),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.reasons.forEach { (reason, count) ->
                            InfoRow(reason.take(40), count.toString())
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardTitle("Fasce orarie più colpite")
                    val maximum = (state.hourly.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
                    state.hourly.forEach { (label, count) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(label, modifier = Modifier.width(48.dp), fontSize = 12.sp)
                            Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                Box(Modifier.fillMaxWidth(count.toFloat()/maximum).height(12.dp).background(MaterialTheme.colorScheme.error))
                            }
                            Text(count.toString(), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        item {
            AppCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardTitle("Chiamate per linea")
                    if (state.lines.isEmpty()) Text("Nessuna chiamata analizzata", style = MaterialTheme.typography.bodySmall)
                    state.lines.forEach { (key, total, blocked) ->
                        InfoRow(if (key.isBlank()) "Linea non rilevata" else com.spamfilter.app.data.Prefs(ctx).lineLabel(key), "$blocked / $total filtrate")
                    }
                }
            }
        }

        item {
            AppCard {
                InfoRow(stringResource(R.string.stats_sms), formatCount(state.smsSuspicious))
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }
}
