package com.samplegen.yo.ml

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Downloads the model files through the system DownloadManager (continues while the app is closed,
 * shows a notification). Files land in "models-dl" and are moved into the model folder
 * only once complete, so a half-downloaded file is never loaded.
 */
class ModelDownloader(private val ctx: Context, private val modelDir: File) {

    data class Progress(val doneBytes: Long, val totalBytes: Long, val active: Int)

    sealed interface Event {
        data class Finished(val fileName: String) : Event
        data class Failed(val fileName: String, val reason: Int) : Event
    }

    private val dm = ctx.getSystemService(DownloadManager::class.java)
    private val prefs = ctx.getSharedPreferences("model_downloads", Context.MODE_PRIVATE)
    private val stagingDir: File get() = (ctx.getExternalFilesDir(STAGING) ?: File(ctx.filesDir, STAGING)).apply { mkdirs() }

    fun hasActive() = ids().isNotEmpty()

    fun start() {
        val active = ids().keys
        for (part in ModelFiles.missing(modelDir)) {
            if (part.fileName in active) continue
            File(stagingDir, part.fileName).delete()
            val req = DownloadManager.Request(Uri.parse(part.url))
                .setTitle("SampleGen: ${part.label}")
                .setDescription(part.fileName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(ctx, STAGING, part.fileName)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
            prefs.edit().putLong(part.fileName, dm.enqueue(req)).apply()
        }
    }

    fun cancel() {
        val ids = ids().values.toLongArray()
        if (ids.isNotEmpty()) dm.remove(*ids)
        prefs.edit().clear().apply()
        stagingDir.listFiles()?.forEach { it.delete() }
    }

    /** Updates the state; returns null when no downloads are active. */
    fun poll(onEvent: (Event) -> Unit): Progress? {
        val byId = ids().entries.associate { (name, id) -> id to name }
        if (byId.isEmpty()) return null
        var done = 0L; var total = 0L; var active = 0
        val seen = HashSet<Long>()
        dm.query(DownloadManager.Query().setFilterById(*byId.keys.toLongArray()))?.use { c ->
            val iId = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val iStatus = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            val iDone = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val iTotal = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val iReason = c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
            while (c.moveToNext()) {
                val id = c.getLong(iId); val name = byId[id] ?: continue
                seen += id
                val partTotal = c.getLong(iTotal).takeIf { it > 0 }
                    ?: (ModelFiles.PARTS.firstOrNull { it.fileName == name }?.approxMb ?: 0) * 1_000_000L
                when (c.getInt(iStatus)) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        val src = File(stagingDir, name)
                        val dst = File(modelDir, name)
                        dst.delete()
                        if (!src.renameTo(dst)) { src.copyTo(dst, overwrite = true); src.delete() }
                        forget(name)
                        onEvent(Event.Finished(name))
                    }
                    DownloadManager.STATUS_FAILED -> {
                        forget(name); dm.remove(id)
                        onEvent(Event.Failed(name, c.getInt(iReason)))
                    }
                    else -> {
                        active++
                        done += c.getLong(iDone).coerceAtLeast(0)
                        total += partTotal
                    }
                }
            }
        }
        // download removed from outside (e.g. from the notification)
        byId.filterKeys { it !in seen }.values.forEach { forget(it) }
        return if (active == 0) null else Progress(done, total, active)
    }

    private fun ids(): Map<String, Long> = prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()
    private fun forget(name: String) = prefs.edit().remove(name).apply()

    private companion object { const val STAGING = "models-dl" }
}
