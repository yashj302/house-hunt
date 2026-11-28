package com.househunt.cleaner.model

enum class Dest { Home, Memory, Apps, Clean, Library }

enum class LibraryTab { Duplicates, Similar, Trash }

enum class FileKind { PHOTO, VIDEO, AUDIO, PDF, DOCUMENT, ARCHIVE, APK, OTHER }

enum class AdviceLevel { SAFE, REVIEW }

enum class CleanTag { APK, TEMP, DOWNLOAD, LARGE, SCREENSHOT, LOG }

enum class AppSort { SIZE, LAST_USED, LEAST_USED, NAME }

enum class AppFilter { ALL, UNUSED, RARE, CACHE, SYSTEM }

enum class ConfirmKind { TRASH_FILES, PURGE_IDS, PURGE_ALL }

data class ScanProgress(
    val title: String,
    val detail: String,
    val fraction: Float?,
    val eta: String? = null,
)

data class LiveScan(
    val progress: ScanProgress,
    val filesSeen: Int,
    val bytesSeen: Long,
    val cleanItems: List<CleanItem>? = null,
    val duplicateGroups: List<DuplicateGroup>? = null,
    val photoSigs: List<PhotoSig>? = null,
)

data class ProcessUse(
    val packageName: String,
    val label: String,
    val pssBytes: Long,
    val importance: Int,
)

data class MemorySnapshot(
    val totalBytes: Long,
    val availableBytes: Long,
    val thresholdBytes: Long,
    val lowMemory: Boolean,
    val processes: List<ProcessUse>,
)

data class BoostResult(
    val beforeAvailable: Long,
    val afterAvailable: Long,
    val targets: Int,
    val clearedCacheBytes: Long,
)

data class AppInsight(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val hasLauncher: Boolean,
    val apkBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val dataKnown: Boolean,
    val lastUsed: Long,
    val foregroundMs: Long,
    val launches: Int,
    val advice: String,
) {
    val totalBytes: Long
        get() = apkBytes + if (dataKnown && dataBytes > 0) dataBytes else 0L
}

data class DuplicateFile(
    val path: String,
    val size: Long,
    val modified: Long,
    val kind: FileKind,
)

data class DuplicateGroup(
    val hash: String,
    val files: List<DuplicateFile>,
    val keepPath: String,
    val hardLinked: Boolean,
) {
    val wasteBytes: Long
        get() = if (hardLinked) 0L else files.filter { it.path != keepPath }.sumOf { it.size }
}

data class PhotoSig(
    val path: String,
    val hash: Long,
    val width: Int,
    val height: Int,
    val size: Long,
    val modified: Long,
)

data class SimilarGroup(
    val members: List<PhotoSig>,
    val keepPath: String,
) {
    val wasteBytes: Long
        get() = members.filter { it.path != keepPath }.sumOf { it.size }
}

data class CleanItem(
    val path: String,
    val size: Long,
    val modified: Long,
    val level: AdviceLevel,
    val tag: CleanTag,
    val reason: String,
)

data class TrashEntry(
    val id: String,
    val originalPath: String,
    val trashPath: String,
    val size: Long,
    val trashedAt: Long,
    val name: String,
)

data class ConfirmRequest(
    val title: String,
    val body: String,
    val confirmLabel: String,
    val kind: ConfirmKind,
    val paths: List<String> = emptyList(),
    val ids: List<String> = emptyList(),
)

data class CleanerState(
    val dest: Dest = Dest.Home,
    val libraryTab: LibraryTab = LibraryTab.Duplicates,
    val allFilesGranted: Boolean = false,
    val usageGranted: Boolean = false,
    val mediaGranted: Boolean = false,
    val memory: MemorySnapshot? = null,
    val boosting: Boolean = false,
    val boost: BoostResult? = null,
    val apps: List<AppInsight> = emptyList(),
    val appsLoading: Boolean = false,
    val appsLoaded: Boolean = false,
    val usageWindowDays: Int = 180,
    val scanning: Boolean = false,
    val progress: ScanProgress? = null,
    val hasScanned: Boolean = false,
    val filesSeen: Int = 0,
    val bytesSeen: Long = 0,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val photoSigs: List<PhotoSig> = emptyList(),
    val similarGroups: List<SimilarGroup> = emptyList(),
    val similarThreshold: Int = 6,
    val cleanItems: List<CleanItem> = emptyList(),
    val dupeSelection: Set<String> = emptySet(),
    val photoSelection: Set<String> = emptySet(),
    val cleanSelection: Set<String> = emptySet(),
    val trash: List<TrashEntry> = emptyList(),
    val trashSelection: Set<String> = emptySet(),
    val includeTiny: Boolean = false,
    val kindFilter: FileKind? = null,
    val cleanTag: CleanTag? = null,
    val confirm: ConfirmRequest? = null,
    val problem: String? = null,
    val statusMessage: String? = null,
    val lastScanAt: Long = 0L,
    val appQuery: String = "",
    val appSort: AppSort = AppSort.SIZE,
    val appFilter: AppFilter = AppFilter.ALL,
    val selectedPackage: String? = null,
)
