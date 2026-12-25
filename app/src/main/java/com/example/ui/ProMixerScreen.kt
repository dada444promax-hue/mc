package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MeterUiState
import com.example.StudioUiState
import com.example.audio.EditTrack
import com.example.audio.MasterChannelState
import com.example.audio.formatMmSs
import com.example.audio.levelToDb
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StudioConsoleBorder
import com.example.ui.theme.StudioConsoleMuted
import com.example.ui.theme.StudioGreen
import com.example.ui.theme.StudioMasterRed
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioRed
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioTextBright

@Composable
fun ProMixerScreen(
    uiState: StudioUiState,
    meterState: MeterUiState,
    onToggleMixerOn: () -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
    onOpenFxRack: () -> Unit,
    onMasterChange: (MasterChannelState) -> Unit,
    onTrackLevelChange: (String, Float) -> Unit,
    onTrackPanChange: (String, Float) -> Unit,
    onTrackMuteToggle: (String) -> Unit,
    onTrackSoloToggle: (String) -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val master = uiState.masterChannel
    val masterDb = levelToDb(master.volumeLevel)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1A1F28))
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF252C38), Color(0xFF1B2029))))
                .border(1.dp, StudioConsoleBorder)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "MIXER",
                color = StudioOrange,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp
            )
            StudioToggleSwitch(checked = uiState.mixerOn, onToggle = onToggleMixerOn, testTag = "mixer_toggle")
            Spacer(Modifier.weight(1f))
            ConsoleActionButton(text = "FX RACK (${uiState.fxSlots.count { it.enabled }})", borderColor = StudioTeal, onClick = onOpenFxRack, testTag = "mixer_fx_btn")
            ConsoleActionButton(text = "RESET", borderColor = StudioConsoleMuted, onClick = onReset, testTag = "mixer_reset_btn")
            ConsoleActionButton(text = "DONE", borderColor = StudioOrange, filled = true, onClick = onDone, testTag = "mixer_done_btn")
        }

        // Channel Strips: MASTER + Individual Tracks
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // MASTER CHANNEL (Rotary Gain Knob + Rotary Pan Knob + Vertical Volume Fader + Live Stereo Meter)
            Column(
                modifier = Modifier
                    .width(116.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF2C2327), Color(0xFF1B191E))))
                    .border(1.5.dp, StudioMasterRed.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("MASTER", color = StudioMasterRed, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                // Rotary Knobs Row: GAIN + PAN
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        StudioRotaryKnob(
                            value = master.inputGainKnob * 100f,
                            min = 20f,
                            max = 200f,
                            accentColor = StudioOrange,
                            size = 30.dp,
                            onValueChange = { onMasterChange(master.copy(inputGainKnob = (it / 100f).coerceIn(0.2f, 2f))) },
                            onDoubleTapReset = { onMasterChange(master.copy(inputGainKnob = 1f)) }
                        )
                        Text("GAIN", color = StudioMuted, fontSize = 6.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        StudioRotaryKnob(
                            value = master.panKnob * 100f,
                            min = -100f,
                            max = 100f,
                            accentColor = StudioTeal,
                            size = 30.dp,
                            onValueChange = { onMasterChange(master.copy(panKnob = (it / 100f).coerceIn(-1f, 1f))) },
                            onDoubleTapReset = { onMasterChange(master.copy(panKnob = 0f)) }
                        )
                        Text("PAN", color = StudioMuted, fontSize = 6.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    if (master.muted) "MUTED" else "%+.1f dB".format(masterDb),
                    color = if (master.muted) StudioRed else StudioTeal,
                    fontSize = 8.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                )
                Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    MetallicVerticalFader(
                        value = master.volumeLevel,
                        min = 1f,
                        max = 15f,
                        accentColor = StudioMasterRed,
                        onValueChange = { onMasterChange(master.copy(volumeLevel = it.coerceIn(1f, 15f))) },
                        onDoubleTapReset = { onMasterChange(master.copy(volumeLevel = 10f)) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    // Twin live stereo bar meter
                    Canvas(modifier = Modifier.width(12.dp).fillMaxHeight().padding(vertical = 8.dp)) {
                        val h = size.height
                        val lh = h * meterState.leftLevel.coerceIn(0f, 1f)
                        val rh = h * meterState.rightLevel.coerceIn(0f, 1f)
                        drawRect(Color(0xFF0E1218), Offset.Zero, size)
                        drawRect(StudioGreen, Offset(1f, h - lh), Size(4f, lh))
                        drawRect(StudioGreen, Offset(7f, h - rh), Size(4f, rh))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (master.muted) StudioRed.copy(alpha = 0.25f) else Color(0xFF282E3A))
                        .border(1.dp, if (master.muted) StudioRed else Color(0xFF3E4757), RoundedCornerShape(5.dp))
                        .clickable { onMasterChange(master.copy(muted = !master.muted)) }
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (master.muted) "UNMUTE" else "MUTE", color = if (master.muted) StudioRed else StudioTextBright, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Track Channel Strips
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (uiState.tracks.isEmpty()) {
                    Box(
                        modifier = Modifier.width(260.dp).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(Color(0xFF141820)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("ADD AUDIO IN EDIT FOR TRACK STRIPS", color = StudioMuted, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    uiState.tracks.forEachIndexed { idx, track ->
                        TrackMixerStrip(
                            index = idx + 1,
                            track = track,
                            onLevelChange = { onTrackLevelChange(track.id, it) },
                            onPanChange = { onTrackPanChange(track.id, it) },
                            onMuteToggle = { onTrackMuteToggle(track.id) },
                            onSoloToggle = { onTrackSoloToggle(track.id) }
                        )
                    }
                }
            }
        }

        ConsoleTransportFooter(
            label = "MIXER • ${uiState.tracks.size} TRACKS",
            timeText = formatMmSs(uiState.editPositionSec),
            isPlaying = uiState.isPlaying,
            accentColor = StudioOrange,
            onRewind = onRewind,
            onPlayPause = onPlayPause,
            onStop = onStop
        )
    }
}

@Composable
private fun TrackMixerStrip(
    index: Int,
    track: EditTrack,
    onLevelChange: (Float) -> Unit,
    onPanChange: (Float) -> Unit,
    onMuteToggle: () -> Unit,
    onSoloToggle: () -> Unit
) {
    val accent = track.color
    Column(
        modifier = Modifier
            .width(86.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF252B36), Color(0xFF171B22))))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("CH $index", color = accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        // Rotary Pan Knob
        StudioRotaryKnob(
            value = track.pan * 100f,
            min = -100f,
            max = 100f,
            accentColor = accent,
            size = 30.dp,
            onValueChange = { onPanChange((it / 100f).coerceIn(-1f, 1f)) },
            onDoubleTapReset = { onPanChange(0f) }
        )
        Text(
            text = when {
                track.pan < -0.05f -> "L ${(-track.pan * 100).toInt()}"
                track.pan > 0.05f -> "R ${(track.pan * 100).toInt()}"
                else -> "C"
            },
            color = StudioConsoleMuted, fontSize = 6.5.sp, fontFamily = JetBrainsMonoFontFamily
        )
        // Vertical Volume Fader
        Text("%+.1f".format(levelToDb(track.level)), color = accent, fontSize = 7.sp, fontFamily = JetBrainsMonoFontFamily)
        MetallicVerticalFader(
            value = track.level,
            min = 1f,
            max = 15f,
            accentColor = accent,
            onValueChange = { onLevelChange(it.coerceIn(1f, 15f)) },
            onDoubleTapReset = { onLevelChange(10f) },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        // Mute + Solo Buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (track.mute) StudioRed else Color(0xFF282E3A))
                    .clickable { onMuteToggle() }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("M", color = if (track.mute) Color.Black else StudioMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (track.solo) StudioOrange else Color(0xFF282E3A))
                    .clickable { onSoloToggle() }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("S", color = if (track.solo) Color.Black else StudioMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
