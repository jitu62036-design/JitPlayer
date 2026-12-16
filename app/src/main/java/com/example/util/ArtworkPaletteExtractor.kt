package com.example.util

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class MiniPlayerPalette(
    val containerColor: Color,
    val containerEndColor: Color,
    val accentColor: Color,
    val contentColor: Color = Color.White,
    val secondaryContentColor: Color = Color(0xFFD0D8E8)
) {
    companion object {
        val Default = MiniPlayerPalette(
            containerColor = Color(0xFF141B2D),
            containerEndColor = Color(0xFF0C101B),
            accentColor = Color(0xFF3B82F6),
            contentColor = Color.White,
            secondaryContentColor = Color(0xFFA8B3C8)
        )
    }
}

/**
 * Lightweight, zero-dependency dominant artwork color extractor tailored for the JitPlay Mini Player.
 * Computes a deep, saturated-balanced dark background swatch and a vivid high-contrast accent color
 * while strictly guaranteeing readable foreground contrast (WCAG AA >= 4.5:1 against white text).
 */
object ArtworkPaletteExtractor {

    private val cache = LruCache<String, MiniPlayerPalette>(32)

    fun getCached(key: String): MiniPlayerPalette? = synchronized(cache) { cache.get(key) }

    fun putCached(key: String, palette: MiniPlayerPalette) {
        synchronized(cache) { cache.put(key, palette) }
    }

    fun clearCache() {
        synchronized(cache) { cache.evictAll() }
    }

    fun extractFromBitmap(bitmap: Bitmap): MiniPlayerPalette {
        val sampleSize = 24
        val scaled = if (bitmap.width > sampleSize || bitmap.height > sampleSize) {
            Bitmap.createScaledBitmap(bitmap, sampleSize, sampleSize, true)
        } else {
            bitmap
        }
        return try {
            val width = scaled.width
            val height = scaled.height
            val pixels = IntArray(width * height)
            scaled.getPixels(pixels, 0, width, 0, 0, width, height)
            extractFromPixels(pixels)
        } catch (_: Throwable) {
            MiniPlayerPalette.Default
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    /**
     * Pure-JVM color quantization and contrast normalization, testable without Android framework.
     */
    internal fun extractFromPixels(pixels: IntArray): MiniPlayerPalette {
        if (pixels.isEmpty()) return MiniPlayerPalette.Default

        // 24 hue buckets (15 degrees each) to find the most vibrant representative hue
        val bucketWeight = DoubleArray(24)
        val bucketHueSin = DoubleArray(24)
        val bucketHueCos = DoubleArray(24)
        val bucketSatSum = DoubleArray(24)
        val bucketLightSum = DoubleArray(24)

        var neutralR = 0.0
        var neutralG = 0.0
        var neutralB = 0.0
        var validCount = 0

        val hsl = FloatArray(3)

        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 128) continue

            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF

            neutralR += r
            neutralG += g
            neutralB += b
            validCount++

            rgbToHsl(r, g, b, hsl)
            val h = hsl[0]
            val s = hsl[1]
            val l = hsl[2]

            // Skip near-black, near-white, or desaturated pixels for chromatic buckets
            if (s < 0.14f || l < 0.08f || l > 0.92f) continue

            val bucket = ((h / 15f).toInt()).coerceIn(0, 23)
            // Favor mid-lightness, saturated pixels so artwork mood shines cleanly
            val lightnessScore = 1.0 - abs(l - 0.48) * 1.4
            val weight = (s * s * 2.4 + 0.25) * lightnessScore.coerceAtLeast(0.1)

            val rad = Math.toRadians(h.toDouble())
            bucketWeight[bucket] += weight
            bucketHueSin[bucket] += kotlin.math.sin(rad) * weight
            bucketHueCos[bucket] += kotlin.math.cos(rad) * weight
            bucketSatSum[bucket] += s * weight
            bucketLightSum[bucket] += l * weight
        }

        if (validCount == 0) return MiniPlayerPalette.Default

        var bestBucket = -1
        var bestWeight = 0.0
        for (i in bucketWeight.indices) {
            if (bucketWeight[i] > bestWeight) {
                bestWeight = bucketWeight[i]
                bestBucket = i
            }
        }

        val chosenHue: Float
        val chosenSat: Float

        if (bestBucket >= 0 && bestWeight > 0.5) {
            val avgRad = kotlin.math.atan2(bucketHueSin[bestBucket], bucketHueCos[bestBucket])
            val deg = Math.toDegrees(avgRad).toFloat()
            chosenHue = if (deg < 0f) deg + 360f else deg
            chosenSat = (bucketSatSum[bestBucket] / bestWeight).toFloat().coerceIn(0.28f, 0.85f)
        } else {
            // Monochrome or very muted artwork -> derive subtle cool/warm dark slate
            val avgR = (neutralR / validCount).toInt().coerceIn(0, 255)
            val avgG = (neutralG / validCount).toInt().coerceIn(0, 255)
            val avgB = (neutralB / validCount).toInt().coerceIn(0, 255)
            rgbToHsl(avgR, avgG, avgB, hsl)
            chosenHue = if (hsl[1] < 0.05f) 220f else hsl[0]
            chosenSat = hsl[1].coerceIn(0.12f, 0.26f)
        }

        // Build rich deep container colors and ensure >= 4.5:1 contrast with white text
        var bgLightness = 0.19f
        val bgSat = (chosenSat * 0.72f).coerceIn(0.18f, 0.62f)
        var bgColor = hslToColor(chosenHue, bgSat, bgLightness)

        while (contrastRatio(bgColor, Color.White) < 5.5 && bgLightness > 0.08f) {
            bgLightness -= 0.02f
            bgColor = hslToColor(chosenHue, bgSat, bgLightness)
        }

        val endColor = hslToColor(
            hue = (chosenHue + 12f) % 360f,
            saturation = (bgSat * 0.85f).coerceIn(0.12f, 0.55f),
            lightness = (bgLightness * 0.68f).coerceAtLeast(0.07f)
        )

        // Bright, readable progress & active-repeat accent color
        var accentLightness = 0.64f
        val accentSat = chosenSat.coerceIn(0.45f, 0.92f)
        var accentColor = hslToColor(chosenHue, accentSat, accentLightness)
        while (contrastRatio(bgColor, accentColor) < 3.2 && accentLightness < 0.84f) {
            accentLightness += 0.04f
            accentColor = hslToColor(chosenHue, accentSat, accentLightness)
        }

        val secondaryColor = hslToColor(
            hue = chosenHue,
            saturation = (bgSat * 0.30f).coerceIn(0.06f, 0.22f),
            lightness = 0.82f
        )

        return MiniPlayerPalette(
            containerColor = bgColor,
            containerEndColor = endColor,
            accentColor = accentColor,
            contentColor = Color.White,
            secondaryContentColor = secondaryColor
        )
    }

