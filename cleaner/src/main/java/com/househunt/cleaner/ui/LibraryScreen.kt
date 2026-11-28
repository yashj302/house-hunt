package com.househunt.cleaner.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.househunt.cleaner.logic.duplicateAdvice
import com.househunt.cleaner.logic.fileNameOf
import com.househunt.cleaner.logic.formatBytes
import com.househunt.cleaner.logic.formatDate
import com.househunt.cleaner.logic.hamming
import com.househunt.cleaner.logic.kindLabel
import com.househunt.cleaner.logic.parentOf
import com.househunt.cleaner.logic.similarAdvice
import com.househunt.cleaner.model.CleanerState
import com.househunt.cleaner.model.DuplicateGroup
import com.househunt.cleaner.model.FileKind
import com.househunt.cleaner.model.LibraryTab
import com.househunt.cleaner.model.PhotoSig
import com.househunt.cleaner.model.SimilarGroup
import com.househunt.cleaner.ui.theme.Line
import com.househunt.cleaner.ui.theme.Mint
import com.househunt.cleaner.ui.theme.Muted
import com.househunt.cleaner.ui.theme.Sand
import java.io.File
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(state: CleanerState, vm: CleanerViewModel) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Library", style = MaterialTheme.typography.headlineMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { ChoiceChip("Duplicates", state.libraryTab == LibraryTab.Duplicates) { vm.setLibraryTab(LibraryTab.Duplicates) } }
                item { ChoiceChip("Similar photos", state.libraryTab == LibraryTab.Similar) { vm.setLibraryTab(LibraryTab.Similar) } }
                item { ChoiceChip("Trash", state.libraryTab == LibraryTab.Trash) { vm.setLibraryTab(LibraryTab.Trash) } }
            }
        }
        when (state.libraryTab) {
            LibraryTab.Duplicates -> DuplicateTab(state, vm, Modifier.weight(1f))
            LibraryTab.Similar -> SimilarTab(state, vm, Modifier.weight(1f))
            LibraryTab.Trash -> TrashTab(state, vm, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DuplicateTab(state: CleanerState, vm: CleanerViewModel, modifier: Modifier) {
    val groups = remember(state.duplicateGroups, state.kindFilter) {
        state.duplicateGroups.filter { group ->
            state.kindFilter == null || group.files.any { it.kind == state.kindFilter }
        }
    }
    val selected = groups.flatMap { it.files }.filter { it.path in state.dupeSelection }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    Column(modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "SHA-256 of the whole file. Only files that share a size are hashed. The marked file is the one to keep.",
                    color = Muted,
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { ChoiceChip("All", state.kindFilter == null) { vm.setKindFilter(null) } }
                    items(FileKind.entries.toList()) { kind ->
                        ChoiceChip(kindLabel(kind), state.kindFilter == kind) { vm.setKindFilter(kind) }
                    }
                }
            }
            item {
                QuietButton("Select suggested extras", modifier = Modifier.fillMaxWidth(), onClick = vm::selectRecommendedDuplicates)
            }
            if (state.scanning) {
                item {
                    Text(
                        "${state.progress?.eta ?: "Estimating time…"} Duplicate sets show up here as soon as they are confirmed.",
                        color = Mint,
                    )
                }
            }
            if (!state.hasScanned && !state.scanning) {
                item { Text("Run a scan from Home.", color = Muted) }
            } else if (groups.isEmpty()) {
                item { Text(if (state.scanning) "No exact duplicates yet. Keep this screen open." else "No exact duplicates in this filter.", color = Muted) }
            }
            items(groups, key = { it.hash + it.keepPath }) { group ->
                DuplicateCard(
                    group = group,
                    expanded = group.hash in expanded || group.files.size <= 4,
                    selection = state.dupeSelection,
                    onToggleExpand = {
                        expanded = if (group.hash in expanded) expanded - group.hash else expanded + group.hash
                    },
                    vm = vm,
                )
            }
        }
        if (selected.isNotEmpty()) {
            SelectionBar(
                label = "Trash ${selected.size} · ${formatBytes(selected.sumOf { it.size })}",
                onClear = { vm.clearSelection(SelectionBucket.Duplicates) },
                onGo = { vm.askTrash(selected.map { it.path }) },
            )
        }
    }
}

@Composable
private fun DuplicateCard(
    group: DuplicateGroup,
    expanded: Boolean,
    selection: Set<String>,
    onToggleExpand: () -> Unit,
    vm: CleanerViewModel,
) {
    val visible = if (expanded) group.files else group.files.take(4)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelCard {
            Text(
                "${group.files.size} copies · ${formatBytes(group.files.first().size)} each · ${group.hash.take(12)}",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                if (group.hardLinked) {
                    "These names point at the same data. Removing one does not free space until every link is gone."
                } else {
                    "Removing the extras frees ${formatBytes(group.wasteBytes)}."
                },
                color = if (group.hardLinked) Sand else Muted,
            )
            if (group.files.size > 4) {
                QuietButton(if (expanded) "Show fewer" else "Show all ${group.files.size}", onClick = onToggleExpand)
            }
        }
        visible.forEach { file ->
            val keep = file.path == group.keepPath
            SelectRow(
                title = fileNameOf(file.path),
                subtitle = parentOf(file.path),
                meta = formatBytes(file.size),
                checked = file.path in selection,
                badge = duplicateAdvice(file.path, group.keepPath),
                badgeColor = if (keep) Mint else Muted,
                onChecked = { vm.toggle(file.path, SelectionBucket.Duplicates) },
                onOpen = { vm.openPath(file.path) },
            )
        }
    }
}

