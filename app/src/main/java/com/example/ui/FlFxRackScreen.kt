package com.example.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StudioUiState
import com.example.audio.FlFxCategory
import com.example.audio.FlFxMeterSnapshot
import com.example.audio.FlFxSlot
import com.example.audio.FlFxType
import com.example.audio.formatFxValue
import com.example.audio.formatMmSs
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioConsoleBorder
import com.example.ui.theme.StudioConsoleMuted
import com.example.ui.theme.StudioFxBg
import com.example.ui.theme.StudioFxBorder
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioRed
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioText
import com.example.ui.theme.StudioTextBright

@Composable
fun FlFxRackScreen(
    uiState: StudioUiState,
    activeMeter: FlFxMeterSnapshot,
    onOpenMenu: () -> Unit,
    onCloseMenu: () -> Unit,
    onAddModule: (FlFxType) -> Unit,
    onPasteModule: () -> Unit,
    onSelectSlot: (String) -> Unit,
    onToggleSlot: (String) -> Unit,
    onDeleteSlot: (String) -> Unit,
    onMoveSlot: (String, Int) -> Unit,
    onCopySlot: (FlFxSlot) -> Unit,
    onUpdateSlot: (FlFxSlot) -> Unit,
    onResetSlot: (String) -> Unit,
    onCloseRack: () -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = uiState.fxSlots.firstOrNull { it.id == uiState.selectedFxSlotId }
        ?: uiState.fxSlots.firstOrNull()

    Box(modifier = modifier.fillMaxSize().background(StudioFxBg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Studio FX Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFF252B36), Color(0xFF1A1E26))))
                    .border(1.dp, StudioConsoleBorder)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "FL FX RACK",
                    color = StudioOrange,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp
                )
                Text(
                    "${uiState.fxSlots.count { it.enabled }} / ${uiState.fxSlots.size} ACTIVE",
                    color = StudioTeal,
                    fontSize = 8.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                ConsoleActionButton(
                    text = "+ ADD FX",
                    borderColor = StudioOrange,
                    filled = true,
                    onClick = onOpenMenu,
                    testTag = "fx_add_btn"
                )
                ConsoleActionButton(
                    text = "DONE",
                    borderColor = StudioTeal,
                    onClick = onCloseRack,
                    testTag = "fx_done_btn"
                )
            }

            // Body: Left Chain Slots | Right Module Editor
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // LEFT: Active FX Rack Chain
                Column(
                    modifier = Modifier
                        .width(136.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF11151C))
                        .border(1.dp, StudioFxBorder, RoundedCornerShape(8.dp))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "MASTER CHAIN",
                        color = StudioConsoleMuted,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (uiState.fxSlots.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("RACK EMPTY", color = StudioMuted, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text("Tap + ADD FX", color = StudioOrange, fontSize = 7.5.sp)
                            }
                        } else {
                            uiState.fxSlots.forEachIndexed { idx, slot ->
                                val isSel = selected?.id == slot.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isSel) slot.type.accent.copy(alpha = 0.22f) else Color(0xFF191E28))
                                        .border(
                                            1.dp,
                                            if (isSel) slot.type.accent else Color(0xFF28303E),
                                            RoundedCornerShape(6.dp)
                                        )
                                        .clickable { onSelectSlot(slot.id) }
                                        .padding(horizontal = 6.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    // Bypass LED
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .clickable { onToggleSlot(slot.id) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(if (slot.enabled) slot.type.accent else Color(0xFF3E4654))
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            slot.type.displayName,
                                            color = if (slot.enabled) StudioTextBright else StudioMuted,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${idx + 1} • ${slot.type.category.title}",
                                            color = StudioMuted,
                                            fontSize = 6.2.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom quick "+ ADD MODULE" button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF232934))
                            .border(1.dp, StudioOrange.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                            .clickable { onOpenMenu() }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add Module", tint = StudioOrange, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("ADD MODULE", color = StudioOrange, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // RIGHT: Selected Module Editor (Graph + Vertical Faders + Rotary Knobs)
                if (selected == null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF10141B))
                            .border(1.dp, StudioFxBorder, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("FL STUDIO FX RACK", color = StudioTextBright, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.4.sp)
                            Text("25 PRO MODULES • ECHO • LEVEL • FILTERS • MISC", color = StudioMuted, fontSize = 8.5.sp)
                            ConsoleActionButton(
                                text = "OPEN FX MENU",
                                borderColor = StudioOrange,
                                filled = true,
                                onClick = onOpenMenu,
                                testTag = "fx_open_empty_btn"
                            )
                        }
                    }
                } else {
                    FlModuleDetailPanel(
                        slot = selected,
                        meter = activeMeter,
                        onToggleOn = { onToggleSlot(selected.id) },
                        onReset = { onResetSlot(selected.id) },
                        onCopy = { onCopySlot(selected) },
                        onDelete = { onDeleteSlot(selected.id) },
                        onMoveUp = { onMoveSlot(selected.id, -1) },
                        onMoveDown = { onMoveSlot(selected.id, 1) },
                        onUpdateSlot = onUpdateSlot,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }

            // Bottom Transport Footer
            ConsoleTransportFooter(
                label = if (selected != null) "${selected.type.displayName.uppercase()} • ${if (selected.enabled) "ON" else "BYPASSED"}" else "FX RACK READY",
                timeText = formatMmSs(if (uiState.tracks.isNotEmpty()) uiState.editPositionSec else uiState.homePositionSec),
                isPlaying = uiState.isPlaying,
                accentColor = selected?.type?.accent ?: StudioOrange,
                onRewind = onRewind,
                onPlayPause = onPlayPause,
                onStop = onStop
            )
        }

        // Exact 4-Column FL Studio Mobile FX Selector Overlay (Matching Photo)
        if (uiState.showFxMenu) {
            FlStudioFourColumnFxMenu(
                canPaste = uiState.copiedFxSlot != null,
                onPaste = { onPasteModule(); onCloseMenu() },
                onPick = { type -> onAddModule(type); onCloseMenu() },
                onClose = onCloseMenu
            )
        }
    }
}

