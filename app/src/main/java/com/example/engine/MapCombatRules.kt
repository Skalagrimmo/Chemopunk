package com.example.engine

import com.example.data.CombatantType
import com.example.data.Enemy
import com.example.data.Player
import com.example.data.TileType
import com.example.data.TurnCombatQueueState
import com.example.data.TurnPhase
import kotlin.math.abs
import kotlin.math.hypot

/** Shared, deterministic rules for the on-map encounter. One attack/item/defend ends the turn. */
object MapCombatRules {
    const val BASE_AP = 2
    const val MOVE_AP = 1
    const val ATTACK_RANGE = 3.0f
    const val NPC_STEP_DELAY_MS = 190L

    fun playerCanAct(queue: TurnCombatQueueState): Boolean =
        !queue.isCombatActive || (queue.turnPhase == TurnPhase.PLAYER_INPUT &&
            queue.activeCombatantId == "player" && playerAp(queue) > 0)

    fun playerAp(queue: TurnCombatQueueState): Int =
        queue.combatants.firstOrNull { it.isPlayer }?.actionPoints ?: 0

    fun spendMove(queue: TurnCombatQueueState): TurnCombatQueueState =
        queue.copy(combatants = queue.combatants.map {
            if (it.isPlayer) it.copy(actionPoints = (it.actionPoints - MOVE_AP).coerceAtLeast(0)) else it
        })

    fun npcOrder(queue: TurnCombatQueueState): List<String> =
        queue.combatants.filter { it.isAlive && !it.isPlayer }
            .sortedWith(compareByDescending<com.example.data.CombatQueueEntity> { it.initiative }.thenBy { it.id })
            .map { it.id }.distinct()

    fun markTurn(queue: TurnCombatQueueState, id: String, phase: TurnPhase,
                 resetAp: Boolean = false): TurnCombatQueueState =
        queue.copy(
            activeCombatantId = id, currentTurnIndex = queue.combatants.indexOfFirst { it.id == id }.coerceAtLeast(0),
            turnPhase = phase, combatants = queue.combatants.map {
                it.copy(isCurrentTurn = it.id == id, actionPoints =
                    if (!it.isPlayer) it.actionPoints else if (resetAp) it.maxActionPoints
                    else if (phase != TurnPhase.PLAYER_INPUT) 0 else it.actionPoints)
            }
        )

    fun distance(player: Player, enemy: Enemy): Float = hypot(player.x - enemy.x, player.y - enemy.y)

    fun canAttack(player: Player, enemy: Enemy, map: List<List<TileType>>): Boolean =
        enemy.isAlive && !enemy.isAlly && distance(player, enemy) <= ATTACK_RANGE &&
            lineOfSight(player.x.toInt(), player.y.toInt(), enemy.x.toInt(), enemy.y.toInt(), map)

    /** Grid ray traversal including both side cells when a ray crosses an exact corner. */
    fun lineOfSight(x0: Int, y0: Int, x1: Int, y1: Int, map: List<List<TileType>>): Boolean {
        fun clear(x: Int, y: Int) = map.getOrNull(y)?.getOrNull(x)?.let { it != TileType.WALL } == true
        if (!clear(x0, y0) || !clear(x1, y1)) return false
        var x = x0
        var y = y0
        val dx = abs(x1 - x0)
        val dy = abs(y1 - y0)
        val sx = if (x1 >= x0) 1 else -1
        val sy = if (y1 >= y0) 1 else -1
        var ix = 0
        var iy = 0
        while (ix < dx || iy < dy) {
            val lhs = (1L + 2L * ix) * dy
            val rhs = (1L + 2L * iy) * dx
            when {
                lhs == rhs -> {
                    if (!clear(x + sx, y) || !clear(x, y + sy)) return false
                    x += sx; y += sy; ix++; iy++
                }
                lhs < rhs -> { x += sx; ix++ }
                else -> { y += sy; iy++ }
            }
            if (!clear(x, y)) return false
        }
        return true
    }

    fun isThreat(player: Player, enemy: Enemy): Boolean =
        enemy.isAlive && !enemy.isAlly && distance(player, enemy) <= maxOf(3f, enemy.detectionRadius * 1.35f)
}
