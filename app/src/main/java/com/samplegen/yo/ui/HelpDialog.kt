package com.samplegen.yo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Tips for getting good results from Stable Audio 3 Small SFX.
 * Based on our on-device benchmark (CLAP scores over several seeds), see /benchmark.
 */
private data class Tip(val title: String, val body: String, val good: String? = null, val bad: String? = null)

private val TIPS = listOf(
    Tip("Describe the action, not just the thing",
        "Say what makes the sound and what it does.",
        good = "dog barking", bad = "dog"),
    Tip("Add a little detail",
        "Material, size, speed or place help a lot.",
        good = "old wooden door creaking open slowly", bad = "door"),
    Tip("Best at single, sharp events",
        "Knocks, animal calls, coughs, clicks, horns and explosions work well. " +
            "Weak at steady backgrounds (rain, wind), very soft sounds like kisses, music and spoken words."),
    Tip("Write in English",
        "The model was trained on English descriptions."),
    Tip("Keep samples short",
        "1–3 s works best for one-shots. Tap the length button on a card, or set the default above."),
    Tip("Every try sounds different",
        "The same text gives a different result each time. Use the variants below or ⋯ → New variation."),
)

// Prompts that scored best in our benchmark (recognised as the right sound with high CLAP similarity).
private val EXAMPLES = listOf(
    "dog barking",
    "cat meowing",
    "frog croaking at night",
    "rooster crowing",
    "knocking on a wooden door",
    "old wooden door creaking open slowly",
    "man coughing",
    "car horn honking",
    "camera shutter click",
    "explosion",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HelpDialog(
    variantsEnabled: Boolean,
    onVariantsChange: (Boolean) -> Unit,
    defaultSeconds: Float,
    onDefaultSecondsChange: (Float) -> Unit,
    onTryExample: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings & tips") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // ---- settings
                Row(
                    Modifier.fillMaxWidth().clickable { onVariantsChange(!variantsEnabled) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = variantsEnabled, onCheckedChange = onVariantsChange)
                    Column(Modifier.padding(start = 4.dp)) {
                        Text("Make 3 variants per sound", style = MaterialTheme.typography.bodyMedium)
                        Text("Pick the best one by ear. Takes about 3× longer.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Default length", style = MaterialTheme.typography.bodyMedium)
                    Text("For new cards. Each card can still be changed.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DURATIONS.forEach { d ->
                            FilterChip(selected = defaultSeconds == d, onClick = { onDefaultSecondsChange(d) },
                                label = { Text("${if (d % 1f == 0f) d.toInt().toString() else d.toString()} s") })
                        }
                    }
                }

                HorizontalDivider()
                TIPS.forEach { t ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(t.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(t.body, style = MaterialTheme.typography.bodySmall)
                        t.good?.let {
                            Text("✓  $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        t.bad?.let {
                            Text("✗  $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                HorizontalDivider()
                Text("Try one", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EXAMPLES.forEach { ex ->
                        SuggestionChip(onClick = { onTryExample(ex); onDismiss() }, label = { Text(ex) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
    )
}
