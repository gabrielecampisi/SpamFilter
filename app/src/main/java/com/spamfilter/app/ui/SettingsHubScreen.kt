package com.spamfilter.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamfilter.app.R

@Composable
fun SettingsHubScreen(onOpen: (Int) -> Unit) {
    val sections = listOf(
        Triple(0, stringResource(R.string.settings_protection), stringResource(R.string.settings_protection_desc)),
        Triple(1, stringResource(R.string.settings_online), stringResource(R.string.settings_online_desc)),
        Triple(2, stringResource(R.string.settings_database), stringResource(R.string.settings_database_desc)),
        Triple(5, "Dual SIM e greylist", "Regole per linea e numeri sospetti"),
        Triple(4, "Backup e ripristino", "Archivio cifrato di dati e impostazioni"),
        Triple(3, stringResource(R.string.settings_data), stringResource(R.string.settings_data_desc))
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                stringResource(R.string.settings_hub_title),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }
        items(sections.size) { index ->
            val (id, title, description) = sections[index]
            val icon = when (id) { 0 -> Icons.Filled.Lock; 1 -> Icons.Filled.Settings; 2 -> Icons.Filled.Refresh; 4 -> Icons.Filled.Lock; 5 -> Icons.Filled.Call; else -> Icons.Filled.Info }
            AppCard(modifier = Modifier.clickable { onOpen(id) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
