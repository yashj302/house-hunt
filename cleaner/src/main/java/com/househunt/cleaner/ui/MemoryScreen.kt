package com.househunt.cleaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.househunt.cleaner.logic.formatBytes
import com.househunt.cleaner.logic.importanceLabel
import com.househunt.cleaner.model.CleanerState
import com.househunt.cleaner.ui.theme.Coral
import com.househunt.cleaner.ui.theme.Line
import com.househunt.cleaner.ui.theme.Mint
import com.househunt.cleaner.ui.theme.Muted
import com.househunt.cleaner.ui.theme.Paper
import com.househunt.cleaner.ui.theme.Sand
import com.househunt.cleaner.ui.theme.Sky

@Composable
fun MemoryScreen(state: CleanerState, vm: CleanerViewModel) {
    val memory = state.memory
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Memory", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Android keeps recent apps in RAM on purpose. A healthy phone often looks full. Boost only asks the system to drop cached background processes, then clears Clearwell’s own cache.",
                    color = Muted,
                )
            }
        }
        item {
            val total = memory?.totalBytes ?: 0L
            val available = memory?.availableBytes ?: 0L
            val used = (total - available).coerceAtLeast(0L)
            val fraction = if (total <= 0L) 0f else used.toFloat() / total.toFloat()
            HeroCard {
                Text(if (memory == null) "Reading…" else formatBytes(available), style = MaterialTheme.typography.headlineLarge)
                Text("available of ${formatBytes(total)}", color = Muted)
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    color = if (memory?.lowMemory == true) Coral else Sky,
                    trackColor = Line,
                )
                Text(
                    "Used ${formatBytes(used)} · low-memory line ${formatBytes(memory?.thresholdBytes ?: 0L)}",
                    color = Muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (memory?.lowMemory == true) {
                    Text("The system says memory is low.", color = Sand, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item {
            ActionButton(
                text = if (state.boosting) "Working…" else "Boost RAM",
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.boosting,
                onClick = vm::boost,
            )
        }
        state.boost?.let { boost ->
            item {
                val delta = boost.afterAvailable - boost.beforeAvailable
                PanelCard {
                    Text("Last boost", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${formatBytes(boost.beforeAvailable)} available → ${formatBytes(boost.afterAvailable)} (${if (delta >= 0) "+" else ""}${formatBytes(kotlin.math.abs(delta))}).",
                        color = Paper,
                    )
                    Text(
                        "Asked Android to release ${boost.targets} cached processes and cleared ${formatBytes(boost.clearedCacheBytes)} of Clearwell cache. Other apps’ caches stay until you clear them in system settings.",
                        color = Muted,
                    )
                }
            }
        }
        item { SectionTitle("Visible processes", "${memory?.processes?.size ?: 0}") }
        if (memory?.processes.isNullOrEmpty()) {
            item {
                Text(
                    "This Android version only reports processes it still exposes to apps. That list is often just Clearwell itself.",
                    color = Muted,
                )
            }
        }
        itemsIndexed(memory?.processes.orEmpty(), key = { index, process ->
            "$index-${process.packageName}-${process.importance}-${process.pssBytes}"
        }) { _, process ->
            PanelCard {
                RowTitle(process.label, formatBytes(process.pssBytes))
                Text("${process.packageName} · ${importanceLabel(process.importance)}", color = Muted)
            }
        }
    }
}

@Composable
private fun RowTitle(title: String, value: String) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(value, color = Mint)
    }
}
