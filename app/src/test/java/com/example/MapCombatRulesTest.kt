package com.example

import com.example.data.*
import com.example.engine.MapCombatRules
import org.junit.Assert.*
import org.junit.Test

class MapCombatRulesTest {
    private fun actor(id: String, type: CombatantType, initiative: Int, alive: Boolean = true) =
        CombatQueueEntity(id, id, "@", type, 50, 50, initiative, "READY", isAlive = alive)

    @Test fun npcPhaseRunsOtherActorsOnceAndRestoresPlayerAp() {
        val q = TurnCombatQueueState(combatants = listOf(
            actor("drone", CombatantType.ENEMY, 18),
            actor("player", CombatantType.PLAYER, 17),
            actor("dead", CombatantType.ENEMY, 16, false),
            actor("ally", CombatantType.ALLY, 14),
            actor("mutant", CombatantType.ENEMY, 12)
        ), isCombatActive = true, activeCombatantId = "player")
        assertTrue(MapCombatRules.playerCanAct(q))
        val moved = MapCombatRules.spendMove(q)
        assertEquals(1, MapCombatRules.playerAp(moved))
        assertEquals(listOf("drone", "ally", "mutant"), MapCombatRules.npcOrder(moved))
        val locked = MapCombatRules.markTurn(moved, "drone", TurnPhase.NPC_ACTION)
        assertFalse(MapCombatRules.playerCanAct(locked))
        assertEquals(0, MapCombatRules.playerAp(locked))
        val next = MapCombatRules.markTurn(locked.copy(roundNumber = 2), "player", TurnPhase.PLAYER_INPUT, resetAp = true)
        assertTrue(MapCombatRules.playerCanAct(next))
        assertEquals(2, MapCombatRules.playerAp(next))
        assertEquals(2, next.roundNumber)
    }

    @Test fun twoMovesExhaustApAndCannotSpendNegativePoints() {
        val q = TurnCombatQueueState(combatants = listOf(actor("player", CombatantType.PLAYER, 17)),
            isCombatActive = true, activeCombatantId = "player")
        val spent = MapCombatRules.spendMove(MapCombatRules.spendMove(q))
        assertFalse(MapCombatRules.playerCanAct(spent))
        assertEquals(0, MapCombatRules.playerAp(MapCombatRules.spendMove(spent)))
    }

    @Test fun rangeAndWallsBlockMapAttacks() {
        val map = List(6) { List(6) { TileType.FLOOR } }
        val wall = map.mapIndexed { y, row -> row.mapIndexed { x, t -> if (x == 2 && y == 1) TileType.WALL else t } }
        val player = Player(x = 1.5f, y = 1.5f)
        val enemy = Enemy("e", "Enemy", 10, 10, 5, 1, 0, 'e', 1, null, 3.5f, 1.5f)
        assertTrue(MapCombatRules.canAttack(player, enemy, map))
        assertFalse(MapCombatRules.canAttack(player, enemy, wall))
        assertFalse(MapCombatRules.canAttack(player, enemy.copy(x = 5.5f), map))
        assertFalse(MapCombatRules.canAttack(player, enemy.copy(isAlly = true), map))
        assertFalse(MapCombatRules.lineOfSight(1, 1, 2, 2, wall))
    }
}
