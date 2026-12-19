package com.spamfilter.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.spamfilter.app.R

@Composable
fun ListsScreen(refresh: Int, onChanged: () -> Unit) {
    var list by rememberSaveable { mutableStateOf("black") }
    Column(Modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = list == "black",
                onClick = { list = "black" },
                label = { Text(stringResource(R.string.lists_black)) }
            )
            FilterChip(
                selected = list == "white",
                onClick = { list = "white" },
                label = { Text(stringResource(R.string.lists_white)) }
            )
        }
        ListScreen(list = list, refresh = refresh, onChanged = onChanged)
    }
}
