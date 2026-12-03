package com.samplegen.yo.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.samplegen.yo.ml.ModelFiles
import com.samplegen.yo.ml.Sa3Engine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel) {
    val cards by vm.cards.collectAsStateWithLifecycle()
    val jobs by vm.jobs.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    val playProgress by vm.playProgress.collectAsStateWithLifecycle()
    val model by vm.model.collectAsStateWithLifecycle()
    val focusId by vm.focusRequest.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var modelDialog by remember { mutableStateOf(false) }
    var helpDialog by remember { mutableStateOf(false) }
    val variantsEnabled by vm.variantsEnabled.collectAsStateWithLifecycle()
    val defaultSeconds by vm.defaultSeconds.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text("SampleGen Yo") },
                actions = {
                    IconButton(onClick = { helpDialog = true }) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, "Tips")
                    }
                    IconButton(onClick = { vm.refreshModel(); modelDialog = true }) {
                        Icon(Icons.Filled.Memory, "Model",
                            tint = if (model.ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.addCard() },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("New sound") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!model.ready) item(key = "model-banner") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    onClick = { modelDialog = true },
                ) {
                    Text(
                        "The AI model is not downloaded yet. Tap here (~${ModelFiles.totalMb} MB, one time).",
                        modifier = Modifier.padding(14.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            itemsIndexed(cards, key = { _, c -> c.id }) { i, card ->
                val id = card.id
                SoundCardView(
                    card = card,
                    job = jobs[id],
                    isPlaying = playing == id,
                    playProgress = if (playing == id) playProgress else 0f,
                    isFirst = i == 0,
                    isLast = i == cards.lastIndex,
                    requestFocus = focusId == id,
                    variantCount = if (variantsEnabled) 3 else 1,
                    onFocusConsumed = vm::focusConsumed,
                    a = CardActions(
                        onPrompt = { vm.updatePrompt(id, it) },
                        onPlay = { vm.onPlayPressed(id) },
                        onRegenerate = { vm.generate(id, newSeed = true) },
                        onSeconds = { vm.setSeconds(id, it) },
                        onDuplicate = { vm.duplicate(id) },
                        onMoveUp = { vm.move(id, -1) },
                        onMoveDown = { vm.move(id, +1) },
                        onShare = { vm.shareIntent(id)?.let(context::startActivity) },
                        onSaveToMusic = { vm.saveToMusic(id) },
                        onDelete = { vm.delete(id) },
                        onTake = { i -> if (playing == id && card.selected == i) vm.stop() else vm.selectTake(id, i) },
                    ),
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    if (helpDialog) HelpDialog(
        variantsEnabled = variantsEnabled,
        onVariantsChange = vm::setVariantsEnabled,
        defaultSeconds = defaultSeconds,
        onDefaultSecondsChange = vm::setDefaultSeconds,
        onTryExample = vm::addCardAndGenerate,
    ) { helpDialog = false }

    if (modelDialog) ModelDialog(
        model,
        onDownload = vm::startDownload,
        onCancelDownload = vm::cancelDownload,
        onImport = vm::importModelFiles,
        onRefresh = vm::refreshModel,
    ) { modelDialog = false }
}

@Composable
private fun ModelDialog(
    model: ModelState,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onImport: (List<android.net.Uri>) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onImport(uris)
    }
    val dl = model.download
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI model") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Stable Audio 3 Small SFX (Q8) — runs entirely on your phone. " +
                    "Internet is only needed for the one-time download (~${ModelFiles.totalMb} MB).",
                    style = MaterialTheme.typography.bodySmall)
                ModelFiles.PARTS.forEach { part ->
                    val ok = part !in model.missing
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null,
                            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        Text("  ${part.label}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (dl != null) {
                    val frac = if (dl.totalBytes > 0) dl.doneBytes.toFloat() / dl.totalBytes else 0f
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    Text("Downloading: ${dl.doneBytes / 1_000_000} / ${dl.totalBytes / 1_000_000} MB (${dl.active} files)",
                        style = MaterialTheme.typography.labelSmall)
                }
                model.copying?.let {
                    Text("Copying $it…", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (!model.ready && dl == null) {
                    Text("You can also import already downloaded .gguf files, or copy them with adb to:",
                        style = MaterialTheme.typography.labelSmall)
                    SelectionContainer {
                        Text(model.dir.absolutePath, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (model.ready) Text("Ready · ${Sa3Engine.version()}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            when {
                dl != null -> TextButton(onClick = onCancelDownload) { Text("Stop download") }
                !model.ready -> TextButton(onClick = onDownload, enabled = model.copying == null) { Text("Download") }
                else -> TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            Row {
                if (!model.ready && dl == null)
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = model.copying == null) { Text("Import") }
                if (!model.ready) TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}
