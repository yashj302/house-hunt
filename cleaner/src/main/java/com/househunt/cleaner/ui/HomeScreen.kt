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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.househunt.cleaner.logic.formatAgo
import com.househunt.cleaner.logic.formatBytes
import com.househunt.cleaner.model.AdviceLevel
import com.househunt.cleaner.model.CleanerState
import com.househunt.cleaner.model.Dest
import com.househunt.cleaner.model.LibraryTab
import com.househunt.cleaner.ui.theme.Coral
import com.househunt.cleaner.ui.theme.Mint
import com.househunt.cleaner.ui.theme.Muted
import com.househunt.cleaner.ui.theme.Paper
import com.househunt.cleaner.ui.theme.Sand
import com.househunt.cleaner.ui.theme.Sky

@Composable
fun HomeScreen(state: CleanerState, vm: CleanerViewModel, onRequestMedia: () -> Unit) {
    val dash = remember(state.duplicateGroups, state.similarGroups, state.cleanItems, state.apps) {
        dashboard(state)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Clearwell", style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Storage, memory, and copies — with a suggestion for what to keep.",
                    color = Muted,
                )
            }
        }
        item {
            val memory = state.memory
            val usedFraction = if (memory == null || memory.totalBytes <= 0L) {
                0f
            } else {
                1f - memory.availableBytes.toFloat() / memory.totalBytes.toFloat()
            }
            val storageFraction = if (state.bytesSeen <= 0L) 0f else {
                val reclaim = dash.duplicateWaste + dash.similarWaste + dash.safeBytes
                (reclaim.toFloat() / state.bytesSeen.toFloat()).coerceIn(0f, 1f)
            }
            HeroCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Meter(
                        fraction = usedFraction,
                        center = memory?.let { formatBytes(it.availableBytes) } ?: "—",
                        caption = "free RAM",
                        color = Sky,
                    )
                    Meter(
                        fraction = if (state.hasScanned) storageFraction else 0f,
                        center = if (state.hasScanned) formatBytes(dash.reclaim) else "—",
                        caption = "can review",
                        color = Mint,
                    )
                }
                Text(
                    if (state.hasScanned) {
                        "${state.filesSeen} files seen · ${formatBytes(state.bytesSeen)} indexed"
                    } else {
                        "Scan walks shared storage, hashes files that share a size, and compares photos visually."
                    },
                    color = Muted,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        state.problem?.let { problem -> item { Banner(problem, danger = true) } }
        state.statusMessage?.let { note -> item { Banner(note, danger = false) } }
        if (state.scanning) {
            item {
                PanelCard {
                    val progress = state.progress
                    ProgressBlock(
                        title = progress?.title ?: "Scanning",
                        detail = progress?.detail ?: "Starting",
                        fraction = progress?.fraction,
                        eta = progress?.eta,
                    )
                    ActionButton(
                        text = "Cancel scan",
                        container = Coral,
                        content = Paper,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        onClick = vm::cancelScan,
                    )
                }
            }
        }
        item { PermissionBlock(state, vm, onRequestMedia) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Include files under 8 KB", style = MaterialTheme.typography.bodyLarge)
                    Text("Slower. Off by default so tiny cache files do not bury real copies.", color = Muted)
                }
                Switch(
                    checked = state.includeTiny,
                    onCheckedChange = vm::setIncludeTiny,
                    colors = SwitchDefaults.colors(checkedTrackColor = Mint, checkedThumbColor = Paper),
                )
            }
        }
        item {
            ActionButton(
                text = if (state.scanning) "Scan running" else if (state.hasScanned) "Scan again" else "Scan phone",
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.scanning,
                onClick = vm::startScan,
            )
        }
        item { SectionTitle("After the scan") }
        item {
            StatCard(
                title = "Exact duplicates",
                value = if (state.hasScanned) "${dash.duplicateGroups} sets · ${formatBytes(dash.duplicateWaste)}" else "Waiting for a scan",
                body = "Same bytes, any format: photos, PDF, Word, video, zip. Each set marks a file to keep.",
                onClick = { vm.openLibrary(LibraryTab.Duplicates) },
            )
        }
        item {
            StatCard(
                title = "Similar photos",
                value = if (state.hasScanned) "${dash.similarGroups} sets · ${formatBytes(dash.similarWaste)}" else "Waiting for a scan",
                body = "Near-duplicate pictures, including resizes. The sharpest shot is the suggested keep.",
                onClick = { vm.openLibrary(LibraryTab.Similar) },
            )
        }
        item {
            StatCard(
                title = "Cleanup suggestions",
                value = if (state.hasScanned) "${formatBytes(dash.safeBytes)} safe · ${formatBytes(dash.reviewBytes)} to review" else "Waiting for a scan",
                body = "Installers, temp files, old downloads, old screenshots, and large files outside the camera roll.",
                onClick = { vm.open(Dest.Clean) },
            )
        }
        item {
            StatCard(
                title = "Apps",
                value = "${dash.unusedApps} not opened in 6 months",
                body = if (dash.unusedBytes > 0) {
                    "About ${formatBytes(dash.unusedBytes)} in apps that have not been opened. Uninstalling is what removes their data."
                } else {
                    "Open the app list for size, last used, and how often each one ran."
                },
                onClick = { vm.open(Dest.Apps) },
            )
        }
        if (state.lastScanAt > 0L) {
            item { Text("Last scan ${formatAgo(state.lastScanAt)}", color = Muted) }
        }
    }
}

