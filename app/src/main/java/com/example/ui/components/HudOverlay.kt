package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Faction
import com.example.data.Player
import com.example.engine.AmbientAudioProfile
import com.example.ui.theme.AcidYellow
import com.example.ui.theme.ImmersiveAccentOrange
import com.example.ui.theme.ImmersiveBackground
import com.example.ui.theme.ImmersiveSurface
import com.example.ui.theme.ImmersiveSurfaceVariant
import com.example.ui.theme.ImmersiveTeal
import com.example.ui.theme.ImmersiveText
import com.example.ui.theme.ImmersiveTextMuted
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.ToxicRed

/** Compact field instrument panel: vital signs first, four primary tools, secondary menu. */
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
    isEncumbered: Boolean = false
) {
    var toolsOpen by remember { mutableStateOf(false) }
    val compact = LocalConfiguration.current.screenHeightDp < 460
    val hpFraction = (player.hp.toFloat() / player.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val toxFraction = (player.toxicity.toFloat() / player.maxToxicity.coerceAtLeast(1)).coerceIn(0f, 1f)
    val expNeeded = (player.level * 100).coerceAtLeast(100)
    val expCurrent = player.exp % expNeeded

    Column(
        modifier = Modifier.fillMaxWidth().background(ImmersiveSurface)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            // Identity stays on a full-width row instead of competing with eight small buttons.
            Column(Modifier.weight(1f)) {
                Text(player.name, color = ImmersiveText, fontWeight = FontWeight.Bold,
                    fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(zoneName, color = ImmersiveAccentOrange, fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 4.dp)) {
                Text("LV ${player.level}  •  ${player.credits} CR",
                    color = AcidYellow, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (!compact) Text("XP $expCurrent/$expNeeded", color = ImmersiveTextMuted,
                    fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
            Box {
                IconButton(
                    onClick = { toolsOpen = true },
                    modifier = Modifier.size(38.dp).testTag("btn_hud_tools")
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More tools", tint = ImmersiveTeal)
                }
                DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(if (audioProfile.isMuted) "Unmute audio" else "Mute audio") },
                        leadingIcon = { Icon(if (audioProfile.isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp, null) },
                        onClick = { toolsOpen = false; onToggleAudioMute() },
                        modifier = Modifier.testTag("btn_toggle_audio")
                    )
                    DropdownMenuItem(
                        text = { Text("Change palette") },
                        leadingIcon = { Icon(Icons.Default.ColorLens, null) },
                        onClick = { toolsOpen = false; onTogglePalette() },
                        modifier = Modifier.testTag("btn_toggle_palette")
                    )
                    DropdownMenuItem(
                        text = { Text("Story archive") },
                        leadingIcon = { Icon(Icons.Default.Description, null) },
                        onClick = { toolsOpen = false; onOpenStoryNotes() },
                        modifier = Modifier.testTag("btn_story")
                    )
                    DropdownMenuItem(
                        text = { Text("Markdown editor") },
                        leadingIcon = { Icon(Icons.Default.Code, null) },
                        onClick = { toolsOpen = false; onOpenMarkdownEditor() },
                        modifier = Modifier.testTag("btn_md_editor")
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            VitalGauge("HEALTH", "${player.hp}/${player.maxHp}", hpFraction,
                if (hpFraction < 0.3f) ToxicRed else ImmersiveTeal, Modifier.weight(1f))
            VitalGauge("TOXICITY", "${player.toxicity}%", toxFraction,
                if (toxFraction > 0.6f) ToxicRed else AcidYellow, Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            HudTool("PACK", Icons.Default.Inventory, "btn_inventory", ImmersiveTeal,
                onOpenInventory, Modifier.weight(1f), compact)
            HudTool("QUESTS", Icons.Default.Flag, "btn_quests", ImmersiveAccentOrange,
                onOpenQuests, Modifier.weight(1f), compact)
            HudTool("SKILLS", Icons.Default.Shield, "btn_skills", ImmersiveTeal,
                onOpenSkills, Modifier.weight(1f), compact)
            HudTool("CHEMS", Icons.Default.Science, "btn_synthesis", ImmersiveAccentOrange,
                onOpenSynthesis, Modifier.weight(1f), compact)
        }

        if (!compact && (isEncumbered || player.statusEffects.isNotEmpty() || companions.isNotEmpty())) {
            val indicators = buildList {
                if (isEncumbered) add("OVER-ENCUMBERED")
                player.statusEffects.forEach { add("${it.name} ${it.durationTurns}t") }
                companions.forEach { add("${it.name} ${it.hp}/${it.maxHp}") }
            }.joinToString("  •  ")
            Text(indicators, color = if (isEncumbered) ToxicRed else ImmersiveTextMuted,
                fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LinearProgressIndicator(progress = { expCurrent.toFloat() / expNeeded },
            modifier = Modifier.fillMaxWidth().height(2.dp), color = AcidYellow,
            trackColor = ImmersiveBackground)
    }
}

@Composable
private fun VitalGauge(label: String, value: String, progress: Float, tint: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier = modifier.clip(shape).background(ImmersiveBackground)
            .border(1.dp, tint.copy(alpha = 0.4f), shape).padding(horizontal = 6.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace)
            Text(value, color = ImmersiveText, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace)
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp),
            color = tint, trackColor = ImmersiveSurfaceVariant)
    }
}

@Composable
private fun HudTool(label: String, icon: ImageVector, tag: String, tint: Color,
                    onClick: () -> Unit, modifier: Modifier, compact: Boolean) {
    val shape = RoundedCornerShape(5.dp)
    Row(
        modifier = modifier.height(if (compact) 30.dp else 40.dp).clip(shape)
            .background(ImmersiveSurfaceVariant).border(1.dp, tint.copy(alpha = 0.36f), shape)
            .clickable(onClick = onClick).testTag(tag),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, color = ImmersiveText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
