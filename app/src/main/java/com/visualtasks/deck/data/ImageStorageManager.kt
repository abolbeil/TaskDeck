package com.visualtasks.deck.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import com.visualtasks.deck.util.SafeLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Owns every task image on disk.
 *
 * Security
 * - Photos picked with the Android Photo Picker are decoded and **re-encoded** (which also drops
 *   EXIF/GPS metadata) into app-private `filesDir/task_images/` under random UUID names.
 *   The original content URI is never persisted.
 * - Only names matching [NAME_PATTERN] are ever resolved to files, so a tampered database row
 *   cannot be used for path traversal.
 *
 * Memory
 * - Decoding always downsamples at decode time (ImageDecoder target size / BitmapFactory
 *   inSampleSize) so a 50 MP photo never materialises at full resolution.
 * - Card images are capped at [MAX_CARD_PX]; widget thumbnails at [MAX_THUMB_PX] and decoded as
 *   RGB_565 (≤ 360×360×2 ≈ 253 KB) to stay far below the 1 MB RemoteViews binder limit.
 * - Intermediate bitmaps are recycled as soon as they are written.
 */
class ImageStorageManager(context: Context) {

    private val appContext = context.applicationContext
    private val imageDir: File by lazy {
        File(appContext.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }
    }

    /** Small in-app display cache, sized in bytes (1/16 of the heap, max 24 MB). */
    private val displayCache = object : LruCache<String, Bitmap>(cacheSizeBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    data class StoredImage(val imageName: String, val thumbName: String)

    /**
     * Imports a user-picked image. Runs entirely on [Dispatchers.IO].
     * @throws IOException if the URI is not a readable image.
     */
    suspend fun importFromUri(uri: Uri): StoredImage = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw IOException("Unsupported URI scheme")
        val mime = appContext.contentResolver.getType(uri)
        if (mime != null && !mime.startsWith("image/")) throw IOException("Not an image")

        val imageName = newFileName()
        val thumbName = newFileName()
        val full = decodeBounded(uri, MAX_CARD_PX)
        try {
            writeJpeg(full, imageName, CARD_JPEG_QUALITY)
            val thumb = scaleToFit(full, MAX_THUMB_PX)
            try {
                writeJpeg(thumb, thumbName, THUMB_JPEG_QUALITY)
            } finally {
                if (thumb !== full) thumb.recycle()
            }
            StoredImage(imageName, thumbName)
        } catch (e: Exception) {
            deleteImages(imageName, thumbName)
            throw if (e is IOException) e else IOException("Image import failed")
        } finally {
            full.recycle()
        }
    }

    /**
     * Imports an image file extracted from a backup. The file is never trusted or kept: it is
     * decoded with bounds (≤ [MAX_CARD_PX]) and re-encoded under fresh UUID names, exactly like a
     * Photo Picker import. Returns null if the file is not a decodable image.
     */
    suspend fun importFromFile(file: File): StoredImage? = withContext(Dispatchers.IO) {
        val full = decodeFileBounded(file, MAX_CARD_PX, Bitmap.Config.ARGB_8888) ?: return@withContext null
        val imageName = newFileName()
        val thumbName = newFileName()
        try {
            writeJpeg(full, imageName, CARD_JPEG_QUALITY)
            val thumb = scaleToFit(full, MAX_THUMB_PX)
            try {
                writeJpeg(thumb, thumbName, THUMB_JPEG_QUALITY)
            } finally {
                if (thumb !== full) thumb.recycle()
            }
            StoredImage(imageName, thumbName)
        } catch (_: Exception) {
            deleteImages(imageName, thumbName)
            null
        } finally {
            full.recycle()
        }
    }

