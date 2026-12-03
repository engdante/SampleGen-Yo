package com.samplegen.yo.audio

import com.samplegen.yo.ml.StereoAudio
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Turns raw model output into a clean, short sample. */
object AudioPost {

    fun toSample(a: StereoAudio, seconds: Float): StereoAudio {
        val sr = a.sampleRate
        val limit = min(a.left.size, (seconds * sr).toInt())
        val env = FloatArray(limit) { max(abs(a.left[it]), abs(a.right[it])) }
        val peak = env.maxOrNull() ?: 0f
        if (peak < 1e-5f) return StereoAudio(a.left.copyOf(limit), a.right.copyOf(limit), sr)

        // Trim silence at the start and end (threshold -45 dB relative to the peak)
        val thr = peak * 0.0056f
        val pre = sr / 200            // 5 ms before the onset
        val post = sr / 4             // 250 ms tail
        var start = env.indexOfFirst { it > thr }.coerceAtLeast(0)
        var end = env.indexOfLast { it > thr } + 1
        start = max(0, start - pre)
        end = min(limit, end + post)
        // keep at least 0.75 s (or the full requested length if shorter)
        val minLen = min(limit, (sr * 0.75f).toInt())
        if (end - start < minLen) end = min(limit, start + minLen)
        if (end - start < minLen) start = max(0, end - minLen)

        val n = end - start
        val gain = 0.89f / peak     // normalize to -1 dBFS
        val l = FloatArray(n) { a.left[start + it] * gain }
        val r = FloatArray(n) { a.right[start + it] * gain }

        val fadeIn = min(n / 4, sr / 400)      // 2.5 ms
        val fadeOut = min(n / 4, sr / 25)      // 40 ms
        for (i in 0 until fadeIn) { val g = i / fadeIn.toFloat(); l[i] *= g; r[i] *= g }
        for (i in 0 until fadeOut) { val g = i / fadeOut.toFloat(); l[n - 1 - i] *= g; r[n - 1 - i] *= g }
        return StereoAudio(l, r, sr)
    }

    /** Small waveform for the card. */
    fun peaks(a: StereoAudio, buckets: Int = 48): List<Float> {
        val n = a.left.size
        if (n == 0) return emptyList()
        return List(buckets) { b ->
            val from = (n.toLong() * b / buckets).toInt()
            val to = max(from + 1, (n.toLong() * (b + 1) / buckets).toInt()).coerceAtMost(n)
            var m = 0f
            for (i in from until to) m = max(m, max(abs(a.left[i]), abs(a.right[i])))
            m.coerceIn(0f, 1f)
        }
    }
}