@Composable
private fun FlModuleDetailPanel(
    slot: FlFxSlot,
    meter: FlFxMeterSnapshot,
    onToggleOn: () -> Unit,
    onReset: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onUpdateSlot: (FlFxSlot) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = slot.type.accent
    val faderParams = slot.type.params.filter { it.isFader }
    val knobParams = slot.type.params.filter { !it.isFader }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF131822))
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Module Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    slot.type.displayName.uppercase(),
                    color = accent,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    maxLines = 1
                )
                Text(
                    slot.type.category.title,
                    color = StudioMuted,
                    fontSize = 6.8.sp,
                    letterSpacing = 0.8.sp
                )
            }
            StudioToggleSwitch(checked = slot.enabled, onToggle = onToggleOn, testTag = "fx_slot_toggle")
            IconButton(onClick = onMoveUp) {
                Icon(Icons.Filled.ArrowUpward, contentDescription = "Move Up", tint = StudioText, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onMoveDown) {
                Icon(Icons.Filled.ArrowDownward, contentDescription = "Move Down", tint = StudioText, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy FX", tint = StudioTeal, modifier = Modifier.size(15.dp))
            }
            IconButton(onClick = onReset) {
                Icon(Icons.Filled.Refresh, contentDescription = "Reset FX", tint = StudioText, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete FX", tint = StudioRed, modifier = Modifier.size(16.dp))
            }
        }

        // Mode selector chips
        if (slot.type.modes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                slot.type.modes.forEachIndexed { idx, modeName ->
                    val active = slot.modeIndex == idx
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (active) accent.copy(alpha = 0.25f) else Color(0xFF1D2330))
                            .border(1.dp, if (active) accent else Color(0xFF31394A), RoundedCornerShape(4.dp))
                            .clickable {
                                var next = slot.copy(modeIndex = idx)
                                // Apply helpful presets for Graphic EQ mode buttons
                                if (slot.type == FlFxType.GRAPHIC_EQ) {
                                    val bands = when (idx) {
                                        1 -> listOf(-3f, -2f, 0f, 1f, 2f, 3f, 3.5f, 2.5f, 2f, 1.5f)
                                        2 -> listOf(5f, 4.5f, 2.5f, 0f, -1f, 0f, 0.5f, 1f, 1.5f, 1f)
                                        3 -> listOf(0f, 0f, 0f, 0f, 1f, 2f, 3f, 4f, 4.5f, 5f)
                                        else -> List(10) { 0f }
                                    }
                                    next = next.copy(graphicBands = bands)
                                }
                                onUpdateSlot(next)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            modeName,
                            color = if (active) accent else StudioMuted,
                            fontSize = 7.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Split Body: Top Graph/Leveller | Bottom Faders + Knobs
        FlModuleVisualizer(
            slot = slot,
            meter = meter,
            onUpdateSlot = onUpdateSlot,
            modifier = Modifier.weight(0.46f)
        )

        // Controls Row: Vertical Faders + Rotary Knobs + Master Mix Knob & Output Fader
        Row(
            modifier = Modifier
                .weight(0.54f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A1F2B))
                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Parameter Vertical Faders
            faderParams.forEach { pDef ->
                val cur = slot.p(pDef.key)
                Column(
                    modifier = Modifier.width(54.dp).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(pDef.label, color = StudioTextBright, fontSize = 6.8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(formatFxValue(cur, pDef.unit), color = accent, fontSize = 7.sp, fontFamily = JetBrainsMonoFontFamily)
                    MetallicVerticalFader(
                        value = cur,
                        min = pDef.min,
                        max = pDef.max,
                        accentColor = accent,
                        bipolarCenter = pDef.min < 0f && pDef.max > 0f,
                        onValueChange = { onUpdateSlot(slot.withParam(pDef.key, it)) },
                        onDoubleTapReset = { onUpdateSlot(slot.withParam(pDef.key, pDef.default)) },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
            }

            // Rotary Knobs Grid (fine controls + MIX knob)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                knobParams.forEach { pDef ->
                    val cur = slot.p(pDef.key)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        StudioRotaryKnob(
                            value = cur,
                            min = pDef.min,
                            max = pDef.max,
                            accentColor = accent,
                            size = 38.dp,
                            onValueChange = { onUpdateSlot(slot.withParam(pDef.key, it)) },
                            onDoubleTapReset = { onUpdateSlot(slot.withParam(pDef.key, pDef.default)) }
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(pDef.label, color = StudioText, fontSize = 6.8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(formatFxValue(cur, pDef.unit), color = accent, fontSize = 6.8.sp, fontFamily = JetBrainsMonoFontFamily)
                    }
                }

                // Always include Rotary MIX (Dry/Wet) Knob
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    StudioRotaryKnob(
                        value = slot.mix * 100f,
                        min = 0f,
                        max = 100f,
                        accentColor = StudioOrange,
                        size = 40.dp,
                        onValueChange = { onUpdateSlot(slot.copy(mix = (it / 100f).coerceIn(0f, 1f))) },
                        onDoubleTapReset = { onUpdateSlot(slot.copy(mix = FlFxSlot.defaultMixFor(slot.type))) }
                    )
                    Spacer(Modifier.height(3.dp))
                    Text("MIX", color = StudioOrange, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                    Text("${(slot.mix * 100).toInt()}%", color = StudioOrange, fontSize = 6.8.sp, fontFamily = JetBrainsMonoFontFamily)
                }
            }

            // Dedicated Output Volume Fader on the right of EVERY module
            Column(
                modifier = Modifier.width(50.dp).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("VOL", color = StudioTeal, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                Text("${(slot.outputLevel * 100).toInt()}%", color = StudioTeal, fontSize = 6.8.sp, fontFamily = JetBrainsMonoFontFamily)
                MetallicVerticalFader(
                    value = slot.outputLevel,
                    min = 0f,
                    max = 1.5f,
                    accentColor = StudioTeal,
                    onValueChange = { onUpdateSlot(slot.copy(outputLevel = it.coerceIn(0f, 1.5f))) },
                    onDoubleTapReset = { onUpdateSlot(slot.copy(outputLevel = 1f)) },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Exact 4-column FL Studio Mobile FX Selector matching the user's photo:
 * Paste... + ECHO | LEVEL | FILTERS | MISC
 */
@Composable
private fun FlStudioFourColumnFxMenu(
    canPaste: Boolean,
    onPaste: () -> Unit,
    onPick: (FlFxType) -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE81C222B))
            .clickable { onClose() }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFBAC4D0), Color(0xFFAAB5C2))))
                .border(1.5.dp, Color(0xFF475262), RoundedCornerShape(12.dp))
                .clickable(enabled = false) {}
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Top bar with Paste... + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (canPaste) "Paste..." else "Paste...",
                    color = if (canPaste) Color(0xFF1F2733) else Color(0xFF6B7787),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = canPaste) { onPaste() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                IconButton(onClick = onClose, modifier = Modifier.testTag("fx_menu_close")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close Menu", tint = Color(0xFF283240))
                }
            }
            HorizontalDivider(color = Color(0xFF8C97A6))
            Spacer(Modifier.height(6.dp))

            // Exact 4 Columns: ECHO | LEVEL | FILTERS | MISC
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlFxCategory.entries.forEach { cat ->
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = cat.title,
                            color = Color(0xFF2E3744),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
                        )
                        FlFxType.byCategory(cat).forEach { fxType ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onPick(fxType) }
                                    .padding(horizontal = 4.dp, vertical = 5.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = fxType.displayName,
                                    color = Color(0xFF2A323E),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
