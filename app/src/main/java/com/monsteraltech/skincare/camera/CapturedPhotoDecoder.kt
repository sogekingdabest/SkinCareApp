package com.monsteraltech.skincare.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.monsteraltech.skincare.di.IoDispatcher
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The caller owns the returned bitmap. Cancellation before delivery releases it here. */
interface CapturedPhotoDecoder {
    suspend fun decode(path: String, isFrontCamera: Boolean): Bitmap?
}

class FileCapturedPhotoDecoder @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : CapturedPhotoDecoder {
    override suspend fun decode(path: String, isFrontCamera: Boolean): Bitmap? {
        var owned: Bitmap? = null
        try {
            return withContext(ioDispatcher) {
                val decoded = BitmapFactory.decodeFile(path) ?: return@withContext null
                owned = decoded
                currentCoroutineContext().ensureActive()
                uprightMatrix(path, isFrontCamera)?.let { matrix ->
                    val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                    owned = upright
                    if (upright !== decoded) decoded.recycle()
                }
                currentCoroutineContext().ensureActive()
                owned
            }
        } catch (error: Exception) {
            owned?.recycle()
            throw error
        }
    }

    /**
     * Endereza la foto: muchas cámaras la guardan tumbada y solo anotan el giro. La frontal además se
     * refleja, para que quede como se veía en pantalla. Null si ya está como tiene que estar.
     */
    private fun uprightMatrix(path: String, isFrontCamera: Boolean): Matrix? {
        val exif = try { ExifInterface(path) } catch (_: IOException) { null }
        val degrees = exif?.rotationDegrees ?: 0
        val flipped = exif?.isFlipped ?: false
        if (degrees == 0 && flipped == isFrontCamera) return null
        return Matrix().apply {
            if (flipped) postScale(-1f, 1f)
            postRotate(degrees.toFloat())
            if (isFrontCamera) postScale(-1f, 1f)
        }
    }
}
