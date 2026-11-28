package com.househunt.cleaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.househunt.cleaner.logic.fileNameOf
import com.househunt.cleaner.logic.formatBytes
import com.househunt.cleaner.logic.formatDate
import com.househunt.cleaner.logic.parentOf
import com.househunt.cleaner.model.AdviceLevel
import com.househunt.cleaner.model.CleanItem
import com.househunt.cleaner.model.CleanTag
import com.househunt.cleaner.model.CleanerState
import com.househunt.cleaner.ui.theme.Mint
import com.househunt.cleaner.ui.theme.Muted
import com.househunt.cleaner.ui.theme.Sand

@Composable
fun CleanScreen(state: CleanerState, vm: CleanerViewModel) {
    val items = remember(state.cleanItems, state.cleanTag) {
        state.cleanItems.filter { state.cleanTag == null || it.tag == state.cleanTag }
    }
    val selected = items.filter { it.path in state.cleanSelection }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Clean", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Safe items are checked. Review items are not. Camera originals are left out of this list. Android/data stays hidden because the system does not let other apps delete it.",
                        color = Muted,
                    )
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { ChoiceChip("All", state.cleanTag == null) { vm.setCleanTag(null) } }
                    item { ChoiceChip("Installers", state.cleanTag == CleanTag.APK) { vm.setCleanTag(CleanTag.APK) } }
                    item { ChoiceChip("Temp", state.cleanTag == CleanTag.TEMP) { vm.setCleanTag(CleanTag.TEMP) } }
                    item { ChoiceChip("Downloads", state.cleanTag == CleanTag.DOWNLOAD) { vm.setCleanTag(CleanTag.DOWNLOAD) } }
                    item { ChoiceChip("Screenshots", state.cleanTag == CleanTag.SCREENSHOT) { vm.setCleanTag(CleanTag.SCREENSHOT) } }
                    item { ChoiceChip("Large", state.cleanTag == CleanTag.LARGE) { vm.setCleanTag(CleanTag.LARGE) } }
                    item { ChoiceChip("Logs", state.cleanTag == CleanTag.LOG) { vm.setCleanTag(CleanTag.LOG) } }
                }
            }
            if (state.scanning) {
                item {
                    ProgressBlock(
                        title = state.progress?.title ?: "Scanning",
                        detail = "Listed files can be removed while the scan continues",
                        fraction = state.progress?.fraction,
                        eta = state.progress?.eta,
                    )
                }
            }
            if (!state.hasScanned && !state.scanning) {
                item { Text("Run a scan from Home to fill this list.", color = Muted, modifier = Modifier.padding(top = 12.dp)) }
            } else if (items.isEmpty()) {
                item { Text("Nothing in this category.", color = Muted, modifier = Modifier.padding(top = 12.dp)) }
            }
            items(items, key = { it.path }) { item ->
                CleanRow(item, item.path in state.cleanSelection, vm)
            }
        }
        if (selected.isNotEmpty()) {
            SelectionBar(
                label = "Trash ${selected.size} · ${formatBytes(selected.sumOf { it.size })}",
                onClear = { vm.clearSelection(SelectionBucket.Clean) },
                onGo = { vm.askTrash(selected.map { it.path }) },
            )
        }
    }
}

@Composable
private fun CleanRow(item: CleanItem, checked: Boolean, vm: CleanerViewModel) {
    SelectRow(
        title = fileNameOf(item.path),
        subtitle = parentOf(item.path),
        meta = formatBytes(item.size),
        checked = checked,
        badge = item.reason + " · " + formatDate(item.modified),
        badgeColor = if (item.level == AdviceLevel.SAFE) Mint else Sand,
        onChecked = { vm.toggle(item.path, SelectionBucket.Clean) },
        onOpen = { vm.openPath(item.path) },
    )
}

@Composable
fun SelectionBar(label: String, onClear: () -> Unit, onGo: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        QuietButton("Clear", modifier = Modifier.weight(1f), onClick = onClear)
        ActionButton(label, modifier = Modifier.weight(1.6f), onClick = onGo)
    }
}
