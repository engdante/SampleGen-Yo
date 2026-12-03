package com.samplegen.yo.ui

import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.samplegen.yo.audio.AudioPost
import com.samplegen.yo.audio.WavWriter
import com.samplegen.yo.data.CardRepository
import com.samplegen.yo.data.SoundCard
import com.samplegen.yo.data.Take
import com.samplegen.yo.ml.ModelDownloader
import com.samplegen.yo.ml.Sa3Engine
import com.samplegen.yo.ml.GenerationCancelled
import com.samplegen.yo.ml.ModelFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections
import java.util.UUID
import kotlin.random.Random

sealed interface JobState {
    data object Queued : JobState
    /** [variant] = index of the take being generated right now. */
    data class Running(val progress: Float, val label: String, val variant: Int = 0) : JobState
}

data class ModelState(
    val dir: File,
    val missing: List<ModelFiles.Part>,
    val copying: String? = null,
    val download: ModelDownloader.Progress? = null,
) {
    val ready get() = missing.isEmpty()
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = CardRepository(app.filesDir)
    private val modelDir: File = (app.getExternalFilesDir("models") ?: File(app.filesDir, "models")).apply { mkdirs() }

    private val _cards = MutableStateFlow(repo.load())
    val cards: StateFlow<List<SoundCard>> = _cards.asStateFlow()

    private val _jobs = MutableStateFlow<Map<String, JobState>>(emptyMap())
    val jobs: StateFlow<Map<String, JobState>> = _jobs.asStateFlow()

    private val _playing = MutableStateFlow<String?>(null)
    val playing: StateFlow<String?> = _playing.asStateFlow()

    /** 0..1 - playback position. */
    private val _playProgress = MutableStateFlow(0f)
    val playProgress: StateFlow<Float> = _playProgress.asStateFlow()
    private var playWatch: Job? = null

    private val _model = MutableStateFlow(ModelState(modelDir, ModelFiles.missing(modelDir)))
    val model: StateFlow<ModelState> = _model.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val prefs = app.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)

    /** Generate several takes per prompt (on by default; switch lives in the "?" dialog). */
    private val _variants = MutableStateFlow(prefs.getBoolean(KEY_VARIANTS, true))
    val variantsEnabled: StateFlow<Boolean> = _variants.asStateFlow()

    /** Length of new cards (set in the "?" dialog). */
    private val _defaultSeconds = MutableStateFlow(prefs.getFloat(KEY_SECONDS, 3f))
    val defaultSeconds: StateFlow<Float> = _defaultSeconds.asStateFlow()

    fun setDefaultSeconds(s: Float) {
        _defaultSeconds.value = s
        prefs.edit().putFloat(KEY_SECONDS, s).apply()
        // an empty card that has never been generated follows the new default
        mutate { list -> list.map { if (!it.hasAudio && it.prompt.isBlank()) it.copy(seconds = s) else it } }
    }

    fun setVariantsEnabled(on: Boolean) {
        _variants.value = on
        prefs.edit().putBoolean(KEY_VARIANTS, on).apply()
    }

    private val _focusRequest = MutableStateFlow<String?>(null)
    val focusRequest: StateFlow<String?> = _focusRequest.asStateFlow()

    private data class Request(val id: String, val newSeed: Boolean, val autoPlay: Boolean)
    private val queue = Channel<Request>(Channel.UNLIMITED)
    private val cancelled = Collections.synchronizedSet(HashSet<String>())
    private var engine: Sa3Engine? = null
    private var player: MediaPlayer? = null
    private val downloader = ModelDownloader(app, modelDir)
    private var downloadWatch: Job? = null

    init {
        if (_cards.value.isEmpty()) addCard()
        if (downloader.hasActive()) watchDownloads()
        viewModelScope.launch(Dispatchers.Default) {
            for (req in queue) process(req)
        }
    }

    // ---------------- cards

    fun addCard() {
        val c = SoundCard(id = UUID.randomUUID().toString(), seconds = _defaultSeconds.value)
        mutate { listOf(c) + it }
        _focusRequest.value = c.id
    }

    /** New card with the given prompt (e.g. from Share) and generate right away. */
    fun addCardAndGenerate(prompt: String) {
        val empty = _cards.value.firstOrNull { it.prompt.isBlank() && !it.hasAudio }
        val id = empty?.id ?: UUID.randomUUID().toString().also { newId ->
            val c = SoundCard(id = newId, seconds = _defaultSeconds.value)
            mutate { listOf(c) + it }
        }
        mutateCard(id) { it.copy(prompt = prompt) }
        generate(id, newSeed = false, autoPlay = true)
    }

    fun focusConsumed() { _focusRequest.value = null }

    fun updatePrompt(id: String, text: String) = mutateCard(id) { it.copy(prompt = text) }

    fun setSeconds(id: String, s: Float) = mutateCard(id) { it.copy(seconds = s) }

    fun duplicate(id: String) {
        val src = card(id) ?: return
        val newId = UUID.randomUUID().toString()
        val takes = src.takes.mapNotNull { t ->
            val f = repo.takeFile(t).takeIf { it.exists() } ?: return@mapNotNull null
            val name = "${newId}_${t.seed}.wav"
            f.copyTo(File(repo.soundsDir, name), overwrite = true)
            t.copy(fileName = name)
        }
        val copy = src.copy(id = newId, createdAt = System.currentTimeMillis(), takes = takes,
            selected = src.selected.coerceAtMost((takes.size - 1).coerceAtLeast(0)))
        mutate { list -> list.toMutableList().apply { add(indexOfFirst { it.id == id } + 1, copy) } }
    }

    fun move(id: String, delta: Int) = mutate { list ->
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) list else list.toMutableList().apply { Collections.swap(this, i, j) }
    }

    fun delete(id: String) {
        cancel(id)
        if (_playing.value == id) stop()
        card(id)?.takes?.forEach { repo.takeFile(it).delete() }
        mutate { list -> list.filterNot { it.id == id } }
    }

    // ---------------- generation / playback

    /** Play button: plays the current sound if it is up to date, otherwise generates it. */
    fun onPlayPressed(id: String) {
        val c = card(id) ?: return
        when {
            _jobs.value.containsKey(id) -> cancel(id)
            _playing.value == id -> stop()
            c.hasAudio && !c.isStale -> play(id)
            else -> generate(id, newSeed = false, autoPlay = true)
        }
    }

    fun generate(id: String, newSeed: Boolean, autoPlay: Boolean = true) {
        val c = card(id) ?: return
        if (c.prompt.isBlank()) { toast("Type the sound you want, e.g. \"Frog\""); return }
        if (!_model.value.ready) { toast("Model not downloaded – tap the chip icon at the top"); return }
        if (_jobs.value.containsKey(id)) return
        cancelled.remove(id)
        _jobs.update { it + (id to JobState.Queued) }
        queue.trySend(Request(id, newSeed, autoPlay))
    }

    /** Pick which take of a card Play/Share/Save use, and play it. */
    fun selectTake(id: String, index: Int) {
        val c = card(id) ?: return
        if (index !in c.takes.indices) return
        mutateCard(id) { it.copy(selected = index) }
        play(id)
    }

    fun cancel(id: String) {
        if (_jobs.value.containsKey(id)) cancelled.add(id)
    }

    private suspend fun process(req: Request) {
        val id = req.id
        try {
            if (cancelled.remove(id)) return
            val c = card(id) ?: return
            val prompt = c.prompt.trim()
            val count = if (_variants.value) VARIANTS else 1
            // Same seeds when only the prompt changed (easy A/B of wording), fresh ones for "New variation".
            val seeds = (if (req.newSeed) emptyList() else c.takes.map { it.seed }).take(count).toMutableList()
            while (seeds.size < count) seeds += Random.nextLong(1, 1_000_000)

            setJob(id, JobState.Running(0f, "Loading model…"))
            val eng = engine ?: Sa3Engine.load(modelDir).also { engine = it }
            val oldFiles = c.takes.map { it.fileName }.toMutableSet()

            for ((i, seed) in seeds.withIndex()) {
                if (id in cancelled) break
                val prefix = if (count > 1) "Variant ${i + 1}/$count · " else ""
                val t0 = System.currentTimeMillis()
                val raw = eng.generate(
                    prompt = prompt,
                    seconds = c.seconds,
                    seed = seed,
                    onProgress = { p, label -> setJob(id, JobState.Running((i + p) / count, prefix + label, i)) },
                    isCancelled = { id in cancelled },
                )
                val sample = AudioPost.toSample(raw, c.seconds)
                val name = "${id}_$seed.wav"
                withContext(Dispatchers.IO) { WavWriter.write(File(repo.soundsDir, name), sample) }
                if (card(id) == null) { File(repo.soundsDir, name).delete(); return }
                val take = Take(name, seed, sample.left.size / sample.sampleRate.toFloat(), AudioPost.peaks(sample))
                oldFiles -= name
                if (i == 0) {
                    // the first new take replaces the old set
                    if (_playing.value == id) withContext(Dispatchers.Main) { stop() }
                    oldFiles.forEach { File(repo.soundsDir, it).delete() }
                    mutateCard(id) { it.copy(audioPrompt = prompt, takes = listOf(take), selected = 0) }
                    // with variants nothing plays by itself – the user picks a take by ear
                    if (req.autoPlay && count == 1) withContext(Dispatchers.Main) { play(id) }
                } else {
                    mutateCard(id) { it.copy(takes = it.takes + take) }
                }
                android.util.Log.i("SampleGen", "\"$prompt\" take ${i + 1}/$count generated in ${System.currentTimeMillis() - t0} ms")
            }
        } catch (_: GenerationCancelled) {
        } catch (e: OutOfMemoryError) {
            engine?.close(); engine = null
            toast("Not enough memory for the model")
        } catch (e: Throwable) {
            android.util.Log.e("SampleGen", "generation failed", e)
            toast("Error: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            cancelled.remove(id)
            _jobs.update { it - id }
        }
    }

    fun play(id: String) {
        val f = card(id)?.let { repo.soundFile(it) }?.takeIf { it.exists() } ?: return
        stop()
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                setOnCompletionListener { if (player === it) stop() }
                setOnErrorListener { p, _, _ -> if (player === p) stop(); true }
                prepare(); start()
            }
            player = mp
            _playing.value = id
            _playProgress.value = 0f
            // Some phones (e.g. HyperOS) never send onCompletion - watch the state ourselves.
            playWatch = viewModelScope.launch {
                val dur = mp.duration.coerceAtLeast(1)
                delay(100)
                while (player === mp && runCatching { mp.isPlaying }.getOrDefault(false)) {
                    _playProgress.value = (mp.currentPosition.toFloat() / dur).coerceIn(0f, 1f)
                    delay(40)
                }
                if (player === mp) stop()
            }
        }.onFailure { toast("Cannot play the sound") }
    }

    fun stop() {
        playWatch?.cancel(); playWatch = null
        player?.runCatching { stop(); release() }
        player = null
        _playing.value = null
        _playProgress.value = 0f
    }

    // ---------------- share / export

    fun shareIntent(id: String): Intent? {
        val c = card(id) ?: return null
        val f = repo.soundFile(c)?.takeIf { it.exists() } ?: return null
        val app = getApplication<Application>()
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", f)
        return Intent(Intent.ACTION_SEND).apply {
            type = "audio/wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, exportName(c))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.let { Intent.createChooser(it, c.prompt) }
    }

    fun saveToMusic(id: String) = viewModelScope.launch(Dispatchers.IO) {
        val c = card(id) ?: return@launch
        val f = repo.soundFile(c)?.takeIf { it.exists() } ?: return@launch
        val resolver = getApplication<Application>().contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, exportName(c))
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/SampleGen")
        }
        runCatching {
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
            resolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } }
        }.onSuccess { toast("Saved to Music/SampleGen") }
            .onFailure { toast("Save failed: ${it.message}") }
    }

    private fun exportName(c: SoundCard) =
        c.prompt.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').ifEmpty { "sound" } + "_${c.seed}.wav"

    // ---------------- model

    fun refreshModel() {
        _model.update { it.copy(missing = ModelFiles.missing(modelDir)) }
    }

    fun startDownload() {
        if (_jobs.value.isNotEmpty()) { toast("Wait for generation to finish"); return }
        runCatching { downloader.start() }
            .onSuccess { watchDownloads() }
            .onFailure { toast("Download failed to start: ${it.message}") }
    }

    fun cancelDownload() {
        downloader.cancel()
        downloadWatch?.cancel()
        _model.update { it.copy(download = null) }
    }

    private fun watchDownloads() {
        if (downloadWatch?.isActive == true) return
        downloadWatch = viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                val p = downloader.poll { ev ->
                    when (ev) {
                        is ModelDownloader.Event.Finished -> { engine?.close(); engine = null }
                        is ModelDownloader.Event.Failed -> toast("Download of ${ev.fileName} failed (code ${ev.reason})")
                    }
                }
                _model.update { it.copy(missing = ModelFiles.missing(modelDir), download = p) }
                if (p == null) break
                delay(700)
            }
            if (_model.value.ready) toast("Model ready – type a sound and tap ✦")
        }
    }

    fun importModelFiles(uris: List<Uri>) = viewModelScope.launch(Dispatchers.IO) {
        if (_jobs.value.isNotEmpty()) { toast("Wait for generation to finish"); return@launch }
        val resolver = getApplication<Application>().contentResolver
        var imported = 0
        for (uri in uris) {
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: continue
            if (!ModelFiles.matchesAny(name)) {
                toast("Skipped file: $name"); continue
            }
            _model.update { it.copy(copying = name) }
            runCatching {
                engine?.close(); engine = null
                val tmp = File(modelDir, "$name.part")
                resolver.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } }
                val dst = File(modelDir, name); dst.delete(); tmp.renameTo(dst)
                imported++
            }.onFailure { toast("Error copying $name: ${it.message}") }
        }
        _model.update { it.copy(missing = ModelFiles.missing(modelDir), copying = null) }
        if (imported > 0) toast("Imported files: $imported")
    }

    // ---------------- helpers

    private fun card(id: String) = _cards.value.firstOrNull { it.id == id }

    private fun setJob(id: String, s: JobState) = _jobs.update { it + (id to s) }

    private fun mutateCard(id: String, f: (SoundCard) -> SoundCard) =
        mutate { list -> list.map { if (it.id == id) f(it) else it } }

    private fun mutate(f: (List<SoundCard>) -> List<SoundCard>) {
        _cards.update(f)
        // writes the latest state at the time the save runs
        viewModelScope.launch(Dispatchers.IO) { repo.save(_cards.value) }
    }

    private fun toast(msg: String) { _messages.tryEmit(msg) }

    private companion object {
        const val KEY_VARIANTS = "variants"
        const val KEY_SECONDS = "default_seconds"
        const val VARIANTS = 3
    }

    override fun onCleared() {
        stop()
        engine?.close()
        engine = null
    }
}
