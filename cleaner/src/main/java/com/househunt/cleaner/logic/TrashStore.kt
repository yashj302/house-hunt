package com.househunt.cleaner.logic

import com.househunt.cleaner.model.TrashEntry
import java.io.File
import java.util.Base64
import java.util.UUID

data class TrashOutcome(
    val moved: List<TrashEntry>,
    val failed: List<String>,
)

object TrashStore {
    private val lock = Any()
    private const val INDEX = "entries.tsv"

    fun moveAll(
        root: File,
        paths: List<String>,
        shouldContinue: () -> Boolean = { true },
    ): TrashOutcome {
        val moved = ArrayList<TrashEntry>()
        val failed = ArrayList<String>()
        synchronized(lock) {
            root.mkdirs()
            val entries = loadLocked(root).toMutableList()
            for (path in paths) {
                if (!shouldContinue()) break
                val source = File(path)
                if (!source.isFile) {
                    failed.add(path)
                    continue
                }
                if (isInside(root, source)) {
                    failed.add(path)
                    continue
                }
                val id = UUID.randomUUID().toString().replace("-", "").take(16)
                val dest = File(root, id + "_" + safeName(source.name))
                val entry = TrashEntry(
                    id = id,
                    originalPath = source.absolutePath,
                    trashPath = dest.absolutePath,
                    size = source.length(),
                    trashedAt = System.currentTimeMillis(),
                    name = source.name,
                )
                entries.add(entry)
                saveLocked(root, entries)
                val ok = moveFile(source, dest)
                if (!ok) {
                    entries.removeAll { it.id == id }
                    saveLocked(root, entries)
                    if (dest.exists()) dest.delete()
                    failed.add(path)
                } else {
                    moved.add(entry)
                }
            }
        }
        return TrashOutcome(moved, failed)
    }

    fun restore(root: File, ids: Set<String>): Pair<Int, Int> {
        var restored = 0
        var failed = 0
        synchronized(lock) {
            val entries = loadLocked(root).toMutableList()
            val chosen = entries.filter { it.id in ids }
            for (entry in chosen) {
                val source = File(entry.trashPath)
                if (!source.isFile || entry.originalPath.isBlank()) {
                    failed++
                    continue
                }
                val dest = uniqueDest(File(entry.originalPath))
                dest.parentFile?.mkdirs()
                if (moveFile(source, dest)) {
                    entries.removeAll { it.id == entry.id }
                    restored++
                } else {
                    failed++
                }
            }
            saveLocked(root, entries)
        }
        return restored to failed
    }

    fun purge(root: File, ids: Set<String>): Int {
        var removed = 0
        synchronized(lock) {
            val entries = loadLocked(root).toMutableList()
            val chosen = entries.filter { it.id in ids }
            for (entry in chosen) {
                val file = File(entry.trashPath)
                val gone = !file.exists() || file.delete()
                if (gone) {
                    entries.removeAll { it.id == entry.id }
                    removed++
                }
            }
            saveLocked(root, entries)
        }
        return removed
    }

    fun load(root: File): List<TrashEntry> = synchronized(lock) { loadLocked(root) }

    private fun loadLocked(root: File): List<TrashEntry> {
        val index = File(root, INDEX)
        val parsed = ArrayList<TrashEntry>()
        if (index.isFile) {
            index.readLines().forEach { line ->
                decode(line)?.let { parsed.add(it) }
            }
        }
        val known = parsed.map { it.trashPath }.toSet()
        val kept = parsed.filter { File(it.trashPath).isFile }.toMutableList()
        root.listFiles()?.forEach { child ->
            if (!child.isFile) return@forEach
            if (child.name == INDEX || child.name.endsWith(".tmp")) return@forEach
            if (child.absolutePath !in known) {
                kept.add(
                    TrashEntry(
                        id = "orphan-" + child.name.take(24),
                        originalPath = "",
                        trashPath = child.absolutePath,
                        size = child.length(),
                        trashedAt = child.lastModified(),
                        name = child.name.substringAfter('_', child.name),
                    ),
                )
            }
        }
        if (kept.size != parsed.size) saveLocked(root, kept)
        return kept.sortedByDescending { it.trashedAt }
    }

    private fun saveLocked(root: File, entries: List<TrashEntry>) {
        root.mkdirs()
        val target = File(root, INDEX)
        val tmp = File(root, "$INDEX.tmp")
        tmp.writeText(entries.joinToString("\n") { encode(it) } + if (entries.isEmpty()) "" else "\n")
        if (target.exists() && !target.delete()) {
            target.writeText(tmp.readText())
            tmp.delete()
            return
        }
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun moveFile(source: File, dest: File): Boolean {
        dest.parentFile?.mkdirs()
        if (dest.exists()) dest.delete()
        if (source.renameTo(dest)) return dest.isFile
        val copied = try {
            source.inputStream().use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output, BUFFER)
                    output.flush()
                }
            }
            dest.isFile && dest.length() == source.length()
        } catch (_: Exception) {
            false
        }
        if (!copied) {
            dest.delete()
            return false
        }
        if (!source.delete()) {
            dest.delete()
            return false
        }
        return true
    }

    private fun uniqueDest(desired: File): File {
        if (!desired.exists()) return desired
        val dot = desired.name.lastIndexOf('.')
        val base = if (dot > 0) desired.name.substring(0, dot) else desired.name
        val ext = if (dot > 0) desired.name.substring(dot) else ""
        var index = 1
        var candidate = File(desired.parentFile, "$base (restored $index)$ext")
        while (candidate.exists() && index < 1000) {
            index++
            candidate = File(desired.parentFile, "$base (restored $index)$ext")
        }
        return candidate
    }

    private fun isInside(root: File, file: File): Boolean {
        val rootPath = root.absolutePath.trimEnd('/', '\\')
        val path = file.absolutePath
        return path.startsWith(rootPath + File.separator) || path.startsWith("$rootPath/")
    }

    private fun safeName(name: String): String {
        val cleaned = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        return cleaned.ifBlank { "file" }
    }

    private fun encode(entry: TrashEntry): String {
        return listOf(
            entry.id,
            b64(entry.originalPath),
            b64(entry.trashPath),
            entry.size.toString(),
            entry.trashedAt.toString(),
            b64(entry.name),
        ).joinToString("\t")
    }

    private fun decode(line: String): TrashEntry? {
        if (line.isBlank()) return null
        val parts = line.split('\t')
        if (parts.size < 6) return null
        return try {
            TrashEntry(
                id = parts[0],
                originalPath = unb64(parts[1]),
                trashPath = unb64(parts[2]),
                size = parts[3].toLong(),
                trashedAt = parts[4].toLong(),
                name = unb64(parts[5]),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun b64(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))

    private fun unb64(value: String): String =
        String(Base64.getDecoder().decode(value), Charsets.UTF_8)

    private const val BUFFER = 256 * 1024
}
