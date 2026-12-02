package com.eschedule.app.data.scan

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * Shrinks a photo before it is uploaded: decode, straighten, scale the long edge down to
 * [MAX_EDGE] pixels and re-encode as JPEG. A 12 MP phone photo (3–6 MB) comes out around
 * 300–800 KB, which is plenty to read printed text and keeps uploads quick on mobile data.
 *
 * The input can be a JPEG (from the camera) or a HEIC/HEIF picture (gallery, API 28+); the output
 * is always JPEG, so whatever the source, the upload size is decided here.
 */
object ImageCompressor {
    const val MAX_EDGE = 2000
    const val QUALITY = 85

    /** Largest picked file we will read into memory (a big phone photo is 5–15 MB). */
    private const val MAX_PICKED_BYTES = 40 * 1024 * 1024

    /** Long edge of the on-screen preview of the captured photo. */
    const val PREVIEW_EDGE = 1200

    /**
     * @param rotationDegrees clockwise turn needed to make the picture upright when the caller knows
     *   it (the camera does); null reads the file's own EXIF orientation instead (gallery files).
     * @throws ScanException when the bytes aren't a picture we can read.
     */
    fun compress(source: ByteArray, rotationDegrees: Int? = null): ByteArray {
        val decoded = decode(source) ?: throw ScanException(
            ScanException.Kind.BadImage,
            "That picture couldn't be read. Try taking the photo again.",
        )
        val turn = rotationDegrees ?: exifRotation(source)
        var bitmap = decoded
        try {
            bitmap = scaleAndRotate(decoded, turn)
            // JPEG has no transparency: a see-through PNG would turn black, so put it on white first.
            if (bitmap.hasAlpha()) {
                val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) }
                if (bitmap !== decoded) bitmap.recycle()
                bitmap = flat
            }
            val out = ByteArrayOutputStream(256 * 1024)
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)) {
                throw ScanException(ScanException.Kind.BadImage, "That picture couldn't be prepared for upload.")
            }
            return out.toByteArray()
        } finally {
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
        }
    }

    /**
     * A picture the user picked from their gallery or files (JPEG, PNG, WebP, HEIC…): read it, then
     * shrink and convert it like [compress]. Doing this right when it is picked means a 15 MB original
     * never has to be held on to, retried with, or uploaded.
     * @throws ScanException when the file can't be opened, is too big, or isn't a picture we can read.
     */
    fun compress(resolver: ContentResolver, uri: Uri): ByteArray {
        val unreadable = ScanException(ScanException.Kind.BadImage, "That picture couldn't be opened. Try another one.")
        val bytes = try {
            resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream(1024 * 1024)
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_PICKED_BYTES) {
                        throw ScanException(ScanException.Kind.BadImage, "That picture is too large. Pick a smaller one.")
                    }
                }
                out.toByteArray()
            }
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        } ?: throw unreadable
        return compress(bytes, rotationDegrees = null)
    }

    /**
     * A small, upright copy of the photo for showing on screen (the frozen frame while it is being
     * read). Returns null when the bytes can't be decoded; the caller just skips the preview then.
     */
    fun preview(source: ByteArray, rotationDegrees: Int? = null, maxEdge: Int = PREVIEW_EDGE): Bitmap? {
        val decoded = decode(source, maxEdge) ?: return null
        val turn = rotationDegrees ?: exifRotation(source)
        return try {
            val upright = scaleAndRotate(decoded, turn, maxEdge)
            if (upright !== decoded) decoded.recycle()
            upright
        } catch (e: OutOfMemoryError) {
            decoded.recycle()
            null
        }
    }

    private fun decode(source: ByteArray, maxEdge: Int = MAX_EDGE): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(source, 0, source.size, bounds)

        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            // Decode at 1/2, 1/4, … size while the result still has at least maxEdge on the long side.
            var sample = 1
            val longEdge = max(bounds.outWidth, bounds.outHeight)
            while (longEdge / (sample * 2) >= maxEdge) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(source, 0, source.size, options)?.let { return it }
        }

        // BitmapFactory can't read HEIC before API 28; ImageDecoder is the fallback on newer phones.
        if (Build.VERSION.SDK_INT >= 28) {
            return runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(source))) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val edge = max(info.size.width, info.size.height)
                    if (edge > maxEdge) {
                        val scale = maxEdge.toFloat() / edge
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                }
            }.getOrNull()
        }
        return null
    }

    private fun scaleAndRotate(bitmap: Bitmap, rotationDegrees: Int, maxEdge: Int = MAX_EDGE): Bitmap {
        val edge = max(bitmap.width, bitmap.height)
        val scale = if (edge > maxEdge) maxEdge.toFloat() / edge else 1f
        val turn = ((rotationDegrees % 360) + 360) % 360
        if (scale == 1f && turn == 0) return bitmap
        val matrix = Matrix().apply {
            if (scale != 1f) postScale(scale, scale)
            if (turn != 0) postRotate(turn.toFloat())
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun exifRotation(source: ByteArray): Int = runCatching {
        val orientation = ExifInterface(ByteArrayInputStream(source))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)
}
