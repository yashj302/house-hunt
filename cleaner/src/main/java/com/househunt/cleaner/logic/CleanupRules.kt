package com.househunt.cleaner.logic

import com.househunt.cleaner.model.AdviceLevel
import com.househunt.cleaner.model.CleanItem
import com.househunt.cleaner.model.CleanTag
import java.util.Locale

private val tempExt = setOf("tmp", "temp", "bak", "cache", "crdownload", "part", "download")
private val logExt = setOf("log", "logs")

fun classifyForCleanup(path: String, size: Long, modified: Long, now: Long): CleanItem? {
    if (size <= 0L || path.isBlank()) return null
    val norm = path.replace('\\', '/').lowercase(Locale.US)
    val name = norm.substringAfterLast('/')
    val ext = name.substringAfterLast('.', "")
    val ageDays = if (modified <= 0L) 0L else ((now - modified).coerceAtLeast(0L)) / 86_400_000L
    val inScreens = "/screenshots/" in norm || name.startsWith("screenshot")
    val inCamera = "/dcim/" in norm && !inScreens

    if (ext in tempExt || ext in logExt) {
        val tag = if (ext in logExt) CleanTag.LOG else CleanTag.TEMP
        return CleanItem(
            path = path,
            size = size,
            modified = modified,
            level = AdviceLevel.SAFE,
            tag = tag,
            reason = "Temporary or leftover file. Safe to remove if nothing is still downloading it.",
        )
    }
    if (ext == "apk" || ext == "apks" || ext == "xapk") {
        return CleanItem(
            path = path,
            size = size,
            modified = modified,
            level = AdviceLevel.SAFE,
            tag = CleanTag.APK,
            reason = "Installer package. Safe to remove after the app is installed. Keep it if you still need to install it.",
        )
    }
    if (inCamera) return null
    if (inScreens && ageDays >= 90 && size >= 20_000L) {
        return CleanItem(
            path = path,
            size = size,
            modified = modified,
            level = AdviceLevel.REVIEW,
            tag = CleanTag.SCREENSHOT,
            reason = "Screenshot unchanged for $ageDays days. Remove it if you no longer need the image.",
        )
    }
    val inDownload = "/download/" in norm || "/downloads/" in norm
    if (inDownload && ageDays >= 60) {
        return CleanItem(
            path = path,
            size = size,
            modified = modified,
            level = AdviceLevel.REVIEW,
            tag = CleanTag.DOWNLOAD,
            reason = "In Downloads and last changed $ageDays days ago. Remove it if you already used what you needed.",
        )
    }
    if (size >= 150L * 1024L * 1024L && "/pictures/" !in norm && "/dcim/" !in norm) {
        return CleanItem(
            path = path,
            size = size,
            modified = modified,
            level = AdviceLevel.REVIEW,
            tag = CleanTag.LARGE,
            reason = "Large file (${formatBytes(size)}). Keep it if it is a movie, backup, or something you still want offline.",
        )
    }
    return null
}

fun trimCleanup(items: List<CleanItem>, limit: Int = 800): List<CleanItem> {
    if (items.size <= limit) {
        return items.sortedWith(
            compareBy<CleanItem> { if (it.level == AdviceLevel.SAFE) 0 else 1 }
                .thenByDescending { it.size },
        )
    }
    return items.sortedWith(
        compareBy<CleanItem> { if (it.level == AdviceLevel.SAFE) 0 else 1 }
            .thenByDescending { it.size },
    ).take(limit)
}
