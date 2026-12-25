package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Player
import com.example.engine.AmbientAudioProfile
import com.example.ui.theme.*

/** Portrait field HUD, single-line instruments in landscape. */
@Composable
fun HudOverlay(
    player: Player,
    audioProfile: AmbientAudioProfile,
    onOpenInventory: () -> Unit,
    onOpenStoryNotes: () -> Unit,
    onOpenMarkdownEditor: () -> Unit,
    onOpenQuests: () -> Unit = {},
    onOpenSkills: () -> Unit = {},
    onOpenSynthesis: () -> Unit = {},
    zoneName: String = "Sector 7",
    factionReps: Map<String, Int> = emptyMap(),
    companions: List<com.example.data.Companion> = emptyList(),
    onTogglePalette: () -> Unit = {},
    onToggleAudioMute: () -> Unit = {},
    isEncumbered: Boolean = false,
    combatActive: Boolean = false,
    screenRelativeArrows: Boolean = true,
    onToggleArrowMode: () -> Unit = {},
    onToggleMap: () -> Unit = {},
    mapVisible: Boolean = true
) {
    var toolsOpen by remember { mutableStateOf(false) }
    val config = LocalConfiguration.current
    val compact = config.screenWidthDp > config.screenHeightDp || config.screenHeightDp < 460
    val hp = (player.hp.toFloat() / player.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val tox = (player.toxicity.toFloat() / player.maxToxicity.coerceAtLeast(1)).coerceIn(0f, 1f)
    val hpColor = if (hp < 0.3f) ToxicRed else ImmersiveTeal
    val toxColor = if (tox > 0.6f) ToxicRed else AcidYellow
    val menu: @Composable () -> Unit = {
        Box {
            IconButton(onClick = { toolsOpen = true }, modifier = Modifier.size(42.dp).testTag("btn_hud_tools")) {
                Icon(Icons.Default.MoreVert, contentDescription = "Tools and settings", tint = ImmersiveTeal)
            }
            DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                DropdownMenuItem(text = { Text("Inventory") }, enabled = !combatActive,
                    onClick = { toolsOpen = false; onOpenInventory() }, modifier = Modifier.testTag("btn_inventory"))
                DropdownMenuItem(text = { Text("Quest journal") }, enabled = !combatActive,
                    onClick = { toolsOpen = false; onOpenQuests() })
                DropdownMenuItem(text = { Text("Character skills") }, enabled = !combatActive,
                    onClick = { toolsOpen = false; onOpenSkills() })
                DropdownMenuItem(text = { Text("Chem synthesis") }, enabled = !combatActive,
                    onClick = { toolsOpen = false; onOpenSynthesis() })
                HorizontalDivider()
                DropdownMenuItem(text = { Text(if (mapVisible) "Hide minimap" else "Show minimap") },
                    onClick = { toolsOpen = false; onToggleMap() })
                DropdownMenuItem(text = { Text(if (screenRelativeArrows) "Arrows: screen-relative ✓" else "Arrows: grid-relative ✓") },
                    onClick = { toolsOpen = false; onToggleArrowMode() })
                DropdownMenuItem(text = { Text(if (audioProfile.isMuted) "Unmute audio" else "Mute audio") },
                    onClick = { toolsOpen = false; onToggleAudioMute() }, modifier = Modifier.testTag("btn_toggle_audio"))
                DropdownMenuItem(text = { Text("Change palette") },
                    onClick = { toolsOpen = false; onTogglePalette() }, modifier = Modifier.testTag("btn_toggle_palette"))
                DropdownMenuItem(text = { Text("Story archive") }, enabled = !combatActive,
                    onClick = { toolsOpen = false; onOpenStoryNotes() }, modifier = Modifier.testTag("btn_story"))
                DropdownMenuItem(text = { Text("Markdown editor") }, enabled = !combatActive,
                    onClick = { toolsOpen = false; onOpenMarkdownEditor() }, modifier = Modifier.testTag("btn_md_editor"))
            }
        }
    }
    Column(Modifier.fillMaxWidth().background(ImmersiveSurface).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (compact) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ZoneIdentity(player, zoneName, Modifier.weight(1.25f))
                VitalGauge("HP", "${player.hp}/${player.maxHp}", hp, hpColor, Modifier.weight(1f))
                VitalGauge("TOX", "${player.toxicity}%", tox, toxColor, Modifier.weight(0.85f))
                menu()
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ZoneIdentity(player, zoneName, Modifier.weight(1f))
                menu()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VitalGauge("HEALTH", "${player.hp}/${player.maxHp}", hp, hpColor, Modifier.weight(1f))
                VitalGauge("TOXICITY", "${player.toxicity}%", tox, toxColor, Modifier.weight(1f))
            }
            if (!combatActive) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ToolButton("QUESTS", "btn_quests", onOpenQuests, Modifier.weight(1f))
                    ToolButton("SKILLS", "btn_skills", onOpenSkills, Modifier.weight(1f))
                    ToolButton("CHEMS", "btn_synthesis", onOpenSynthesis, Modifier.weight(1f))
                }
            }
        }
        if (isEncumbered || player.statusEffects.isNotEmpty() || (!compact && companions.isNotEmpty())) {
            val indicators = buildList {
                if (isEncumbered) add("OVERWEIGHT")
                player.statusEffects.forEach { add("${it.name} ${it.durationTurns}t") }
                if (!compact) companions.forEach { add("${it.name} ${it.hp}/${it.maxHp}") }
            }.joinToString(" · ")
            Text(indicators, color = if (isEncumbered) ToxicRed else ImmersiveText,
                fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ZoneIdentity(player: Player, zone: String, modifier: Modifier) {
    Column(modifier) {
        Text(zone, color = ImmersiveText, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("LV ${player.level} · ${player.credits} CR · XP ${player.exp}",
            color = AcidYellow, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun VitalGauge(label: String, value: String, progress: Float, tint: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(5.dp)
    Column(modifier.clip(shape).background(ImmersiveBackground)
        .border(1.dp, tint.copy(alpha = 0.4f), shape).padding(horizontal = 5.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(value, color = ImmersiveText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp),
            color = tint, trackColor = ImmersiveSurfaceVariant)
    }
}

@Composable
private fun ToolButton(label: String, tag: String, action: () -> Unit, modifier: Modifier) {
    Box(modifier.height(38.dp).clip(RoundedCornerShape(6.dp)).background(ImmersiveSurfaceVariant)
        .clickable(onClick = action).testTag(tag), contentAlignment = Alignment.Center) {
        Text(label, color = ImmersiveText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
