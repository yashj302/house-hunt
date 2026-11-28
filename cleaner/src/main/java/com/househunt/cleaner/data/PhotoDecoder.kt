package com.househunt.cleaner.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.househunt.cleaner.logic.dHash9x8
import com.househunt.cleaner.model.PhotoSig
import java.io.File

object PhotoDecoder {
    fun decode(path: String): PhotoSig? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val rawWidth = bounds.outWidth
        val rawHeight = bounds.outHeight
        if (rawWidth <= 1 || rawHeight <= 1) return null
        val orientation = orientationOf(path)
        val swapped = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        val width = if (swapped) rawHeight else rawWidth
        val height = if (swapped) rawWidth else rawHeight
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(rawWidth, rawHeight, 64)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = try {
            BitmapFactory.decodeFile(path, options)
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } ?: return null
        val upright = orient(decoded, orientation)
        val hash = try {
            hashOf(upright)
        } catch (_: Throwable) {
            null
        } finally {
            if (!upright.isRecycled) upright.recycle()
        }
        if (hash == null) return null
        val file = File(path)
        return PhotoSig(
            path = path,
            hash = hash,
            width = width,
            height = height,
            size = file.length(),
            modified = file.lastModified(),
        )
    }

    private fun hashOf(bitmap: Bitmap): Long {
        val scaled = if (bitmap.width == 9 && bitmap.height == 8) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        }
        val gray = IntArray(72)
        var index = 0
        for (y in 0 until 8) {
            for (x in 0 until 9) {
                gray[index++] = luminance(scaled.getPixel(x, y))
            }
        }
        if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        return dHash9x8(gray)
    }

    private fun orient(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return bitmap
        }
        return try {
            val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (turned !== bitmap && !bitmap.isRecycled) bitmap.recycle()
            turned
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun orientationOf(path: String): Int {
        return try {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= target && h / 2 >= target && sample < 64) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample
    }

    private fun luminance(pixel: Int): Int {
        val red = (pixel shr 16) and 0xFF
        val green = (pixel shr 8) and 0xFF
        val blue = pixel and 0xFF
        return (red * 30 + green * 59 + blue * 11) / 100
    }
}
