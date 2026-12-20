package com.example.util

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Unified, WCAG contrast-verified color palette extracted from album artwork or video thumbnails.
 * Synchronizes the full-screen audio player, playback controls, seek bar, queue sheet,
 * status/navigation bar styling, and bottom mini player from a single cached extraction.
 */
data class ArtworkColorPalette(
    val backgroundTop: Color,
    val backgroundMid: Color,
    val backgroundBottom: Color,
    val surfaceElevated: Color,
    val containerColor: Color,
    val containerEndColor: Color,
    val accentColor: Color,
    val complementaryAccent: Color,
    val contentColor: Color = Color.White,
    val secondaryContentColor: Color = Color(0xFFD0D8E8),
    val isArtworkDerived: Boolean = false
) {
    companion object {
        /** Premium AMOLED black fallback used when artwork is unavailable or dynamic colors are disabled. */
        val AmoledDefault = ArtworkColorPalette(
            backgroundTop = Color(0xFF0A0D16),
            backgroundMid = Color(0xFF030408),
            backgroundBottom = Color(0xFF000000),
            surfaceElevated = Color(0xFF111521),
            containerColor = Color(0xFF141B2D),
            containerEndColor = Color(0xFF0A0E18),
            accentColor = Color(0xFF3B82F6),
            complementaryAccent = Color(0xFF60A5FA),
            contentColor = Color.White,
            secondaryContentColor = Color(0xFFA6B1C6),
            isArtworkDerived = false
        )

        val Default: ArtworkColorPalette = AmoledDefault
    }
}

typealias MiniPlayerPalette = ArtworkColorPalette

/**
 * Lightweight, zero-dependency dominant + vibrant + complementary artwork color extractor.
 * Automatically adapts bright and dark album artwork into rich, readable full-screen and mini-player
 * themes while strictly enforcing WCAG AA+ text and icon contrast.
 */
object ArtworkPaletteExtractor {

    val VideoDefaultAccent: Color = Color(0xFF00D1FF)

    private val cache = LruCache<String, ArtworkColorPalette>(48)

    fun getCached(key: String): ArtworkColorPalette? = synchronized(cache) { cache.get(key) }

    fun putCached(key: String, palette: ArtworkColorPalette) {
        synchronized(cache) { cache.put(key, palette) }
    }

    fun clearCache() {
        synchronized(cache) { cache.evictAll() }
    }

