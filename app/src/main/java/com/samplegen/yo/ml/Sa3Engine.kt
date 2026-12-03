package com.samplegen.yo.ml

import java.io.Closeable
import java.io.File

class StereoAudio(val left: FloatArray, val right: FloatArray, val sampleRate: Int)

class GenerationCancelled(message: String = "Cancelled") : Exception(message)

/** Created from JNI: planar samples [channel][n]. */
class Sa3Result(val samples: FloatArray, val channels: Int, val sampleRate: Int, val seed: Long)

/** Called from native code during generation. */
interface Sa3Listener {
    fun onProgress(stage: Int, step: Int, total: Int, fraction: Float)
    fun isCancelled(): Boolean
}

internal object Sa3Native {
    init { System.loadLibrary("sa3jni") }
    external fun version(): String
    external fun create(modelsDir: String, variant: String, ditEncoding: String, t5Encoding: String?, aeEncoding: String?, threads: Int): Long
    external fun generate(ctx: Long, prompt: String, seconds: Double, seed: Long, steps: Int, listener: Sa3Listener): Sa3Result
    external fun destroy(ctx: Long)
}

/**
 * Stable Audio 3 Small SFX through sa3.cpp (GGML, CPU).
 * Not reentrant: call generate() from one thread at a time.
 */
class Sa3Engine private constructor(private var ctx: Long) : Closeable {

    fun generate(
        prompt: String,
        seconds: Float,
        seed: Long,
        onProgress: (Float, String) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): StereoAudio {
        check(ctx != 0L) { "Model is closed" }
        val cancelCheck = isCancelled
        val report = onProgress
        val listener = object : Sa3Listener {
            override fun onProgress(stage: Int, step: Int, total: Int, fraction: Float) {
                val label = when (stage) {
                    STAGE_LOADING -> "Loading model…"
                    STAGE_ENCODING -> "Encoding text"
                    STAGE_SAMPLING -> if (total > 0) "Generating $step/$total" else "Generating…"
                    STAGE_DECODING -> "Decoding audio"
                    STAGE_DONE -> "Done"
                    else -> "Working…"
                }
                report(fraction.coerceIn(0f, 1f), label)
            }
            override fun isCancelled() = cancelCheck()
        }
        val r = Sa3Native.generate(ctx, prompt, seconds.toDouble(), seed, 0, listener)
        val n = r.samples.size / r.channels.coerceAtLeast(1)
        val left = r.samples.copyOfRange(0, n)
        val right = if (r.channels >= 2) r.samples.copyOfRange(n, 2 * n) else left.copyOf()
        return StereoAudio(left, right, r.sampleRate)
    }

    override fun close() {
        if (ctx != 0L) { Sa3Native.destroy(ctx); ctx = 0L }
    }

    companion object {
        const val VARIANT = "small-sfx"
        private const val STAGE_LOADING = 0
        private const val STAGE_ENCODING = 1
        private const val STAGE_SAMPLING = 2
        private const val STAGE_DECODING = 3
        private const val STAGE_DONE = 4

        fun version(): String = runCatching { Sa3Native.version() }.getOrDefault("?")

        fun load(dir: File, threads: Int = defaultThreads()): Sa3Engine {
            val missing = ModelFiles.missing(dir)
            require(missing.isEmpty()) { "Missing model files: ${missing.joinToString { it.label }}" }
            val ditEnc = ModelFiles.ditEncoding(dir) ?: error("Cannot determine the DiT file precision")
            // null for the text encoder and autoencoder = sa3 picks the file that is present
            return Sa3Engine(Sa3Native.create(dir.absolutePath, VARIANT, ditEnc, null, null, threads))
        }

        /** The big cores of a typical phone; little cores only slow down synchronisation. */
        fun defaultThreads() = Runtime.getRuntime().availableProcessors().let { if (it >= 8) 4 else (it / 2).coerceAtLeast(2) }
    }
}