@Composable
private fun PermissionBlock(state: CleanerState, vm: CleanerViewModel, onRequestMedia: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Access")
        PermissionRow(
            title = "All files",
            ready = state.allFilesGranted,
            body = "Needed to hash every format and to move duplicates, photos, and downloads to Trash.",
            action = "Allow",
            onClick = vm::openAllFiles,
        )
        PermissionRow(
            title = "Usage access",
            ready = state.usageGranted,
            body = "Needed for last opened, frequency, and how much data each app is keeping.",
            action = "Allow",
            onClick = vm::openUsage,
        )
        if (!state.allFilesGranted) {
            PermissionRow(
                title = "Photos, video, audio",
                ready = state.mediaGranted,
                body = "Fallback if All files is denied. A media-only scan misses PDFs and other documents.",
                action = "Allow",
                onClick = onRequestMedia,
            )
        }
    }
}

@Composable
private fun PermissionRow(title: String, ready: Boolean, body: String, action: String, onClick: () -> Unit) {
    PanelCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Pill(if (ready) "Ready" else "Needed", color = if (ready) Mint else Sand, ink = if (ready) com.househunt.cleaner.ui.theme.MintDeep else com.househunt.cleaner.ui.theme.Panel)
        }
        Text(body, color = Muted)
        if (!ready) {
            QuietButton(action, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), onClick = onClick)
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, body: String, onClick: () -> Unit) {
    PanelCard(onClick = onClick) {
        Text(title, color = Muted, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(body, color = Muted)
    }
}

private data class Dash(
    val duplicateGroups: Int,
    val duplicateWaste: Long,
    val similarGroups: Int,
    val similarWaste: Long,
    val safeBytes: Long,
    val reviewBytes: Long,
    val unusedApps: Int,
    val unusedBytes: Long,
    val reclaim: Long,
)

private fun dashboard(state: CleanerState): Dash {
    val duplicateWaste = state.duplicateGroups.sumOf { it.wasteBytes }
    val similarWaste = state.similarGroups.sumOf { it.wasteBytes }
    val safe = state.cleanItems.filter { it.level == AdviceLevel.SAFE }.sumOf { it.size }
    val review = state.cleanItems.filter { it.level == AdviceLevel.REVIEW }.sumOf { it.size }
    val unused = state.apps.filter { it.hasLauncher && it.lastUsed <= 0L && it.foregroundMs <= 0L && state.usageGranted }
    return Dash(
        duplicateGroups = state.duplicateGroups.size,
        duplicateWaste = duplicateWaste,
        similarGroups = state.similarGroups.size,
        similarWaste = similarWaste,
        safeBytes = safe,
        reviewBytes = review,
        unusedApps = unused.size,
        unusedBytes = unused.sumOf { it.totalBytes },
        reclaim = duplicateWaste + similarWaste + safe,
    )
}
