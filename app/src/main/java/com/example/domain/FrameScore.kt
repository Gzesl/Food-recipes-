package com.example.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Rates how likely a video frame is to show the food rather than the person talking.
 * Works on a small ARGB copy of the frame. Food frames tend to be colourful, detailed and
 * well lit; talking-head frames are dominated by a face and skin tones, and the very start of
 * a clip is usually an introduction.
 */
object FrameScore {

    /**
     * @param pixels ARGB pixels of a downscaled frame (e.g. 64×64).
     * @param faceFraction share of the frame width covered by the largest detected face (0 = none).
     * @param position where the frame sits in the clip, 0 (start) to 1 (end).
     */
    fun score(pixels: IntArray, faceFraction: Float = 0f, position: Float = 0.5f): Double {
        if (pixels.isEmpty()) return Double.NEGATIVE_INFINITY
        var rgSum = 0.0
        var ybSum = 0.0
        var rgSq = 0.0
        var ybSq = 0.0
        var satSum = 0.0
        var lumSum = 0.0
        var skin = 0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val rg = (r - g).toDouble()
            val yb = 0.5 * (r + g) - b
            rgSum += rg; ybSum += yb; rgSq += rg * rg; ybSq += yb * yb
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            satSum += if (mx == 0) 0.0 else (mx - mn).toDouble() / mx
            lumSum += 0.299 * r + 0.587 * g + 0.114 * b
            if (isSkin(r, g, b)) skin++
        }
        val n = pixels.size.toDouble()
        val rgMean = rgSum / n
        val ybMean = ybSum / n
        val rgStd = sqrt(max(0.0, rgSq / n - rgMean * rgMean))
        val ybStd = sqrt(max(0.0, ybSq / n - ybMean * ybMean))
        // Hasler–Süsstrunk colourfulness, scaled to roughly 0..1.
        val colourfulness = (sqrt(rgStd * rgStd + ybStd * ybStd) + 0.3 * sqrt(rgMean * rgMean + ybMean * ybMean)) / 100.0
        val saturation = satSum / n
        val brightness = lumSum / n / 255.0
        val skinRatio = skin / n
        val detail = detail(pixels)

        var s = colourfulness * 1.2 + saturation * 0.8 + detail * 1.0
        s -= skinRatio * 1.6
        s -= faceFraction.coerceIn(0f, 1f) * 2.5
        // Very dark or washed-out frames (fades, black screens, title cards) are poor photos.
        if (brightness < 0.18) s -= (0.18 - brightness) * 6
        if (brightness > 0.9) s -= (brightness - 0.9) * 6
        // Openings are usually introductions; the finished dish often comes late in the clip.
        if (position < 0.08f) s -= 0.35
        if (position > 0.55f) s += 0.12 * (position - 0.55f) / 0.45f
        return s
    }

    /** Index of the best frame, or -1 for an empty list. */
    fun bestIndex(scores: List<Double>): Int =
        scores.indices.maxByOrNull { scores[it] } ?: -1

    /** Classic YCbCr skin range, which works across most skin tones. */
    fun isSkin(r: Int, g: Int, b: Int): Boolean {
        val y = 0.299 * r + 0.587 * g + 0.114 * b
        val cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b
        val cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b
        return y > 60 && cb in 77.0..127.0 && cr in 133.0..173.0
    }

    /** Average brightness change between neighbouring pixels, 0..1; flat frames score low. */
    private fun detail(pixels: IntArray): Double {
        val side = sqrt(pixels.size.toDouble()).toInt()
        if (side < 2 || side * side != pixels.size) return 0.0
        var sum = 0.0
        var count = 0
        for (y in 0 until side - 1) {
            for (x in 0 until side - 1) {
                val l = lum(pixels[y * side + x])
                sum += abs(l - lum(pixels[y * side + x + 1])) + abs(l - lum(pixels[(y + 1) * side + x]))
                count += 2
            }
        }
        return (sum / count / 40.0).coerceAtMost(1.5)
    }

    private fun lum(p: Int): Double =
        0.299 * ((p shr 16) and 0xFF) + 0.587 * ((p shr 8) and 0xFF) + 0.114 * (p and 0xFF)
}
