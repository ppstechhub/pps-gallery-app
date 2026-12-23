package com.auragallery.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.auragallery.app.data.model.AppThemeMode
import com.auragallery.app.data.model.SortOrder
import com.auragallery.app.ui.state.GalleryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: GalleryViewModel, onBack: () -> Unit) {
    val theme by vm.themeMode.collectAsState()
    val cols by vm.gridColumns.collectAsState()
    val sort by vm.sortOrder.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = theme == mode,
                        onClick = { vm.setThemeMode(mode) },
                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            Text("Grid Columns: $cols", style = MaterialTheme.typography.titleMedium)
            Slider(value = cols.toFloat(), onValueChange = { vm.setGridColumns(it.toInt()) }, valueRange = 2f..5f, steps = 2)

            Text("Sort Order", style = MaterialTheme.typography.titleMedium)
            SortOrder.entries.forEach { order ->
                Row(Modifier.fillMaxWidth()) {
                    RadioButton(selected = sort == order, onClick = { vm.setSortOrder(order) })
                    Text(order.name.replace('_', ' '), modifier = Modifier.padding(top = 12.dp))
                }
            }

            HorizontalDivider()
            Text("Pps Gallery v1.0.0 — 100% offline. No internet permission.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
