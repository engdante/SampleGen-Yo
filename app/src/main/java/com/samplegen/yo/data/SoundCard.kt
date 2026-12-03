package com.samplegen.yo.data

/** One generated take of a card's prompt. */
data class Take(
    val fileName: String,
    val seed: Long,
    val durationSec: Float,
    val peaks: List<Float> = emptyList(),
)

data class SoundCard(
    val id: String,
    val prompt: String = "",
    /** The prompt the current takes were generated from (null = no audio yet). */
    val audioPrompt: String? = null,
    val takes: List<Take> = emptyList(),
    /** Index into [takes] of the take that Play, Share and Save use. */
    val selected: Int = 0,
    val seconds: Float = 3f,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val current: Take? get() = takes.getOrNull(selected) ?: takes.firstOrNull()
    val hasAudio get() = current != null
    val isStale get() = hasAudio && audioPrompt != prompt.trim()

    // shortcuts to the selected take
    val fileName: String? get() = current?.fileName
    val seed: Long get() = current?.seed ?: 0L
    val durationSec: Float get() = current?.durationSec ?: 0f
    val peaks: List<Float> get() = current?.peaks ?: emptyList()
}
