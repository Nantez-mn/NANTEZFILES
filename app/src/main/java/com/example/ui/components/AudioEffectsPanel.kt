package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.media.AudioPlaybackState
import com.example.media.EqBandUi
import com.example.media.ReverbPresetOption
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val ConsoleBg = Color(0xFF191B1F)
private val ConsoleSurface = Color(0xFF23262C)
private val ConsoleBorder = Color(0xFF343942)
private val ConsoleTrackBg = Color(0xFF0E1013)
private val ConsoleGold = Color(0xFFF3C33C)
private val ConsolePurple = Color(0xFFBFA1FF)
private val ConsoleText = Color(0xFFF2F4F8)
private val ConsoleMuted = Color(0xFF9EA5B1)

@Composable
fun AudioEffectsSideConsole(
    state: AudioPlaybackState,
    showBackChevron: Boolean,
    onClose: () -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onBandLevelChange: (Short, Short) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onResetFlat: () -> Unit,
    onSaveCustom: () -> Unit,
    onToggleBassBoost: (Boolean) -> Unit,
    onBassBoostChange: (Float) -> Unit,
    onToggleVirtualizer: (Boolean) -> Unit,
    onVirtualizerChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleAmplifier: (Boolean) -> Unit,
    onAmplifierChange: (Float) -> Unit,
    onSelectReverb: (ReverbPresetOption) -> Unit,
    onToggleBalance: (Boolean) -> Unit,
    onLeftBalanceChange: (Float) -> Unit,
    onRightBalanceChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = EQ, 1 = VOL

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_effects_console"),
        color = ConsoleBg,
        shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: Back chevron | EQ / VOL segmented tabs | Equalizer icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showBackChevron) {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("eq_close_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Back to player",
                            tint = ConsoleText
                        )
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }

                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center
                ) {
                    ConsoleTabButton(
                        title = "EQ",
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        modifier = Modifier
                            .width(96.dp)
                            .testTag("eq_tab_button")
                    )
                    ConsoleTabButton(
                        title = "VOL",
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        modifier = Modifier
                            .width(96.dp)
                            .testTag("vol_tab_button")
                    )
                }

                IconButton(onClick = { activeTab = if (activeTab == 0) 1 else 0 }) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = "Audio Effects",
                        tint = ConsoleGold
                    )
                }
            }

            if (activeTab == 0) {
                EqConsoleTab(
                    state = state,
                    onToggleEq = onToggleEq,
                    onBandLevelChange = onBandLevelChange,
                    onSelectPreset = onSelectPreset,
                    onResetFlat = onResetFlat,
                    onSaveCustom = onSaveCustom,
                    onToggleBassBoost = onToggleBassBoost,
                    onBassBoostChange = onBassBoostChange,
                    onToggleVirtualizer = onToggleVirtualizer,
                    onVirtualizerChange = onVirtualizerChange,
                    modifier = Modifier.weight(1f)
                )
            } else {
                VolReverbConsoleTab(
                    state = state,
                    onVolumeChange = onVolumeChange,
                    onToggleAmplifier = onToggleAmplifier,
                    onAmplifierChange = onAmplifierChange,
                    onSelectReverb = onSelectReverb,
                    onToggleBalance = onToggleBalance,
                    onLeftBalanceChange = onLeftBalanceChange,
                    onRightBalanceChange = onRightBalanceChange,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ConsoleTabButton(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            color = if (selected) ConsoleGold else ConsoleText.copy(alpha = 0.78f),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            letterSpacing = 0.8.sp
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(if (selected) ConsoleGold else Color.Transparent)
        )
    }
}