    /**
     * Builds a contrast-verified AMOLED-black fallback palette from the user's selected default
     * accent color when album artwork is unavailable or Dynamic Artwork Colors is disabled.
     */
    fun fromAccentColor(accent: Color): ArtworkColorPalette {
        val argb = accent.toArgb()
        val hsl = FloatArray(3)
        rgbToHsl((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, hsl)
        val hue = if (hsl[1] < 0.05f) 217f else hsl[0]
        val sat = hsl[1].coerceIn(0.45f, 0.92f)
        val compHue = (hue + 34f) % 360f

        var resolvedAccent = hslToColor(hue, sat, hsl[2].coerceIn(0.58f, 0.72f))
        while (contrastRatio(Color.Black, resolvedAccent) < 4.5 && hsl[2] < 0.88f) {
            hsl[2] = (hsl[2] + 0.04f).coerceAtMost(0.90f)
            resolvedAccent = hslToColor(hue, sat, hsl[2])
        }
        val compAccent = hslToColor(compHue, (sat * 0.90f).coerceIn(0.42f, 0.86f), 0.70f)
        val bgTop = hslToColor(hue, (sat * 0.50f).coerceIn(0.14f, 0.36f), 0.075f)
        val bgMid = hslToColor(blendHue(hue, compHue, 0.2f), (sat * 0.38f).coerceIn(0.08f, 0.24f), 0.025f)
        val elevated = hslToColor(hue, (sat * 0.38f).coerceIn(0.10f, 0.26f), 0.095f)
        val miniStart = hslToColor(hue, (sat * 0.48f).coerceIn(0.12f, 0.34f), 0.12f)
        val miniEnd = hslToColor(compHue, (sat * 0.36f).coerceIn(0.08f, 0.26f), 0.06f)
        val secondaryContent = hslToColor(hue, (sat * 0.18f).coerceIn(0.05f, 0.16f), 0.78f)

        return ArtworkColorPalette(
            backgroundTop = bgTop,
            backgroundMid = bgMid,
            backgroundBottom = Color.Black,
            surfaceElevated = elevated,
            containerColor = miniStart,
            containerEndColor = miniEnd,
            accentColor = resolvedAccent,
            complementaryAccent = compAccent,
            contentColor = Color.White,
            secondaryContentColor = secondaryContent,
            isArtworkDerived = false
        )
    }

    fun extractFromBitmap(bitmap: Bitmap): ArtworkColorPalette {
        val sampleSize = 28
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
            ArtworkColorPalette.AmoledDefault
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    /**
     * Pure-JVM extraction of a high-contrast video accent color from thumbnail pixels,
     * falling back cleanly to Cyan ([VideoDefaultAccent]) when the thumbnail is unavailable.
     */
    internal fun extractVideoAccentFromPixels(
        pixels: IntArray,
        fallbackAccent: Color = VideoDefaultAccent
    ): Color {
        val palette = extractFromPixels(pixels)
        if (!palette.isArtworkDerived) return fallbackAccent
        return ensureDarkScrimAccentContrast(palette.accentColor)
    }

    fun ensureDarkScrimAccentContrast(
        color: Color,
        scrimColor: Color = Color(0xFF0A0C12),
        minContrast: Double = 4.5
    ): Color {
        if (contrastRatio(scrimColor, color) >= minContrast) return color
        val argb = color.toArgb()
        val hsl = FloatArray(3)
        rgbToHsl((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, hsl)
        var lightness = hsl[2].coerceAtLeast(0.45f)
        val sat = hsl[1].coerceIn(0.48f, 0.94f)
        var candidate = hslToColor(hsl[0], sat, lightness)
        while (contrastRatio(scrimColor, candidate) < minContrast && lightness < 0.90f) {
            lightness += 0.04f
            candidate = hslToColor(hsl[0], sat, lightness)
        }
        return candidate
    }

    /**
     * Pure-JVM color quantization and contrast normalization, directly testable on JVM.
     */
    internal fun extractFromPixels(pixels: IntArray): ArtworkColorPalette {
        if (pixels.isEmpty()) return ArtworkColorPalette.AmoledDefault

        // 24 hue buckets (15 degrees each) to capture both dominant and vibrant accents
        val bucketWeight = DoubleArray(24)
        val bucketHueSin = DoubleArray(24)
        val bucketHueCos = DoubleArray(24)
        val bucketSatSum = DoubleArray(24)
        val bucketLightSum = DoubleArray(24)

        var neutralR = 0.0
        var neutralG = 0.0
        var neutralB = 0.0
        var totalLuminance = 0.0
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
            totalLuminance += l

            if (s < 0.12f || l < 0.06f || l > 0.94f) continue

            val bucket = ((h / 15f).toInt()).coerceIn(0, 23)
            val lightnessScore = 1.0 - abs(l - 0.50) * 1.35
            val weight = (s * s * 2.5 + 0.25) * lightnessScore.coerceAtLeast(0.12)

            val rad = Math.toRadians(h.toDouble())
            bucketWeight[bucket] += weight
            bucketHueSin[bucket] += sin(rad) * weight
            bucketHueCos[bucket] += cos(rad) * weight
            bucketSatSum[bucket] += s * weight
            bucketLightSum[bucket] += l * weight
        }

        if (validCount == 0) return ArtworkColorPalette.AmoledDefault

        val avgLightness = (totalLuminance / validCount).toFloat()
        val isBrightArtwork = avgLightness > 0.62f
        val isVeryDarkArtwork = avgLightness < 0.24f

        var dominantBucket = -1
        var dominantWeight = 0.0
        for (i in bucketWeight.indices) {
            if (bucketWeight[i] > dominantWeight) {
                dominantWeight = bucketWeight[i]
                dominantBucket = i
            }
        }

        // Find a secondary complementary/vibrant hue bucket separated by at least ~45 degrees
        var secondaryBucket = -1
        var secondaryWeight = 0.0
        if (dominantBucket >= 0) {
            for (i in bucketWeight.indices) {
                val dist = min(abs(i - dominantBucket), 24 - abs(i - dominantBucket))
                if (dist >= 3 && bucketWeight[i] > secondaryWeight) {
                    secondaryWeight = bucketWeight[i]
                    secondaryBucket = i
                }
            }
        }

        val dominantHue: Float
        val dominantSat: Float

        if (dominantBucket >= 0 && dominantWeight > 0.45) {
            val avgRad = atan2(bucketHueSin[dominantBucket], bucketHueCos[dominantBucket])
            val deg = Math.toDegrees(avgRad).toFloat()
            dominantHue = if (deg < 0f) deg + 360f else deg
            dominantSat = (bucketSatSum[dominantBucket] / dominantWeight).toFloat().coerceIn(0.26f, 0.88f)
        } else {
            val avgR = (neutralR / validCount).toInt().coerceIn(0, 255)
            val avgG = (neutralG / validCount).toInt().coerceIn(0, 255)
            val avgB = (neutralB / validCount).toInt().coerceIn(0, 255)
            rgbToHsl(avgR, avgG, avgB, hsl)
            dominantHue = if (hsl[1] < 0.05f) 220f else hsl[0]
            dominantSat = hsl[1].coerceIn(0.12f, 0.26f)
        }

        val complementaryHue = if (secondaryBucket >= 0 && secondaryWeight > dominantWeight * 0.22) {
            val rad = atan2(bucketHueSin[secondaryBucket], bucketHueCos[secondaryBucket])
            val deg = Math.toDegrees(rad).toFloat()
            if (deg < 0f) deg + 360f else deg
        } else {
            (dominantHue + 28f) % 360f
        }

        // Adapt background depth cleanly for both bright/pastel and dark artwork
        var topLightness = when {
            isBrightArtwork -> 0.22f
            isVeryDarkArtwork -> 0.17f
            else -> 0.21f
        }
        val bgSat = when {
            isBrightArtwork -> (dominantSat * 0.65f).coerceIn(0.22f, 0.58f)
            isVeryDarkArtwork -> (dominantSat * 0.72f).coerceIn(0.20f, 0.56f)
            else -> (dominantSat * 0.76f).coerceIn(0.24f, 0.66f)
        }

        var backgroundTop = hslToColor(dominantHue, bgSat, topLightness)
        while (contrastRatio(backgroundTop, Color.White) < 6.0 && topLightness > 0.09f) {
            topLightness -= 0.02f
            backgroundTop = hslToColor(dominantHue, bgSat, topLightness)
        }

        val backgroundMid = hslToColor(
            hue = blendHue(dominantHue, complementaryHue, 0.22f),
            saturation = (bgSat * 0.82f).coerceIn(0.14f, 0.50f),
            lightness = (topLightness * 0.36f).coerceIn(0.025f, 0.065f)
        )

        val backgroundBottom = Color.Black

        val surfaceElevated = hslToColor(
            hue = dominantHue,
            saturation = (bgSat * 0.72f).coerceIn(0.16f, 0.48f),
            lightness = (topLightness * 0.78f).coerceIn(0.11f, 0.18f)
        )

        // Synchronized mini player gradient derived directly from the same hue/saturation
        var miniLightness = (topLightness * 0.92f).coerceIn(0.14f, 0.20f)
        var miniStart = hslToColor(dominantHue, bgSat, miniLightness)
        while (contrastRatio(miniStart, Color.White) < 5.8 && miniLightness > 0.08f) {
            miniLightness -= 0.02f
            miniStart = hslToColor(dominantHue, bgSat, miniLightness)
        }
        val miniEnd = hslToColor(
            hue = (dominantHue + 14f) % 360f,
            saturation = (bgSat * 0.82f).coerceIn(0.12f, 0.52f),
            lightness = (miniLightness * 0.62f).coerceAtLeast(0.06f)
        )

        // Vibrant, high-contrast accent for seekbar, play/pause ring, favorite, repeat, EQ
        var accentLightness = if (isVeryDarkArtwork) 0.70f else 0.66f
        val accentSat = dominantSat.coerceIn(0.52f, 0.94f)
        var accentColor = hslToColor(dominantHue, accentSat, accentLightness)
        while (contrastRatio(backgroundTop, accentColor) < 3.6 && accentLightness < 0.88f) {
            accentLightness += 0.04f
            accentColor = hslToColor(dominantHue, accentSat, accentLightness)
        }

        var compLightness = 0.70f
        var compAccent = hslToColor(complementaryHue, dominantSat.coerceIn(0.42f, 0.86f), compLightness)
        while (contrastRatio(backgroundMid, compAccent) < 4.0 && compLightness < 0.88f) {
            compLightness += 0.04f
            compAccent = hslToColor(complementaryHue, dominantSat.coerceIn(0.42f, 0.86f), compLightness)
        }

        val secondaryContent = hslToColor(
            hue = dominantHue,
            saturation = (bgSat * 0.26f).coerceIn(0.05f, 0.20f),
            lightness = 0.82f
        )

        return ArtworkColorPalette(
            backgroundTop = backgroundTop,
            backgroundMid = backgroundMid,
            backgroundBottom = backgroundBottom,
            surfaceElevated = surfaceElevated,
            containerColor = miniStart,
            containerEndColor = miniEnd,
            accentColor = accentColor,
            complementaryAccent = compAccent,
            contentColor = Color.White,
            secondaryContentColor = secondaryContent,
            isArtworkDerived = true
        )
    }

    internal fun contrastRatio(c1: Color, c2: Color): Double {
        val l1 = relativeLuminance(c1)
        val l2 = relativeLuminance(c2)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun blendHue(h1: Float, h2: Float, fraction: Float): Float {
        var diff = h2 - h1
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return ((h1 + diff * fraction) + 360f) % 360f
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
