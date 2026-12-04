// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Optical light-field wallpapers for the isolated virtual home screen: Cobalt, Obsidian, Aurora, Iris, Sunset and
 * Glacier. Each combines a deep angled canvas, smooth Gaussian elliptical colour blooms and sweeping translucent glass
 * arcs so white clocks, frosted controls and app labels stay crisp at any aspect ratio. Drawn procedurally to stay
 * sharp at any virtual screen size; the controller page draws the same palettes (controller/web/style.css).
 */
enum class VirtualWallpaper(
    val id: String,
    internal val palette: Palette,
) {
    COBALT(
        id = "cobalt",
        palette = Palette(
            angleDeg = 156f,
            base = intArrayOf(0xFF07122B.toInt(), 0xFF0D204C.toInt(), 0xFF143275.toInt(), 0xFF091738.toInt()),
            baseStops = floatArrayOf(0f, 0.36f, 0.68f, 1f),
            layers = listOf(
                Layer(0.14f, 0.86f, 0.74f, 0.52f, intArrayOf(0x5C22D3EE, 0x240EA5E9, Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 0.80f)),
                Layer(0.54f, 0.78f, 0.96f, 0.68f, intArrayOf(0xA32563EB.toInt(), 0x4D1D4ED8, Color.TRANSPARENT), floatArrayOf(0f, 0.40f, 0.78f)),
                Layer(0.92f, 0.30f, 0.88f, 0.64f, intArrayOf(0x85818CF8.toInt(), 0x3D6366F1, 0x0A4338CA, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(0.16f, 0.18f, 0.84f, 0.58f, intArrayOf(0x7A38BDF8, 0x382563EB, 0x0A1D4ED8, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(-0.18f, 0.12f, 1.35f, 0.82f, intArrayOf(Color.TRANSPARENT, 0x38A78BFA, 0x1738BDF8, Color.TRANSPARENT), floatArrayOf(0.32f, 0.48f, 0.60f, 0.74f)),
                Layer(1.18f, 0.96f, 1.45f, 0.88f, intArrayOf(Color.TRANSPARENT, 0x33BAE6FD, 0x1C60A5FA, Color.TRANSPARENT), floatArrayOf(0.34f, 0.50f, 0.60f, 0.74f)),
            ),
        ),
    ),
    OBSIDIAN(
        id = "obsidian",
        palette = Palette(
            angleDeg = 160f,
            base = intArrayOf(0xFF090C12.toInt(), 0xFF121722.toInt(), 0xFF1B2231.toInt(), 0xFF0D1119.toInt()),
            baseStops = floatArrayOf(0f, 0.36f, 0.68f, 1f),
            layers = listOf(
                Layer(0.86f, 0.84f, 0.70f, 0.48f, intArrayOf(0x2994A3B8, 0x0F475569, Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 0.78f)),
                Layer(0.18f, 0.18f, 0.74f, 0.50f, intArrayOf(0x24CBD5E1, 0x0D94A3B8, Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 0.78f)),
                Layer(0.24f, 0.76f, 0.92f, 0.62f, intArrayOf(0x75475569, 0x38334155, Color.TRANSPARENT), floatArrayOf(0f, 0.40f, 0.78f)),
                Layer(0.84f, 0.22f, 0.86f, 0.56f, intArrayOf(0x4794A3B8, 0x2164748B, 0x05334155, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(-0.22f, 0.16f, 1.36f, 0.84f, intArrayOf(Color.TRANSPARENT, 0x1FCBD5E1, 0x0D64748B, Color.TRANSPARENT), floatArrayOf(0.34f, 0.49f, 0.60f, 0.74f)),
                Layer(1.20f, 0.92f, 1.50f, 0.88f, intArrayOf(Color.TRANSPARENT, 0x26E2E8F0, 0x0F94A3B8, Color.TRANSPARENT), floatArrayOf(0.36f, 0.51f, 0.62f, 0.76f)),
            ),
        ),
    ),
    AURORA(
        id = "aurora",
        palette = Palette(
            angleDeg = 160f,
            base = intArrayOf(0xFF051422.toInt(), 0xFF08293A.toInt(), 0xFF0D3F47.toInt(), 0xFF061D28.toInt()),
            baseStops = floatArrayOf(0f, 0.36f, 0.68f, 1f),
            layers = listOf(
                Layer(0.16f, 0.84f, 0.72f, 0.50f, intArrayOf(0x4D38BDF8, 0x1F0EA5E9, Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 0.78f)),
                Layer(0.62f, 0.76f, 0.96f, 0.66f, intArrayOf(0x8510B981.toInt(), 0x3D059669, Color.TRANSPARENT), floatArrayOf(0f, 0.40f, 0.78f)),
                Layer(0.18f, 0.36f, 0.86f, 0.62f, intArrayOf(0x7A2DD4BF, 0x3814B8A6, 0x0A0D9488, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(0.84f, 0.18f, 0.88f, 0.58f, intArrayOf(0x7538BDF8, 0x330EA5E9, 0x0A06B6D4, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(1.18f, 0.18f, 1.38f, 0.82f, intArrayOf(Color.TRANSPARENT, 0x337DD3FC, 0x1738BDF8, Color.TRANSPARENT), floatArrayOf(0.32f, 0.48f, 0.60f, 0.74f)),
                Layer(-0.16f, 0.86f, 1.46f, 0.86f, intArrayOf(Color.TRANSPARENT, 0x3899F6E4, 0x1A2DD4BF, Color.TRANSPARENT), floatArrayOf(0.34f, 0.50f, 0.61f, 0.75f)),
            ),
        ),
    ),
    IRIS(
        id = "iris",
        palette = Palette(
            angleDeg = 156f,
            base = intArrayOf(0xFF0F0B29.toInt(), 0xFF1D144B.toInt(), 0xFF2C1B69.toInt(), 0xFF150E36.toInt()),
            baseStops = floatArrayOf(0f, 0.36f, 0.68f, 1f),
            layers = listOf(
                Layer(0.84f, 0.84f, 0.72f, 0.50f, intArrayOf(0x57F472B6, 0x24D946EF, Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 0.80f)),
                Layer(0.44f, 0.76f, 0.96f, 0.68f, intArrayOf(0x947C3AED.toInt(), 0x476D28D9, Color.TRANSPARENT), floatArrayOf(0f, 0.40f, 0.78f)),
                Layer(0.88f, 0.34f, 0.88f, 0.62f, intArrayOf(0x75E879F9, 0x38C084FC, 0x0A9333EA, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(0.20f, 0.18f, 0.86f, 0.58f, intArrayOf(0x7A6366F1, 0x384F46E5, 0x0A4338CA, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(-0.18f, 0.14f, 1.36f, 0.80f, intArrayOf(Color.TRANSPARENT, 0x2EC7D2FE, 0x17818CF8, Color.TRANSPARENT), floatArrayOf(0.32f, 0.48f, 0.60f, 0.74f)),
                Layer(1.16f, 0.94f, 1.44f, 0.86f, intArrayOf(Color.TRANSPARENT, 0x38F5D0FE, 0x1CC084FC, Color.TRANSPARENT), floatArrayOf(0.34f, 0.50f, 0.61f, 0.75f)),
            ),
        ),
    ),
    SUNSET(
        id = "sunset",
        palette = Palette(
            angleDeg = 158f,
            base = intArrayOf(0xFF16102B.toInt(), 0xFF2C163B.toInt(), 0xFF4B1D42.toInt(), 0xFF281228.toInt()),
            baseStops = floatArrayOf(0f, 0.34f, 0.66f, 1f),
            layers = listOf(
                Layer(0.24f, 0.16f, 0.72f, 0.48f, intArrayOf(0x476366F1, 0x1A4F46E5, Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 0.78f)),
                Layer(0.18f, 0.66f, 0.84f, 0.58f, intArrayOf(0x57C026D3, 0x269333EA, Color.TRANSPARENT), floatArrayOf(0f, 0.42f, 0.78f)),
                Layer(0.72f, 0.76f, 0.92f, 0.64f, intArrayOf(0x8FFB923C.toInt(), 0x42F97316, 0x0AEA580C, Color.TRANSPARENT), floatArrayOf(0f, 0.40f, 0.74f, 1f)),
                Layer(0.84f, 0.26f, 0.88f, 0.58f, intArrayOf(0x75F43F5E, 0x36E11D48, 0x0A9F1239, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(1.18f, 0.16f, 1.34f, 0.82f, intArrayOf(Color.TRANSPARENT, 0x33FBCFE8, 0x17F472B6, Color.TRANSPARENT), floatArrayOf(0.32f, 0.48f, 0.60f, 0.74f)),
                Layer(-0.18f, 0.92f, 1.46f, 0.88f, intArrayOf(Color.TRANSPARENT, 0x3DFED7AA, 0x1CFB923C, Color.TRANSPARENT), floatArrayOf(0.34f, 0.50f, 0.61f, 0.75f)),
            ),
        ),
    ),
    GLACIER(
        id = "glacier",
        palette = Palette(
            angleDeg = 160f,
            base = intArrayOf(0xFF1E3656.toInt(), 0xFF325782.toInt(), 0xFF4B79A8.toInt(), 0xFF284972.toInt()),
            baseStops = floatArrayOf(0f, 0.36f, 0.68f, 1f),
            layers = listOf(
                Layer(0.82f, 0.84f, 0.76f, 0.52f, intArrayOf(0x6199F6E4, 0x265EEAD4, Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 0.80f)),
                Layer(0.52f, 0.76f, 0.96f, 0.64f, intArrayOf(0x7538BDF8, 0x330EA5E9, Color.TRANSPARENT), floatArrayOf(0f, 0.40f, 0.78f)),
                Layer(0.88f, 0.32f, 0.86f, 0.62f, intArrayOf(0x70D8B4FE, 0x33A78BFA, 0x0A8B5CF6, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(0.18f, 0.28f, 0.88f, 0.58f, intArrayOf(0x807DD3FC.toInt(), 0x3838BDF8, 0x0A0EA5E9, Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 0.70f, 1f)),
                Layer(-0.18f, 0.16f, 1.36f, 0.82f, intArrayOf(Color.TRANSPARENT, 0x3DEDE9FE, 0x1AC4B5FD, Color.TRANSPARENT), floatArrayOf(0.32f, 0.48f, 0.60f, 0.74f)),
                Layer(1.18f, 0.90f, 1.46f, 0.88f, intArrayOf(Color.TRANSPARENT, 0x47F0F9FF, 0x21BAE6FD, Color.TRANSPARENT), floatArrayOf(0.34f, 0.50f, 0.61f, 0.75f)),
            ),
        ),
    );

    internal class Layer(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        val colors: IntArray,
        val stops: FloatArray,
    )

    internal class Palette(
        val angleDeg: Float,
        val base: IntArray,
        val baseStops: FloatArray,
        val layers: List<Layer>,
    )

    fun drawable(): Drawable = WallpaperDrawable(palette)

    private class WallpaperDrawable(private val palette: Palette) : Drawable() {
        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            canvas.clipRect(0f, 0f, b.width().toFloat(), b.height().toFloat())
            drawPalette(canvas, b.width().toFloat(), b.height().toFloat(), palette)
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

    companion object {
        fun fromId(id: String?): VirtualWallpaper = entries.firstOrNull { it.id == id } ?: COBALT

        internal fun drawPalette(canvas: Canvas, w: Float, h: Float, p: Palette) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

            // 1. Angled deep canvas matching CSS linear-gradient(<angleDeg>deg, ...)
            val rad = p.angleDeg * (PI / 180.0)
            val dx = sin(rad).toFloat()
            val dy = -cos(rad).toFloat()
            val halfLen = (abs(w * dx) + abs(h * dy)) / 2f
            val midX = w / 2f
            val midY = h / 2f
            paint.shader = LinearGradient(
                midX - halfLen * dx,
                midY - halfLen * dy,
                midX + halfLen * dx,
                midY + halfLen * dy,
                p.base,
                p.baseStops,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, paint)

            // 2. Elliptical Gaussian blooms and sweeping optical glass arcs
            for (layer in p.layers) {
                val scaleX = (w * layer.rx).coerceAtLeast(1f)
                val scaleY = (h * layer.ry).coerceAtLeast(1f)
                canvas.save()
                canvas.translate(w * layer.cx, h * layer.cy)
                canvas.scale(scaleX, scaleY)
                paint.shader = RadialGradient(0f, 0f, 1f, layer.colors, layer.stops, Shader.TileMode.CLAMP)
                canvas.drawRect(-1f, -1f, 1f, 1f, paint)
                canvas.restore()
            }
        }
    }
}
