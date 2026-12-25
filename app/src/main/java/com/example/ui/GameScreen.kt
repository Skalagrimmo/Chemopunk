package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import com.example.data.MapConnectivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Enemy
import com.example.data.SkillType
import com.example.data.StatusEffectType
import com.example.ui.components.AsciiGlIsometricView
import com.example.ui.components.AsciiIsometricView
import com.example.ui.components.MapCombatStrip
import com.example.engine.MapCombatRules
import com.example.ui.components.ControlDPad
import com.example.ui.components.HudOverlay
import com.example.ui.components.InventoryModal
import com.example.ui.components.MarkdownEditorModal
import com.example.ui.components.QuestLogModal
import com.example.ui.components.SkillsModal
import com.example.ui.components.PerkSelectModal
import com.example.ui.components.TradeModal
import com.example.ui.components.SynthesisModal
import com.example.ui.components.DialogueModal
import com.example.ui.components.DayNightIndicator
import com.example.ui.components.MinimapOverlay
import com.example.ui.components.RadialQuickActionMenu
import com.example.ui.components.StoryDialogueScreen
import com.example.ui.components.StoryModal
import com.example.ui.theme.AcidYellow
import com.example.ui.theme.AmberTerminal
import com.example.ui.theme.ImmersiveBackground
import com.example.ui.theme.ImmersiveSurface
import com.example.ui.theme.ImmersiveSurfaceVariant
import com.example.ui.theme.ImmersiveTeal
import com.example.ui.theme.ImmersiveText
import com.example.ui.theme.ImmersiveTextMuted
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.ToxicRed
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.GameViewModel
import com.example.viewmodel.ViewMode

/**
 * Smartphone-First Game Screen Layout.
 * Layer architecture:
 * 1. Top Cyberpunk HUD Header with status and quick tools.
 * 2. Full-Screen 2.5D OpenGL ASCII Viewport with integrated zoom/flare controls.
 * 3. Bottom Ergonomic Thumb Navigation Deck & Action Triggers.
 * 4. Modal Overlays with backdrop scrims and safe padding.
 */
