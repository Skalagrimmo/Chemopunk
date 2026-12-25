package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.CombatantType
import com.example.data.Enemy
import com.example.data.NpcState
import com.example.data.Perk
import com.example.data.Player
import com.example.data.SkillType
import com.example.data.TileType
import com.example.data.TurnPhase
import com.example.viewmodel.GameUiState
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.GameViewModel
import com.example.viewmodel.ViewMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for GameViewModel Phase 2 feature surfaces:
 * modal state machine, view-mode/palette toggles, zone travel, and
 * safe no-op guards for skill/perk allocation before a profile is loaded.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameViewModelTest {

    private lateinit var context: Application
    private lateinit var viewModel: GameViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        viewModel = GameViewModel(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testModalStateMachine() {
        assertEquals(ActiveModal.NONE, viewModel.uiState.value.activeModal)

        viewModel.openModal(ActiveModal.COMBAT)
        assertEquals(ActiveModal.NONE, viewModel.uiState.value.activeModal) // combat cannot open a modal

        viewModel.openSkillsModal()
        assertEquals(ActiveModal.SKILLS, viewModel.uiState.value.activeModal)

        viewModel.openSynthesisModal()
        assertEquals(ActiveModal.SYNTHESIS, viewModel.uiState.value.activeModal)

        viewModel.openModal(ActiveModal.TRADE)
        assertEquals(ActiveModal.TRADE, viewModel.uiState.value.activeModal)

        viewModel.closeModal()
        assertEquals(ActiveModal.NONE, viewModel.uiState.value.activeModal)
    }

    @Test
    fun testViewModeAndPaletteToggle() {
        assertEquals(ViewMode.ISOMETRIC_WORLD, viewModel.uiState.value.currentViewMode)

        viewModel.setViewMode(ViewMode.STORY_DIALOGUE)
        assertEquals(ViewMode.STORY_DIALOGUE, viewModel.uiState.value.currentViewMode)

        viewModel.setViewMode(ViewMode.MARKDOWN_EDITOR)
        assertEquals(ViewMode.MARKDOWN_EDITOR, viewModel.uiState.value.currentViewMode)

        val before = viewModel.uiState.value.colorPaletteIndex
        viewModel.togglePalette()
        val after = viewModel.uiState.value.colorPaletteIndex
        assertTrue("palette index should advance", after == (before + 1) % 7)
    }

    @Test
    fun testTravelToZoneUpdatesCurrentZone() {
        assertEquals("sector7", viewModel.uiState.value.currentZoneId)
        val field = GameViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = field.get(viewModel) as MutableStateFlow<GameUiState>
        state.value = GameUiState()

        viewModel.travelToZone("sewers")
        assertEquals("sewers", viewModel.uiState.value.currentZoneId)

        viewModel.travelToZone("surface")
        assertEquals("surface", viewModel.uiState.value.currentZoneId)

        // Unknown zone is ignored (no-op).
        val stuck = viewModel.uiState.value.currentZoneId
        viewModel.travelToZone("does_not_exist")
        assertEquals(stuck, viewModel.uiState.value.currentZoneId)
    }

    @Test
    fun testSkillAndPerkAllocationSafeBeforeProfileLoaded() {
        // Before a profile is initialized these must no-op rather than crash.
        val beforePoints = viewModel.uiState.value.unspentSkillPoints
        viewModel.allocateSkillPoint(SkillType.GUNS)
        assertEquals(beforePoints, viewModel.uiState.value.unspentSkillPoints)

        viewModel.confirmPerkChoice(Perk.POOL.first())
        assertTrue(viewModel.uiState.value.pendingPerkChoices.isEmpty())
        assertFalse(viewModel.uiState.value.activeModal == ActiveModal.PERK_SELECT)
    }

    @Test
    fun testDialogueSystemBranching() {
        viewModel.startDialogue("merchant_trader")
        assertEquals(ActiveModal.DIALOGUE, viewModel.uiState.value.activeModal)
        assertEquals("greet", viewModel.uiState.value.dialogueNodeId)
        assertNotNull(viewModel.uiState.value.dialogueTree)

        // Selecting the "Browse goods" option should jump into the trade modal.
        val root = viewModel.uiState.value.dialogueTree!!
        val browse = root.node("greet")!!.options.first { it.action == com.example.data.DialogueAction.OPEN_TRADE }
        viewModel.selectDialogueOption(browse)
        assertEquals(ActiveModal.TRADE, viewModel.uiState.value.activeModal)

        // Re-open dialogue and pick "Leave" to close it.
        viewModel.startDialogue("merchant_trader")
        val leave = root.node("greet")!!.options.first { it.action == com.example.data.DialogueAction.CLOSE }
        viewModel.selectDialogueOption(leave)
        assertEquals(ActiveModal.NONE, viewModel.uiState.value.activeModal)
    }

    @Test
    fun testMapAttackLocksNpcPhaseWithoutOpeningModalOrDoubleDamage() {
        val field = GameViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = field.get(viewModel) as MutableStateFlow<GameUiState>
        val player = Player(x = 2.5f, y = 2.5f, hp = 100, maxHp = 100)
        val enemy = Enemy("drone_fast", "Drone", 1000, 1000, 12, 2, 0, 'D', 0, null, 3.5f, 2.5f)
        val map = List(7) { List(7) { TileType.FLOOR } }
        state.value = GameUiState(player = player, activeEnemies = listOf(enemy), mapGrid = map,
            discoveredTiles = (0..6).flatMap { y -> (0..6).map { x -> x to y } }.toSet())
        viewModel.handleTileTap(3, 2)
        assertTrue(state.value.turnQueueState.isCombatActive)
        assertEquals("player", state.value.turnQueueState.activeCombatantId)
        assertEquals(ActiveModal.NONE, state.value.activeModal)
        viewModel.attackCombatEnemy()
        assertEquals(TurnPhase.NPC_ACTION, state.value.turnQueueState.turnPhase)
        assertEquals(100, state.value.player.hp) // no immediate counterattack
        val hp = state.value.activeEnemies.single().hp
        viewModel.attackCombatEnemy() // rapid press while NPC phase is locked
        assertEquals(hp, state.value.activeEnemies.single().hp)
        viewModel.movePlayerIsometric(0, 1)
        assertEquals(2.5f, state.value.player.y, 0.001f)
        viewModel.closeModal()
        assertEquals(ActiveModal.NONE, state.value.activeModal)
        assertTrue(state.value.turnQueueState.isCombatActive)
    }

    @Test
    fun testCompanionEntersCombatQueueAsAlly() {
        val ally = Enemy(
            id = "vex", name = "Vex", hp = 60, maxHp = 60, attack = 8, armor = 4,
            toxicityDamage = 0, asciiGlyph = 'V', expReward = 0, lootItemId = null,
            x = 2f, y = 2f, isAlive = true, state = NpcState.PATROL, isAlly = true
        )
        val foe = Enemy(
            id = "mutant_1", name = "Mutant", hp = 30, maxHp = 30, attack = 5, armor = 2,
            toxicityDamage = 0, asciiGlyph = 'm', expReward = 10, lootItemId = null,
            x = 3f, y = 2f, isAlive = true
        )
        val queue = viewModel.buildTurnCombatQueue(Player(), listOf(ally, foe))
        val allyCombatant = queue.combatants.firstOrNull { it.id == "vex" }
        assertNotNull(allyCombatant)
        assertEquals(CombatantType.ALLY, allyCombatant!!.type)
        val foeCombatant = queue.combatants.firstOrNull { it.id == "mutant_1" }
        assertEquals(CombatantType.ENEMY, foeCombatant!!.type)
    }

    @Test
    fun walkThroughDoorEvenWithCompanionAndReachLift() {
        val field = GameViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = field.get(viewModel) as MutableStateFlow<GameUiState>
        val map = listOf(
            List(5) { TileType.WALL },
            listOf(TileType.WALL, TileType.FLOOR, TileType.DOOR, TileType.EXTRACTION_LIFT, TileType.WALL),
            List(5) { TileType.WALL }
        )
        val ally = Enemy("vex", "Vex", 60, 60, 8, 4, 0, 'V', 0, null, 2.5f, 1.5f, isAlly = true)
        state.value = GameUiState(player = Player(x = 1.5f, y = 1.5f), mapGrid = map,
            activeEnemies = listOf(ally), discoveredTiles = setOf(1 to 1, 2 to 1, 3 to 1))
        viewModel.handleTileTap(2, 1)
        assertEquals(2.5f, state.value.player.x, 0.001f)
        assertEquals(1.5f, state.value.activeEnemies.single().x, 0.001f)
        viewModel.movePlayerIsometric(1, 0)
        assertEquals(3.5f, state.value.player.x, 0.001f)
        assertTrue(state.value.isVictory)
    }

    @Test
    fun clearedSectorContinuesWithSameCharacterAndNewMap() {
        val field = GameViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = field.get(viewModel) as MutableStateFlow<GameUiState>
        val player = Player(x = 1.5f, y = 1.5f, hp = 57, toxicity = 19, level = 3, credits = 123, exp = 47)
        val grid = listOf(
            List(4) { TileType.WALL },
            listOf(TileType.WALL, TileType.FLOOR, TileType.EXTRACTION_LIFT, TileType.WALL),
            List(4) { TileType.WALL }
        )
        state.value = GameUiState(player = player, mapGrid = grid,
            discoveredTiles = setOf(1 to 1, 2 to 1))
        viewModel.continueToNextSector()
        assertEquals("sector7", state.value.currentZoneId)
        viewModel.handleTileTap(2, 1)
        assertTrue(state.value.isVictory)
        assertEquals(setOf("sector7"), state.value.clearedZoneIds)
        viewModel.continueToNextSector()
        assertEquals("sewers", state.value.currentZoneId)
        assertFalse(state.value.isVictory)
        assertFalse(state.value.turnQueueState.isCombatActive)
        assertEquals(57, state.value.player.hp)
        assertEquals(19, state.value.player.toxicity)
        assertEquals(123, state.value.player.credits)
        assertEquals(3, state.value.player.level)
        assertEquals(47, state.value.player.exp)
        assertTrue(state.value.mapGrid.any { TileType.EXTRACTION_LIFT in it })
        assertEquals(setOf("sector7"), state.value.clearedZoneIds)
        assertEquals("surface", viewModel.nextSectorId("sewers"))
        assertTrue(viewModel.nextSectorId("surface") == null)
        viewModel.continueToNextSector()
        assertEquals("sewers", state.value.currentZoneId)
    }

    @Test
    fun distantTapStartsRouteAndManualMovementCancelsIt() {
        val field = GameViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = field.get(viewModel) as MutableStateFlow<GameUiState>
        val map = listOf(
            List(7) { TileType.WALL },
            listOf(TileType.WALL, TileType.FLOOR, TileType.DOOR, TileType.FLOOR,
                TileType.FLOOR, TileType.EXTRACTION_LIFT, TileType.WALL),
            List(7) { TileType.WALL }
        )
        state.value = GameUiState(player = Player(x = 1.5f, y = 1.5f), mapGrid = map,
            discoveredTiles = (1..5).map { it to 1 }.toSet())
        viewModel.handleTileTap(5, 1)
        assertEquals(5 to 1, state.value.walkingTo)
        viewModel.movePlayerIsometric(1, 0)
        assertTrue(state.value.walkingTo == null)
        assertEquals(2.5f, state.value.player.x, 0.001f)
    }
}
