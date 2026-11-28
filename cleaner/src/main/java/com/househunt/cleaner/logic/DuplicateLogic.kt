package com.househunt.cleaner.logic

import java.io.File
import java.security.MessageDigest

private const val BUFFER = 256 * 1024

fun sha256(file: File, shouldContinue: () -> Boolean = { true }): String? {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(BUFFER)
        var sinceCheck = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
            sinceCheck += read
            if (sinceCheck >= 4 * 1024 * 1024) {
                sinceCheck = 0
                if (!shouldContinue()) return null
            }
        }
    }
    return hex(digest.digest())
}

fun fileIdentity(file: File): String? {
    return try {
        java.nio.file.Files.getAttribute(file.toPath(), "fileKey")?.toString()
    } catch (_: Throwable) {
        null
    }
}

data class HashedPath(
    val file: File,
    val hash: String,
    val identity: String?,
)

fun groupHashed(files: List<HashedPath>): List<HashedGroup> {
    if (files.isEmpty()) return emptyList()
    return files.groupBy { it.hash }
        .values
        .filter { it.size > 1 }
        .map { bucket ->
            val keys = bucket.mapNotNull { it.identity }.distinct()
            val hardLinked = keys.size == 1 && bucket.all { it.identity != null }
            HashedGroup(hash = bucket.first().hash, files = bucket.map { it.file }, hardLinked = hardLinked)
        }
        .sortedByDescending { group -> group.files.sumOf { it.length() } }
}

data class HashedGroup(
    val hash: String,
    val files: List<File>,
    val hardLinked: Boolean,
)

/**
 * Keeps a single path for sizes seen once, and a list only after a second file
 * of that size shows up. Unique files are never hashed.
 */
class SizeIndex {
    private val single = HashMap<Long, String>()
    private val multiple = HashMap<Long, MutableList<String>>()

    fun add(size: Long, path: String) {
        if (size <= 0L) return
        val existingList = multiple[size]
        if (existingList != null) {
            existingList.add(path)
            return
        }
        val previous = single.remove(size)
        if (previous == null) {
            single[size] = path
        } else {
            multiple[size] = mutableListOf(previous, path)
        }
    }

    fun duplicateCandidates(): List<List<String>> = multiple.values.filter { it.size > 1 }
}

private fun hex(bytes: ByteArray): String {
    val out = CharArray(bytes.size * 2)
    val alphabet = "0123456789abcdef"
    var index = 0
    for (byte in bytes) {
        val value = byte.toInt() and 0xFF
        out[index++] = alphabet[value ushr 4]
        out[index++] = alphabet[value and 0x0F]
    }
    return String(out)
}
