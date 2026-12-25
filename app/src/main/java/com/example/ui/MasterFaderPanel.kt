package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.MasterRackState
import com.example.audio.levelToDb
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderLight
import com.example.ui.theme.StudioMint
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanel2
import com.example.ui.theme.StudioPink
import com.example.ui.theme.StudioRed
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioText
import com.example.ui.theme.StudioViolet
import kotlin.math.roundToInt

/**
 * FL Studio-style Master Volume & Audio Control Fader Rack overlay,
 * opened from the left Channel Rack sidebar.
 */
@Composable
fun MasterFaderPanel(
    rack: MasterRackState,
    onUpdateRack: ((MasterRackState) -> MasterRackState) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable { onDismiss() }
            .padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(listOf(StudioPanel2, Color(0xFF0E0E13))))
                .border(1.5.dp, StudioOrange.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                .clickable(enabled = false) {}
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Filled.GraphicEq,
                    contentDescription = "Master Faders",
                    tint = StudioOrange,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "FL MASTER AUDIO & VOLUME FADERS",
                        color = StudioOrange,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = "Double-tap any fader to reset • Live real-time audio shaping",
                        color = StudioMuted,
                        fontSize = 7.5.sp
                    )
                }
                IconButton(onClick = onReset, modifier = Modifier.testTag("fader_panel_reset")) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = "Reset Faders", tint = StudioText, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("fader_panel_close")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioOrange, modifier = Modifier.size(18.dp))
                }
            }

            // Main 6 Vertical Metallic Faders Row
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0B0B10))
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val volDb = levelToDb(rack.volumeLevel)
                RackFaderStrip(
                    title = "VOLUME",
                    valueText = if (rack.muted) "MUTE" else "${if (volDb >= 0f) "+" else ""}${"%.1f".format(volDb)}dB",
                    value = rack.volumeLevel,
                    min = 1f,
                    max = 15f,
                    accent = if (rack.muted) StudioRed else StudioOrange,
                    bipolar = false,
                    onChange = { v -> onUpdateRack { it.copy(volumeLevel = v, muted = false) } },
                    onReset = { onUpdateRack { it.copy(volumeLevel = 10f, muted = false) } },
                    modifier = Modifier.weight(1.15f)
                )
                RackFaderStrip(
                    title = "LOW",
                    valueText = "${if (rack.lowDb >= 0f) "+" else ""}${"%.1f".format(rack.lowDb)}dB",
                    value = rack.lowDb,
                    min = -12f,
                    max = 12f,
                    accent = StudioTeal,
                    bipolar = true,
                    onChange = { v -> onUpdateRack { it.copy(lowDb = v) } },
                    onReset = { onUpdateRack { it.copy(lowDb = 0f) } },
                    modifier = Modifier.weight(1f)
                )
                RackFaderStrip(
                    title = "MID",
                    valueText = "${if (rack.midDb >= 0f) "+" else ""}${"%.1f".format(rack.midDb)}dB",
                    value = rack.midDb,
                    min = -12f,
                    max = 12f,
                    accent = StudioBlue,
                    bipolar = true,
                    onChange = { v -> onUpdateRack { it.copy(midDb = v) } },
                    onReset = { onUpdateRack { it.copy(midDb = 0f) } },
                    modifier = Modifier.weight(1f)
                )
                RackFaderStrip(
                    title = "HIGH",
                    valueText = "${if (rack.highDb >= 0f) "+" else ""}${"%.1f".format(rack.highDb)}dB",
                    value = rack.highDb,
                    min = -12f,
                    max = 12f,
                    accent = StudioPink,
                    bipolar = true,
                    onChange = { v -> onUpdateRack { it.copy(highDb = v) } },
                    onReset = { onUpdateRack { it.copy(highDb = 0f) } },
                    modifier = Modifier.weight(1f)
                )
                RackFaderStrip(
                    title = "FX SEND",
                    valueText = "${rack.fxSend.roundToInt()}%",
                    value = rack.fxSend,
                    min = 0f,
                    max = 150f,
                    accent = StudioViolet,
                    bipolar = false,
                    onChange = { v -> onUpdateRack { it.copy(fxSend = v) } },
                    onReset = { onUpdateRack { it.copy(fxSend = 100f) } },
                    modifier = Modifier.weight(1f)
                )
                RackFaderStrip(
                    title = "WIDTH",
                    valueText = "${rack.stereoWidth.roundToInt()}%",
                    value = rack.stereoWidth,
                    min = 0f,
                    max = 200f,
                    accent = StudioMint,
                    bipolar = false,
                    onChange = { v -> onUpdateRack { it.copy(stereoWidth = v) } },
                    onReset = { onUpdateRack { it.copy(stereoWidth = 100f) } },
                    modifier = Modifier.weight(1f)
                )
            }

            // Bottom Quick Switch & Noise Remove Strength Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RackPanelToggleChip(
                    label = if (rack.muted) "MUTED" else "MUTE",
                    icon = if (rack.muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                    active = rack.muted,
                    accent = StudioRed,
                    onClick = { onUpdateRack { it.copy(muted = !it.muted) } }
                )
                RackPanelToggleChip(
                    label = "NOISE REMOVE",
                    icon = Icons.Filled.AutoFixHigh,
                    active = rack.noiseRemoveOn,
                    accent = StudioTeal,
                    onClick = { onUpdateRack { it.copy(noiseRemoveOn = !it.noiseRemoveOn) } }
                )
                if (rack.noiseRemoveOn) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF10181A))
                            .border(1.dp, StudioTeal.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "NR ${rack.noiseRemoveStrength.roundToInt()}%",
                            color = StudioTeal,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 7.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Slider(
                            value = rack.noiseRemoveStrength,
                            onValueChange = { v -> onUpdateRack { it.copy(noiseRemoveStrength = v) } },
                            valueRange = 10f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = StudioTeal,
                                activeTrackColor = StudioTeal,
                                inactiveTrackColor = Color(0xFF23282E)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                RackPanelToggleChip(
                    label = "COMP",
                    icon = Icons.Filled.Compress,
                    active = rack.compressorOn,
                    accent = StudioOrange,
                    onClick = { onUpdateRack { it.copy(compressorOn = !it.compressorOn) } }
                )
                RackPanelToggleChip(
                    label = "LIMIT",
                    icon = Icons.Filled.Shield,
                    active = rack.limiterOn,
                    accent = StudioMint,
                    onClick = { onUpdateRack { it.copy(limiterOn = !it.limiterOn) } }
                )
                RackPanelToggleChip(
                    label = "WIDE",
                    icon = Icons.Filled.SurroundSound,
                    active = rack.stereoEnhanceOn,
                    accent = StudioViolet,
                    onClick = { onUpdateRack { it.copy(stereoEnhanceOn = !it.stereoEnhanceOn) } }
                )
            }
        }
    }
}

@Composable
private fun RackFaderStrip(
    title: String,
    valueText: String,
    value: Float,
    min: Float,
    max: Float,
    accent: Color,
    bipolar: Boolean,
    onChange: (Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF14141B))
            .border(1.dp, StudioBorderLight.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            color = accent,
            fontWeight = FontWeight.Bold,
            fontSize = 8.sp,
            letterSpacing = 0.6.sp,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            MetallicVerticalFader(
                value = value,
                min = min,
                max = max,
                accentColor = accent,
                onValueChange = onChange,
                onDoubleTapReset = onReset,
                bipolarCenter = bipolar
            )
        }
        Text(
            text = valueText,
            color = StudioText,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun RackPanelToggleChip(
    label: String,
    icon: ImageVector,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) accent.copy(alpha = 0.18f) else Color(0xFF15151C))
            .border(1.dp, if (active) accent else StudioBorderLight, RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = if (active) accent else StudioMuted, modifier = Modifier.size(13.dp))
        Text(
            text = label,
            color = if (active) accent else StudioText,
            fontWeight = FontWeight.Bold,
            fontSize = 7.5.sp,
            maxLines = 1
        )
    }
}
