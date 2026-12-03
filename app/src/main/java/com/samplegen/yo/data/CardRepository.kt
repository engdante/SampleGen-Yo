package com.samplegen.yo.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Cards are stored as JSON, their sounds as WAV files in filesDir/sounds. */
class CardRepository(filesDir: File) {
    private val file = File(filesDir, "cards.json")
    val soundsDir = File(filesDir, "sounds").apply { mkdirs() }

    fun load(): List<SoundCard> = runCatching {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val takes = o.optJSONArray("takes")?.let { t -> List(t.length()) { readTake(t.getJSONObject(it)) } }
                // cards saved before variants existed held a single take inline
                ?: listOfNotNull(o.optString("fileName").takeIf { o.has("fileName") }?.let { readTake(o) })
            SoundCard(
                id = o.getString("id"),
                prompt = o.optString("prompt"),
                audioPrompt = o.optString("audioPrompt").takeIf { o.has("audioPrompt") },
                takes = takes,
                selected = o.optInt("selected", 0).coerceIn(0, (takes.size - 1).coerceAtLeast(0)),
                seconds = o.optDouble("seconds", 3.0).toFloat(),
                createdAt = o.optLong("createdAt"),
            )
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun save(cards: List<SoundCard>) {
        val arr = JSONArray()
        cards.forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id); put("prompt", c.prompt)
                c.audioPrompt?.let { put("audioPrompt", it) }
                put("takes", JSONArray(c.takes.map { writeTake(it) }))
                put("selected", c.selected)
                put("seconds", c.seconds.toDouble())
                put("createdAt", c.createdAt)
            })
        }
        val tmp = File(file.parentFile, "cards.json.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(file)) { file.writeText(arr.toString()); tmp.delete() }
    }

    fun soundFile(card: SoundCard): File? = card.fileName?.let { File(soundsDir, it) }
    fun takeFile(take: Take) = File(soundsDir, take.fileName)

    private fun readTake(o: JSONObject): Take {
        val p = o.optJSONArray("peaks")
        return Take(
            fileName = o.getString("fileName"),
            seed = o.optLong("seed"),
            durationSec = o.optDouble("durationSec", 0.0).toFloat(),
            peaks = if (p == null) emptyList() else List(p.length()) { p.getDouble(it).toFloat() },
        )
    }

    private fun writeTake(t: Take) = JSONObject().apply {
        put("fileName", t.fileName); put("seed", t.seed); put("durationSec", t.durationSec.toDouble())
        put("peaks", JSONArray(t.peaks.map { Math.round(it * 1000) / 1000.0 }))
    }
}
