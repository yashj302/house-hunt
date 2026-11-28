package com.househunt.cleaner.data

import android.content.Context
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.os.StatFs
import com.househunt.cleaner.logic.HashedPath
import com.househunt.cleaner.logic.SizeIndex
import com.househunt.cleaner.logic.chooseKeepPath
import com.househunt.cleaner.logic.classifyForCleanup
import com.househunt.cleaner.logic.fileIdentity
import com.househunt.cleaner.logic.fileKindOf
import com.househunt.cleaner.logic.formatBytes
import com.househunt.cleaner.logic.formatRemaining
import com.househunt.cleaner.logic.groupHashed
import com.househunt.cleaner.logic.mapGroupsParallel
import com.househunt.cleaner.logic.mapParallel
import com.househunt.cleaner.logic.scanParallelism
import com.househunt.cleaner.logic.sha256
import com.househunt.cleaner.logic.trimCleanup
import com.househunt.cleaner.model.CleanItem
import com.househunt.cleaner.model.DuplicateFile
import com.househunt.cleaner.model.DuplicateGroup
import com.househunt.cleaner.model.LiveScan
import com.househunt.cleaner.model.PhotoSig
import com.househunt.cleaner.model.ScanProgress
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private data class IndexStats(val seen: Int, val bytes: Long, val unreadable: Int)

data class ScanResult(
    val filesSeen: Int,
    val bytesSeen: Long,
    val duplicateGroups: List<DuplicateGroup>,
    val photoSigs: List<PhotoSig>,
    val cleanItems: List<CleanItem>,
    val note: String?,
)

class StorageScanner(private val context: Context) {
    suspend fun scan(includeTiny: Boolean, onUpdate: (LiveScan) -> Unit): ScanResult {
        if (coroutineContext[CoroutineDispatcher] != Dispatchers.IO) {
            return withContext(Dispatchers.IO) { scan(includeTiny, onUpdate) }
        }
        val minBytes = if (includeTiny) 1L else 8L * 1024L
        val photoMin = if (includeTiny) 1L else 40L * 1024L
        val allFiles = PermissionCenter.hasAllFiles(context)
        val index = SizeIndex()
        val photos = ArrayList<String>()
        val cleanup = ArrayList<CleanItem>()
        var seen = 0
        var bytes = 0L
        val unreadable = AtomicInteger()
        val now = System.currentTimeMillis()
        val started = SystemClock.elapsedRealtime()
        var lastReport = 0L
        var lastCleanEmit = 0L
        val notes = ArrayList<String>()
        val usedBytes = runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            (stat.totalBytes - stat.availableBytes).coerceAtLeast(1L)
        }.getOrDefault(1L)

        fun eta(overall: Float): String {
            val elapsed = SystemClock.elapsedRealtime() - started
            if (elapsed < 3_000L || overall < 0.04f) return "Estimating time…"
            val left = (elapsed / overall - elapsed).toLong().coerceAtLeast(0L)
            return formatRemaining(left)
        }

        fun emit(
            title: String,
            detail: String,
            bandStart: Float,
            bandEnd: Float,
            bandFraction: Float,
            force: Boolean = false,
            clean: List<CleanItem>? = null,
            dupes: List<DuplicateGroup>? = null,
            sigs: List<PhotoSig>? = null,
        ) {
            val time = SystemClock.elapsedRealtime()
            val hasFindings = clean != null || dupes != null || sigs != null
            if (!force && !hasFindings && time - lastReport < 220L) return
            lastReport = time
            val overall = (bandStart + (bandEnd - bandStart) * bandFraction.coerceIn(0f, 1f)).coerceIn(0.01f, 0.92f)
            onUpdate(
                LiveScan(
                    progress = ScanProgress(title, detail, overall, eta(overall)),
                    filesSeen = seen,
                    bytesSeen = bytes,
                    cleanItems = clean,
                    duplicateGroups = dupes,
                    photoSigs = sigs,
                ),
            )
        }

        fun cleanSnapshot(force: Boolean = false): List<CleanItem>? {
            val time = SystemClock.elapsedRealtime()
            if (!force && time - lastCleanEmit < 700L) return null
            lastCleanEmit = time
            return trimCleanup(ArrayList(cleanup))
        }

