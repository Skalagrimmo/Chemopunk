package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Enemy
import com.example.data.Player
import com.example.data.TileType
import com.example.ui.theme.AcidYellow
import com.example.ui.theme.ImmersiveBackground
import com.example.ui.theme.ImmersiveSurface
import com.example.ui.theme.ImmersiveSurfaceVariant
import com.example.ui.theme.ImmersiveTeal
import com.example.ui.theme.ImmersiveTextMuted
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.ToxicRed
import kotlinx.coroutines.delay

/**
 * Compact ASCII-style mini-map rendered from FOV-discovered tiles.
 * Shows walls, floors, hazards, interactables, live enemy blips and the player marker.
 */
@Composable
fun MinimapOverlay(
    mapGrid: List<List<TileType>>,
    discovered: Set<Pair<Int, Int>>,
    player: Player,
    enemies: List<Enemy>,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    onToggleSize: () -> Unit = {},
    onTileTapped: (Int, Int) -> Unit = { _, _ -> },
    destination: Pair<Int, Int>? = null
) {
    if (mapGrid.isEmpty()) return
    val rows = mapGrid.size
    val cols = mapGrid.maxOf { it.size }.coerceAtLeast(1)
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    val mapWidth = if (expanded) (if (landscape) 190.dp else 226.dp) else (if (landscape) 94.dp else 104.dp)
    val mapHeight = if (expanded) (if (landscape) 100.dp else 134.dp) else 60.dp
    Column(modifier.background(ImmersiveBackground.copy(alpha = 0.90f))
        .border(1.dp, ImmersiveSurfaceVariant).testTag("minimap_panel")) {
        Row(Modifier.size(width = mapWidth, height = 26.dp)
            .clickable(onClick = onToggleSize).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("MAP", color = ImmersiveTextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            Text(if (expanded) "−" else "+", color = AcidYellow, fontSize = 18.sp)
        }
        Canvas(Modifier.size(width = mapWidth, height = mapHeight)
            .pointerInput(expanded, rows, cols, discovered, onTileTapped) {
                detectTapGestures { point ->
                    if (!expanded) onToggleSize()
                    else {
                        val x = (point.x * cols / size.width).toInt().coerceIn(0, cols - 1)
                        val y = (point.y * rows / size.height).toInt().coerceIn(0, rows - 1)
                        if ((x to y) in discovered) onTileTapped(x, y)
                    }
                }
            }) {
            val cw = size.width / cols
            val ch = size.height / rows
            for (r in mapGrid.indices) for (c in mapGrid[r].indices) {
                if ((c to r) !in discovered) continue
                val color = when (mapGrid[r][c]) {
                    TileType.WALL -> ImmersiveSurfaceVariant
                    TileType.FLOOR -> Color(0xFF53646A)
                    TileType.TOXIC_POOL -> Color(0xFF78B259)
                    TileType.INTERACTIVE -> ImmersiveTeal
                    TileType.DOOR -> AcidYellow.copy(alpha = 0.7f)
                    TileType.EXTRACTION_LIFT -> Color(0xFFF9F1CD)
                }
                drawRect(color, Offset(c * cw, r * ch), Size(cw, ch))
            }
            enemies.filter { it.isAlive }.forEach { enemy ->
                val c = enemy.x.toInt()
                val r = enemy.y.toInt()
                if ((c to r) in discovered) drawRect(
                    if (enemy.isAlly) ImmersiveTeal else ToxicRed, Offset(c * cw, r * ch), Size(cw, ch))
            }
            destination?.let { (x, y) ->
                drawRect(AcidYellow, Offset(x * cw, y * ch), Size(cw, ch),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
            }
            drawCircle(PhosphorGreen, radius = minOf(cw, ch).coerceAtLeast(3f) * 0.50f,
                center = Offset(player.x * cw, player.y * ch))
        }
        if (expanded) Text("Tap discovered tile · White: lift", color = ImmersiveTextMuted,
            fontSize = 9.sp, modifier = Modifier.padding(3.dp))
    }
}

/**
 * Cosmetic day/night clock derived from wall-clock minutes so it advances without
 * ViewModel changes. Exposes a phase tint that the caller can overlay on the viewport.
 */
@Composable
fun DayNightIndicator(
    modifier: Modifier = Modifier,
    onPhaseTint: (Color) -> Unit = {}
) {
    val minute = remember { mutableStateOf((System.currentTimeMillis() / 60000L) % 1440) }
    LaunchedEffect(Unit) {
        while (true) {
            minute.value = (System.currentTimeMillis() / 60000L) % 1440
            delay(15000)
        }
    }
    val hour = ((minute.value / 60) % 24).toInt()
    val (phase, tint) = when (hour) {
        in 5..7 -> "DAWN" to Color(0xFF3A2A4D).copy(alpha = 0.08f)
        in 8..16 -> "DAY" to Color.Transparent
        in 17..19 -> "DUSK" to Color(0xFF5A2A1A).copy(alpha = 0.09f)
        else -> "NIGHT" to Color(0xFF0A1230).copy(alpha = 0.12f)
    }
    LaunchedEffect(tint) { onPhaseTint(tint) }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = "$phase ${hour.toString().padStart(2, '0')}:00",
            color = ImmersiveTextMuted,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}
