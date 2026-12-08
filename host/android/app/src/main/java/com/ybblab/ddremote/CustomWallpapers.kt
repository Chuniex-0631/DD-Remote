// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom

/**
 * Pictures a controller sent as virtual desktop wallpapers, kept in the app's own files. Every picture is decoded,
 * shrunk and encoded again here, so what is stored is always a plain JPEG without the sender's metadata.
 */
class CustomWallpapers(context: Context) {
    sealed interface Added {
        data class Ok(val id: String) : Added
        data object Full : Added
        data object BadImage : Added
    }

    private val dir = File(context.filesDir, "wallpapers")
    private val random = SecureRandom()
    @Volatile private var cached: Pair<String, Bitmap>? = null

    /** The saved pictures, oldest first. */
    fun list(): List<String> = (dir.listFiles() ?: emptyArray())
        .filter { it.isFile && it.name.endsWith(PICTURE) && isId(it.name.removeSuffix(PICTURE)) }
        .sortedBy { it.lastModified() }
        .map { it.name.removeSuffix(PICTURE) }

    fun exists(id: String): Boolean = isId(id) && File(dir, id + PICTURE).isFile

    /** The full picture, for a controller that draws the virtual desktop itself. */
    fun picture(id: String): ByteArray? =
        if (isId(id)) File(dir, id + PICTURE).takeIf { it.isFile }?.readBytes() else null

    /** A small preview for the controller's picker. */
    fun thumbnail(id: String): ByteArray? =
        if (isId(id)) File(dir, id + THUMB).takeIf { it.isFile }?.readBytes() else null

    @Synchronized fun add(bytes: ByteArray): Added {
        if (list().size >= MAX_COUNT) return Added.Full
        val picture = decodeScaled(bytes, MAX_SIDE) ?: return Added.BadImage
        var thumb: Bitmap? = null
        return try {
            dir.mkdirs()
            val id = newId()
            thumb = scaleDown(picture, THUMB_SIDE)
            writeJpeg(File(dir, id + THUMB), thumb, 82)
            writeJpeg(File(dir, id + PICTURE), picture, 88)
            Added.Ok(id)
        } catch (_: Exception) {
            Added.BadImage
        } finally {
            if (thumb != null && thumb !== picture) thumb.recycle()
            picture.recycle()
        }
    }

    @Synchronized fun remove(id: String): Boolean {
        if (!isId(id)) return false
        File(dir, id + THUMB).delete()
        if (cached?.first == id) cached = null
        return File(dir, id + PICTURE).delete()
    }

    /** The picture filling the screen like a phone wallpaper, or null when it is gone. */
    fun drawable(id: String): Drawable? {
        if (!exists(id)) return null
        val bitmap = cached?.takeIf { it.first == id }?.second
            ?: runCatching { BitmapFactory.decodeFile(File(dir, id + PICTURE).path) }.getOrNull()
                ?.also { cached = id to it }
            ?: return null
        return CoverDrawable(bitmap)
    }

    private fun newId(): String {
        val bytes = ByteArray(8).also(random::nextBytes)
        return "c-" + bytes.joinToString("") { "%02x".format(it) }
    }

    private fun writeJpeg(target: File, bitmap: Bitmap, quality: Int) {
        val out = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out))
        val temp = File(target.path + ".tmp")
        temp.writeBytes(out.toByteArray())
        check(temp.renameTo(target))
    }

    /** Draws the picture centre-cropped, with a soft shade at the top so the white clock stays readable. */
    private class CoverDrawable(private val bitmap: Bitmap) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        private val shade = Paint()
        private val matrix = Matrix()

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            val scale = maxOf(b.width().toFloat() / bitmap.width, b.height().toFloat() / bitmap.height)
            matrix.setScale(scale, scale)
            matrix.postTranslate(b.left + (b.width() - bitmap.width * scale) / 2f, b.top + (b.height() - bitmap.height * scale) / 2f)
            canvas.drawBitmap(bitmap, matrix, paint)
            shade.shader = LinearGradient(
                0f, b.top.toFloat(), 0f, b.top + b.height() * 0.42f,
                Color.argb(84, 6, 12, 22), Color.TRANSPARENT, Shader.TileMode.CLAMP,
            )
            canvas.drawRect(b, shade)
            // A light veil over the whole picture keeps white icon labels readable on bright photos.
            shade.shader = null
            shade.color = Color.argb(26, 0, 0, 0)
            canvas.drawRect(b, shade)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

    companion object {
        const val MAX_COUNT = 6
        /** The largest upload accepted, before decoding. */
        const val MAX_UPLOAD_BYTES = 6 * 1024 * 1024
        private const val MAX_SIDE = 2560
        private const val THUMB_SIDE = 480
        private const val MAX_SOURCE_SIDE = 12_000
        private const val PICTURE = ".jpg"
        private const val THUMB = ".thumb.jpg"
        private val ID = Regex("c-[0-9a-f]{16}")

        fun isId(id: String?): Boolean = id != null && ID.matches(id)

        /** Decodes with the largest power-of-two step that stays above [maxSide], then scales the rest of the way. */
        internal fun decodeScaled(bytes: ByteArray, maxSide: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0 || maxOf(w, h) > MAX_SOURCE_SIDE) return null
            var sample = 1
            while (maxOf(w, h) / (sample * 2) >= maxSide) sample *= 2
            val decoded = runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                })
            }.getOrNull() ?: return null
            val scaled = scaleDown(decoded, maxSide)
            if (scaled !== decoded) decoded.recycle()
            return scaled
        }

        internal fun scaleDown(bitmap: Bitmap, maxSide: Int): Bitmap {
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest <= maxSide) return bitmap
            val scale = maxSide.toFloat() / longest
            return Bitmap.createScaledBitmap(
                bitmap, maxOf(1, (bitmap.width * scale).toInt()), maxOf(1, (bitmap.height * scale).toInt()), true,
            )
        }
    }
}