@Composable
private fun SimilarTab(state: CleanerState, vm: CleanerViewModel, modifier: Modifier) {
    var slider by remember { mutableFloatStateOf(state.similarThreshold.toFloat()) }
    LaunchedEffect(state.similarThreshold) { slider = state.similarThreshold.toFloat() }
    val selected = state.similarGroups.flatMap { it.members }.filter { it.path in state.photoSelection }
    Column(modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text(
                        "Visual distance, not file bytes. 0 keeps only identical-looking shots. Higher values group looser lookalikes and can chain a run of photos into one set.",
                        color = Muted,
                    )
                    Text("Sensitivity ${slider.roundToInt()}", color = Mint, modifier = Modifier.padding(top = 8.dp))
                    Slider(
                        value = slider,
                        onValueChange = { slider = it },
                        onValueChangeFinished = { vm.setThreshold(slider.roundToInt()) },
                        valueRange = 0f..12f,
                        steps = 11,
                        colors = SliderDefaults.colors(
                            thumbColor = Mint,
                            activeTrackColor = Mint,
                            inactiveTrackColor = Line,
                        ),
                    )
                }
            }
            item {
                QuietButton("Select suggested extras", modifier = Modifier.fillMaxWidth(), onClick = vm::selectRecommendedPhotos)
            }
            if (state.scanning) {
                item { Text("${state.progress?.eta ?: "Estimating time…"} Similar photos appear as they are compared.", color = Mint) }
            }
            if (!state.hasScanned && !state.scanning) {
                item { Text("Run a scan from Home.", color = Muted) }
            } else if (state.similarGroups.isEmpty()) {
                item { Text(if (state.scanning) "No similar photos yet." else "No similar photos at this sensitivity.", color = Muted) }
            }
            items(state.similarGroups, key = { groupKey(it) }) { group ->
                SimilarCard(group, state.photoSelection, vm)
            }
        }
        if (selected.isNotEmpty()) {
            SelectionBar(
                label = "Trash ${selected.size} · ${formatBytes(selected.sumOf { it.size })}",
                onClear = { vm.clearSelection(SelectionBucket.Photos) },
                onGo = { vm.askTrash(selected.map { it.path }) },
            )
        }
    }
}

@Composable
private fun SimilarCard(group: SimilarGroup, selection: Set<String>, vm: CleanerViewModel) {
    val keep = group.members.first { it.path == group.keepPath }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelCard {
            Text("${group.members.size} similar · keep the ${keep.width}×${keep.height}", style = MaterialTheme.typography.titleMedium)
            Text("Removing the others frees ${formatBytes(group.wasteBytes)}.", color = Muted)
        }
        group.members.forEach { photo ->
            PhotoRow(photo, keep, photo.path in selection, vm)
        }
    }
}

@Composable
private fun PhotoRow(photo: PhotoSig, keep: PhotoSig, checked: Boolean, vm: CleanerViewModel) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AsyncImage(
            model = ImageRequest.Builder(context).data(File(photo.path)).size(180).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
        )
        Column(Modifier.weight(1f)) {
            SelectRow(
                title = fileNameOf(photo.path),
                subtitle = "${photo.width}×${photo.height} · d ${hamming(photo.hash, keep.hash)} · ${formatDate(photo.modified)}",
                meta = formatBytes(photo.size),
                checked = checked,
                badge = similarAdvice(photo, keep),
                badgeColor = if (photo.path == keep.path) Mint else Muted,
                onChecked = { vm.toggle(photo.path, SelectionBucket.Photos) },
                onOpen = { vm.openPath(photo.path) },
            )
        }
    }
}

@Composable
private fun TrashTab(state: CleanerState, vm: CleanerViewModel, modifier: Modifier) {
    val selected = state.trash.filter { it.id in state.trashSelection }
    Column(modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Files stay here until you restore them or delete them forever.", color = Muted)
                    if (state.trash.isNotEmpty()) {
                        QuietButton("Empty Trash", modifier = Modifier.fillMaxWidth(), onClick = vm::askEmptyTrash)
                    }
                }
            }
            if (state.trash.isEmpty()) {
                item { Text("Trash is empty.", color = Muted) }
            }
            items(state.trash, key = { it.id }) { entry ->
                SelectRow(
                    title = entry.name,
                    subtitle = if (entry.originalPath.isBlank()) "Original location unknown" else parentOf(entry.originalPath),
                    meta = formatBytes(entry.size),
                    checked = entry.id in state.trashSelection,
                    badge = formatDate(entry.trashedAt),
                    onChecked = { vm.toggleTrash(entry.id) },
                    onOpen = { if (entry.trashPath.isNotBlank()) vm.openPath(entry.trashPath) },
                )
            }
        }
        if (selected.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuietButton("Restore", modifier = Modifier.weight(1f)) { vm.restore(selected.map { it.id }.toSet()) }
                ActionButton("Delete", modifier = Modifier.weight(1f)) { vm.askPurge(selected.map { it.id }) }
            }
        }
    }
}

private fun groupKey(group: SimilarGroup): String {
    return group.keepPath + ":" + group.members.size + ":" + group.members.minOf { it.path }
}
