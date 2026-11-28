package com.househunt.cleaner.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.househunt.cleaner.data.AppAnalyzer
import com.househunt.cleaner.data.FileOps
import com.househunt.cleaner.data.MemoryAnalyzer
import com.househunt.cleaner.data.PermissionCenter
import com.househunt.cleaner.data.StorageScanner
import com.househunt.cleaner.logic.chooseKeepPath
import com.househunt.cleaner.logic.clusterPhotos
import com.househunt.cleaner.logic.formatBytes
import com.househunt.cleaner.logic.formatRemaining
import com.househunt.cleaner.model.AdviceLevel
import com.househunt.cleaner.model.AppFilter
import com.househunt.cleaner.model.AppSort
import com.househunt.cleaner.model.CleanItem
import com.househunt.cleaner.model.CleanTag
import com.househunt.cleaner.model.CleanerState
import com.househunt.cleaner.model.ConfirmKind
import com.househunt.cleaner.model.ConfirmRequest
import com.househunt.cleaner.model.Dest
import com.househunt.cleaner.model.DuplicateGroup
import com.househunt.cleaner.model.FileKind
import com.househunt.cleaner.model.LibraryTab
import com.househunt.cleaner.model.LiveScan
import com.househunt.cleaner.model.PhotoSig
import com.househunt.cleaner.model.ScanProgress
import com.househunt.cleaner.model.SimilarGroup
import com.househunt.cleaner.logic.TrashStore
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CleanerViewModel(app: Application) : AndroidViewModel(app) {
    private val context: Context get() = getApplication()
    private val _state = MutableStateFlow(CleanerState())
    val state = _state.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private var scanJob: Job? = null
    private var appsJob: Job? = null
    private var photoJob: Job? = null
    private var scanGeneration = 0
    private var scanStartedAt = 0L
    private val removedDuringScan = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    init {
        refreshPermissions()
        refreshMemory()
        reloadTrash()
        loadApps()
    }

    fun open(dest: Dest) {
        _state.update { it.copy(dest = dest) }
        if (dest == Dest.Memory) refreshMemory()
        if (dest == Dest.Apps && !_state.value.appsLoaded && !_state.value.appsLoading) loadApps()
        if (dest == Dest.Library && _state.value.libraryTab == LibraryTab.Trash) reloadTrash()
    }

    fun openLibrary(tab: LibraryTab) {
        _state.update { it.copy(dest = Dest.Library, libraryTab = tab) }
    }

    fun setLibraryTab(tab: LibraryTab) {
        _state.update { it.copy(libraryTab = tab) }
        if (tab == LibraryTab.Trash) reloadTrash()
    }

    fun setIncludeTiny(enabled: Boolean) {
        _state.update { it.copy(includeTiny = enabled) }
    }

    fun setKindFilter(kind: FileKind?) {
        _state.update { it.copy(kindFilter = kind) }
    }

    fun setCleanTag(tag: CleanTag?) {
        _state.update { it.copy(cleanTag = tag) }
    }

    fun setAppQuery(query: String) {
        _state.update { it.copy(appQuery = query) }
    }

    fun setAppSort(sort: AppSort) {
        _state.update { it.copy(appSort = sort) }
    }

    fun setAppFilter(filter: AppFilter) {
        _state.update { it.copy(appFilter = filter) }
    }

    fun selectPackage(packageName: String?) {
        _state.update { it.copy(selectedPackage = packageName) }
    }

    fun refreshPermissions() {
        val files = PermissionCenter.hasAllFiles(context)
        val usage = PermissionCenter.hasUsage(context)
        val media = PermissionCenter.hasMedia(context)
        val hadUsage = _state.value.usageGranted
        _state.update { it.copy(allFilesGranted = files, usageGranted = usage, mediaGranted = media) }
        if (usage && !hadUsage) loadApps()
    }

    fun refreshMemory() {
        viewModelScope.launch(Dispatchers.IO) {
            val snapshot = MemoryAnalyzer.snapshot(context)
            _state.update { it.copy(memory = snapshot) }
        }
    }

    fun openAllFiles() = PermissionCenter.openAllFiles(context)

    fun openUsage() = PermissionCenter.openUsage(context)

    fun openAppSettings(packageName: String) = PermissionCenter.openAppSettings(context, packageName)

    fun uninstall(packageName: String, host: Context) {
        if (!FileOps.uninstall(host, packageName)) {
            PermissionCenter.openAppSettings(context, packageName)
            _messages.tryEmit("The uninstall screen did not open. Settings is open instead.")
        }
    }

    fun launchApp(packageName: String) {
        if (!FileOps.launch(context, packageName)) {
            _messages.tryEmit("This app has no screen to open.")
        }
    }

    fun openPath(path: String) {
        if (!FileOps.open(context, path)) {
            _messages.tryEmit("No app on this phone could open that file.")
        }
    }

    fun boost() {
        if (_state.value.boosting) return
        viewModelScope.launch {
            _state.update { it.copy(boosting = true) }
            val result = withContext(Dispatchers.IO) { MemoryAnalyzer.boost(context) }
            _state.update { it.copy(boosting = false, boost = result, memory = MemoryAnalyzer.snapshot(context)) }
            val delta = result.afterAvailable - result.beforeAvailable
            val text = if (delta >= 8L * 1024L * 1024L) {
                "Available memory rose by ${formatBytes(delta)}."
            } else {
                "Android was not holding cached apps it would release. Available memory is ${formatBytes(result.afterAvailable)}."
            }
            _messages.emit(text)
        }
    }

    fun loadApps() {
        appsJob?.cancel()
        appsJob = viewModelScope.launch {
            _state.update { it.copy(appsLoading = true) }
            try {
                val apps = withContext(Dispatchers.IO) {
                    AppAnalyzer.load(context) { _, _, _ -> }
                }
                _state.update { it.copy(apps = apps, appsLoading = false, appsLoaded = true) }
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(appsLoading = false) }
                throw cancelled
            } catch (error: Throwable) {
                _state.update { it.copy(appsLoading = false, problem = error.message ?: "Could not read apps") }
            }
        }
    }

    fun startScan() {
        if (_state.value.scanning) return
        val generation = ++scanGeneration
        scanStartedAt = android.os.SystemClock.elapsedRealtime()
        removedDuringScan.clear()
        _state.update {
            it.copy(
                scanning = true,
                problem = null,
                statusMessage = null,
                progress = ScanProgress("Indexing files", "Starting storage scan", 0.01f, "Estimating time…"),
                duplicateGroups = emptyList(),
                cleanItems = emptyList(),
                photoSigs = emptyList(),
                similarGroups = emptyList(),
                dupeSelection = emptySet(),
                photoSelection = emptySet(),
                cleanSelection = emptySet(),
            )
        }
        scanJob?.cancel()
        appsJob?.cancel()
        scanJob = viewModelScope.launch {
            try {
                val memory = withContext(Dispatchers.IO) { MemoryAnalyzer.snapshot(context) }
                _state.update {
                    it.copy(
                        memory = memory,
                        progress = com.househunt.cleaner.model.ScanProgress("Indexing files", "Starting storage scan", null),
                    )
                }
                val includeTiny = _state.value.includeTiny
                val result = StorageScanner(context).scan(includeTiny) { live ->
                    if (generation != scanGeneration) return@scan
                    _state.update { applyLive(it, live) }
                    if (live.photoSigs != null) schedulePhotos(generation, live.photoSigs)
                }
                if (generation != scanGeneration) return@launch
                _state.update {
                    it.copy(progress = ScanProgress("Reading apps", "Sizes, last opened, and frequency", 0.92f, etaFrom(0.92f)))
                }
                val apps = withContext(Dispatchers.IO) {
                    AppAnalyzer.load(context) { done, total, label ->
                        if (generation != scanGeneration) return@load
                        val fraction = if (total == 0) 0.96f else 0.92f + 0.08f * (done.toFloat() / total.toFloat())
                        _state.update {
                            it.copy(
                                progress = ScanProgress(
                                    "Reading apps",
                                    "$label · $done of $total",
                                    fraction,
                                    etaFrom(fraction),
                                ),
                            )
                        }
                    }
                }
                if (generation != scanGeneration) return@launch
                _state.update { it.copy(apps = apps, appsLoaded = true, appsLoading = false) }
                photoJob?.cancel()
                val threshold = _state.value.similarThreshold
                val sigs = result.photoSigs.filterNot { removedDuringScan.contains(it.path) }
                val similar = withContext(Dispatchers.Default) { clusterPhotos(sigs, threshold) }
                if (generation != scanGeneration) return@launch
                _state.update { current ->
                    val groups = result.duplicateGroups.withoutRemoved()
                    val clean = result.cleanItems.filterNot { removedDuringScan.contains(it.path) }
                    val validDupes = groups.flatMap { group -> group.files.map { file -> file.path } }.toSet()
                    val validClean = clean.map { it.path }.toSet()
                    val validPhotos = sigs.map { it.path }.toSet()
                    current.copy(
                        filesSeen = result.filesSeen,
                        bytesSeen = result.bytesSeen,
                        duplicateGroups = groups,
                        photoSigs = sigs,
                        similarGroups = similar,
                        cleanItems = clean,
                        dupeSelection = current.dupeSelection.intersect(validDupes),
                        photoSelection = current.photoSelection.intersect(validPhotos) +
                            extraPhotos(similar).filter { it !in current.photoSigs.map { photo -> photo.path } },
                        cleanSelection = current.cleanSelection.intersect(validClean),
                        hasScanned = true,
                        lastScanAt = System.currentTimeMillis(),
                        statusMessage = result.note,
                        progress = null,
                    )
                }
                _messages.emit(scanSummary(result.duplicateGroups.size, similar.size, result.cleanItems.size))
            } catch (cancelled: CancellationException) {
                if (generation == scanGeneration) {
                    _state.update { it.copy(statusMessage = "Scan cancelled", progress = null) }
                }
                throw cancelled
            } catch (error: Throwable) {
                if (generation == scanGeneration) {
                    _state.update { it.copy(problem = error.message ?: "Scan failed", progress = null) }
                }
            } finally {
                if (generation == scanGeneration) {
                    _state.update { it.copy(scanning = false, appsLoading = false) }
                }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
    }

    fun setThreshold(value: Int) {
        val threshold = value.coerceIn(0, 12)
        val sigs = _state.value.photoSigs
        viewModelScope.launch {
            val groups = withContext(Dispatchers.Default) { clusterPhotos(sigs, threshold) }
            _state.update {
                it.copy(
                    similarThreshold = threshold,
                    similarGroups = groups,
                    photoSelection = extraPhotos(groups),
                )
            }
        }
    }

    fun toggle(path: String, bucket: SelectionBucket) {
        _state.update { state ->
            when (bucket) {
                SelectionBucket.Duplicates -> state.copy(dupeSelection = state.dupeSelection.toggle(path))
                SelectionBucket.Photos -> state.copy(photoSelection = state.photoSelection.toggle(path))
                SelectionBucket.Clean -> state.copy(cleanSelection = state.cleanSelection.toggle(path))
            }
        }
    }

    fun toggleTrash(id: String) {
        _state.update { it.copy(trashSelection = it.trashSelection.toggle(id)) }
    }

    fun selectRecommendedDuplicates() {
        _state.update { it.copy(dupeSelection = extraDuplicates(it.duplicateGroups)) }
    }

    fun selectRecommendedPhotos() {
        _state.update { it.copy(photoSelection = extraPhotos(it.similarGroups)) }
    }

    fun selectGroup(paths: List<String>, keepPath: String, bucket: SelectionBucket, selected: Boolean) {
        _state.update { state ->
            val current = when (bucket) {
                SelectionBucket.Duplicates -> state.dupeSelection
                SelectionBucket.Photos -> state.photoSelection
                SelectionBucket.Clean -> state.cleanSelection
            }.toMutableSet()
            val targets = paths.filter { it != keepPath }
            if (selected) current.addAll(targets) else current.removeAll(targets.toSet())
            when (bucket) {
                SelectionBucket.Duplicates -> state.copy(dupeSelection = current)
                SelectionBucket.Photos -> state.copy(photoSelection = current)
                SelectionBucket.Clean -> state.copy(cleanSelection = current)
            }
        }
    }

    fun clearSelection(bucket: SelectionBucket) {
        _state.update { state ->
            when (bucket) {
                SelectionBucket.Duplicates -> state.copy(dupeSelection = emptySet())
                SelectionBucket.Photos -> state.copy(photoSelection = emptySet())
                SelectionBucket.Clean -> state.copy(cleanSelection = emptySet())
            }
        }
    }

    fun askTrash(paths: Collection<String>) {
        val list = paths.filter { it.isNotBlank() }.distinct()
        if (list.isEmpty()) {
            _messages.tryEmit("Nothing selected.")
            return
        }
        val state = _state.value
        val bytes = list.sumOf { knownSize(state, it) }
        val keepsSuggested = state.duplicateGroups.any { it.keepPath in list } ||
            state.similarGroups.any { it.keepPath in list }
        val warning = if (keepsSuggested) {
            " This includes a file that was marked as the one to keep."
        } else {
            ""
        }
        _state.update {
            it.copy(
                confirm = ConfirmRequest(
                    title = "Move ${list.size} files to Trash?",
                    body = "${formatBytes(bytes)} will leave the original folder and sit in Clearwell Trash until you restore or delete them.$warning",
                    confirmLabel = "Move to Trash",
                    kind = ConfirmKind.TRASH_FILES,
                    paths = list,
                ),
            )
        }
    }

    fun askPurge(ids: Collection<String>) {
        val list = ids.distinct()
        if (list.isEmpty()) return
        val bytes = _state.value.trash.filter { it.id in list }.sumOf { it.size }
        _state.update {
            it.copy(
                confirm = ConfirmRequest(
                    title = "Delete ${list.size} trashed files forever?",
                    body = "${formatBytes(bytes)} will be removed from this phone. Restore is not possible after this.",
                    confirmLabel = "Delete forever",
                    kind = ConfirmKind.PURGE_IDS,
                    ids = list,
                ),
            )
        }
    }

    fun askEmptyTrash() {
        val trash = _state.value.trash
        if (trash.isEmpty()) return
        _state.update {
            it.copy(
                confirm = ConfirmRequest(
                    title = "Empty Trash?",
                    body = "${trash.size} files, ${formatBytes(trash.sumOf { entry -> entry.size })}, will be deleted forever.",
                    confirmLabel = "Empty Trash",
                    kind = ConfirmKind.PURGE_ALL,
                    ids = trash.map { entry -> entry.id },
                ),
            )
        }
    }

    fun dismissConfirm() {
        _state.update { it.copy(confirm = null) }
    }

    fun confirm() {
        val request = _state.value.confirm ?: return
        _state.update { it.copy(confirm = null) }
        when (request.kind) {
            ConfirmKind.TRASH_FILES -> trashPaths(request.paths)
            ConfirmKind.PURGE_IDS, ConfirmKind.PURGE_ALL -> purge(request.ids.toSet())
        }
    }

    fun restore(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, failed) = TrashStore.restore(trashRoot(), ids)
            val trash = TrashStore.load(trashRoot())
            _state.update { it.copy(trash = trash, trashSelection = emptySet()) }
            _messages.emit(if (failed == 0) "Restored $ok files." else "Restored $ok. $failed could not be put back.")
        }
    }

    private fun etaFrom(fraction: Float): String {
        val elapsed = android.os.SystemClock.elapsedRealtime() - scanStartedAt
        if (scanStartedAt == 0L || elapsed < 3_000L || fraction < 0.04f) return "Estimating time…"
        val left = (elapsed / fraction - elapsed).toLong().coerceAtLeast(0L)
        return formatRemaining(left)
    }

    private fun schedulePhotos(generation: Int, sigs: List<PhotoSig>) {
        val threshold = _state.value.similarThreshold
        photoJob?.cancel()
        photoJob = viewModelScope.launch {
            val visible = sigs.filterNot { removedDuringScan.contains(it.path) }
            val groups = withContext(Dispatchers.Default) { clusterPhotos(visible, threshold) }
            if (generation != scanGeneration) return@launch
            _state.update { current ->
                val known = current.photoSigs.map { it.path }.toSet()
                current.copy(
                    photoSigs = visible,
                    similarGroups = groups,
                    photoSelection = current.photoSelection.intersect(visible.map { it.path }.toSet()) +
                        extraPhotos(groups).filter { it !in known },
                )
            }
        }
    }

    private fun applyLive(state: CleanerState, live: LiveScan): CleanerState {
        var next = state.copy(
            progress = live.progress,
            filesSeen = live.filesSeen,
            bytesSeen = live.bytesSeen,
            hasScanned = true,
        )
        if (live.cleanItems != null) {
            val clean = live.cleanItems.filterNot { removedDuringScan.contains(it.path) }
            val known = state.cleanItems.map { it.path }.toSet()
            val add = clean.filter { it.path !in known && it.level == AdviceLevel.SAFE }.map { it.path }
            next = next.copy(cleanItems = clean, cleanSelection = (state.cleanSelection - removedDuringScan) + add)
        }
        if (live.duplicateGroups != null) {
            val groups = live.duplicateGroups.withoutRemoved()
            val known = state.duplicateGroups.flatMap { group -> group.files.map { it.path } }.toSet()
            val add = extraDuplicates(groups).filter { it !in known }
            next = next.copy(
                duplicateGroups = groups,
                dupeSelection = (state.dupeSelection - removedDuringScan) + add,
            )
        }
        return next
    }

    private fun List<DuplicateGroup>.withoutRemoved(): List<DuplicateGroup> {
        return mapNotNull { group ->
            val files = group.files.filterNot { removedDuringScan.contains(it.path) }
            if (files.size < 2) null
            else group.copy(
                files = files,
                keepPath = if (removedDuringScan.contains(group.keepPath)) chooseKeepPath(files) else group.keepPath,
            )
        }
    }

    private fun trashPaths(paths: List<String>) {
        removedDuringScan.addAll(paths)
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = TrashStore.moveAll(trashRoot(), paths) { isActive }
            outcome.moved.forEach { entry -> FileOps.notifyGone(context, entry.originalPath) }
            val removed = outcome.moved.map { it.originalPath }.toSet()
            val trash = TrashStore.load(trashRoot())
            val current = _state.value
            val sigs = current.photoSigs.filter { it.path !in removed }
            val threshold = current.similarThreshold
            val similar = clusterPhotos(sigs, threshold)
            val duplicates = current.duplicateGroups.mapNotNull { group ->
                val files = group.files.filter { it.path !in removed }
                if (files.size < 2) null
                else group.copy(
                    files = files,
                    keepPath = if (group.keepPath in removed) chooseKeepPath(files) else group.keepPath,
                )
            }
            _state.update {
                it.copy(
                    trash = trash,
                    duplicateGroups = duplicates,
                    photoSigs = sigs,
                    similarGroups = similar,
                    cleanItems = it.cleanItems.filter { item -> item.path !in removed },
                    dupeSelection = it.dupeSelection - removed,
                    photoSelection = extraPhotos(similar),
                    cleanSelection = it.cleanSelection - removed,
                )
            }
            val text = buildString {
                append("Moved ${outcome.moved.size} to Trash")
                if (outcome.failed.isNotEmpty()) append(". ${outcome.failed.size} could not be moved")
                append(".")
            }
            _messages.emit(text)
        }
    }

    private fun purge(ids: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            val removed = TrashStore.purge(trashRoot(), ids)
            val trash = TrashStore.load(trashRoot())
            _state.update { it.copy(trash = trash, trashSelection = emptySet()) }
            _messages.emit("Deleted $removed files from Trash.")
        }
    }

    private fun reloadTrash() {
        viewModelScope.launch(Dispatchers.IO) {
            val trash = TrashStore.load(trashRoot())
            _state.update { it.copy(trash = trash) }
        }
    }

    private fun trashRoot(): File {
        val base = getApplication<Application>().getExternalFilesDir(null) ?: getApplication<Application>().filesDir
        return File(base, "trash")
    }

    private fun knownSize(state: CleanerState, path: String): Long {
        state.cleanItems.firstOrNull { it.path == path }?.let { return it.size }
        for (group in state.duplicateGroups) {
            group.files.firstOrNull { it.path == path }?.let { return it.size }
        }
        state.photoSigs.firstOrNull { it.path == path }?.let { return it.size }
        return 0L
    }

    private fun scanSummary(dupes: Int, similar: Int, clean: Int): String {
        return "Scan finished. $dupes duplicate sets, $similar similar photo sets, $clean cleanup suggestions."
    }
}

enum class SelectionBucket { Duplicates, Photos, Clean }

private fun extraDuplicates(groups: List<DuplicateGroup>): Set<String> {
    val selected = HashSet<String>()
    for (group in groups) {
        if (group.hardLinked || group.files.size > 200) continue
        for (file in group.files) {
            if (file.path != group.keepPath) selected.add(file.path)
        }
    }
    return selected
}

private fun extraPhotos(groups: List<SimilarGroup>): Set<String> {
    val selected = HashSet<String>()
    for (group in groups) {
        if (group.members.size > 80) continue
        for (photo in group.members) {
            if (photo.path != group.keepPath) selected.add(photo.path)
        }
    }
    return selected
}

private fun Set<String>.toggle(value: String): Set<String> {
    return if (value in this) this - value else this + value
}
