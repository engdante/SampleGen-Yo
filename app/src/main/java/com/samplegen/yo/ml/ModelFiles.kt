package com.samplegen.yo.ml

import java.io.File

/**
 * Stable Audio 3 Small SFX (GGUF) files from Hugging Face (thepatch).
 * Each part is recognised by name, so other precisions (Q8_0, F16, ...) work too.
 */
object ModelFiles {

    data class Part(
        val label: String,
        val pattern: Regex,
        /** Default file to download. */
        val fileName: String,
        val repo: String,
        val approxMb: Int,
    ) {
        val url get() = "https://huggingface.co/$repo/resolve/main/$fileName"
        fun find(dir: File): File? = dir.listFiles()?.firstOrNull { it.isFile && it.length() > 0 && pattern.matches(it.name) }
    }

    private const val SFX_REPO = "thepatch/stable-audio-3-small-sfx-GGUF"
    private const val T5_REPO = "thepatch/t5gemma-b-b-ul2-GGUF"
    private const val ENC = "(F32|F16|Q8_0|Q5_K_M|Q5_K|Q4_K_M)"

    val PARTS = listOf(
        Part("Vocabulary (tokenizer)", Regex("t5gemma-.*-vocab\\.gguf"),
            "t5gemma-b-b-ul2-v1.0-vocab.gguf", T5_REPO, 4),
        Part("Text encoder T5Gemma", Regex("t5gemma-.*-encoder-.*-$ENC\\.gguf"),
            "t5gemma-b-b-ul2-encoder-0.3B-v1.0-Q8_0.gguf", T5_REPO, 290),
        Part("Conditioner", Regex("stable-audio-3-small-sfx-conditioner-.*\\.gguf"),
            "stable-audio-3-small-sfx-conditioner-v1.0-F32.gguf", SFX_REPO, 1),
        Part("DiT (diffusion model)", Regex("stable-audio-3-small-sfx-dit-.*-$ENC\\.gguf"),
            "stable-audio-3-small-sfx-dit-0.5B-v1.0-Q8_0.gguf", SFX_REPO, 494),
        // The autoencoder is the last stage before the audio - F16 keeps quality at a small size.
        Part("Audio decoder SAME-S", Regex("stable-audio-3-small-sfx-same-s-.*-$ENC\\.gguf"),
            "stable-audio-3-small-sfx-same-s-v1.0-F16.gguf", SFX_REPO, 217),
    )

    val totalMb get() = PARTS.sumOf { it.approxMb }

    fun missing(dir: File): List<Part> = PARTS.filter { it.find(dir) == null }

    fun matchesAny(name: String) = PARTS.any { it.pattern.matches(name) }

    /** "…-dit-0.5B-v1.0-Q8_0.gguf" -> "q8_0" */
    fun ditEncoding(dir: File): String? {
        val f = PARTS[3].find(dir) ?: return null
        return Regex("-$ENC\\.gguf$").find(f.name)?.groupValues?.get(1)?.lowercase()
    }
}