@Composable
fun GameScreen(viewModel: GameViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    var useOpenGlRenderer by remember { mutableStateOf(true) }
    val combatActive = uiState.turnQueueState.isCombatActive
    val combatReady = MapCombatRules.playerCanAct(uiState.turnQueueState) && !uiState.isGameOver && !uiState.isVictory && !uiState.isLoadingWorld && uiState.activeModal == ActiveModal.NONE && uiState.currentViewMode == ViewMode.ISOMETRIC_WORLD
    val currentTarget = uiState.activeEnemies.firstOrNull { it.id == uiState.activeCombatEnemy?.id && it.isAlive && !it.isAlly }
    val attackReady = combatReady && currentTarget?.let { MapCombatRules.canAttack(uiState.player, it, uiState.mapGrid) } == true

    var isRadialMenuOpen by remember { mutableStateOf(false) }
    var radialTouchOffset by remember { mutableStateOf(Offset(200f, 300f)) }
    var radialTargetTile by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var radialTargetEnemy by remember { mutableStateOf<Enemy?>(null) }
    var dayTint by remember { mutableStateOf(Color.Transparent) }
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    var screenRelativeArrows by rememberSaveable { mutableStateOf(true) }
    var mapVisible by rememberSaveable { mutableStateOf(true) }
    var mapExpanded by rememberSaveable { mutableStateOf(false) }
    val walking = uiState.walkingTo != null
    val nextSector = viewModel.nextSectorId(uiState.currentZoneId)
    fun move(dx: Int, dy: Int) {
        val (gx, gy) = if (screenRelativeArrows) MapConnectivity.screenDirection(dx, dy) else dx to dy
        viewModel.movePlayerIsometric(gx, gy)
    }
    val controlDeck: @Composable (Modifier) -> Unit = { modifier ->
        ControlDPad(
            onMoveNorth = { move(0, -1) }, onMoveSouth = { move(0, 1) },
            onMoveWest = { move(-1, 0) }, onMoveEast = { move(1, 0) },
            onMoveNorthWest = { move(-1, -1) }, onMoveNorthEast = { move(1, -1) },
            onMoveSouthWest = { move(-1, 1) }, onMoveSouthEast = { move(1, 1) },
            combatActive = combatActive, controlsEnabled = combatReady, attackEnabled = attackReady,
            walking = walking, overlay = landscape,
            actionLabel = if (uiState.selectedTile != null && uiState.selectedTile !in uiState.interactiveObjects && !combatActive) "ACT / MOVE" else "INTERACT",
            onAction = viewModel::performContextAction,
            onOpenInventory = { viewModel.openModal(ActiveModal.INVENTORY) },
            onWaitTurn = viewModel::waitTurn, onDefend = viewModel::defendCombatTurn,
            onStim = viewModel::useCombatStimpack, onChem = viewModel::useCombatChemEffect,
            modifier = modifier
        )
    }
    BackHandler(enabled = isRadialMenuOpen || uiState.activeModal != ActiveModal.NONE ||
        uiState.currentViewMode != ViewMode.ISOMETRIC_WORLD || mapExpanded || walking) {
        when {
            isRadialMenuOpen -> isRadialMenuOpen = false
            uiState.activeModal != ActiveModal.NONE -> viewModel.closeModal()
            uiState.currentViewMode != ViewMode.ISOMETRIC_WORLD -> viewModel.setViewMode(ViewMode.ISOMETRIC_WORLD)
            mapExpanded -> mapExpanded = false
            walking -> viewModel.cancelAutoWalk()
            else -> Unit
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("game_screen_root"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = ImmersiveBackground
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // 1. Top HUD Overlay (Compact Smartphone Header)
                HudOverlay(
                    player = uiState.player,
                    audioProfile = uiState.audioProfile,
                    isEncumbered = uiState.isEncumbered,
                    onOpenInventory = { viewModel.openModal(ActiveModal.INVENTORY) },
                    onOpenQuests = { viewModel.openModal(ActiveModal.QUEST_LOG) },
                    onOpenSkills = { viewModel.openSkillsModal() },
                    onOpenSynthesis = { viewModel.openSynthesisModal() },
                    zoneName = when (uiState.currentZoneId) {
                        "sewers" -> "TOXIC SEWERS"
                        "surface" -> "CITY RUINS"
                        else -> "SECTOR 7"
                    },
                    companions = uiState.companions,
                    factionReps = uiState.factionReps,
                    onOpenStoryNotes = { viewModel.setViewMode(ViewMode.STORY_DIALOGUE) },
                    onOpenMarkdownEditor = { viewModel.setViewMode(ViewMode.MARKDOWN_EDITOR) },
                    onTogglePalette = { viewModel.togglePalette() },
                    onToggleAudioMute = { viewModel.toggleAudioMute() },
                    combatActive = combatActive,
                    screenRelativeArrows = screenRelativeArrows,
                    onToggleArrowMode = { screenRelativeArrows = !screenRelativeArrows },
                    onToggleMap = { mapVisible = !mapVisible; mapExpanded = false },
                    mapVisible = mapVisible
                )

                if (combatActive) {
                    MapCombatStrip(queue = uiState.turnQueueState, target = currentTarget,
                        attackReady = attackReady, canAct = combatReady)
                }

                // 2. Full-Height 2.5D Isometric ASCII Viewport
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, ImmersiveSurfaceVariant, RoundedCornerShape(16.dp))
                        .background(ImmersiveBackground)
                ) {
                    if (useOpenGlRenderer) {
                        AsciiGlIsometricView(
                            mapGrid = uiState.mapGrid,
                            player = uiState.player,
                            enemies = uiState.activeEnemies,
                            lightSources = uiState.lightSources,
                            interactiveObjects = uiState.interactiveObjects,
                            zoneId = uiState.currentZoneId,
                            selectedTile = uiState.selectedTile,
                            discoveredTiles = uiState.discoveredTiles,
                            floatingTexts = uiState.floatingTexts,
                            paletteIndex = uiState.colorPaletteIndex,
                            screenShakeIntensity = uiState.screenShakeIntensity,
                            screenShakeStartTime = uiState.screenShakeStartTime,
                            onTileTapped = { gx, gy -> viewModel.handleTileTap(gx, gy) },
                            onLongPress = { sx, sy, gx, gy ->
                                if (combatReady) {
                                viewModel.cancelAutoWalk()
                                radialTouchOffset = Offset(sx, sy)
                                radialTargetTile = Pair(gx, gy)
                                radialTargetEnemy = uiState.activeEnemies.firstOrNull { it.isAlive && !it.isAlly && it.x.toInt() == gx && it.y.toInt() == gy && (gx to gy) in uiState.discoveredTiles }
                                isRadialMenuOpen = true
                                }
                            },
                            onDropFlare = { viewModel.deployEmergencyFlare() },
                            onRecenterCamera = {},
                            onClearSelection = { viewModel.clearSelectedTile() },
                            modifier = Modifier.fillMaxSize(),
                            showSelection = !landscape,
                            walking = walking
                        )
                    } else {
                        AsciiIsometricView(
                            mapGrid = uiState.mapGrid,
                            player = uiState.player,
                            enemies = uiState.activeEnemies,
                            lightSources = uiState.lightSources,
                            selectedTile = uiState.selectedTile,
                            discoveredTiles = uiState.discoveredTiles,
                            floatingTexts = uiState.floatingTexts,
                            paletteIndex = uiState.colorPaletteIndex,
                            screenShakeIntensity = uiState.screenShakeIntensity,
                            screenShakeStartTime = uiState.screenShakeStartTime,
                            onTileTapped = { gx, gy -> viewModel.handleTileTap(gx, gy) },
                            onLongPress = { sx, sy, gx, gy ->
                                if (combatReady) {
                                radialTouchOffset = Offset(sx, sy)
                                radialTargetTile = Pair(gx, gy)
                                radialTargetEnemy = uiState.activeEnemies.firstOrNull { it.isAlive && !it.isAlly && it.x.toInt() == gx && it.y.toInt() == gy && (gx to gy) in uiState.discoveredTiles }
                                isRadialMenuOpen = true
                                }
                            },
                            onDropFlare = { viewModel.deployEmergencyFlare() },
                            onRecenterCamera = {},
                            onClearSelection = { viewModel.clearSelectedTile() },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Day/Night ambient tint overlay
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(dayTint)
                    )

                    // World overlays: day/night clock + mini-map confined to the viewport
                    DayNightIndicator(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 8.dp)
                    ) { dayTint = it }

                    // Landscape controls sit in opposite corners while the world retains its full height.
                    if (landscape) controlDeck(Modifier.align(Alignment.BottomCenter))
                    if (mapVisible) {
                        MinimapOverlay(
                            mapGrid = uiState.mapGrid, discovered = uiState.discoveredTiles,
                            player = uiState.player, enemies = uiState.activeEnemies,
                            modifier = Modifier.align(if (landscape) Alignment.TopEnd else Alignment.BottomEnd)
                                .padding(end = 6.dp, top = if (landscape) 26.dp else 0.dp, bottom = 6.dp),
                            expanded = mapExpanded,
                            onToggleSize = { mapExpanded = !mapExpanded },
                            onTileTapped = { x, y -> viewModel.handleTileTap(x, y); mapExpanded = false },
                            destination = uiState.walkingTo
                        )
                    }
                    if (landscape && walking) {
                        Text("WALKING", color = ImmersiveTeal, fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                                .background(ImmersiveSurface.copy(alpha = 0.85f)).padding(4.dp))
                    }
                }
                if (!landscape) controlDeck(Modifier)
            }

            // Radial Context Quick-Action Menu (Long-Press Gesture Overlay)
            RadialQuickActionMenu(
                visible = isRadialMenuOpen && combatReady,
                touchPosition = radialTouchOffset,
                targetTile = radialTargetTile,
                targetedEnemy = radialTargetEnemy ?: uiState.activeCombatEnemy,
                player = uiState.player,
                onDismiss = { isRadialMenuOpen = false },
                onAttack = {
                    val enemy = radialTargetEnemy ?: uiState.activeCombatEnemy
                    if (enemy != null) {
                        viewModel.selectCombatTarget(enemy.id)
                        if (viewModel.uiState.value.activeCombatEnemy?.id == enemy.id) viewModel.attackCombatEnemy()
                    } else {
                        viewModel.attackCombatEnemy()
                    }
                },
                onDeployFlare = { viewModel.deployEmergencyFlare() },
                onUseAdrenaline = { viewModel.useCombatChemEffect(StatusEffectType.ADRENALINE) },
                onUseNanoRegen = { viewModel.useCombatChemEffect(StatusEffectType.REGENERATION) },
                onUseShockGrenade = { viewModel.useCombatChemEffect(StatusEffectType.STUN) },
                onUseAcidFlask = { viewModel.useCombatChemEffect(StatusEffectType.CORROSION) },
                onUseNeurotoxin = { viewModel.useCombatChemEffect(StatusEffectType.POISON) },
                onWaitTurn = { viewModel.waitTurn() },
                onOpenInventory = { viewModel.openModal(ActiveModal.INVENTORY) }
            )

            // Story / Dialogue Screen (AST Markdown Renderer)
            if (uiState.currentViewMode == ViewMode.STORY_DIALOGUE) {
                val rawMarkdown = uiState.rawMarkdownContent
                val assetFile = uiState.currentStoryAssetFileName
                val parsedDocument = remember(uiState.currentStoryNode, rawMarkdown, assetFile) {
                    com.example.data.narrative.MarkdownNarrativeParser.parseNarrativeDocument(
                        markdownText = rawMarkdown,
                        assetFileName = assetFile
                    )
                }
                val currentDoc = uiState.currentStoryDocument ?: parsedDocument

                StoryDialogueScreen(
                    document = currentDoc,
                    currentNode = uiState.currentStoryNode,
                    availableAssets = uiState.availableStoryAssets,
                    currentAssetFileName = uiState.currentStoryAssetFileName,
                    onSelectAsset = { assetFileName -> viewModel.loadStoryScript(assetFileName) },
                    onSelectNode = { nodeId -> viewModel.selectStoryNode(nodeId) },
                    onChoiceSelected = { choice -> viewModel.selectStoryChoice(choice) },
                    onOpenEditor = { viewModel.setViewMode(ViewMode.MARKDOWN_EDITOR) },
                    onClose = { viewModel.setViewMode(ViewMode.ISOMETRIC_WORLD) },
                    playerInventoryItemIds = uiState.roomInventory.map { it.itemId }.toSet()
                )
            } else if (uiState.currentViewMode == ViewMode.MARKDOWN_EDITOR) {
                MarkdownEditorModal(
                    initialMarkdownText = uiState.rawMarkdownContent,
                    onSaveAndParse = { newMarkdown -> viewModel.reloadFromMarkdownString(newMarkdown) },
                    onClose = { viewModel.setViewMode(ViewMode.STORY_DIALOGUE) }
                )
            }

            // Active Modals (Optimized for Mobile)
            when (uiState.activeModal) {
                ActiveModal.INVENTORY -> {
                    InventoryModal(
                        roomInventory = uiState.roomInventory,
                        gearStats = uiState.gearStats,
                        playerCredits = uiState.characterProfile?.credits ?: uiState.player.credits,
                        maxCarryWeight = uiState.characterProfile?.maxCarryWeightKg ?: 45.0f,
                        onEquipItem = { itemId -> viewModel.equipInventoryItem(itemId) },
                        onUnequipItem = { itemId -> viewModel.unequipInventoryItem(itemId) },
                        onUseItem = { itemId -> viewModel.useOrConsumeItem(itemId) },
                        onRepairItem = { itemId -> viewModel.repairInventoryItem(itemId) },
                        onScrapItem = { itemId -> viewModel.scrapInventoryItem(itemId) },
                        onCraftRecipe = { recipe -> viewModel.craftWastelandRecipe(recipe) },
                        onUpgradeItem = { itemId -> viewModel.upgradeInventoryItem(itemId) },
                        onCraftSampleItem = { name, type, dmg, def, heal, tox ->
                            viewModel.craftOrAddCustomItem(name, type, dmg, def, heal, tox)
                        },
                        onClose = { viewModel.closeModal() }
                    )
                }
                ActiveModal.COMBAT -> Unit // Legacy enum; combat now lives on the map.
                ActiveModal.QUEST_LOG -> {
                    QuestLogModal(
                        quests = uiState.quests,
                        onClose = { viewModel.closeModal() }
                    )
                }
                ActiveModal.SKILLS -> {
                    SkillsModal(
                        playerLevel = uiState.player.level,
                        currentExp = uiState.player.exp,
                        expForLevel = uiState.player.level * 100,
                        unspentSkillPoints = uiState.unspentSkillPoints,
                        skills = uiState.skills,
                        acquiredPerks = uiState.acquiredPerks,
                        onAllocateSkill = { skill -> viewModel.allocateSkillPoint(skill) },
                        onClose = { viewModel.closeModal() }
                    )
                }
                ActiveModal.PERK_SELECT -> {
                    PerkSelectModal(
                        choices = uiState.pendingPerkChoices,
                        onSelect = { perk -> viewModel.confirmPerkChoice(perk) },
                        onSkip = { viewModel.cancelPerkChoices() }
                    )
                }
                ActiveModal.TRADE -> {
                    TradeModal(
                        shopItems = uiState.shopItems,
                        ownedItems = uiState.roomInventory,
                        playerCredits = uiState.characterProfile?.credits ?: uiState.player.credits,
                        factionReps = uiState.factionReps,
                        onBuy = { itemId -> viewModel.buyShopItem(itemId) },
                        onSell = { itemId -> viewModel.sellInventoryItem(itemId) },
                        onClose = { viewModel.closeModal() }
                    )
                }
                ActiveModal.SYNTHESIS -> {
                    val chemCount = uiState.roomInventory.filter { it.itemId == "mat_chem_reagent" }.sumOf { it.quantity }
                    val bioCount = uiState.roomInventory.filter { it.itemId == "mat_biogel_vial" }.sumOf { it.quantity }
                    val scienceSkill = uiState.skills[SkillType.SCIENCE] ?: 0
                    SynthesisModal(
                        chemReagentCount = chemCount,
                        bioGelCount = bioCount,
                        scienceSkill = scienceSkill,
                        onSynthesize = { chem, bio, quality -> viewModel.synthesizeChem(chem, bio, quality) },
                        onClose = { viewModel.closeModal() }
                    )
                }
                ActiveModal.DIALOGUE -> {
                    val tree = uiState.dialogueTree
                    if (tree != null) {
                        DialogueModal(
                            tree = tree,
                            currentNodeId = uiState.dialogueNodeId,
                            onSelect = { opt -> viewModel.selectDialogueOption(opt) },
                            onClose = { viewModel.closeModal() }
                        )
                    }
                }
                else -> {}
            }

            // Game Over / Victory Modal
            if (uiState.isLoadingWorld) {
                Box(Modifier.fillMaxSize().background(ImmersiveBackground.copy(alpha = 0.95f)),
                    contentAlignment = Alignment.Center) {
                    Text("LOADING SECTOR…", color = ImmersiveTeal, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            } else if (uiState.isGameOver || uiState.isVictory) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ImmersiveBackground.copy(alpha = 0.95f))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                2.dp,
                                if (uiState.isVictory) ImmersiveTeal else ToxicRed,
                                RoundedCornerShape(20.dp)
                            ),
                        colors = CardDefaults.cardColors(containerColor = ImmersiveSurface),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (uiState.isVictory) (if (nextSector != null) "SECTOR CLEARED" else "CAMPAIGN COMPLETE") else "SIGNAL LOST",
                                color = if (uiState.isVictory) ImmersiveTeal else ToxicRed,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = if (uiState.isVictory)
                                    "${viewModel.sectorLabel(uiState.currentZoneId)} · ${uiState.clearedZoneIds.size}/3 cleared\n" +
                                        "HP ${uiState.player.hp}/${uiState.player.maxHp} · TOX ${uiState.player.toxicity}% · LV ${uiState.player.level}\n" +
                                        (if (nextSector != null) "Next: ${viewModel.sectorLabel(nextSector)}. Character and equipment carry forward." else "Extraction successful. All sectors reached.")
                                else
                                    "Your bio-suit collapsed. Restart from Sector 7.",
                                color = ImmersiveTextMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )

                            Spacer(modifier = Modifier.height(20.dp))

                            Button(
                                onClick = { if (uiState.isVictory && nextSector != null) {
                                    mapExpanded = false
                                    viewModel.continueToNextSector()
                                } else viewModel.restartGame() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ImmersiveTeal,
                                    contentColor = ImmersiveBackground
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag(if (uiState.isVictory && nextSector != null) "btn_continue_sector" else "btn_restart_game")
                            ) {
                                Text(
                                    text = if (uiState.isVictory && nextSector != null) "CONTINUE TO NEXT SECTOR" else "RESTART CAMPAIGN",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
