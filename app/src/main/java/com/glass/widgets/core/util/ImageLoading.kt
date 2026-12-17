package com.glass.widgets.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.InputStream
import java.util.UUID

/** Chargement d'images économe en mémoire (indispensable pour RemoteViews). */
object ImageLoading {
    private fun open(context: Context, source: String): InputStream? = runCatching {
        if (source.startsWith("content://") || source.startsWith("file://") || source.startsWith("android.resource://"))
            context.contentResolver.openInputStream(Uri.parse(source))
        else File(source).takeIf { it.exists() }?.inputStream()
    }.getOrNull()

    /** Décode [source] (chemin ou URI) en limitant le plus grand côté à [maxSide] px, en respectant l'orientation EXIF. */
    fun decodeSampled(context: Context, source: String?, maxSide: Int = 720): Bitmap? {
        if (source.isNullOrBlank()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open(context, source)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSide || bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = open(context, source)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            val rotation = open(context, source)?.use { ExifInterface(it).rotationDegrees } ?: 0
            val rotated = if (rotation != 0) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true) else bmp
            val scale = maxSide.toFloat() / maxOf(rotated.width, rotated.height)
            if (scale < 1f) Bitmap.createScaledBitmap(rotated, (rotated.width * scale).toInt().coerceAtLeast(1), (rotated.height * scale).toInt().coerceAtLeast(1), true) else rotated
        }.getOrNull()
    }

    /**
     * Copie une image choisie par l'utilisateur dans le stockage privé de l'app (réduite à [maxSide]).
     * Évite de dépendre d'une permission d'URI qui pourrait expirer après redémarrage.
     * @return chemin absolu du fichier copié, ou null.
     */
    fun importToPrivateStorage(context: Context, uri: Uri, folder: String, maxSide: Int = 1440): String? {
        val bmp = decodeSampled(context, uri.toString(), maxSide) ?: return null
        val dir = File(context.filesDir, folder).apply { mkdirs() }
        val file = File(dir, UUID.randomUUID().toString() + ".jpg")
        return runCatching {
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            file.absolutePath
        }.getOrNull()
    }

    fun deletePrivate(path: String?) {
        if (path != null && !path.contains("://")) runCatching { File(path).delete() }
    }
}