    /** Downsampled preview of a not-yet-imported picker URI (for the editor sheet). */
    suspend fun decodePreview(uri: Uri, maxPx: Int = PREVIEW_PX): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { decodeBounded(uri, maxPx) }.getOrNull()
    }

    /** Loads a stored card image for in-app display (bounded, cached). */
    suspend fun loadForDisplay(name: String, maxPx: Int = MAX_CARD_PX): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "$name@$maxPx"
        displayCache.get(cacheKey)?.let { return@withContext it }
        val file = fileFor(name) ?: return@withContext null
        decodeFileBounded(file, maxPx, Bitmap.Config.ARGB_8888)?.also { displayCache.put(cacheKey, it) }
    }

    /**
     * Full-bleed widget background: decoded from the card image (fallback: thumbnail) at most
     * [MAX_WIDGET_HERO_PX] on the long side as RGB_565, hard-capped at [MAX_WIDGET_HERO_BYTES]
     * (≈ 450 KB). Exactly one such bitmap is placed in the RemoteViews; Android's RemoteViews
     * bitmap cache shares it across the widget's size variants, keeping the payload far below the
     * 1 MB binder limit.
     */
    suspend fun loadWidgetHero(
        imageName: String?,
        thumbName: String?,
        maxPx: Int = MAX_WIDGET_HERO_PX,
        maxBytes: Int = MAX_WIDGET_HERO_BYTES,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val file = listOfNotNull(imageName, thumbName).firstNotNullOfOrNull { name -> fileFor(name)?.takeIf { it.exists() } }
            ?: return@withContext null
        var bmp = decodeFileBounded(file, maxPx, Bitmap.Config.RGB_565) ?: return@withContext null
        while (bmp.allocationByteCount > maxBytes && maxOf(bmp.width, bmp.height) > 64) {
            val smaller = scaleToFit(bmp, (maxOf(bmp.width, bmp.height) * 3) / 4)
            if (smaller !== bmp) bmp.recycle()
            bmp = smaller
        }
        bmp
    }

    /** Deletes the given image files (null/invalid names are ignored). */
    suspend fun deleteImages(vararg names: String?) = withContext(Dispatchers.IO) {
        names.forEach { name ->
            if (name == null) return@forEach
            displayCache.snapshot().keys.filter { it.startsWith("$name@") }.forEach { displayCache.remove(it) }
            fileFor(name)?.let { if (it.exists() && !it.delete()) SafeLog.w(TAG, "Could not delete image file") }
        }
    }

    /**
     * Removes files no task references any more (and abandoned temp files). Files younger than
     * [ORPHAN_GRACE_MS] are kept so an import that has written its files but not yet committed
     * its database row is never raced.
     * @return number of files deleted.
     */
    suspend fun pruneOrphans(referencedNames: Set<String>, nowMillis: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) {
            val files = imageDir.listFiles() ?: return@withContext 0
            var deleted = 0
            for (file in files) {
                if (!file.isFile) continue
                val old = nowMillis - file.lastModified() > ORPHAN_GRACE_MS
                val orphan = file.name !in referencedNames
                if (old && orphan && file.delete()) deleted++
            }
            deleted
        }

    fun fileFor(name: String): File? {
        if (!NAME_PATTERN.matches(name)) return null
        val file = File(imageDir, name)
        // Defence in depth: the canonical path must stay inside the image directory.
        return if (file.canonicalFile.parentFile == imageDir.canonicalFile) file else null
    }

    // ---------------------------------------------------------------------------------------

    private fun newFileName(): String = UUID.randomUUID().toString() + ".jpg"

    private fun decodeBounded(uri: Uri, maxPx: Int): Bitmap {
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(uri, maxPx)
        } else {
            decodeWithBitmapFactory(uri, maxPx)
        }
        val fitted = scaleToFit(decoded, maxPx)
        if (fitted !== decoded) decoded.recycle()
        return fitted
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(uri: Uri, maxPx: Int): Bitmap {
        val source = ImageDecoder.createSource(appContext.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            if (w <= 0 || h <= 0) throw IOException("Invalid image bounds")
            val scale = minOf(1f, maxPx.toFloat() / max(w, h))
            decoder.setTargetSize(max(1, (w * scale).roundToInt()), max(1, (h * scale).roundToInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // needed for compress(); no GPU memory
            decoder.isMutableRequired = false
            decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
        }
    }

    private fun decodeWithBitmapFactory(uri: Uri, maxPx: Int): Bitmap {
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("Cannot open image")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image bounds")

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IOException("Cannot decode image")

        // BitmapFactory ignores EXIF orientation; apply it so photos are upright.
        val rotation = resolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        if (rotation == 0f) return bitmap
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation) }, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun decodeFileBounded(file: File, maxPx: Int, config: Bitmap.Config): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxPx)
            inPreferredConfig = config
        }
        val decoded = BitmapFactory.decodeFile(file.path, opts) ?: return null
        val fitted = scaleToFit(decoded, maxPx)
        if (fitted !== decoded) decoded.recycle()
        return fitted
    }

    private fun writeJpeg(bitmap: Bitmap, name: String, quality: Int) {
        val target = fileFor(name) ?: throw IOException("Invalid file name")
        val tmp = File(imageDir, "$name.tmp")
        val opaque = if (bitmap.hasAlpha()) flattenOnWhite(bitmap) else bitmap
        try {
            FileOutputStream(tmp).use { out ->
                if (!opaque.compress(Bitmap.CompressFormat.JPEG, quality, out)) throw IOException("Encode failed")
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) throw IOException("Rename failed")
        } finally {
            if (opaque !== bitmap) opaque.recycle()
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun flattenOnWhite(src: Bitmap): Bitmap {
        val out = createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    companion object {
        private const val TAG = "ImageStorage"
        const val DIR_NAME = "task_images"
        const val MAX_CARD_PX = 800
        const val MAX_THUMB_PX = 360
        const val PREVIEW_PX = 600
        const val MAX_WIDGET_HERO_PX = 480
        const val MAX_WIDGET_HERO_BYTES = 480 * 480 * 2
        private const val CARD_JPEG_QUALITY = 85
        private const val THUMB_JPEG_QUALITY = 78
        private const val ORPHAN_GRACE_MS = 10 * 60 * 1000L

        val NAME_PATTERN = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg$")

        /** Largest power-of-two sample size that keeps both sides >= [maxPx]. */
        fun sampleSizeFor(width: Int, height: Int, maxPx: Int): Int {
            var sample = 1
            var w = width
            var h = height
            while (w / 2 >= maxPx && h / 2 >= maxPx) {
                w /= 2
                h /= 2
                sample *= 2
            }
            // Guard against extreme aspect ratios still being huge on the long side.
            while (max(w, h) > maxPx * 4) {
                w /= 2
                h /= 2
                sample *= 2
            }
            return sample
        }

        fun scaleToFit(src: Bitmap, maxPx: Int): Bitmap {
            val longest = max(src.width, src.height)
            if (longest <= maxPx) return src
            val scale = maxPx.toFloat() / longest
            return src.scale(
                max(1, (src.width * scale).roundToInt()),
                max(1, (src.height * scale).roundToInt()),
                filter = true,
            )
        }

        private fun cacheSizeBytes(): Int {
            val maxHeap = Runtime.getRuntime().maxMemory()
            return minOf(maxHeap / 16, 24L * 1024 * 1024).toInt()
        }
    }
}
