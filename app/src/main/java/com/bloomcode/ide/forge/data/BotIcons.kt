package com.bloomcode.ide.forge.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/** Bot avatars: a picked picture (cropped square, 256px) or, without one, a letter on a colour. */
object BotIcons {
    val Palette = listOf(0x5865F2, 0x3BA55D, 0xED4245, 0xF0B232, 0xEB459E, 0x00A8FC, 0x9B59B6, 0x1ABC9C)

    private fun dir(ctx: Context) = File(ctx.filesDir, "icons").also { it.mkdirs() }
    fun file(ctx: Context, name: String): File = File(dir(ctx), name)

    /** The avatar colour: the one chosen in project settings, otherwise one derived from the bot's name. */
    fun colorOf(bot: Bot?): Int {
        if (bot == null) return Palette[0]
        if (bot.iconColor != 0) return bot.iconColor and 0xFFFFFF
        return Palette[(bot.displayBotName.hashCode() and 0x7FFFFFFF) % Palette.size]
    }

    /** Decodes, centre-crops and stores the picked image. Returns the stored file name, or null when it can't be read. */
    fun save(ctx: Context, botId: String, uri: Uri): String? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 512 && bounds.outHeight / (sample * 2) >= 512) sample *= 2
        val src = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        if (src == null) null else {
            val side = minOf(src.width, src.height)
            val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val out = Bitmap.createScaledBitmap(square, 256, 256, true)
            val name = "${botId}_${System.currentTimeMillis()}.png"
            FileOutputStream(file(ctx, name)).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
            name
        }
    } catch (_: Exception) { null }

    fun delete(ctx: Context, name: String) { if (name.isNotEmpty()) file(ctx, name).delete() }
}
