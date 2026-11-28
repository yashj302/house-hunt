package com.househunt.cleaner.logic

import com.househunt.cleaner.model.DuplicateFile
import com.househunt.cleaner.model.PhotoSig
import java.util.Locale

fun pathScore(path: String): Int {
    val norm = path.replace('\\', '/').lowercase(Locale.US)
    val name = norm.substringAfterLast('/')
    var score = when {
        "/dcim/camera/" in norm || "/dcim/100" in norm -> 1000
        "/dcim/" in norm -> 820
        "/pictures/" in norm || "/photos/" in norm -> 720
        "/documents/" in norm || "/document/" in norm -> 660
        "/movies/" in norm || "/music/" in norm || "/podcasts/" in norm -> 520
        "/download/" in norm || "/downloads/" in norm -> 280
        "whatsapp" in norm || "telegram" in norm || "/signal/" in norm -> 40
        "/cache/" in norm || "thumbnail" in norm || "/.thumb" in norm || "/sent/" in norm -> -120
        else -> 450
    }
    if (
        " copy" in name ||
        "copy." in name ||
        "(1)" in name ||
        "(2)" in name ||
        "duplicate" in name
    ) {
        score -= 90
    }
    return score
}

fun chooseKeepPath(files: List<DuplicateFile>): String {
    require(files.isNotEmpty())
    return files.sortedWith(
        compareByDescending<DuplicateFile> { pathScore(it.path) }
            .thenBy { it.modified }
            .thenBy { it.path.length },
    ).first().path
}

fun duplicateAdvice(path: String, keepPath: String): String {
    if (path == keepPath) {
        val norm = path.lowercase(Locale.US)
        return when {
            "/dcim/" in norm || "/camera/" in norm ->
                "Suggested keep. This copy sits in the camera roll, which is usually the original."
            "/pictures/" in norm ->
                "Suggested keep. Pictures is a stronger home than a chat folder or Downloads."
            "/documents/" in norm ->
                "Suggested keep. This copy is in Documents."
            else ->
                "Suggested keep. It scores as the most original copy in this set."
        }
    }
    val norm = path.lowercase(Locale.US)
    return when {
        "whatsapp" in norm || "telegram" in norm || "/sent/" in norm ->
            "Chat or sent copy. Remove it if the suggested file opens correctly."
        "/download" in norm ->
            "Download copy. Remove it if you already have the suggested file."
        "/cache/" in norm || "thumbnail" in norm ->
            "Cache or thumbnail. Safe to remove when the suggested file is the one you want."
        else ->
            "Extra copy of the same bytes. Removing it keeps the suggested file."
    }
}

fun chooseKeepPhoto(members: List<PhotoSig>): PhotoSig {
    require(members.isNotEmpty())
    return members.maxWith(
        compareBy<PhotoSig> { it.width.toLong() * it.height.toLong() }
            .thenBy { it.size }
            .thenBy { it.modified },
    )
}

fun similarAdvice(photo: PhotoSig, keep: PhotoSig): String {
    val distance = hamming(photo.hash, keep.hash)
    if (photo.path == keep.path) {
        return "Suggested keep. It has the most pixels (${photo.width}×${photo.height})."
    }
    return if (distance == 0) {
        "Same picture, likely re-saved or resized. Remove it if the suggested photo is enough."
    } else {
        "Similar shot, distance $distance of 64. Remove it if you do not need this take."
    }
}
