package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.SelectedMedia
import com.example.data.SourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

object MediaProcessor {
    private const val FAST_MAX_IMAGE_DIM = 1120
    private const val MAX_INLINE_BYTES = 16 * 1024 * 1024
    private const val FAST_JPEG_QUALITY = 78

    fun createCameraCaptureUri(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "captionier_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    suspend fun loadImageFromUri(
        context: Context,
        uri: Uri,
        sourceType: SourceType = SourceType.IMAGE
    ): Result<SelectedMedia> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(context, uri)
                ?: if (sourceType == SourceType.CAMERA) "Camera snapshot" else "Photo"

            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read selected image."))

            val decoded = decodeSampledBitmap(rawBytes, FAST_MAX_IMAGE_DIM)
                ?: return@withContext Result.failure(IllegalStateException("Unsupported image format."))

            val oriented = applyExifOrientation(rawBytes, decoded)
            val scaled = scaleDownIfNeeded(oriented, FAST_MAX_IMAGE_DIM)

            val jpegStream = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, FAST_JPEG_QUALITY, jpegStream)
            val compressedBytes = jpegStream.toByteArray()

            if (compressedBytes.size > MAX_INLINE_BYTES) {
                return@withContext Result.failure(IllegalStateException("Image is too large even after compression."))
            }

            Result.success(
                SelectedMedia(
                    sourceType = sourceType,
                    label = displayName.take(120),
                    mimeType = "image/jpeg",
                    bytes = compressedBytes,
                    previewBitmap = scaled
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadDocumentFromUri(
        context: Context,
        uri: Uri
    ): Result<SelectedMedia> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "application/pdf"
            if (mimeType.startsWith("image/")) {
                return@withContext loadImageFromUri(context, uri, SourceType.IMAGE)
            }

            val displayName = queryDisplayName(context, uri) ?: "Document"
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to open document."))

            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Selected document is empty."))
            }
            if (bytes.size > MAX_INLINE_BYTES) {
                return@withContext Result.failure(
                    IllegalStateException("Document exceeds 16 MB inline limit. Try a smaller PDF or screenshot.")
                )
            }

            val supportedMime = when {
                mimeType == "application/pdf" -> "application/pdf"
                mimeType.startsWith("text/") -> mimeType
                displayName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
                else -> "application/pdf"
            }

            Result.success(
                SelectedMedia(
                    sourceType = SourceType.PDF,
                    label = displayName.take(120),
                    mimeType = supportedMime,
                    bytes = bytes,
                    previewBitmap = null
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        while (largest / sampleSize > maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    private fun applyExifOrientation(bytes: ByteArray, bitmap: Bitmap): Bitmap {
        return try {
            val exif = ExifInterface(bytes.inputStream())
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
                else -> return bitmap
            }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Exception) {
            bitmap
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val newW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