        if (allFiles) {
            val roots = storageRoots()
            if (roots.isEmpty()) notes.add("No storage volume was visible.")
            val indexed = indexFiles(roots, index, photos, cleanup, minBytes, photoMin, now) { seenCount, byteCount, detail ->
                seen = seenCount
                bytes = byteCount
                emit(
                    "Indexing files",
                    detail,
                    0f,
                    0.5f,
                    byteCount.toFloat() / usedBytes.toFloat(),
                    clean = cleanSnapshot(),
                )
            }
            seen = indexed.seen
            bytes = indexed.bytes
            unreadable.addAndGet(indexed.unreadable)
        } else if (PermissionCenter.hasMedia(context)) {
            notes.add("All files access is off, so this pass only sees media the system exposes. Grant it for PDFs, downloads, and other folders.")
            try {
                val indexed = indexMediaStore(index, photos, cleanup, photoMin, minBytes, now) { count, name ->
                    seen = count
                    emit(
                        "Indexing media",
                        "$name · $count files",
                        0f,
                        0.5f,
                        0.2f,
                        clean = cleanSnapshot(),
                    )
                }
                bytes = indexed
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                notes.add("The media library could not be read. Grant All files access and scan again.")
            }
        } else {
            notes.add("Grant All files access to scan storage. RAM and the app list still work without it.")
            return ScanResult(0, 0, emptyList(), emptyList(), emptyList(), notes.joinToString(" "))
        }

        emit(
            "Indexing files",
            "$seen files",
            0f,
            0.5f,
            1f,
            force = true,
            clean = cleanSnapshot(force = true),
        )
        val sizeGroups = index.duplicateCandidates()
        val found = ArrayList<DuplicateGroup>()
        val skippedHashes = mapGroupsParallel(
            groups = sizeGroups,
            parallelism = scanParallelism(),
            onProgress = { done, total, latest ->
                val file = File(latest)
                emit(
                    "Hashing duplicates",
                    "${file.name} · ${formatBytes(file.length())}",
                    0.5f,
                    0.78f,
                    done.toFloat() / total.coerceAtLeast(1),
                )
            },
            onGroup = { _, values, done, total ->
                val ready = groupHashed(values).map { it.toDuplicateGroup() }
                if (ready.isEmpty()) return@mapGroupsParallel
                found.addAll(ready)
                emit(
                    "Hashing duplicates",
                    "${found.size} duplicate sets so far",
                    0.5f,
                    0.78f,
                    done.toFloat() / total.coerceAtLeast(1),
                    force = true,
                    dupes = ArrayList(found),
                )
            },
            transform = { path -> hashCandidate(path) },
        )
        unreadable.addAndGet(skippedHashes)

        val photoPaths = selectPhotos(photos)
        if (photos.size > photoPaths.size) {
            notes.add("Similar-photo compare used the ${photoPaths.size} newest images so the scan could finish.")
        }
        val sigs = mapParallel(
            items = photoPaths,
            parallelism = scanParallelism(),
            snapshotEvery = 8,
            onSnapshot = { done, total, latest, finished ->
                emit(
                    "Comparing photos",
                    File(latest).name,
                    0.78f,
                    0.92f,
                    if (total == 0) 1f else done.toFloat() / total.toFloat(),
                    force = done == total,
                    sigs = finished,
                )
            },
        ) { path ->
            coroutineContext.ensureActive()
            try {
                PhotoDecoder.decode(path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                unreadable.incrementAndGet()
                null
            }
        }
        val missed = unreadable.get()
        if (missed > 0) {
            notes.add("$missed files could not be read and were skipped.")
        }
        return ScanResult(
            filesSeen = seen,
            bytesSeen = bytes,
            duplicateGroups = found,
            photoSigs = sigs,
            cleanItems = trimCleanup(cleanup),
            note = notes.joinToString(" ").ifBlank { null },
        )
    }

