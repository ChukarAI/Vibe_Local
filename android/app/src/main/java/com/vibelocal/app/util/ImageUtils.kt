package com.vibelocal.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * Downscales an image picked from the gallery to a JPEG data URL suitable
 * for a multimodal chat turn (max 1024 px on the long edge, quality 85).
 * The EXIF orientation is applied, so a portrait photo does not arrive
 * sideways at the model. Returns null when the image cannot be decoded.
 */
fun imageToDataUrl(context: Context, uri: Uri, maxDim: Int = 1024): String? {
    return try {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        var sample = 1
        while (width / sample > maxDim || height / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val bitmap = decoded.oriented(resolver, uri) ?: decoded
        if (bitmap !== decoded) decoded.recycle()
        val out = ByteArrayOutputStream()
        val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        runCatching { bitmap.recycle() }
        if (!ok) return null
        val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        "data:image/jpeg;base64,$base64"
    } catch (_: Exception) {
        null
    }
}

/**
 * Rotates [this] bitmap per its EXIF orientation tag (phone photos are
 * usually stored landscape with a 90° tag). Returns the same bitmap when
 * no rotation is needed, or a new one; the caller recycles the original
 * when they differ. Null when the orientation cannot be read.
 */
private fun Bitmap.oriented(resolver: android.content.ContentResolver, uri: Uri): Bitmap? {
    val degrees = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            when (ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }
    }.getOrNull() ?: return null
    if (degrees == 0f) return this
    val matrix = Matrix().apply { postRotate(degrees) }
    return runCatching {
        Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    }.getOrNull()
}
