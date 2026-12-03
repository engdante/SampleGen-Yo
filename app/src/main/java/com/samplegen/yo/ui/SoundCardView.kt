package com.samplegen.yo.ui

import androidx.compose.material3.AssistChip
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.samplegen.yo.data.SoundCard

class CardActions(
    val onPrompt: (String) -> Unit,
    val onPlay: () -> Unit,
    val onRegenerate: () -> Unit,
    val onSeconds: (Float) -> Unit,
    val onDuplicate: () -> Unit,
    val onMoveUp: () -> Unit,
    val onMoveDown: () -> Unit,
    val onShare: () -> Unit,
    val onSaveToMusic: () -> Unit,
    val onDelete: () -> Unit,
    /** Tap on a variant chip: select it and play it (or stop if it is already playing). */
    val onTake: (Int) -> Unit,
)

val DURATIONS = listOf(1f, 2f, 3f, 5f, 8f, 11f)

@Composable
fun SoundCardView(
    card: SoundCard,
    job: JobState?,
    isPlaying: Boolean,
    playProgress: Float,
    isFirst: Boolean,
    isLast: Boolean,
    requestFocus: Boolean,
    /** How many variant buttons to show (1 = variants off). */
    variantCount: Int,
    onFocusConsumed: () -> Unit,
    a: CardActions,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var durationDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(requestFocus) {
        if (requestFocus) { runCatching { focus.requestFocus() }; onFocusConsumed() }
    }

    ElevatedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = card.prompt,
                    onValueChange = a.onPrompt,
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    singleLine = true,
                    placeholder = { Text("Frog, squeaky door…") },
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Go,
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    keyboardActions = KeyboardActions(onGo = { focusManager.clearFocus(); a.onPlay() }),
                    shape = MaterialTheme.shapes.medium,
                )
                Spacer(Modifier.width(8.dp))
                PlayButton(card, job, isPlaying, a.onPlay)
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        MenuItem("New variation", Icons.Filled.Refresh, card.prompt.isNotBlank() && job == null) { menuOpen = false; a.onRegenerate() }
                        MenuItem("Duplicate", Icons.Filled.ContentCopy) { menuOpen = false; a.onDuplicate() }
                        MenuItem("Move up", Icons.Filled.ArrowUpward, !isFirst) { menuOpen = false; a.onMoveUp() }
                        MenuItem("Move down", Icons.Filled.ArrowDownward, !isLast) { menuOpen = false; a.onMoveDown() }
                        HorizontalDivider()
                        MenuItem("Share", Icons.Filled.Share, card.hasAudio) { menuOpen = false; a.onShare() }
                        MenuItem("Save to Music", Icons.Filled.Download, card.hasAudio) { menuOpen = false; a.onSaveToMusic() }
                        HorizontalDivider()
                        MenuItem("Delete", Icons.Filled.Delete) { menuOpen = false; confirmDelete = true }
                    }
                }
            }

            // status row: progress / waveform
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp)) {
                when (job) {
                    is JobState.Running -> Column {
                        LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth())
                        Text(job.label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    }
                    JobState.Queued -> Column {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Queued…", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    }
                    null -> if (card.hasAudio) Column {
                        Waveform(card.peaks, isPlaying, playProgress, Modifier.fillMaxWidth().height(32.dp))
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${fmt(card.durationSec)} s · #${card.seed}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            AnimatedVisibility(card.isStale) {
                                Text("prompt changed – ▶ will generate a new one", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    } else Text("${fmt(card.seconds)} s · tap ✦ to generate", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // bottom row: [1] [2] [3] ........ [3 s]
            // variant buttons are always visible and light up as soon as their take is ready
            val slots = maxOf(variantCount, card.takes.size)
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (slots > 1) {
                    val busy = (job as? JobState.Running)?.variant ?: if (job != null) 0 else -1
                    for (i in 0 until slots) {
                        val generating = i == busy
                        val ready = i < card.takes.size && !generating
                        val sel = ready && i == card.selected
                        FilterChip(
                            selected = sel,
                            enabled = ready,
                            onClick = { a.onTake(i) },
                            label = { Text("${i + 1}") },
                            leadingIcon = {
                                if (generating) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                else Icon(if (sel && isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow, null,
                                    Modifier.size(16.dp))
                            },
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                AssistChip(
                    onClick = { durationDialog = true },
                    label = { Text("${fmt(card.seconds)} s") },
                    leadingIcon = { Icon(Icons.Filled.Timer, "Sound length", Modifier.size(16.dp)) },
                )
            }
        }
    }

    if (durationDialog) AlertDialog(
        onDismissRequest = { durationDialog = false },
        title = { Text("Sound length") },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DURATIONS.forEach { d ->
                    FilterChip(selected = card.seconds == d, onClick = { a.onSeconds(d); durationDialog = false },
                        label = { Text(fmt(d)) })
                }
            }
        },
        confirmButton = { TextButton(onClick = { durationDialog = false }) { Text("OK") } },
    )

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete") },
        text = { Text("Delete \"${card.prompt.ifBlank { "empty card" }}\"?") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; a.onDelete() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun MenuItem(text: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null) }, enabled = enabled, onClick = onClick)

@Composable
private fun PlayButton(card: SoundCard, job: JobState?, isPlaying: Boolean, onClick: () -> Unit) {
    FilledIconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        when {
            job != null -> Box(contentAlignment = Alignment.Center) {
                val p = (job as? JobState.Running)?.progress
                if (p != null) CircularProgressIndicator(progress = { p }, modifier = Modifier.size(36.dp), strokeWidth = 3.dp,
                    color = MaterialTheme.colorScheme.onPrimary)
                else CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 3.dp,
                    color = MaterialTheme.colorScheme.onPrimary)
                Icon(Icons.Filled.Close, "Cancel", Modifier.size(18.dp))
            }
            isPlaying -> Icon(Icons.Filled.Stop, "Stop")
            card.hasAudio && !card.isStale -> Icon(Icons.Filled.PlayArrow, "Play")
            else -> Icon(Icons.Filled.AutoAwesome, "Generate")
        }
    }
}

@Composable
private fun Waveform(peaks: List<Float>, active: Boolean, progress: Float, modifier: Modifier) {
    val played = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (active) 0.35f else 0.6f)
    Canvas(modifier) {
        if (peaks.isEmpty()) return@Canvas
        val slot = size.width / peaks.size
        val barW = (slot * 0.6f).coerceAtLeast(1f)
        val mid = size.height / 2
        peaks.forEachIndexed { i, p ->
            val h = (p * size.height).coerceAtLeast(2f)
            val color = if (active && (i + 0.5f) / peaks.size <= progress) played else idle
            drawRoundRect(color, topLeft = Offset(i * slot + (slot - barW) / 2, mid - h / 2), size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2))
        }
    }
}

private fun fmt(s: Float) = if (s % 1f == 0f) s.toInt().toString() else String.format("%.1f", s)