@Composable
private fun EqConsoleTab(
    state: AudioPlaybackState,
    onToggleEq: (Boolean) -> Unit,
    onBandLevelChange: (Short, Short) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onResetFlat: () -> Unit,
    onSaveCustom: () -> Unit,
    onToggleBassBoost: (Boolean) -> Unit,
    onBassBoostChange: (Float) -> Unit,
    onToggleVirtualizer: (Boolean) -> Unit,
    onVirtualizerChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var presetMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // EQ Toggle + Preset Picker Bar (matching screenshot)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "EQ",
                    color = ConsoleText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                HardwareSwitch(
                    checked = state.eqEnabled,
                    onCheckedChange = onToggleEq,
                    modifier = Modifier.testTag("eq_master_switch")
                )
            }

            Box {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = ConsoleTrackBg,
                    modifier = Modifier
                        .border(1.dp, ConsoleBorder, RoundedCornerShape(6.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable { presetMenuExpanded = true }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.presetNames.getOrElse(state.selectedPresetIndex) { "Custom" },
                                color = ConsoleText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Presets",
                                tint = ConsoleMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(18.dp)
                                .background(ConsoleBorder)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Reset Flat",
                            tint = ConsoleText,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable(onClick = onResetFlat)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Save Custom EQ",
                            tint = ConsoleGold,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable(onClick = onSaveCustom)
                        )
                    }
                }
                DropdownMenu(
                    expanded = presetMenuExpanded,
                    onDismissRequest = { presetMenuExpanded = false }
                ) {
                    state.presetNames.forEachIndexed { idx, presetName ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = presetName,
                                    fontWeight = if (idx == state.selectedPresetIndex) FontWeight.Bold else FontWeight.Normal,
                                    color = if (idx == state.selectedPresetIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                presetMenuExpanded = false
                                onSelectPreset(idx)
                            }
                        )
                    }
                }
            }
        }

        // 5-Band Vertical Faders
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            state.bands.take(5).forEach { band ->
                VerticalEqFader(
                    band = band,
                    minMb = state.minLevelMb,
                    maxMb = state.maxLevelMb,
                    enabled = state.eqEnabled,
                    onLevelChange = { level -> onBandLevelChange(band.index, level) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        // Bass Boost & Virtualizer Left-to-Right Horizontal Bars
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "BASS BOOST",
                        color = ConsoleText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 0.7.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${(state.bassBoostStrength * 100f).roundToInt()}%",
                            color = if (state.bassBoostEnabled) ConsoleGold else ConsoleMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        HardwareSwitch(
                            checked = state.bassBoostEnabled,
                            onCheckedChange = onToggleBassBoost,
                            modifier = Modifier.testTag("bass_boost_switch")
                        )
                    }
                }
                HorizontalHardwareSlider(
                    value = state.bassBoostStrength,
                    enabled = true,
                    onValueChange = onBassBoostChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bass_boost_bar")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "VIRTUALIZER",
                        color = ConsoleText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 0.7.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${(state.virtualizerStrength * 100f).roundToInt()}%",
                            color = if (state.virtualizerEnabled) ConsoleGold else ConsoleMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        HardwareSwitch(
                            checked = state.virtualizerEnabled,
                            onCheckedChange = onToggleVirtualizer,
                            modifier = Modifier.testTag("virtualizer_switch")
                        )
                    }
                }
                HorizontalHardwareSlider(
                    value = state.virtualizerStrength,
                    enabled = true,
                    onValueChange = onVirtualizerChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("virtualizer_bar")
                )
            }
        }
    }
}

