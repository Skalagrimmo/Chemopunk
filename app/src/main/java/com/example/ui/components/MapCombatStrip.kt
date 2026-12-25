package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Enemy
import com.example.data.TurnCombatQueueState
import com.example.engine.MapCombatRules
import com.example.ui.theme.*

/** A single status row, with actions alongside the movement pad instead of taking a second bar. */
@Composable
fun MapCombatStrip(queue: TurnCombatQueueState, target: Enemy?, canAct: Boolean, attackReady: Boolean) {
    val ap = MapCombatRules.playerAp(queue)
    val maxAp = queue.combatants.firstOrNull { it.isPlayer }?.maxActionPoints ?: MapCombatRules.BASE_AP
    val turnColor = if (canAct) ImmersiveTeal else ImmersiveAccentOrange
    Row(Modifier.fillMaxWidth().background(ImmersiveSurface).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (canAct) "YOUR TURN · R${queue.roundNumber}" else "${queue.activeCombatant?.name ?: "NPC"} ACTING",
                color = turnColor, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("AP $ap/$maxAp · MOVE 1", color = ImmersiveText, fontSize = 11.sp, maxLines = 1)
        }
        Column(Modifier.weight(1f)) {
            Text(target?.name ?: "Select hostile",
                color = if (attackReady) AcidYellow else ImmersiveText,
                fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (target != null) {
                Text("${target.hp}/${target.maxHp} HP · " + if (attackReady) "IN RANGE" else if (canAct) "OUT OF RANGE" else "WAIT",
                    color = ImmersiveTextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                LinearProgressIndicator(progress = { (target.hp.toFloat() / target.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(3.dp), color = ToxicRed, trackColor = ImmersiveBackground)
            }
        }
    }
}