    internal fun contrastRatio(c1: Color, c2: Color): Double {
        val l1 = relativeLuminance(c1)
        val l2 = relativeLuminance(c2)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        val argb = color.toArgb()
        val r = linearize(((argb ushr 16) and 0xFF) / 255.0)
        val g = linearize(((argb ushr 8) and 0xFF) / 255.0)
        val b = linearize((argb and 0xFF) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun linearize(channel: Double): Double {
        return if (channel <= 0.03928) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
    }

    private fun rgbToHsl(r: Int, g: Int, b: Int, out: FloatArray) {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxVal = max(rf, max(gf, bf))
        val minVal = min(rf, min(gf, bf))
        val delta = maxVal - minVal
        val l = (maxVal + minVal) / 2f

        val s: Float
        val h: Float
        if (delta == 0f) {
            h = 0f
            s = 0f
        } else {
            s = delta / (1f - abs(2f * l - 1f))
            val rawH = when (maxVal) {
                rf -> ((gf - bf) / delta) % 6f
                gf -> ((bf - rf) / delta) + 2f
                else -> ((rf - gf) / delta) + 4f
            }
            h = ((rawH * 60f) + 360f) % 360f
        }
        out[0] = h
        out[1] = s.coerceIn(0f, 1f)
        out[2] = l.coerceIn(0f, 1f)
    }

    private fun hslToColor(hue: Float, saturation: Float, lightness: Float): Color {
        val c = (1f - abs(2f * lightness - 1f)) * saturation
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = lightness - c / 2f
        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f
        )
    }
}
