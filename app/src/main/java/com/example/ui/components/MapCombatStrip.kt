package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Enemy
import com.example.data.StatusEffectType
import com.example.data.TurnCombatQueueState
import com.example.engine.MapCombatRules
import com.example.ui.theme.*

/** Non-modal field combat panel; the map and movement remain interactive on every player turn. */
@Composable
fun MapCombatStrip(queue: TurnCombatQueueState, target: Enemy?, canAct: Boolean,
                   attackReady: Boolean, onDefend: () -> Unit, onStim: () -> Unit,
                   onChem: (StatusEffectType) -> Unit) {
    var chemsOpen by remember { mutableStateOf(false) }
    val ap = MapCombatRules.playerAp(queue)
    val maxAp = queue.combatants.firstOrNull { it.isPlayer }?.maxActionPoints ?: MapCombatRules.BASE_AP
    val color = if (canAct) ImmersiveTeal else ImmersiveAccentOrange
    Column(
        Modifier.fillMaxWidth().background(ImmersiveSurface)
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(if (canAct) "ROUND ${queue.roundNumber}  •  YOUR TURN" else
                    "${queue.activeCombatant?.name ?: "NPC"}  •  ACTING",
                    color = color, fontWeight = FontWeight.Bold, fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("AP $ap/$maxAp   •   MOVE 1 AP", color = ImmersiveTextMuted, fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace, maxLines = 1)
            }
            Column(Modifier.weight(1f)) {
                Text(target?.name ?: "Select hostile", color = if (attackReady) AcidYellow else ImmersiveText,
                    fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (target != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${target.hp}/${target.maxHp} HP", color = ImmersiveTextMuted, fontSize = 9.sp)
                        Text(if (attackReady) "IN RANGE" else if (canAct) "BLOCKED/FAR" else "",
                            color = if (attackReady) ImmersiveTeal else ImmersiveAccentOrange, fontSize = 9.sp)
                    }
                    LinearProgressIndicator(progress = { (target.hp.toFloat() / target.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(3.dp), color = ToxicRed, trackColor = ImmersiveBackground)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CombatFieldButton("DEFEND", canAct, onDefend, Modifier.weight(1f))
            CombatFieldButton("STIM", canAct, onStim, Modifier.weight(1f))
            Box(Modifier.weight(1f)) {
                CombatFieldButton("CHEMS", canAct, { chemsOpen = true }, Modifier.fillMaxWidth())
                DropdownMenu(expanded = chemsOpen && canAct, onDismissRequest = { chemsOpen = false }) {
                    listOf(
                        StatusEffectType.ADRENALINE to "Adrenaline",
                        StatusEffectType.REGENERATION to "Nano-Regen",
                        StatusEffectType.STUN to "Shock",
                        StatusEffectType.CORROSION to "Corrosion",
                        StatusEffectType.POISON to "Poison",
                        StatusEffectType.RADIATION to "Cleanse"
                    ).forEach { (type, label) ->
                        val targeted = type in listOf(StatusEffectType.STUN, StatusEffectType.CORROSION, StatusEffectType.POISON)
                        DropdownMenuItem(text = { Text(label) }, enabled = !targeted || attackReady,
                            onClick = { chemsOpen = false; onChem(type) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CombatFieldButton(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Button(onClick = onClick, enabled = enabled,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(4.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ImmersiveSurfaceVariant, contentColor = ImmersiveText)) {
        Text(label, fontSize = 11.sp, maxLines = 1)
    }
}
