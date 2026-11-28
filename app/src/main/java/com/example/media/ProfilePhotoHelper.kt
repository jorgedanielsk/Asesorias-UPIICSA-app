package com.example.media

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import android.util.Log
import android.util.LruCache
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.min

object ProfilePhotoHelper {
    private const val TAG = "ProfilePhotoHelper"
    private const val DEFAULT_TARGET_SIZE_PX = 320
    private const val DEFAULT_JPEG_QUALITY = 78

    private val bitmapCache = object : LruCache<String, Bitmap>(24) {}

    private val imageHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun hasCameraPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun openAppSettings(context: Context) {
        try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not open app settings", e)
        }
    }

    fun createTempCameraImageUri(context: Context): Uri {
        val photosDir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
        // Clean stale temporary captures older than 1 hour
        val cutoff = System.currentTimeMillis() - 60L * 60L * 1000L
        photosDir.listFiles()?.forEach { oldFile ->
            if (oldFile.lastModified() in 1 until cutoff) {
                runCatching { oldFile.delete() }
            }
        }
        val photoFile = File(photosDir, "profile_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
    }

    suspend fun compressUriToDataUri(
        context: Context,
        uri: Uri,
        targetSizePx: Int = DEFAULT_TARGET_SIZE_PX,
        jpegQuality: Int = DEFAULT_JPEG_QUALITY
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val decoded = decodeOrientedBitmap(context, uri, targetSizePx)
                ?: return@withContext Result.failure(
                    IllegalStateException("No se pudo leer la imagen seleccionada.")
                )

            val square = centerCropSquare(decoded)
            val resized = if (square.width > targetSizePx || square.height > targetSizePx) {
                Bitmap.createScaledBitmap(square, targetSizePx, targetSizePx, true)
            } else {
                square
            }

            val outStream = ByteArrayOutputStream()
            val compressedOk = resized.compress(Bitmap.CompressFormat.JPEG, jpegQuality, outStream)
            val jpegBytes = outStream.toByteArray()

            if (square !== resized && !square.isRecycled) square.recycle()
            if (decoded !== square && decoded !== resized && !decoded.isRecycled) decoded.recycle()

            if (!compressedOk || jpegBytes.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No se pudo comprimir la imagen seleccionada.")
                )
            }

            val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            val dataUri = "data:image/jpeg;base64,$base64"
            if (!resized.isRecycled) {
                bitmapCache.put(dataUri.hashCode().toString(), resized)
            }
            Log.i(TAG, "Profile photo compressed successfully (${jpegBytes.size} bytes)")
            Result.success(dataUri)
        } catch (e: Exception) {
            Log.e(TAG, "Error compressing image URI", e)
            Result.failure(IllegalStateException("No se pudo procesar la imagen seleccionada.", e))
        }
    }

    private fun decodeOrientedBitmap(
        context: Context,
        uri: Uri,
        targetSizePx: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val rawW = info.size.width
                    val rawH = info.size.height
                    var sampleSize = 1
                    while ((rawW / sampleSize) > targetSizePx * 2 && (rawH / sampleSize) > targetSizePx * 2) {
                        sampleSize *= 2
                    }
                    if (sampleSize > 1) {
                        decoder.setTargetSampleSize(sampleSize)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "ImageDecoder failed; falling back to BitmapFactory", e)
            }
        }
        return decodeWithBitmapFactory(context, uri, targetSizePx)
    }

    private fun decodeWithBitmapFactory(
        context: Context,
        uri: Uri,
        targetSizePx: Int
    ): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        val boundsStream = context.contentResolver.openInputStream(uri) ?: return null
        boundsStream.use { stream ->
            // Note: decodeStream always returns null when inJustDecodeBounds == true.
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }

        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) {
            // Fallback single-pass decode if provider stream did not report bounds cleanly
            val fallbackBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null
            val oriented = applyExifOrientation(context, uri, fallbackBitmap)
            if (oriented !== fallbackBitmap && !fallbackBitmap.isRecycled) {
                fallbackBitmap.recycle()
            }
            return oriented
        }

        var sampleSize = 1
        while ((rawWidth / sampleSize) > targetSizePx * 2 && (rawHeight / sampleSize) > targetSizePx * 2) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val oriented = applyExifOrientation(context, uri, decoded)
        if (oriented !== decoded && !decoded.isRecycled) {
            decoded.recycle()
        }
        return oriented
    }

    suspend fun loadAvatarBitmap(photoUrl: String): Bitmap? {
        val clean = photoUrl.trim()
        if (clean.isEmpty()) return null
        val cacheKey = clean.hashCode().toString()
        bitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }

        return withContext(Dispatchers.IO) {
            try {
                val bitmap = when {
                    clean.startsWith("data:image", ignoreCase = true) -> decodeDataUriSync(clean)
                    clean.startsWith("http://", ignoreCase = true) ||
                        clean.startsWith("https://", ignoreCase = true) -> downloadRemoteBitmap(clean)
                    else -> decodeRawBase64Sync(clean)
                }
                if (bitmap != null && !bitmap.isRecycled) {
                    bitmapCache.put(cacheKey, bitmap)
                }
                bitmap
            } catch (e: Exception) {
                Log.w(TAG, "Failed to decode avatar image", e)
                null
            }
        }
    }

    fun getCachedBitmap(photoUrl: String): Bitmap? {
        val clean = photoUrl.trim()
        if (clean.isEmpty()) return null
        return bitmapCache.get(clean.hashCode().toString())?.takeIf { !it.isRecycled }
    }

    private fun decodeDataUriSync(dataUri: String): Bitmap? {
        val commaIndex = dataUri.indexOf(',')
        if (commaIndex <= 0 || commaIndex >= dataUri.lastIndex) return null
        val base64Part = dataUri.substring(commaIndex + 1)
        return decodeRawBase64Sync(base64Part)
    }

    private fun decodeRawBase64Sync(base64: String): Bitmap? {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        if (bytes.isEmpty()) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun downloadRemoteBitmap(url: String): Bitmap? {
        val request = Request.Builder().url(url).get().build()
        imageHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val bytes = response.body?.bytes() ?: return null
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }

        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Exception) {
            bitmap
        }
    }

    private fun centerCropSquare(bitmap: Bitmap): Bitmap {
        val size = min(bitmap.width, bitmap.height)
        if (size <= 0 || (bitmap.width == size && bitmap.height == size)) return bitmap
        val x = (bitmap.width - size) / 2
        val y = (bitmap.height - size) / 2
        return Bitmap.createBitmap(bitmap, x, y, size, size)
    }
}