@Composable
private fun VolReverbConsoleTab(
    state: AudioPlaybackState,
    onVolumeChange: (Float) -> Unit,
    onToggleAmplifier: (Boolean) -> Unit,
    onAmplifierChange: (Float) -> Unit,
    onSelectReverb: (ReverbPresetOption) -> Unit,
    onToggleBalance: (Boolean) -> Unit,
    onLeftBalanceChange: (Float) -> Unit,
    onRightBalanceChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val reverbRows = remember {
        listOf(
            listOf(
                ReverbPresetOption.SMALL_ROOM,
                ReverbPresetOption.MIDDLE_ROOM,
                ReverbPresetOption.LARGE_ROOM
            ),
            listOf(
                ReverbPresetOption.MEDIUM_HALL,
                ReverbPresetOption.LARGE_HALL
            ),
            listOf(
                ReverbPresetOption.PLATE,
                ReverbPresetOption.VOCALS
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // VOLUME section
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "VOLUME",
                color = ConsoleText,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 0.8.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HorizontalHardwareSlider(
                    value = state.systemVolumePercent,
                    enabled = true,
                    onValueChange = onVolumeChange,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(state.systemVolumePercent * 100f).roundToInt()}%",
                    color = ConsoleText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(38.dp),
                    textAlign = TextAlign.End
                )
            }
        }

        // AMPLIFIER section
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AMPLIFIER",
                    color = ConsoleText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 0.8.sp
                )
                HardwareSwitch(
                    checked = state.amplifierEnabled,
                    onCheckedChange = onToggleAmplifier,
                    modifier = Modifier.testTag("amplifier_switch")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HorizontalHardwareSlider(
                    value = state.amplifierPercent,
                    enabled = state.amplifierEnabled,
                    onValueChange = onAmplifierChange,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(state.amplifierPercent * 100f).roundToInt()}%",
                    color = if (state.amplifierEnabled) ConsoleText else ConsoleMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(38.dp),
                    textAlign = TextAlign.End
                )
            }
        }

        // REVERB 2x3 Grid section
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "REVERB",
                color = ConsoleText,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 0.8.sp
            )
            reverbRows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { opt ->
                        val selected = state.reverbPreset == opt
                        Surface(
                            onClick = { onSelectReverb(opt) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) ConsoleSurface else Color(0xFF21242B),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) ConsoleGold else ConsoleBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .testTag("reverb_${opt.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(
                                    text = opt.label,
                                    color = if (selected) ConsoleGold else ConsoleText,
                                    fontSize = 11.5.sp,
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

        // SOUND BALANCE section (Left & Right Left-to-Right Horizontal Bars)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SOUND BALANCE",
                    color = ConsoleText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 0.8.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Center",
                        color = ConsoleGold,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                onLeftBalanceChange(1f)
                                onRightBalanceChange(1f)
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    HardwareSwitch(
                        checked = state.balanceEnabled,
                        onCheckedChange = onToggleBalance,
                        modifier = Modifier.testTag("balance_switch")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "L",
                    color = if (state.balanceEnabled) ConsoleGold else ConsoleMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(16.dp)
                )
                HorizontalHardwareSlider(
                    value = state.leftBalance,
                    enabled = true,
                    onValueChange = onLeftBalanceChange,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("balance_left_bar")
                )
                Text(
                    text = "${(state.leftBalance * 100f).roundToInt()}%",
                    color = ConsoleText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(38.dp),
                    textAlign = TextAlign.End
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "R",
                    color = if (state.balanceEnabled) ConsoleGold else ConsoleMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(16.dp)
                )
                HorizontalHardwareSlider(
                    value = state.rightBalance,
                    enabled = true,
                    onValueChange = onRightBalanceChange,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("balance_right_bar")
                )
                Text(
                    text = "${(state.rightBalance * 100f).roundToInt()}%",
                    color = ConsoleText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(38.dp),
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@Composable
private fun VerticalEqFader(
    band: EqBandUi,
    minMb: Short,
    maxMb: Short,
    enabled: Boolean,
    onLevelChange: (Short) -> Unit,
    modifier: Modifier = Modifier
) {
    val minF = minMb.toFloat()
    val maxF = maxMb.toFloat().coerceAtLeast(minF + 1f)
    val norm = ((band.levelMb - minF) / (maxF - minF)).coerceIn(0f, 1f)
    val dbInt = (band.levelMb / 100f).roundToInt()
    val dbLabel = if (dbInt > 0) "+$dbInt" else "$dbInt"

    var trackHeightPx by remember { mutableIntStateOf(1) }

    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = dbLabel,
            color = if (enabled) ConsoleText else ConsoleMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .width(44.dp)
                .onSizeChanged { trackHeightPx = it.height.coerceAtLeast(1) }
                .pointerInput(minMb, maxMb) {
                    detectTapGestures { offset ->
                        val frac = (1f - (offset.y / trackHeightPx.toFloat())).coerceIn(0f, 1f)
                        val lvl = (minF + frac * (maxF - minF)).roundToInt().toShort()
                        onLevelChange(lvl)
                    }
                }
                .pointerInput(minMb, maxMb) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val frac = (1f - (change.position.y / trackHeightPx.toFloat())).coerceIn(0f, 1f)
                        val lvl = (minF + frac * (maxF - minF)).roundToInt().toShort()
                        onLevelChange(lvl)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackW = 6.dp.toPx()
                val padV = 12.dp.toPx()
                val usableH = (size.height - padV * 2f).coerceAtLeast(1f)
                val cx = size.width / 2f

                // Track background
                drawRoundRect(
                    color = ConsoleTrackBg,
                    topLeft = Offset(cx - trackW / 2f, padV),
                    size = Size(trackW, usableH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )

                // Active fill from bottom up to thumb
                val thumbY = padV + usableH * (1f - norm)
                val fillColor = if (enabled) ConsoleGold else ConsoleMuted.copy(alpha = 0.45f)
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(cx - trackW / 2f, thumbY),
                    size = Size(trackW, (padV + usableH - thumbY).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )

                // Hardware fader cap
                val capW = 24.dp.toPx()
                val capH = 16.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF454952), Color(0xFF202329), Color(0xFF393D45))
                    ),
                    topLeft = Offset(cx - capW / 2f, thumbY - capH / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawLine(
                    color = if (enabled) ConsoleGold else ConsoleMuted,
                    start = Offset(cx - capW / 3f, thumbY),
                    end = Offset(cx + capW / 3f, thumbY),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = band.label,
            color = ConsoleMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun HorizontalHardwareSlider(
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val norm = value.coerceIn(0f, 1f)
    var widthPx by remember { mutableIntStateOf(1) }

    Box(
        modifier = modifier
            .height(34.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(enabled) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                    onValueChange(frac)
                }
            }
            .pointerInput(enabled) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                    onValueChange(frac)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackH = 6.dp.toPx()
            val padH = 10.dp.toPx()
            val usableW = (size.width - padH * 2f).coerceAtLeast(1f)
            val cy = size.height / 2f
            val thumbX = padH + usableW * norm

            drawRoundRect(
                color = ConsoleTrackBg,
                topLeft = Offset(padH, cy - trackH / 2f),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
            drawRoundRect(
                color = if (enabled) ConsoleGold else ConsoleMuted.copy(alpha = 0.35f),
                topLeft = Offset(padH, cy - trackH / 2f),
                size = Size((thumbX - padH).coerceAtLeast(0f), trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )

            val capW = 16.dp.toPx()
            val capH = 24.dp.toPx()
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(Color(0xFF454952), Color(0xFF202329), Color(0xFF393D45))
                ),
                topLeft = Offset(thumbX - capW / 2f, cy - capH / 2f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            drawLine(
                color = if (enabled) ConsoleGold else ConsoleMuted,
                start = Offset(thumbX, cy - capH / 3f),
                end = Offset(thumbX, cy + capH / 3f),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}

@Composable
private fun HardwareSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbOffsetX = with(LocalDensity.current) { if (checked) 18.dp.toPx().roundToInt() else 2.dp.toPx().roundToInt() }
    Box(
        modifier = modifier
            .width(42.dp)
            .height(22.dp)
            .clip(CircleShape)
            .background(if (checked) ConsoleGold else Color(0xFF111317))
            .border(1.dp, if (checked) ConsoleGold else ConsoleBorder, CircleShape)
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffsetX, 0) }
                .size(18.dp)
                .clip(CircleShape)
                .background(Color(0xFF282B32))
                .border(1.dp, Color(0xFF474C56), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (checked) ConsoleGold else ConsoleMuted)
            )
        }
    }
}
