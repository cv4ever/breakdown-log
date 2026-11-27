package ao.ceramica.ocorrencias.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Photos live in app storage as JPEGs named by their id, at most 1600 px on the long side. */
class PhotoStore(private val context: Context) {
    private val dir = File(context.filesDir, "photos").apply { mkdirs() }
    private val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }

    fun file(id: String) = File(dir, "$id.jpg")

    /** Every stored photo, for a backup. */
    fun all(): List<File> = dir.listFiles { f -> f.extension == "jpg" }?.toList().orEmpty()

    /** A fresh file for the camera app to write into; see res/xml/file_paths.xml. */
    fun newCameraFile() = File(cameraDir, "${UUID.randomUUID()}.jpg")

    /** Shrinks, rotates upright and stores the image; returns its new photo id. */
    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = context.contentResolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("not an image")
        val rotation = context.contentResolver.openInputStream(uri).use { input ->
            input?.let { ExifInterface(it).rotationDegrees } ?: 0
        }
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height))
        val matrix = Matrix().apply { postScale(scale, scale); postRotate(rotation.toFloat()) }
        val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        file(id).outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        id
    }

    fun delete(id: String) {
        file(id).delete()
    }

    private companion object {
        const val MAX_SIDE = 1600
    }
}
