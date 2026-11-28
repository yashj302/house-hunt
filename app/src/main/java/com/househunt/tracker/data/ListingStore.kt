package com.househunt.tracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ListingStore(context: Context) {
    private val root = File(context.filesDir, "househunt").apply { mkdirs() }
    private val photoDir = File(root, "photos").apply { mkdirs() }
    private val listingFile = File(root, "listings.json")
    private val resolver = context.contentResolver

    fun load(): List<Listing> {
        if (!listingFile.exists()) return emptyList()
        val text = listingFile.readText()
        if (text.isBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (index in 0 until array.length()) {
                add(fromJson(array.getJSONObject(index)))
            }
        }
    }

    fun save(listings: List<Listing>) {
        val array = JSONArray()
        listings.forEach { array.put(toJson(it)) }
        listingFile.writeText(array.toString())
    }

    fun photoFile(name: String?): File? {
        if (name.isNullOrBlank() || !SAFE_NAME.matches(name)) return null
        return File(photoDir, name)
    }

    fun deletePhoto(name: String?) {
        photoFile(name)?.takeIf { it.exists() }?.delete()
    }

    fun deleteUnreferenced(listings: List<Listing>) {
        val used = listings.flatMap { listOfNotNull(it.photo1, it.photo2) }.toSet()
        photoDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in used) file.delete()
        }
    }

    fun importPhoto(uri: Uri): String {
        val temp = File.createTempFile("pick", ".img", root)
        try {
            resolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Could not read that photo." }
                copyLimited(input, temp.outputStream(), MAX_PHOTO_BYTES)
            }
            return importPhoto(temp)
        } finally {
            temp.delete()
        }
    }

    fun importPhoto(source: File, latitude: Double? = null, longitude: Double? = null): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            error("Could not read that photo.")
        }
        var sample = 1
        while (bounds.outWidth / sample > 3200 || bounds.outHeight / sample > 3200) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeFile(
            source.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: error("Could not read that photo.")
        val rotated = applyExif(source, decoded)
        val scaled = scaleDown(rotated, 1600)
        val name = "${UUID.randomUUID()}.jpg"
        val saved = File(photoDir, name)
        saved.outputStream().use { out ->
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)) {
                error("Could not save that photo.")
            }
        }
        if (latitude != null && longitude != null &&
            ListingLogic.validLatitude(latitude) && ListingLogic.validLongitude(longitude)
        ) {
            runCatching {
                ExifInterface(saved.absolutePath).apply {
                    setLatLong(latitude, longitude)
                    saveAttributes()
                }
            }
        }
        if (scaled !== rotated) scaled.recycle()
        if (rotated !== decoded) rotated.recycle()
        decoded.recycle()
        return name
    }

    fun writeBackup(listings: List<Listing>, output: OutputStream) {
        ZipOutputStream(output).use { zip ->
            val rootJson = JSONObject()
                .put("version", 1)
                .put("app", APP_ID)
                .put("exportedAt", System.currentTimeMillis())
            val array = JSONArray()
            listings.forEach { array.put(toJson(it)) }
            rootJson.put("listings", array)
            zip.putNextEntry(ZipEntry("listings.json"))
            zip.write(rootJson.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            listings.flatMap { listOfNotNull(it.photo1, it.photo2) }
                .distinct()
                .forEach { name ->
                    val file = photoFile(name) ?: return@forEach
                    if (!file.exists()) return@forEach
                    zip.putNextEntry(ZipEntry("photos/$name"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
        }
    }

    fun readBackup(uri: Uri): BackupPayload {
        val tempDir = File(root, "import-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            resolver.openInputStream(uri).use { raw ->
                requireNotNull(raw) { "Could not open that backup." }
                ZipInputStream(raw).use { zip ->
                    var listingsJson: String? = null
                    var photoCount = 0
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val name = entry.name.replace('\\', '/')
                        if (entry.isDirectory) {
                            zip.closeEntry()
                            continue
                        }
                        when {
                            name == "listings.json" -> {
                                listingsJson = readLimited(zip, MAX_JSON_BYTES).toString(Charsets.UTF_8)
                            }
                            name.startsWith("photos/") -> {
                                val fileName = name.removePrefix("photos/")
                                if (!SAFE_NAME.matches(fileName) || fileName.contains('/')) {
                                    error("This backup contains an unexpected file.")
                                }
                                photoCount += 1
                                if (photoCount > MAX_PHOTOS) error("This backup has too many photos.")
                                val dest = File(tempDir, fileName)
                                dest.outputStream().use { copyLimited(zip, it, MAX_PHOTO_BYTES) }
                            }
                        }
                        zip.closeEntry()
                    }
                    val json = listingsJson ?: error("This file is not a House Hunt backup.")
                    return BackupPayload(tempDir, parseBackup(json))
                }
            }
        } catch (error: Throwable) {
            tempDir.deleteRecursively()
            throw error
        }
    }

    fun adoptPhoto(tempFile: File): String? {
        if (!tempFile.exists()) return null
        val name = "${UUID.randomUUID()}.jpg"
        tempFile.copyTo(File(photoDir, name), overwrite = true)
        return name
    }

    private fun parseBackup(json: String): List<Listing> {
        val root = JSONObject(json)
        val app = root.optString("app")
        if (app != APP_ID || !root.has("listings")) {
            error("This file is not a House Hunt backup.")
        }
        val array = root.getJSONArray("listings")
        if (array.length() > MAX_LISTINGS) error("This backup has too many listings.")
        return buildList {
            for (index in 0 until array.length()) {
                val listing = fromJson(array.getJSONObject(index))
                if (listing.buildingName.isBlank()) continue
                if (listing.monthlyRent < 0) continue
                add(listing)
            }
        }
    }

    private fun toJson(listing: Listing): JSONObject = JSONObject()
        .put("id", listing.id)
        .put("buildingName", listing.buildingName)
        .put("description", listing.description)
        .put("monthlyRent", listing.monthlyRent)
        .put("currency", listing.currency)
        .put("contact", listing.contact)
        .put("photo1", listing.photo1 ?: JSONObject.NULL)
        .put("photo2", listing.photo2 ?: JSONObject.NULL)
        .put("latitude", listing.latitude ?: JSONObject.NULL)
        .put("longitude", listing.longitude ?: JSONObject.NULL)
        .put("shortlisted", listing.shortlisted)
        .put("contacted", listing.contacted)
        .put("visited", listing.visited)
        .put("notes", listing.notes)
        .put("createdAt", listing.createdAt)
        .put("updatedAt", listing.updatedAt)

    private fun fromJson(json: JSONObject): Listing = Listing(
        id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
        buildingName = json.optString("buildingName"),
        description = json.optString("description"),
        monthlyRent = json.optDoubleOrNull("monthlyRent") ?: 0.0,
        currency = json.optString("currency").ifBlank { DEFAULT_CURRENCY }.uppercase().take(8),
        contact = json.optString("contact"),
        photo1 = json.optStringOrNull("photo1"),
        photo2 = json.optStringOrNull("photo2"),
        latitude = json.optDoubleOrNull("latitude")?.takeIf { ListingLogic.validLatitude(it) },
        longitude = json.optDoubleOrNull("longitude")?.takeIf { ListingLogic.validLongitude(it) },
        shortlisted = json.optBoolean("shortlisted", false),
        contacted = json.optBoolean("contacted", false),
        visited = json.optBoolean("visited", false),
        notes = json.optString("notes"),
        createdAt = json.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = json.optLong("updatedAt", System.currentTimeMillis()),
    )

    private fun applyExif(source: File, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(source.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / longest
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun copyLimited(input: InputStream, output: OutputStream, limit: Long) {
        output.use {
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) error("This backup is too large to import.")
                it.write(buffer, 0, read)
            }
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val buffer = ByteArray(8192)
        val output = java.io.ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) error("This backup is too large to import.")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull()
            else -> null
        }
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).ifBlank { null }
    }

    companion object {
        private const val APP_ID = "house-hunt"
        private const val MAX_PHOTO_BYTES = 20L * 1024L * 1024L
        private const val MAX_JSON_BYTES = 5 * 1024 * 1024
        private const val MAX_LISTINGS = 500
        private const val MAX_PHOTOS = 1000
        private val SAFE_NAME = Regex("[A-Za-z0-9._-]{1,80}")
    }
}

class BackupPayload(
    private val directory: File,
    val listings: List<Listing>,
) {
    fun photoFile(name: String?): File? {
        if (name.isNullOrBlank()) return null
        val file = File(directory, name)
        return file.takeIf { it.isFile }
    }

    fun cleanup() {
        directory.deleteRecursively()
    }
}
