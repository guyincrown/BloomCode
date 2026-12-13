package com.bloomcode.ide.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File

/** Custom profile pictures: one small square JPEG per profile, kept in app-private storage. */
object Avatars {
    const val SIZE = 384
    fun file(ctx: Context, id: String) = File(File(ctx.filesDir, "avatars").apply { mkdirs() }, "$id.jpg")

    fun load(ctx: Context, id: String): Bitmap? = try { file(ctx, id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } } catch (_: Exception) { null }

    fun save(ctx: Context, id: String, square: Bitmap) {
        val out = if (square.width == SIZE) square else Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        val tmp = File(ctx.cacheDir, "avatar.tmp")
        tmp.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        tmp.copyTo(file(ctx, id), true); tmp.delete()
    }

    /** Decodes a picked image at a sane size (max ~2048 px) and applies its EXIF rotation. Returns null if unreadable. */
    fun decodePicked(ctx: Context, uri: Uri): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        val rot = ctx.contentResolver.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
            }
        } ?: 0f
        if (bmp != null && rot != 0f) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true) else bmp
    } catch (_: Throwable) { null }
}
