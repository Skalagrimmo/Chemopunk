package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.StatusEffectType
import com.example.ui.theme.*

/** Large thumb targets in portrait, independent corner pads in landscape. */
@Composable
fun ControlDPad(
    onMoveNorth: () -> Unit,
    onMoveSouth: () -> Unit,
    onMoveWest: () -> Unit,
    onMoveEast: () -> Unit,
    onMoveNorthWest: () -> Unit = {},
    onMoveNorthEast: () -> Unit = {},
    onMoveSouthWest: () -> Unit = {},
    onMoveSouthEast: () -> Unit = {},
    onAction: () -> Unit = {},
    onOpenInventory: () -> Unit = {},
    onWaitTurn: () -> Unit = {},
    combatActive: Boolean = false,
    controlsEnabled: Boolean = true,
    attackEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
    walking: Boolean = false,
    actionLabel: String = "INTERACT",
    onDefend: () -> Unit = {},
    onStim: () -> Unit = {},
    onChem: (StatusEffectType) -> Unit = {}
) {
    val config = LocalConfiguration.current
    val cellSize = if (overlay) 40.dp else if (config.screenWidthDp < 350) 42.dp else 46.dp
    val shape = RoundedCornerShape(12.dp)
    val panelColor = ImmersiveSurface.copy(alpha = if (overlay) 0.90f else 1f)
    val mainLabel = if (combatActive) "ATTACK" else if (walking) "STOP" else actionLabel
    val canPrimary = controlsEnabled && (!combatActive || attackEnabled)
    var chemsOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth()
            .background(if (overlay) Color.Transparent else ImmersiveSurface)
            .padding(horizontal = if (overlay) 6.dp else 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(
            Modifier.clip(shape).background(panelColor).border(1.dp, ImmersiveSurfaceVariant, shape).padding(3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                DirectionCell(cellSize, -45f, "North-West", "btn_move_north_west", controlsEnabled, onMoveNorthWest)
                DirectionCell(cellSize, 0f, "North", "btn_move_north", controlsEnabled, onMoveNorth)
                DirectionCell(cellSize, 45f, "North-East", "btn_move_north_east", controlsEnabled, onMoveNorthEast)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                DirectionCell(cellSize, -90f, "West", "btn_move_west", controlsEnabled, onMoveWest)
                Box(Modifier.size(cellSize).clip(RoundedCornerShape(8.dp))
                    .background(ImmersiveTeal.copy(alpha = 0.20f))
                    .border(1.dp, ImmersiveTeal.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .clickable(enabled = canPrimary, onClick = onAction).testTag("btn_action_center"),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.FlashOn, contentDescription = mainLabel,
                        tint = if (canPrimary) ImmersiveTeal else ImmersiveTextMuted, modifier = Modifier.size(20.dp))
                }
                DirectionCell(cellSize, 90f, "East", "btn_move_east", controlsEnabled, onMoveEast)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                DirectionCell(cellSize, -135f, "South-West", "btn_move_south_west", controlsEnabled, onMoveSouthWest)
                DirectionCell(cellSize, 180f, "South", "btn_move_south", controlsEnabled, onMoveSouth)
                DirectionCell(cellSize, 135f, "South-East", "btn_move_south_east", controlsEnabled, onMoveSouthEast)
            }
        }
        Column(
            (if (overlay) Modifier.width(162.dp) else Modifier.weight(1f).padding(start = 8.dp))
                .clip(shape).background(panelColor).border(1.dp, ImmersiveSurfaceVariant, shape).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            DeckButton(mainLabel, "btn_action", canPrimary, onAction,
                Modifier.fillMaxWidth().height(if (overlay) 40.dp else 48.dp),
                primary = true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DeckButton(if (combatActive) "END TURN" else "WAIT", "btn_wait_turn", controlsEnabled, onWaitTurn,
                    Modifier.weight(1f).height(if (overlay) 36.dp else 42.dp))
                DeckButton(if (combatActive) "DEFEND" else "PACK",
                    if (combatActive) "btn_defend" else "btn_dpad_inventory",
                    controlsEnabled, if (combatActive) onDefend else onOpenInventory,
                    Modifier.weight(1f).height(if (overlay) 36.dp else 42.dp))
            }
            if (combatActive) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DeckButton("STIM", "btn_combat_stim", controlsEnabled, onStim,
                        Modifier.weight(1f).height(if (overlay) 36.dp else 42.dp))
                    Box(Modifier.weight(1f)) {
                        DeckButton("CHEMS", "btn_combat_chems", controlsEnabled, { chemsOpen = true },
                            Modifier.fillMaxWidth().height(if (overlay) 36.dp else 42.dp))
                        DropdownMenu(expanded = chemsOpen && controlsEnabled && combatActive,
                            onDismissRequest = { chemsOpen = false }) {
                            listOf(
                                StatusEffectType.ADRENALINE to "Adrenaline",
                                StatusEffectType.REGENERATION to "Nano-Regen",
                                StatusEffectType.STUN to "Shock",
                                StatusEffectType.CORROSION to "Corrosion",
                                StatusEffectType.POISON to "Poison",
                                StatusEffectType.RADIATION to "Cleanse"
                            ).forEach { (type, label) ->
                                val targeted = type in listOf(StatusEffectType.STUN, StatusEffectType.CORROSION, StatusEffectType.POISON)
                                DropdownMenuItem(text = { Text(label) }, enabled = !targeted || attackEnabled,
                                    onClick = { chemsOpen = false; onChem(type) })
                            }
                        }
                    }
                }
            } else {
                Text(if (walking) "Tap STOP or an arrow to cancel" else "Tap a tile to move",
                    color = ImmersiveTextMuted, fontSize = 10.sp, maxLines = 1,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 3.dp))
            }
        }
    }
}

@Composable
private fun DirectionCell(size: androidx.compose.ui.unit.Dp, rotation: Float, description: String,
                          tag: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(7.dp)
    Box(Modifier.size(size).clip(shape).background(ImmersiveSurfaceVariant)
        .border(1.dp, ImmersiveTeal.copy(alpha = 0.4f), shape)
        .clickable(enabled = enabled, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Default.ArrowUpward, contentDescription = description,
            tint = if (enabled) ImmersiveTeal else ImmersiveTextMuted.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp).rotate(rotation))
    }
}

@Composable
private fun DeckButton(label: String, tag: String, enabled: Boolean, onClick: () -> Unit,
                       modifier: Modifier, primary: Boolean = false) {
    val color = if (primary) ImmersiveTeal else ImmersiveSurfaceVariant
    Button(onClick = onClick, enabled = enabled, modifier = modifier.testTag(tag),
        shape = RoundedCornerShape(8.dp), contentPadding = PaddingValues(horizontal = 3.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color,
            contentColor = if (primary) ImmersiveBackground else ImmersiveText)) {
        Text(label, maxLines = 1, fontSize = if (primary) 14.sp else 11.sp, fontWeight = FontWeight.Bold)
    }
}
