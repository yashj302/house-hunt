package com.househunt.cleaner.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.househunt.cleaner.logic.formatAgo
import com.househunt.cleaner.logic.formatBytes
import com.househunt.cleaner.logic.formatDuration
import com.househunt.cleaner.logic.frequencyLabel
import com.househunt.cleaner.model.AppFilter
import com.househunt.cleaner.model.AppInsight
import com.househunt.cleaner.model.AppSort
import com.househunt.cleaner.model.CleanerState
import com.househunt.cleaner.ui.theme.Line
import com.househunt.cleaner.ui.theme.Mint
import com.househunt.cleaner.ui.theme.Muted
import com.househunt.cleaner.ui.theme.Panel
import com.househunt.cleaner.ui.theme.Paper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppsScreen(state: CleanerState, vm: CleanerViewModel) {
    val apps = remember(state.apps, state.appQuery, state.appSort, state.appFilter, state.usageGranted) {
        filterApps(state)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Apps", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Last 6 months of use. Data size needs usage access. Clearing another app’s data is an uninstall, or Clear cache inside system settings.",
                    color = Muted,
                )
            }
        }
        if (!state.usageGranted) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Banner("Usage access is off, so last opened, frequency, and data size are hidden.", danger = false)
                    QuietButton("Grant usage access", modifier = Modifier.fillMaxWidth(), onClick = vm::openUsage)
                }
            }
        }
        item {
            OutlinedTextField(
                value = state.appQuery,
                onValueChange = vm::setAppQuery,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search apps") },
                colors = fieldColors(),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { ChoiceChip("All", state.appFilter == AppFilter.ALL) { vm.setAppFilter(AppFilter.ALL) } }
                item { ChoiceChip("Not used", state.appFilter == AppFilter.UNUSED) { vm.setAppFilter(AppFilter.UNUSED) } }
                item { ChoiceChip("Rare", state.appFilter == AppFilter.RARE) { vm.setAppFilter(AppFilter.RARE) } }
                item { ChoiceChip("Big cache", state.appFilter == AppFilter.CACHE) { vm.setAppFilter(AppFilter.CACHE) } }
                item { ChoiceChip("System", state.appFilter == AppFilter.SYSTEM) { vm.setAppFilter(AppFilter.SYSTEM) } }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { ChoiceChip("Largest", state.appSort == AppSort.SIZE) { vm.setAppSort(AppSort.SIZE) } }
                item { ChoiceChip("Last used", state.appSort == AppSort.LAST_USED) { vm.setAppSort(AppSort.LAST_USED) } }
                item { ChoiceChip("Least used", state.appSort == AppSort.LEAST_USED) { vm.setAppSort(AppSort.LEAST_USED) } }
                item { ChoiceChip("Name", state.appSort == AppSort.NAME) { vm.setAppSort(AppSort.NAME) } }
            }
        }
        if (state.appsLoading) {
            item { Text("Reading app sizes…", color = Mint) }
        }
        item { Text("${apps.size} shown", color = Muted) }
        items(apps, key = { it.packageName }) { app ->
            AppRow(app, state.usageGranted) { vm.selectPackage(app.packageName) }
        }
    }
    val selected = state.apps.firstOrNull { it.packageName == state.selectedPackage }
    if (selected != null) {
        AppDialog(selected, state.usageGranted, vm)
    }
}

@Composable
private fun AppRow(app: AppInsight, usageGranted: Boolean, onClick: () -> Unit) {
    PanelCard(onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app.packageName)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${frequencyLabel(app, usageGranted)} · ${if (usageGranted) formatAgo(app.lastUsed) else "grant usage access"}",
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(formatBytes(app.totalBytes), color = Mint)
        }
    }
}

@Composable
private fun AppDialog(app: AppInsight, usageGranted: Boolean, vm: CleanerViewModel) {
    AlertDialog(
        onDismissRequest = { vm.selectPackage(null) },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper,
        title = { Text(app.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.packageName, color = Muted)
                Text("App ${formatBytes(app.apkBytes)}")
                Text(if (app.dataKnown) "Data ${formatBytes(app.dataBytes)}" else "Data hidden until usage access is on")
                Text(if (app.dataKnown) "Cache ${formatBytes(app.cacheBytes)} (inside data)" else "Cache hidden")
                if (usageGranted) {
                    Text("Last opened ${formatAgo(app.lastUsed)}")
                    Text("Foreground time ${formatDuration(app.foregroundMs)}")
                    if (app.launches > 0) Text("Launches ${app.launches}")
                }
                Text(app.advice, color = Paper)
            }
        },
        confirmButton = {
            if (!app.isSystem || app.hasLauncher) {
                val context = LocalContext.current
                TextButton(onClick = {
                    vm.uninstall(app.packageName, context)
                    vm.selectPackage(null)
                }) { Text("Uninstall", color = Mint) }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.openAppSettings(app.packageName) }) { Text("Settings", color = Paper) }
                if (app.hasLauncher) {
                    TextButton(onClick = { vm.launchApp(app.packageName) }) { Text("Open", color = Paper) }
                }
                TextButton(onClick = { vm.selectPackage(null) }) { Text("Close", color = Muted) }
            }
        },
    )
}

@Composable
private fun AppIcon(packageName: String) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(packageName) {
        bitmap = withContext(Dispatchers.IO) {
            val drawable: Drawable = runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
                ?: return@withContext null
            runCatching { drawable.toBitmap(96, 96) }.getOrNull()
        }
    }
    val image = bitmap
    if (image == null) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Line))
    } else {
        Image(
            bitmap = image.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)),
        )
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Mint,
    unfocusedBorderColor = Line,
    focusedTextColor = Paper,
    unfocusedTextColor = Paper,
    cursorColor = Mint,
    focusedPlaceholderColor = Muted,
    unfocusedPlaceholderColor = Muted,
)

private fun filterApps(state: CleanerState): List<AppInsight> {
    val query = state.appQuery.trim().lowercase()
    val filtered = state.apps.filter { app ->
        val matchesQuery = query.isBlank() ||
            app.label.lowercase().contains(query) ||
            app.packageName.lowercase().contains(query)
        val matchesFilter = when (state.appFilter) {
            AppFilter.ALL -> !app.isSystem || app.hasLauncher
            AppFilter.UNUSED -> state.usageGranted && app.hasLauncher && app.lastUsed <= 0L && app.foregroundMs <= 0L
            AppFilter.RARE -> state.usageGranted && app.hasLauncher && app.foregroundMs in 1 until 60 * 60_000L
            AppFilter.CACHE -> app.dataKnown && app.cacheBytes >= 40L * 1024L * 1024L
            AppFilter.SYSTEM -> app.isSystem
        }
        matchesQuery && matchesFilter
    }
    return when (state.appSort) {
        AppSort.SIZE -> filtered.sortedByDescending { it.totalBytes }
        AppSort.LAST_USED -> filtered.sortedBy { if (it.lastUsed <= 0L) Long.MAX_VALUE else it.lastUsed }
        AppSort.LEAST_USED -> filtered.sortedBy { it.foregroundMs }
        AppSort.NAME -> filtered.sortedBy { it.label.lowercase() }
    }
}
