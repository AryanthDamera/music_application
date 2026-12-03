package com.arya.music.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arya.music.ui.theme.Accent
import com.arya.music.ui.theme.Ink
import com.arya.music.ui.theme.Muted
import com.arya.music.ui.theme.Panel

@Composable
fun SettingsScreen(
    crossfadeEnabled: Boolean,
    crossfadeDurationSeconds: Int,
    onCrossfadeEnabledChange: (Boolean) -> Unit,
    onCrossfadeDurationChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "PLAYBACK",
            color = Accent,
            style = MaterialTheme.typography.labelLarge
        )
        Column(
            Modifier.fillMaxWidth()
                .background(Panel, RoundedCornerShape(18.dp))
                .padding(18.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Crossfade",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "Blend the end of one song into the next",
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = crossfadeEnabled,
                    onCheckedChange = onCrossfadeEnabledChange
                )
            }

            if (crossfadeEnabled) {
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Transition duration",
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$crossfadeDurationSeconds seconds",
                        color = Accent,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Slider(
                    value = crossfadeDurationSeconds.toFloat(),
                    onValueChange = { onCrossfadeDurationChange(it.toInt().coerceIn(1, 12)) },
                    valueRange = 1f..12f,
                    steps = 10
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("1 sec", color = Muted, style = MaterialTheme.typography.labelSmall)
                    Text("12 sec", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text(
            "Crossfade blends consecutive tracks in your playback queue. It is skipped when there is no next track.",
            color = Muted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