    private suspend fun indexMediaStore(
        index: SizeIndex,
        photos: MutableList<String>,
        cleanup: MutableList<CleanItem>,
        photoMin: Long,
        minBytes: Long,
        now: Long,
        onRow: (Int, String) -> Unit,
    ): Long {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
        )
        var bytes = 0L
        var count = 0
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
            val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
            val modifiedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
            if (dataCol < 0) return 0L
            while (cursor.moveToNext()) {
                coroutineContext.ensureActive()
                val path = cursor.getString(dataCol) ?: continue
                val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else File(path).length()
                val modifiedSeconds = if (modifiedCol >= 0) cursor.getLong(modifiedCol) else 0L
                val modified = if (modifiedSeconds > 10_000_000_000L) modifiedSeconds else modifiedSeconds * 1000L
                val name = if (nameCol >= 0) cursor.getString(nameCol) ?: path else path
                if (size <= 0L) continue
                count++
                bytes += size
                if (size >= minBytes) index.add(size, path)
                classifyForCleanup(path, size, modified, now)?.let(cleanup::add)
                if (size >= photoMin && isRasterImage(path)) photos.add(path)
                if (count % 80 == 0) onRow(count, name)
            }
        }
        return bytes
    }

    private suspend fun hashCandidate(path: String): HashedPath? {
        coroutineContext.ensureActive()
        val file = File(path)
        if (!file.isFile) return null
        val running = coroutineContext
        return try {
            val hash = sha256(file) { running.isActive } ?: throw CancellationException("Scan cancelled")
            HashedPath(file, hash, fileIdentity(file))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun indexFiles(
        roots: List<File>,
        index: SizeIndex,
        photos: MutableList<String>,
        cleanup: MutableList<CleanItem>,
        minBytes: Long,
        photoMin: Long,
        now: Long,
        onProgress: (seen: Int, bytes: Long, detail: String) -> Unit,
    ): IndexStats {
        if (roots.isEmpty()) return IndexStats(0, 0L, 0)
        val lock = Any()
        val fileSlots = Semaphore(scanParallelism())
        var seen = 0
        var bytes = 0L
        var unreadable = 0
        fun record(child: File) {
            val length = try {
                child.length()
            } catch (_: Throwable) {
                synchronized(lock) { unreadable++ }
                return
            }
            val path = child.absolutePath
            val modified = try {
                child.lastModified()
            } catch (_: Throwable) {
                0L
            }
            val item = classifyForCleanup(path, length, modified, now)
            val photo = length >= photoMin && isRasterImage(path)
            synchronized(lock) {
                seen++
                bytes += length
                if (length >= minBytes) index.add(length, path)
                if (item != null) cleanup.add(item)
                if (photo) photos.add(path)
                if (seen % 40 == 0) onProgress(seen, bytes, "${child.name} · $seen files")
            }
        }
        coroutineScope {
            val dirs = Channel<File>(Channel.UNLIMITED)
            val pending = AtomicInteger(roots.size)
            for (root in roots) dirs.trySend(root)
            repeat(scanParallelism()) {
                launch(Dispatchers.IO) {
                    for (dir in dirs) {
                        try {
                            ensureActive()
                            if (isBlocked(dir)) continue
                            synchronized(lock) {
                                onProgress(seen, bytes, dir.name.ifBlank { dir.path })
                            }
                            val children = try {
                                dir.listFiles()
                            } catch (_: Throwable) {
                                null
                            }
                            if (children == null) {
                                synchronized(lock) { unreadable++ }
                                continue
                            }
                            val subdirs = ArrayList<File>()
                            val files = ArrayList<File>()
                            for (child in children) {
                                ensureActive()
                                try {
                                    when {
                                        isLink(child) -> Unit
                                        child.isDirectory -> if (!isBlocked(child)) subdirs.add(child)
                                        child.isFile -> files.add(child)
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Throwable) {
                                    synchronized(lock) { unreadable++ }
                                }
                            }
                            if (subdirs.isNotEmpty()) {
                                pending.addAndGet(subdirs.size)
                                for (sub in subdirs) {
                                    if (!dirs.trySend(sub).isSuccess && pending.decrementAndGet() == 0) {
                                        dirs.close()
                                    }
                                }
                            }
                            if (files.size == 1) {
                                record(files.first())
                            } else if (files.isNotEmpty()) {
                                coroutineScope {
                                    for (file in files) {
                                        launch(Dispatchers.IO) {
                                            fileSlots.withPermit {
                                                ensureActive()
                                                record(file)
                                            }
                                        }
                                    }
                                }
                            }
                        } finally {
                            if (pending.decrementAndGet() == 0) dirs.close()
                        }
                    }
                }
            }
        }
        return synchronized(lock) { IndexStats(seen, bytes, unreadable) }
    }

    private fun storageRoots(): List<File> {
        val found = LinkedHashSet<String>()
        val roots = ArrayList<File>()
        fun add(file: File?) {
            if (file == null || !file.isDirectory) return
            if (found.add(file.absolutePath)) roots.add(file)
        }
        add(Environment.getExternalStorageDirectory())
        for (dir in context.getExternalFilesDirs(null)) {
            add(dir?.parentFile?.parentFile?.parentFile?.parentFile)
        }
        return roots
    }

    private fun selectPhotos(paths: List<String>): List<String> {
        if (paths.size <= PHOTO_CAP) return paths
        return paths
            .map { File(it) }
            .sortedByDescending { it.lastModified() }
            .take(PHOTO_CAP)
            .map { it.absolutePath }
    }

    private fun com.househunt.cleaner.logic.HashedGroup.toDuplicateGroup(): DuplicateGroup {
        val files = this.files.map { file ->
            DuplicateFile(
                path = file.absolutePath,
                size = file.length(),
                modified = file.lastModified(),
                kind = fileKindOf(file.absolutePath),
            )
        }
        return DuplicateGroup(
            hash = hash,
            files = files,
            keepPath = chooseKeepPath(files),
            hardLinked = hardLinked,
        )
    }

    private fun isBlocked(dir: File): Boolean {
        val path = dir.absolutePath.replace('\\', '/').lowercase()
        if ("/android/data" in path || "/android/obb" in path) return true
        return dir.name.equals("lost+found", ignoreCase = true)
    }

    private fun isLink(file: File): Boolean {
        return try {
            Files.isSymbolicLink(file.toPath())
        } catch (_: Throwable) {
            false
        }
    }

    private fun isRasterImage(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in IMAGE_EXT
    }

    private companion object {
        const val PHOTO_CAP = 12_000
        val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif")
    }
}
