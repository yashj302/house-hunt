package com.househunt.cleaner.logic

import com.househunt.cleaner.model.AppInsight
import com.househunt.cleaner.model.FileKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    return if (index == 0) {
        "$bytes B"
    } else {
        String.format(Locale.US, "%.1f %s", value, units[index])
    }
}

fun formatDate(epochMillis: Long): String {
    if (epochMillis <= 0L) return "—"
    val format = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
    return format.format(Date(epochMillis))
}

fun formatAgo(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
    if (epochMillis <= 0L) return "Not in the last 6 months"
    val delta = now - epochMillis
    if (delta < 60_000L) return "Just now"
    val minutes = delta / 60_000L
    if (minutes < 60) return "$minutes min ago"
    val hours = minutes / 60
    if (hours < 24) return "${hours}h ago"
    val days = hours / 24
    if (days < 45) return "${days}d ago"
    return formatDate(epochMillis)
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0 min"
    val minutes = ms / 60_000L
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    val rem = minutes % 60
    if (hours < 48) return "${hours}h ${rem}m"
    val days = hours / 24
    return "${days}d ${hours % 24}h"
}

fun fileNameOf(path: String): String {
    val trimmed = path.trimEnd('/', '\\')
    val slash = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
    return if (slash >= 0) trimmed.substring(slash + 1) else trimmed
}

fun parentOf(path: String): String {
    val norm = path.replace('\\', '/')
    val slash = norm.lastIndexOf('/')
    return if (slash > 0) norm.substring(0, slash) else norm
}

fun fileKindOf(path: String): FileKind {
    val name = fileNameOf(path).lowercase(Locale.US)
    val ext = name.substringAfterLast('.', "")
    return when (ext) {
        "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "dng" -> FileKind.PHOTO
        "mp4", "mkv", "mov", "avi", "webm", "3gp" -> FileKind.VIDEO
        "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus" -> FileKind.AUDIO
        "pdf" -> FileKind.PDF
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "odt", "csv", "md" -> FileKind.DOCUMENT
        "zip", "rar", "7z", "tar", "gz" -> FileKind.ARCHIVE
        "apk", "apks", "xapk" -> FileKind.APK
        else -> FileKind.OTHER
    }
}

fun kindLabel(kind: FileKind): String = when (kind) {
    FileKind.PHOTO -> "Photos"
    FileKind.VIDEO -> "Video"
    FileKind.AUDIO -> "Audio"
    FileKind.PDF -> "PDF"
    FileKind.DOCUMENT -> "Documents"
    FileKind.ARCHIVE -> "Archives"
    FileKind.APK -> "Installers"
    FileKind.OTHER -> "Other"
}

fun frequencyLabel(app: AppInsight, usageGranted: Boolean = true): String {
    if (!usageGranted) return "Usage hidden"
    if (!app.hasLauncher && app.isSystem) return "System"
    if (app.lastUsed <= 0L && app.foregroundMs <= 0L) return "Not used"
    val hours = app.foregroundMs / 3_600_000.0
    return when {
        hours >= 40 -> "Very frequent"
        hours >= 6 -> "Frequent"
        hours >= 1 -> "Occasional"
        else -> "Rare"
    }
}

fun importanceLabel(importance: Int): String = when {
    importance <= 100 -> "Foreground"
    importance <= 200 -> "Visible"
    importance <= 300 -> "Service"
    importance < 400 -> "Background"
    else -> "Cached"
}

fun formatRemaining(ms: Long): String {
    if (ms < 8_000L) return "A few seconds left"
    val seconds = ms / 1000L
    if (seconds < 60L) return "About ${seconds}s left"
    val minutes = seconds / 60L
    if (minutes < 60L) return "About $minutes min left"
    return "About ${minutes / 60}h ${minutes % 60}m left"
}
