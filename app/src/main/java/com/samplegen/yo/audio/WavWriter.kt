package com.samplegen.yo.audio

import com.samplegen.yo.ml.StereoAudio
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 16-bit PCM stereo WAV. */
object WavWriter {
    fun write(file: File, a: StereoAudio) {
        val n = a.left.size
        val dataSize = n * 4
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataSize); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(2)
            putInt(a.sampleRate); putInt(a.sampleRate * 4); putShort(4); putShort(16)
            put("data".toByteArray()); putInt(dataSize)
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        BufferedOutputStream(FileOutputStream(tmp), 1 shl 16).use { out ->
            out.write(header.array())
            val buf = ByteBuffer.allocate(4096 * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until n) {
                buf.putShort(toPcm(a.left[i])); buf.putShort(toPcm(a.right[i]))
                if (!buf.hasRemaining()) { out.write(buf.array(), 0, buf.position()); buf.clear() }
            }
            out.write(buf.array(), 0, buf.position())
        }
        if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
    }

    private fun toPcm(v: Float): Short = (v.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
}
