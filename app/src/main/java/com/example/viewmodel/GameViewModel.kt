package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CombatLogEntry
import com.example.data.CombatQueueEntity
import com.example.data.CombatantType
import com.example.data.Enemy
import com.example.data.FloatingText
import com.example.data.InteractiveObject
import com.example.data.InteractiveObjectType
import com.example.data.Item
import com.example.data.ItemType
import com.example.data.GameEvent
import com.example.data.MapConnectivity
import com.example.data.MarkdownParser
import com.example.data.NpcState
import com.example.data.Player
import com.example.data.Perk
import com.example.data.ProceduralMapGenerator
import com.example.data.Quest
import com.example.data.QuestObjective
import com.example.data.QuestStatus
import com.example.data.StatusEffect
import com.example.data.StatusEffectType
import com.example.data.SkillType
import com.example.data.StoryNode
import com.example.data.TileType
import com.example.data.TurnCombatQueueState
import com.example.data.TurnPhase
import com.example.data.Zone
import com.example.data.room.BranchingChoiceEntity
import com.example.data.room.CharacterProfileEntity
import com.example.data.room.CraftingMaterials
import com.example.data.room.EquipSlot
import com.example.data.room.GameDatabase
import com.example.data.room.GearCombatStats
import com.example.data.room.InventoryItemEntity
import com.example.data.room.InventoryRepository
import com.example.data.room.ItemRarity
import com.example.data.room.NarrativeNodeEntity
import com.example.data.room.NarrativeProgressEntity
import com.example.data.room.StoryNarrativeRepository
import com.example.data.room.StoryScriptEntity
import com.example.engine.AmbientAudioProfile
import com.example.engine.DynamicLightingEngine
import com.example.engine.LightSource
import com.example.engine.LightType
import com.example.engine.NpcStateMachineEngine
import com.example.engine.MapCombatRules
import com.example.engine.ProceduralAudioManager
import com.example.data.narrative.MarkdownNarrativeParser
import com.example.data.narrative.NarrativeScriptDocument
import com.example.data.narrative.StoryAssetDescriptor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

data class GameUiState(
    val player: Player = Player(),
    val currentStoryNode: StoryNode? = null,
    val currentStoryDocument: NarrativeScriptDocument? = null,
    val currentStoryAssetFileName: String = "chemopank_world.md",
    val availableStoryAssets: List<StoryAssetDescriptor> = MarkdownNarrativeParser.AVAILABLE_STORY_ASSETS,
    val roomScripts: List<StoryScriptEntity> = emptyList(),
    val roomNarrativeNodes: List<NarrativeNodeEntity> = emptyList(),
    val roomNarrativeChoices: List<BranchingChoiceEntity> = emptyList(),
    val narrativeProgress: NarrativeProgressEntity? = null,
    val inventory: List<Item> = emptyList(),
    val roomInventory: List<InventoryItemEntity> = emptyList(),
    val gearStats: GearCombatStats = GearCombatStats(),
    val characterProfile: CharacterProfileEntity? = null,
    val activeEnemies: List<Enemy> = emptyList(),
    val mapGrid: List<List<TileType>> = emptyList(),
    val lightSources: List<LightSource> = emptyList(),
    val combatLogs: List<CombatLogEntry> = emptyList(),
    val interactiveObjects: Map<Pair<Int, Int>, InteractiveObject> = emptyMap(),
    val quests: List<Quest> = emptyList(),
    val currentZoneId: String = "sector7",
    val killCount: Int = 0,
    val itemsCollected: Int = 0,
    val isEncumbered: Boolean = false,
    val skills: Map<com.example.data.SkillType, Int> = emptyMap(),
    val unspentSkillPoints: Int = 0,
    val unspentPerkPoints: Int = 0,
    val acquiredPerks: List<com.example.data.Perk> = emptyList(),
    val pendingPerkChoices: List<com.example.data.Perk> = emptyList(),
    val shopItems: List<com.example.data.room.NpcShopEntity> = emptyList(),
    val factionReps: Map<String, Int> = emptyMap(), // faction id -> standing (-100..100)
    val dialogueTree: com.example.data.DialogueTree? = null,
    val dialogueNodeId: String = "",
    val companions: List<com.example.data.Companion> = emptyList(),
    val screenShakeIntensity: Float = 0f,
    val screenShakeStartTime: Long = 0L,
    val currentViewMode: ViewMode = ViewMode.ISOMETRIC_WORLD,
    val activeModal: ActiveModal = ActiveModal.NONE,
    val colorPaletteIndex: Int = 0, // 0: Cyberpunk Multi-Color, 1: Green CRT, 2: Amber, 3: Cyan
    val rawMarkdownContent: String = "",
    val activeCombatEnemy: Enemy? = null,
    val turnQueueState: TurnCombatQueueState = TurnCombatQueueState(),
    val selectedTile: Pair<Int, Int>? = null,
    val discoveredTiles: Set<Pair<Int, Int>> = emptySet(),
    val floatingTexts: List<FloatingText> = emptyList(),
    val audioProfile: AmbientAudioProfile = AmbientAudioProfile(),
    val isGameOver: Boolean = false,
    val isVictory: Boolean = false,
    val clearedZoneIds: Set<String> = emptySet(),
    val walkingTo: Pair<Int, Int>? = null,
    val isLoadingWorld: Boolean = false
)

enum class ViewMode {
    ISOMETRIC_WORLD,
    STORY_DIALOGUE,
    MARKDOWN_EDITOR
}

enum class ActiveModal {
    NONE,
    INVENTORY,
    COMBAT,
    QUEST_LOG,
    SKILLS,
    PERK_SELECT,
    TRADE,
    SYNTHESIS,
    DIALOGUE
}

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(GameUiState())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private val parser = MarkdownParser(getApplication())
    private var parsedData: MarkdownParser.ParsedWorldData? = null
    private val npcStateMachineEngine = NpcStateMachineEngine()
    private var combatTurnJob: Job? = null
    private var autoWalkJob: Job? = null
    private var walkGeneration = 0
    private var defending = false
    private val lightingEngine = DynamicLightingEngine()
    val proceduralAudioManager = ProceduralAudioManager(viewModelScope)

    private val database = GameDatabase.getDatabase(application)
    val inventoryRepository = InventoryRepository(
        inventoryDao = database.inventoryDao(),
        profileDao = database.characterProfileDao(),
        perkDao = database.perkDao(),
        shopDao = database.shopDao(),
        factionRepDao = database.factionRepDao()
    )
    val storyNarrativeRepository = StoryNarrativeRepository(
        storyDao = database.storyNarrativeDao(),
        inventoryDao = database.inventoryDao(),
        profileDao = database.characterProfileDao()
    )

    init {
        observeRoomDatabase()
        observeProceduralAudio()
        loadWorldFromMarkdown()
    }

    private fun observeProceduralAudio() {
        viewModelScope.launch {
            proceduralAudioManager.audioProfile.collect { profile ->
                _uiState.update { it.copy(audioProfile = profile) }
            }
        }
    }

    private fun initializeNpcStateMachines(rawEnemies: List<Enemy>, mapGrid: List<List<TileType>>): List<Enemy> {
        return rawEnemies.map { enemy ->
            val detRad = when {
                enemy.id.contains("mutant", ignoreCase = true) -> 5.5f
                enemy.id.contains("drone", ignoreCase = true) -> 4.5f
                else -> 3.5f
            }
            val waypoints = npcStateMachineEngine.generatePatrolWaypoints(enemy.x.toInt(), enemy.y.toInt(), mapGrid)
            enemy.copy(
                state = NpcState.PATROL,
                patrolOriginX = enemy.x,
                patrolOriginY = enemy.y,
                patrolWaypoints = waypoints,
                currentWaypointIdx = 0,
                detectionRadius = detRad,
                fleeThreshold = 0.30f
            )
        }
    }

    /**
     * Scatters interactive world props (terminals, lockers, switches, beacons) onto FLOOR tiles,
     * converting them to the INTERACTIVE tile type so they render and can be triggered on tap.
     */
    private fun injectInteractiveObjects(mapGrid: List<List<TileType>>, reserved: Set<Pair<Int, Int>>): Pair<List<List<TileType>>, Map<Pair<Int, Int>, InteractiveObject>> {
        if (mapGrid.isEmpty()) return Pair(mapGrid, emptyMap())
        val candidates = MapConnectivity.propCandidates(mapGrid, reserved)
        val safe = MapConnectivity.safeCells(mapGrid)
        val start = reserved.firstOrNull { it in safe } ?: safe.firstOrNull()
            ?: return Pair(mapGrid, emptyMap())
        val blocked = mutableSetOf<Pair<Int, Int>>()
        fun choose(preferredIndex: Int): Pair<Int, Int>? {
            return candidates.indices.sortedBy { kotlin.math.abs(it - preferredIndex) }
                .asSequence().map { candidates[it] }
                .filter { it !in blocked }
                .firstOrNull { candidate ->
                    val proposed = blocked + candidate
                    MapConnectivity.reachable(mapGrid, start, proposed) == safe - proposed
                }?.also { blocked.add(it) }
        }
        val picks = listOf(3, 8, 13, 18).mapNotNull { choose(it) }
        val types = listOf(
            InteractiveObjectType.TERMINAL,
            InteractiveObjectType.LOCKER,
            InteractiveObjectType.SWITCH,
            InteractiveObjectType.BEACON
        )

        val mutable = mapGrid.map { it.toMutableList() }
        val result = mutableMapOf<Pair<Int, Int>, InteractiveObject>()
        picks.forEachIndexed { idx, (x, y) ->
            val type = types.getOrElse(idx) { InteractiveObjectType.TERMINAL }
            mutable[y][x] = TileType.INTERACTIVE
            result[Pair(x, y)] = InteractiveObject(
                id = "io_${type.name.lowercase()}_${x}_$y",
                type = type,
                x = x,
                y = y,
                description = when (type) {
                    InteractiveObjectType.TERMINAL -> "Encrypted Sector 7 terminal. May contain salvage codes or intel."
                    InteractiveObjectType.LOCKER -> "Sealed supply locker. Might contain useful gear."
                    InteractiveObjectType.SWITCH -> "Power relay switch. Activating it floods the area with light."
                    InteractiveObjectType.BEACON -> "Emergency rescue beacon. Signals extraction forces."
                    InteractiveObjectType.MERCHANT -> "Roving black-market vendor. Buy gear, sell salvage."
                    InteractiveObjectType.ZONE_EXIT -> "Zone transit gate. Travel between sectors."
                }
            )
        }
        choose(candidates.size / 2)?.let { mPos ->
            if (mPos !in result.keys) {
                mutable[mPos.second][mPos.first] = TileType.INTERACTIVE
                result[mPos] = InteractiveObject(
                    id = "io_merchant_${mPos.first}_${mPos.second}",
                    type = InteractiveObjectType.MERCHANT,
                    x = mPos.first,
                    y = mPos.second,
                    description = "Roving black-market vendor. Buy gear, sell salvage."
                )
            }
        }
        // Sector progression is handled by the extraction lift, not a second shortcut gate.
        return Pair(mutable.map { it.toList() }, result)
    }

    private fun buildInitialQuests(): List<Quest> {
        return listOf(
            Quest(
                id = "escape_sector_7",
                title = "Escape Sector 7",
                description = "Reach the Extraction Lift and purge the sector of mutagens.",
                objectives = listOf(
                    QuestObjective(id = "reach_lift", description = "Reach the Extraction Lift"),
                    QuestObjective(id = "survive", description = "Survive with bio-suit intact")
                )
            ),
            Quest(
                id = "purge_hostiles",
                title = "Purge the Mutagen Horde",
                description = "Eliminate hostile organisms roaming the facility.",
                objectives = listOf(QuestObjective(id = "kills", description = "Defeat 3 hostiles"))
            ),
            Quest(
                id = "salvage_run",
                title = "Salvage Run",
                description = "Recover useful equipment from the wasteland.",
                objectives = listOf(QuestObjective(id = "collect", description = "Collect 5 pieces of salvage"))
            )
        )
    }

    private fun computeEncumbered(roomInventory: List<InventoryItemEntity>, maxCarryWeight: Float): Boolean {
        val gearWeight = roomInventory
            .filter { !it.itemId.startsWith("mat_") }
            .sumOf { (it.weightKg * it.quantity).toDouble() }
            .toFloat()
        return gearWeight > maxCarryWeight
    }

    // region Skills & Perk System

    private fun hasPerk(perkId: String): Boolean =
        _uiState.value.acquiredPerks.any { it.perkId == perkId }

    /** exp (leftover within current level) required to advance from `level` to `level+1`. */
    private fun expForLevel(level: Int): Int = level * 100

    /** Award experience and trigger any pending level-ups. Returns a level-up log message (empty if none). */
    fun grantExp(amount: Int): String {
        val current = _uiState.value.player
        _uiState.update { it.copy(player = it.player.copy(exp = current.exp + amount)) }
        viewModelScope.launch { inventoryRepository.addExperience(amount) }
        return checkLevelUp()
    }

    private fun checkLevelUp(): String {
        var exp = _uiState.value.player.exp
        var level = _uiState.value.player.level
        var skillPoints = 0
        var perkPoints = 0
        while (exp >= expForLevel(level)) {
            exp -= expForLevel(level)
            level += 1
            skillPoints += 1
            if (level % 2 == 0) perkPoints += 1
        }
        if (level <= _uiState.value.player.level) {
            _uiState.update { it.copy(player = it.player.copy(exp = exp)) }
            return ""
        }
        viewModelScope.launch { inventoryRepository.grantLevelRewards(skillPoints, perkPoints) }
        _uiState.update { it.copy(player = it.player.copy(level = level, exp = exp)) }
        if (perkPoints > 0) rollPerkChoices()
        return "LEVEL UP! Reached level $level. +$skillPoints skill point(s), +$perkPoints perk point(s)."
    }

    private fun rollPerkChoices() {
        val owned = _uiState.value.acquiredPerks.map { it.perkId }.toSet()
        val available = Perk.POOL.filter { it.perkId !in owned }
        val choices = if (available.size <= 3) available else available.shuffled().take(3)
        _uiState.update { it.copy(pendingPerkChoices = choices, activeModal = ActiveModal.PERK_SELECT) }
    }

    fun confirmPerkChoice(perk: Perk) {
        viewModelScope.launch { inventoryRepository.acquirePerk(perk) }
        _uiState.update {
            val bumpedPlayer = if (perk.perkId == "iron_lungs") {
                it.player.copy(maxToxicity = it.player.maxToxicity + 25)
            } else {
                it.player
            }
            it.copy(
                pendingPerkChoices = emptyList(),
                activeModal = ActiveModal.NONE,
                acquiredPerks = it.acquiredPerks + perk,
                player = bumpedPlayer
            )
        }
    }

    fun cancelPerkChoices() {
        _uiState.update { it.copy(pendingPerkChoices = emptyList(), activeModal = ActiveModal.NONE) }
    }

    fun allocateSkillPoint(skill: SkillType) {
        viewModelScope.launch { inventoryRepository.allocateSkillPoint(skill) }
    }

    fun openSkillsModal() = openModal(ActiveModal.SKILLS)

    fun buyShopItem(itemId: String) {
        val creditsBefore = _uiState.value.player.credits
        viewModelScope.launch {
            val boughtId = inventoryRepository.buyShopItem(itemId)
            if (boughtId != null) {
                val profile = inventoryRepository.characterProfile.firstOrNull()
                val newCredits = profile?.credits ?: creditsBefore
                _uiState.update {
                    it.copy(
                        player = it.player.copy(credits = newCredits),
                        combatLogs = it.combatLogs + CombatLogEntry("Purchased item from vendor.", isHeal = true)
                    )
                }
            } else {
                _uiState.update {
                    it.copy(combatLogs = it.combatLogs + CombatLogEntry("Transaction failed — insufficient credits or out of stock."))
                }
            }
        }
    }

    fun sellInventoryItem(itemId: String) {
        viewModelScope.launch {
            val success = inventoryRepository.sellInventoryItem(itemId)
            if (success) {
                val profile = inventoryRepository.characterProfile.firstOrNull()
                val newCredits = profile?.credits ?: _uiState.value.player.credits
                _uiState.update {
                    it.copy(
                        player = it.player.copy(credits = newCredits),
                        combatLogs = it.combatLogs + CombatLogEntry("Sold item to vendor for credits.", isHeal = true)
                    )
                }
            }
        }
    }

    fun openSynthesisModal() = openModal(ActiveModal.SYNTHESIS)

    // region NPC Dialogue

    /** Build and open a branching dialogue tree for the given NPC id. */
    fun startDialogue(npcId: String) {
        val tree = buildDialogueTree(npcId)
        _uiState.update {
            it.copy(
                dialogueTree = tree,
                dialogueNodeId = tree.startNodeId,
                activeModal = ActiveModal.DIALOGUE
            )
        }
    }

    private fun buildDialogueTree(npcId: String): com.example.data.DialogueTree {
        return when (npcId) {
            "merchant_trader" -> com.example.data.DialogueTree(
                npcId = npcId,
                startNodeId = "greet",
                nodes = mapOf(
                    "greet" to com.example.data.DialogueNode(
                        id = "greet",
                        speaker = "ROVING TRADER",
                        text = "Fresh stims, real credits-only. The mutants pay in teeth, but I don't take teeth.",
                        options = listOf(
                            com.example.data.DialogueOption("Browse goods", action = com.example.data.DialogueAction.OPEN_TRADE),
                            com.example.data.DialogueOption("Talk about the sector", nextNodeId = "lore"),
                            com.example.data.DialogueOption("Leave", action = com.example.data.DialogueAction.CLOSE)
                        )
                    ),
                    "lore" to com.example.data.DialogueNode(
                        id = "lore",
                        speaker = "ROVING TRADER",
                        text = "Sector 7's toxins are rising. The Scientists pay well for clean samples — the Raiders pay better for the opposite.",
                        options = listOf(
                            com.example.data.DialogueOption("Back", nextNodeId = "greet"),
                            com.example.data.DialogueOption("Leave", action = com.example.data.DialogueAction.CLOSE)
                        )
                    )
                )
            )
            else -> com.example.data.DialogueTree(
                npcId = npcId,
                startNodeId = "root",
                nodes = mapOf(
                    "root" to com.example.data.DialogueNode(
                        id = "root",
                        speaker = "STRANGER",
                        text = "..." ,
                        options = listOf(com.example.data.DialogueOption("Leave", action = com.example.data.DialogueAction.CLOSE))
                    )
                )
            )
        }
    }

    fun selectDialogueOption(option: com.example.data.DialogueOption) {
        when (option.action) {
            com.example.data.DialogueAction.OPEN_TRADE -> {
                _uiState.update { it.copy(activeModal = ActiveModal.TRADE) }
            }
            com.example.data.DialogueAction.CLOSE -> closeModal()
            else -> {
                val next = option.nextNodeId
                if (next != null) {
                    _uiState.update { it.copy(dialogueNodeId = next) }
                } else {
                    closeModal()
                }
            }
        }
    }

    // endregion

    fun synthesizeChem(chemReagents: Int, bioGel: Int, qualityTier: String = "GOOD") {
        if (chemReagents <= 0) return
        viewModelScope.launch {
            val haveChem = inventoryRepository.getMaterialQuantity(CraftingMaterials.CHEM_REAGENT)
            val haveBio = inventoryRepository.getMaterialQuantity(CraftingMaterials.BIOGEL_VIAL)
            if (haveChem < chemReagents || haveBio < bioGel) {
                _uiState.update {
                    it.copy(combatLogs = it.combatLogs + CombatLogEntry("⚗ Synthesis failed — insufficient reagents (have $haveChem chem / $haveBio biogel)."))
                }
                return@launch
            }
            inventoryRepository.addMaterialQuantity(CraftingMaterials.CHEM_REAGENT, -chemReagents)
            inventoryRepository.addMaterialQuantity(CraftingMaterials.BIOGEL_VIAL, -bioGel)
            val science = _uiState.value.skills[SkillType.SCIENCE] ?: 0
            val balance = if (bioGel > 0) (chemReagents.toFloat() / (chemReagents + bioGel)) else 1f
            val basePotency = (35 + science * 4 + (balance * 25).toInt()).coerceAtLeast(10)
            val multiplier = when (qualityTier) {
                "PERFECT" -> 1.5f
                "WASTE" -> 0.5f
                else -> 1.0f
            }
            val potency = (basePotency * multiplier).toInt().coerceAtLeast(5)
            val isPurge = bioGel >= chemReagents
            val name = if (isPurge) "Toxic Purge Chem" else "Battle Stim Chem"
            val item = Item(
                id = "synth_chem_${System.currentTimeMillis()}",
                name = name,
                type = ItemType.CONSUMABLE,
                healHp = potency,
                reduceToxicity = if (isPurge) potency else (potency / 2)
            )
            inventoryRepository.addItemFromDomain(item, rarity = ItemRarity.UNCOMMON, weightKg = 0.3f)
            val qualityLabel = qualityTier.lowercase().replaceFirstChar { it.uppercase() }
            _uiState.update {
                it.copy(
                    combatLogs = it.combatLogs + CombatLogEntry(
                        "⚗ Synthesized $name [$qualityLabel] (potency $potency HP) from $chemReagents reagent(s) + $bioGel biogel.",
                        isHeal = true
                    )
                )
            }
            closeModal()
        }
    }

    // endregion


    private fun updateQuestsProgress(state: GameUiState): List<Quest> {
        return state.quests.map { quest ->
            when (quest.id) {
                "escape_sector_7", "escape_sewers", "escape_surface" -> {
                    val zoneId = when (quest.id) { "escape_sewers" -> "sewers"; "escape_surface" -> "surface"; else -> "sector7" }
                    val reached = zoneId in state.clearedZoneIds || (state.isVictory && state.currentZoneId == zoneId)
                    val survived = reached || (state.player.hp > 0 && state.player.toxicity < state.player.maxToxicity)
                    val objectives = quest.objectives.map { obj ->
                        when (obj.id) {
                            "reach_lift" -> obj.copy(isCompleted = reached)
                            "survive" -> obj.copy(isCompleted = survived)
                            else -> obj
                        }
                    }
                    quest.copy(
                        objectives = objectives,
                        status = if (objectives.all { it.isCompleted }) QuestStatus.COMPLETED else QuestStatus.ACTIVE
                    )
                }
                "purge_hostiles" -> {
                    val completed = state.killCount >= 3
                    val objectives = quest.objectives.map { if (it.id == "kills") it.copy(isCompleted = completed) else it }
                    quest.copy(objectives = objectives, status = if (completed) QuestStatus.COMPLETED else QuestStatus.ACTIVE)
                }
                "salvage_run" -> {
                    val completed = state.itemsCollected >= 5
                    val objectives = quest.objectives.map { if (it.id == "collect") it.copy(isCompleted = completed) else it }
                    quest.copy(objectives = objectives, status = if (completed) QuestStatus.COMPLETED else QuestStatus.ACTIVE)
                }
                else -> quest
            }
        }
    }

    private fun triggerScreenShake(intensity: Float) {
        _uiState.update {
            it.copy(screenShakeIntensity = intensity, screenShakeStartTime = System.currentTimeMillis())
        }
    }

    /**
     * Triggers an interactive object's effect when the player taps (or stands next to) it.
     */
    private fun interactWithObject(obj: InteractiveObject) {
        val state = _uiState.value
        val grid = state.mapGrid
        if (grid.isEmpty() || obj.y !in grid.indices || obj.x !in grid[obj.y].indices) return
        if (obj.isUsed) return

        // Locked objects require the Lockpicking skill
        if (obj.locked && (_uiState.value.skills[SkillType.LOCKPICKING] ?: 0) <= 0) {
            val logs = state.combatLogs.toMutableList()
            logs.add(CombatLogEntry("🔒 ${obj.type.label} is locked. Requires the Lockpicking skill to bypass."))
            _uiState.update { it.copy(combatLogs = logs) }
            return
        }

        val logs = state.combatLogs.toMutableList()
        var player = state.player
        val px = player.x
        val py = player.y
        val distance = Math.hypot((obj.x - px).toDouble(), (obj.y - py).toDouble())

        // Require adjacency or standing on the tile
        if (distance > 1.5) {
            logs.add(CombatLogEntry("Too far from ${obj.type.label}. Move adjacent to interact."))
            _uiState.update { it.copy(combatLogs = logs) }
            return
        }

        when (obj.type) {
            InteractiveObjectType.TERMINAL -> {
                val credits = 15
                val levelUpMsg = grantExp(5)
                if (levelUpMsg.isNotBlank()) logs.add(CombatLogEntry(levelUpMsg, isHeal = true))
                player = _uiState.value.player.copy(credits = _uiState.value.player.credits + credits)
                logs.add(CombatLogEntry("⌨ Terminal accessed: decrypted Sector 7 logs. +$credits CR, +5 EXP.", isHeal = true))
                spawnFloatingText("+${credits} CR", obj.x.toFloat(), obj.y.toFloat(), 0xFFFFD700)
            }
            InteractiveObjectType.LOCKER -> {
                val consumables = parsedData?.items?.values?.filter { it.type == ItemType.CONSUMABLE }
                val loot = if (!consumables.isNullOrEmpty()) consumables.random() else Item("anti_toxin", "Anti-Toxin", ItemType.CONSUMABLE, healHp = 15, reduceToxicity = 40)
                viewModelScope.launch {
                    inventoryRepository.addItemFromDomain(domainItem = loot, rarity = ItemRarity.UNCOMMON, weightKg = 0.3f)
                }
                logs.add(CombatLogEntry("▣ Supply locker opened: recovered ${loot.name}!", isHeal = true))
                spawnFloatingText("LOOT: ${loot.name}", obj.x.toFloat(), obj.y.toFloat(), 0xFF22C55E)
            }
            InteractiveObjectType.SWITCH -> {
                val newLight = LightSource(
                    id = "switch_light_${obj.x}_${obj.y}",
                    gridX = obj.x + 0.5f,
                    gridY = obj.y + 0.5f,
                    colorR = 150, colorG = 220, colorB = 255,
                    intensity = 1.5f, radius = 7.0f,
                    type = LightType.POINT_TORCH, flickerFrequency = 4.0f, flickerIntensity = 0.12f
                )
                val revealed = computeFov(obj.x, obj.y, radius = 5) + state.discoveredTiles
                logs.add(CombatLogEntry("⊞ Power relay engaged! Area illuminated."))
                _uiState.update {
                    it.copy(
                        lightSources = it.lightSources + newLight,
                        discoveredTiles = revealed
                    )
                }
                spawnFloatingText("POWER ON", obj.x.toFloat(), obj.y.toFloat(), 0xFF96E0FF)
            }
            InteractiveObjectType.BEACON -> {
                val revealed = computeFov(obj.x, obj.y, radius = 8) + state.discoveredTiles
                logs.add(CombatLogEntry("☉ Rescue beacon activated! Extraction forces have been signaled."))
                val companions = state.companions
                val player = state.player
                val playerCell = player.x.toInt() to player.y.toInt()
                val occupied = state.activeEnemies.filter { it.isAlive }.map { it.x.toInt() to it.y.toInt() }.toSet()
                val allyCell = MapConnectivity.reachable(grid, playerCell)
                    .filter { it != playerCell && it !in occupied && grid[it.second][it.first] == TileType.FLOOR }
                    .minByOrNull { kotlin.math.abs(it.first - playerCell.first) + kotlin.math.abs(it.second - playerCell.second) }
                val updatedCompanions = if (companions.none { it.id == "vex" } && allyCell != null) {
                    logs.add(CombatLogEntry("⚑ Vex, a discharged extraction trooper, joins your squad.", isHeal = true))
                    val allyToken = com.example.data.Enemy(
                        id = "vex",
                        name = "Vex",
                        hp = 60,
                        maxHp = 60,
                        attack = 8,
                        armor = 4,
                        toxicityDamage = 0,
                        asciiGlyph = 'V',
                        expReward = 0,
                        lootItemId = null,
                        x = allyCell.first + 0.5f,
                        y = allyCell.second + 0.5f,
                        isAlive = true,
                        state = NpcState.PATROL,
                        isAlly = true
                    )
                    _uiState.update {
                        it.copy(
                            discoveredTiles = revealed,
                            companions = companions + com.example.data.Companion(id = "vex", name = "Vex", hp = 60, maxHp = 60, attack = 8, quip = "On your six."),
                            activeEnemies = it.activeEnemies + allyToken,
                            combatLogs = logs
                        )
                    }
                } else {
                    logs.add(CombatLogEntry(if (companions.any { it.id == "vex" }) "Vex is already with your squad." else "No safe landing tile for rescue trooper."))
                    _uiState.update { it.copy(discoveredTiles = revealed, companions = companions, combatLogs = logs) }
                }
                spawnFloatingText("BEACON ONLINE", obj.x.toFloat(), obj.y.toFloat(), 0xFF4FD1C5)
            }
            InteractiveObjectType.MERCHANT -> {
                startDialogue("merchant_trader")
                return
            }
            InteractiveObjectType.ZONE_EXIT -> {
                combatNotice("Find the extraction lift to leave this sector.")
                return
            }
        }

        // Consume the object: revert tile to FLOOR and drop it from the active map
        val newGrid = grid.mapIndexed { r, row ->
            if (r == obj.y) row.toMutableList().also { it[obj.x] = TileType.FLOOR } else row
        }
        val newObjects = state.interactiveObjects - Pair(obj.x, obj.y)

        var itemsCollected = state.itemsCollected
        if (obj.type == InteractiveObjectType.LOCKER) itemsCollected += 1

        val refreshedQuests = updateQuestsProgress(state.copy(itemsCollected = itemsCollected, player = player))

        _uiState.update {
            it.copy(
                player = player,
                mapGrid = newGrid,
                interactiveObjects = newObjects,
                combatLogs = logs,
                itemsCollected = itemsCollected,
                quests = refreshedQuests
            )
        }
    }

    private fun observeRoomDatabase() {
        viewModelScope.launch {
            inventoryRepository.allInventoryItems.collect { items ->
                val domainItems = items.map { it.toDomainItem() }
                _uiState.update {
                    it.copy(
                        roomInventory = items,
                        inventory = domainItems,
                        isEncumbered = computeEncumbered(items, it.characterProfile?.maxCarryWeightKg ?: 45.0f)
                    )
                }
            }
        }

        viewModelScope.launch {
            inventoryRepository.gearCombatStats.collect { stats ->
                val activeWeaponItem = stats.activeWeapon?.toDomainItem()
                val activeArmorItem = stats.activeArmor?.toDomainItem()

                _uiState.update {
                    it.copy(
                        gearStats = stats,
                        player = it.player.copy(
                            equippedWeapon = activeWeaponItem,
                            equippedArmor = activeArmorItem
                        )
                    )
                }
            }
        }

        viewModelScope.launch {
            inventoryRepository.characterProfile.collect { profile ->
                if (profile != null) {
                    val skillMap = mapOf(
                        com.example.data.SkillType.LOCKPICKING to profile.skillLockpicking,
                        com.example.data.SkillType.SCIENCE to profile.skillScience,
                        com.example.data.SkillType.MELEE to profile.skillMelee,
                        com.example.data.SkillType.GUNS to profile.skillGuns,
                        com.example.data.SkillType.MEDICINE to profile.skillMedicine
                    )
                    _uiState.update {
                        it.copy(
                            characterProfile = profile,
                            skills = skillMap,
                            unspentSkillPoints = profile.unspentSkillPoints,
                            unspentPerkPoints = profile.unspentPerkPoints,
                            player = it.player.copy(
                                credits = profile.credits,
                                exp = profile.exp,
                                level = profile.level
                            )
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            inventoryRepository.acquiredPerks.collect { perks ->
                _uiState.update { it.copy(acquiredPerks = perks.map { p -> p.toPerk() }) }
            }
        }

        viewModelScope.launch {
            inventoryRepository.shopItems.collect { items ->
                _uiState.update { it.copy(shopItems = items) }
            }
        }

        viewModelScope.launch {
            inventoryRepository.factionReps.collect { reps ->
                _uiState.update { it.copy(factionReps = reps) }
            }
        }

        viewModelScope.launch {
            storyNarrativeRepository.allScripts.collect { scripts ->
                _uiState.update { it.copy(roomScripts = scripts) }
            }
        }

        viewModelScope.launch {
            storyNarrativeRepository.narrativeProgress.collect { progress ->
                _uiState.update { it.copy(narrativeProgress = progress) }
            }
        }
    }

    private val ZONES = mapOf(
        "sector7" to Zone("sector7", "Sector 7 — Chemical Wasteland", "chemopank_world.md", 1.0f),
        "sewers" to Zone("sewers", "Sector 7 — Toxic Sewers", "chemopank_world.md", 1.4f, useProcedural = true),
        "surface" to Zone("surface", "Surface — Ruined City", "chemopank_world.md", 1.8f, useProcedural = true)
    )
    private val ZONE_ORDER = listOf("sector7", "sewers", "surface")

    fun nextSectorId(zoneId: String): String? =
        ZONE_ORDER.indexOf(zoneId).takeIf { it >= 0 }?.let { ZONE_ORDER.getOrNull(it + 1) }

    fun sectorLabel(zoneId: String): String = ZONES[zoneId]?.name ?: zoneId

    private fun completeSector() {
        val state = _uiState.value
        if (state.isGameOver || state.isVictory || state.turnQueueState.isCombatActive) return
        val player = state.player
        if (state.mapGrid.getOrNull(player.y.toInt())?.getOrNull(player.x.toInt()) != TileType.EXTRACTION_LIFT) return
        val cleared = state.copy(isVictory = true, clearedZoneIds = state.clearedZoneIds + state.currentZoneId)
        cancelAutoWalk()
        _uiState.update { cleared.copy(walkingTo = null, selectedTile = null,
            quests = updateQuestsProgress(cleared),
            combatLogs = (cleared.combatLogs + CombatLogEntry("Extraction reached: ${sectorLabel(cleared.currentZoneId)}.")).takeLast(200)) }
    }

    fun continueToNextSector() {
        val state = _uiState.value
        if (!state.isVictory || state.isGameOver || state.isLoadingWorld) return
        nextSectorId(state.currentZoneId)?.let(::travelToZone)
    }

    /** Transition to a procedural zone while carrying the current character and inventory forward. */
    fun travelToZone(zoneId: String) {
        val zone = ZONES[zoneId] ?: return
        if (_uiState.value.isGameOver || _uiState.value.isLoadingWorld || zoneId == _uiState.value.currentZoneId || !zone.useProcedural) return
        resetMapCombat()
        val mult = zone.encounterMultiplier

        if (zone.useProcedural) {
            val zoneSeed = zoneId.hashCode().toLong() + System.currentTimeMillis()
            val numEnemies = 3 + (mult * 2).toInt()
            val procResult = ProceduralMapGenerator.generate(
                width = 24,
                height = 18,
                seed = zoneSeed,
                numEnemies = numEnemies,
                numToxicPools = 2 + mult.toInt(),
                numDoors = 2
            )

            val baseEnemies = procResult.enemySpawns.mapIndexed { idx, (ex, ey) ->
                val glyph = when (idx % 3) {
                    0 -> 'S'
                    1 -> 'D'
                    else -> 'M'
                }
                val name = when (glyph) {
                    'S' -> "Mutated Acid Slug"
                    'D' -> "Chem-Sentry Drone"
                    else -> "Cyber-Mutant"
                }
                Enemy(
                    id = "proc_enemy_$idx",
                    name = name,
                    hp = (30 * mult).toInt().coerceAtLeast(5),
                    maxHp = (30 * mult).toInt().coerceAtLeast(5),
                    attack = (8 * mult).toInt().coerceAtLeast(2),
                    armor = (2 * mult).toInt(),
                    toxicityDamage = (3 * mult).toInt(),
                    asciiGlyph = glyph,
                    expReward = (15 * mult).toInt(),
                    lootItemId = when (glyph) { 'S' -> "anti_toxin"; 'D' -> "hyper_stim"; else -> "hazmat_vest" },
                    x = ex,
                    y = ey,
                    isAlive = true,
                    state = NpcState.PATROL
                )
            }
            val scaledEnemies = initializeNpcStateMachines(baseEnemies, procResult.grid)

            val (gridWithObjects, interactiveObjectsMap) = injectInteractiveObjects(procResult.grid,
                setOf(procResult.playerStart.first.toInt() to procResult.playerStart.second.toInt()) +
                    procResult.enemySpawns.map { it.first.toInt() to it.second.toInt() })

            val tintedLights = buildList {
                add(LightSource(
                    id = "proc_torch_1",
                    gridX = procResult.playerStart.first + 2f,
                    gridY = procResult.playerStart.second + 1f,
                    colorR = 255, colorG = 175, colorB = 40,
                    intensity = 1.2f, radius = 4.0f,
                    type = LightType.POINT_TORCH,
                    flickerFrequency = 6.0f, flickerIntensity = 0.2f
                ))
                add(LightSource(
                    id = "proc_torch_2",
                    gridX = procResult.exitPosition.first - 1f,
                    gridY = procResult.exitPosition.second,
                    colorR = 255, colorG = 185, colorB = 60,
                    intensity = 1.3f, radius = 4.5f,
                    type = LightType.POINT_TORCH,
                    flickerFrequency = 7.0f, flickerIntensity = 0.22f
                ))
            }

            val currentPlayer = _uiState.value.player.copy(
                x = procResult.playerStart.first,
                y = procResult.playerStart.second
            )
            val occupied = scaledEnemies.map { it.x.toInt() to it.y.toInt() }.toSet()
            val startCell = currentPlayer.x.toInt() to currentPlayer.y.toInt()
            val allyCells = MapConnectivity.reachable(procResult.grid, startCell)
                .filter { it != startCell && it !in occupied && gridWithObjects[it.second][it.first] == TileType.FLOOR }
                .sortedBy { kotlin.math.abs(it.first - startCell.first) + kotlin.math.abs(it.second - startCell.second) }
            val allyTokens = _uiState.value.companions.mapIndexedNotNull { index, c ->
                val cell = allyCells.getOrNull(index) ?: return@mapIndexedNotNull null
                Enemy(
                    id = c.id, name = c.name, hp = c.hp, maxHp = c.maxHp,
                    attack = c.attack, armor = 4, toxicityDamage = 0,
                    asciiGlyph = 'V', expReward = 0, lootItemId = null,
                    x = cell.first + 0.5f,
                    y = cell.second + 0.5f,
                    isAlive = true, state = NpcState.PATROL, isAlly = true
                )
            }
            val allEnemies = scaledEnemies + allyTokens
            val newDiscovered = computeFov(
                procResult.playerStart.first.toInt(),
                procResult.playerStart.second.toInt()
            )
            val initialQueue = buildTurnCombatQueue(currentPlayer, allEnemies, round = 1, currentActiveId = "player", combatActive = false)

            _uiState.update {
                it.copy(
                    player = currentPlayer,
                    currentZoneId = zoneId,
                    isVictory = false,
                    isGameOver = false,
                    activeModal = ActiveModal.NONE,
                    currentViewMode = ViewMode.ISOMETRIC_WORLD,
                    floatingTexts = emptyList(),
                    screenShakeIntensity = 0f,
                    screenShakeStartTime = 0L,
                    activeEnemies = allEnemies,
                    turnQueueState = initialQueue,
                    mapGrid = gridWithObjects,
                    lightSources = tintedLights,
                    discoveredTiles = newDiscovered,
                    interactiveObjects = interactiveObjectsMap,
                    quests = if (it.quests.any { q -> q.id == "escape_$zoneId" }) it.quests else it.quests + Quest(
                        id = "escape_$zoneId", title = "Escape ${zone.name}", description = "Locate the extraction lift and survive the zone.",
                        objectives = listOf(QuestObjective("reach_lift", "Reach the Extraction Lift"), QuestObjective("survive", "Survive"))),
                    combatLogs = it.combatLogs + CombatLogEntry("⏏ Zone transit engaged: ${zone.name}. Procedural layout generated. Threat level adjusted.")
                )
            }
        }
        refreshAudioAtmosphere()
    }

    fun loadWorldFromMarkdown(
        zoneId: String = "sector7",
        assetFileName: String = "chemopank_world.md",
        encounterMultiplier: Float = 1.0f
    ) {
        if (_uiState.value.isLoadingWorld) return
        resetMapCombat()
        _uiState.update { it.copy(isLoadingWorld = true) }
        viewModelScope.launch {
            val data = parser.parseWorld(MarkdownParser.parseFromAssets(getApplication(), assetFileName).rawMarkdownText)
            parsedData = data

            val startingNode = data.storyNodes["start"] ?: data.storyNodes.values.firstOrNull()

            val startingWeapon = data.items[data.config.startingWeapon]
                ?: data.items.values.firstOrNull { it.type == ItemType.WEAPON }

            val startingInventory = mutableListOf<Item>()
            data.items.values.filter { it.type == ItemType.CONSUMABLE }.forEach { startingInventory.add(it) }
            startingWeapon?.let { startingInventory.add(it) }

            // Seed Room database if empty
            inventoryRepository.seedInitialInventoryIfEmpty(
                items = data.items.values.toList(),
                startingWeaponId = data.config.startingWeapon,
                startingCredits = data.config.startingCredits
            )
            inventoryRepository.seedShopIfEmpty()
            inventoryRepository.seedFactionRepsIfEmpty()

            // Synchronize and ingest Markdown narrative scripts into Room database
            storyNarrativeRepository.syncDefaultAssetsFromContext(getApplication())

            val player = Player(
                hp = data.config.startingHp,
                maxHp = data.config.startingHp,
                toxicity = 0,
                maxToxicity = data.config.maxToxicity,
                credits = data.config.startingCredits,
                equippedWeapon = startingWeapon,
                x = data.playerStart.first,
                y = data.playerStart.second
            )

            val initialLogs = listOf(
                CombatLogEntry("Initialized Sector 7 - Chemical Wasteland."),
                CombatLogEntry("Room Database inventory engine loaded & synchronized."),
                CombatLogEntry("Dynamic Lighting Engine active (Point lights, Flares, Torches, FOV)."),
                CombatLogEntry("Amber doorways are open. Walk through to explore connected rooms.")
            ) + data.events.filterIsInstance<GameEvent.ScriptLog>().filter { it.isCritical }
                .map { CombatLogEntry(it.message, isCritical = true) }

            val initialDiscovered = computeFov(player.x.toInt(), player.y.toInt())

            // Seed initial map point light sources (Wall torches & Emergency beacons)
            val initialLights = mutableListOf<LightSource>(
                LightSource(
                    id = "torch_junction_1",
                    gridX = 3.5f,
                    gridY = 3.5f,
                    colorR = 255,
                    colorG = 175,
                    colorB = 40,
                    intensity = 1.25f,
                    radius = 4.2f,
                    type = LightType.POINT_TORCH,
                    flickerFrequency = 6.5f,
                    flickerIntensity = 0.2f
                ),
                LightSource(
                    id = "torch_corridor_2",
                    gridX = 8.5f,
                    gridY = 4.5f,
                    colorR = 255,
                    colorG = 160,
                    colorB = 30,
                    intensity = 1.2f,
                    radius = 4.0f,
                    type = LightType.POINT_TORCH,
                    flickerFrequency = 5.5f,
                    flickerIntensity = 0.18f
                ),
                LightSource(
                    id = "torch_vault_3",
                    gridX = 12.5f,
                    gridY = 8.5f,
                    colorR = 255,
                    colorG = 185,
                    colorB = 60,
                    intensity = 1.35f,
                    radius = 4.5f,
                    type = LightType.POINT_TORCH,
                    flickerFrequency = 7.0f,
                    flickerIntensity = 0.22f
                )
            )

            val scaledEnemies = data.enemies.map { e ->
                e.copy(
                    hp = (e.hp * encounterMultiplier).toInt().coerceAtLeast(1),
                    maxHp = (e.maxHp * encounterMultiplier).toInt().coerceAtLeast(1),
                    attack = (e.attack * encounterMultiplier).toInt().coerceAtLeast(1)
                )
            }
            val initialEnemies = initializeNpcStateMachines(scaledEnemies, data.mapGrid)
            val initialQueue = buildTurnCombatQueue(player, initialEnemies, round = 1, currentActiveId = "player", combatActive = false)

            val (gridWithObjects, interactiveObjectsMap) = injectInteractiveObjects(data.mapGrid,
                setOf(player.x.toInt() to player.y.toInt()) + initialEnemies.map { it.x.toInt() to it.y.toInt() })
            val initialQuests = buildInitialQuests()
            val isEnc = computeEncumbered(
                roomInventory = _uiState.value.roomInventory,
                maxCarryWeight = data.config.startingCredits.let { 45.0f }
            )

            _uiState.update {
                it.copy(
                    player = player,
                    isLoadingWorld = false,
                    isGameOver = false,
                    isVictory = false,
                    currentViewMode = ViewMode.ISOMETRIC_WORLD,
                    activeModal = ActiveModal.NONE,
                    currentStoryNode = startingNode,
                    currentStoryDocument = data.document,
                    currentStoryAssetFileName = assetFileName,
                    currentZoneId = zoneId,
                    inventory = startingInventory,
                    activeEnemies = initialEnemies,
                    turnQueueState = initialQueue,
                    mapGrid = gridWithObjects,
                    lightSources = initialLights,
                    rawMarkdownContent = data.rawMarkdownText,
                    discoveredTiles = initialDiscovered,
                    combatLogs = initialLogs,
                    interactiveObjects = interactiveObjectsMap,
                    quests = initialQuests,
                    isEncumbered = isEnc
                )
            }
            refreshAudioAtmosphere()
        }
    }

    /**
     * Calculates the real-time lighting intensity and hostile danger proximity at the player's tile,
     * updating the procedural synthesizer accordingly.
     */
    fun refreshAudioAtmosphere() {
        val state = _uiState.value
        val px = state.player.x
        val py = state.player.y

        // 1. Calculate lighting at player's position
        val tileLighting = lightingEngine.calculateLighting(
            gridX = px,
            gridY = py,
            lightSources = state.lightSources,
            discoveredTiles = state.discoveredTiles,
            animTime = (System.currentTimeMillis() % 100000L) / 1000f
        )

        // 2. Calculate danger proximity from living hostiles
        var maxDanger = 0.0f
        for (enemy in state.activeEnemies) {
            if (!enemy.isAlive) continue
            val dist = Math.hypot((enemy.x - px).toDouble(), (enemy.y - py).toDouble()).toFloat()
            val enemyDanger = when (enemy.state) {
                NpcState.AGGRESSIVE -> {
                    // Aggressive enemies create intense tension that scales sharply as they close in
                    (1.0f - (dist / 6.0f)).coerceIn(0.25f, 1.0f)
                }
                NpcState.PATROL -> {
                    // Patrolling enemies create low ambient tension when nearby
                    if (dist < 4.0f) (1.0f - (dist / 4.0f)) * 0.4f else 0.0f
                }
                NpcState.FLEE -> {
                    // Panicked fleeing enemies create jittery low-mid tension
                    if (dist < 3.0f) 0.3f else 0.0f
                }
            }
            if (enemyDanger > maxDanger) {
                maxDanger = enemyDanger
            }
        }

        // If currently in combat modal, lock danger to high
        if (state.turnQueueState.isCombatActive) {
            maxDanger = maxOf(maxDanger, 0.85f)
        }

        proceduralAudioManager.updateAtmosphere(
            lightingIntensity = tileLighting.totalIntensity,
            dangerLevel = maxDanger,
            toxicity = state.player.toxicity
        )
    }

    fun toggleAudioMute() {
        proceduralAudioManager.toggleMute()
    }

    private fun computeFov(px: Int, py: Int, radius: Int = 6): Set<Pair<Int, Int>> {
        val discovered = mutableSetOf<Pair<Int, Int>>()
        for (dy in -radius..radius) {
            for (dx in -radius..radius) {
                if (dx * dx + dy * dy <= radius * radius) {
                    discovered.add(Pair(px + dx, py + dy))
                }
            }
        }
        return discovered
    }

    fun spawnFloatingText(text: String, x: Float, y: Float, colorHex: Long = 0xFF4FD1C5) {
        val ft = FloatingText(
            id = System.nanoTime(),
            text = text,
            x = x,
            y = y,
            colorHex = colorHex
        )
        _uiState.update {
            val now = System.currentTimeMillis()
            val filtered = it.floatingTexts.filter { item -> now - item.spawnTime < item.durationMs }
            it.copy(floatingTexts = filtered + ft)
        }
    }

    fun movePlayerIsometric(dx: Int, dy: Int) {
        cancelAutoWalk()
        movePlayerStep(dx, dy)
    }

    private fun movePlayerStep(dx: Int, dy: Int) {
        if (!canUseWorldAction() || dx !in -1..1 || dy !in -1..1 || (dx == 0 && dy == 0)) return
        val p = _uiState.value.player
        val targetX = p.x + dx
        val targetY = p.y + dy

        // Calculate angle based on dx/dy (8-way directions)
        val angle = when {
            dx == 0 && dy < 0 -> 0f     // North
            dx > 0 && dy < 0 -> 45f    // North-East
            dx > 0 && dy == 0 -> 90f   // East
            dx > 0 && dy > 0 -> 135f   // South-East
            dx == 0 && dy > 0 -> 180f  // South
            dx < 0 && dy > 0 -> 225f   // South-West
            dx < 0 && dy == 0 -> 270f  // West
            dx < 0 && dy < 0 -> 315f   // North-West
            else -> p.angleDegrees
        }

        _uiState.update { it.copy(player = it.player.copy(angleDegrees = angle)) }
        checkAndApplyPosition(targetX, targetY)
    }

    fun handleTileTap(gridX: Int, gridY: Int) {
        cancelAutoWalk()
        if (!canUseWorldAction()) return
        val state = _uiState.value
        val grid = state.mapGrid
        if (gridY !in grid.indices || gridX !in grid[gridY].indices) return
        val pos = gridX to gridY
        val player = state.player
        val enemy = state.activeEnemies.firstOrNull { it.isAlive && it.x.toInt() == gridX && it.y.toInt() == gridY }
        if (enemy != null && pos in state.discoveredTiles) {
            if (enemy.isAlly) {
                val allyDx = gridX - player.x.toInt()
                val allyDy = gridY - player.y.toInt()
                if (allyDx in -1..1 && allyDy in -1..1 && (allyDx != 0 || allyDy != 0)) {
                    movePlayerIsometric(allyDx, allyDy)
                } else {
                    _uiState.update { it.copy(selectedTile = pos) }
                }
                return
            }
            if (state.turnQueueState.isCombatActive) {
                selectCombatTarget(enemy.id)
            } else if (MapCombatRules.canAttack(player, enemy, grid)) {
                engageHostiles(enemy)
            } else {
                _uiState.update { it.copy(selectedTile = pos) }
                combatNotice("Target out of range or blocked")
            }
            return
        }
        val dx = gridX - player.x.toInt()
        val dy = gridY - player.y.toInt()
        val adjacent = dx in -1..1 && dy in -1..1
        val interactive = state.interactiveObjects[pos]
        if (interactive != null && pos in state.discoveredTiles && adjacent) {
            if (!MapCombatRules.lineOfSight(player.x.toInt(), player.y.toInt(), gridX, gridY, grid)) {
                if (!state.turnQueueState.isCombatActive) startAutoWalk(pos)
                return
            }
            if (state.turnQueueState.isCombatActive) {
                combatNotice("Equipment unavailable during combat")
            } else {
                _uiState.update { it.copy(selectedTile = pos) }
                interactWithObject(interactive)
            }
            return
        }
        if (adjacent && (dx != 0 || dy != 0)) {
            if (!state.turnQueueState.isCombatActive && dx != 0 && dy != 0 &&
                !MapCombatRules.lineOfSight(player.x.toInt(), player.y.toInt(), gridX, gridY, grid) &&
                pos in state.discoveredTiles) {
                startAutoWalk(pos)
                return
            }
            movePlayerIsometric(dx, dy)
            if (!_uiState.value.turnQueueState.isCombatActive) _uiState.update { it.copy(selectedTile = pos) }
        } else if (!state.turnQueueState.isCombatActive) {
            _uiState.update { it.copy(selectedTile = pos) }
            if (pos in state.discoveredTiles) startAutoWalk(pos)
        }
    }

    fun cancelAutoWalk() {
        walkGeneration++
        autoWalkJob?.cancel()
        autoWalkJob = null
        if (_uiState.value.walkingTo != null) _uiState.update { it.copy(walkingTo = null) }
    }

    private fun startAutoWalk(destination: Pair<Int, Int>) {
        val state = _uiState.value
        if (state.turnQueueState.isCombatActive || !canUseWorldAction()) return
        val start = state.player.x.toInt() to state.player.y.toInt()
        val target = state.mapGrid.getOrNull(destination.second)?.getOrNull(destination.first) ?: return
        if (target == TileType.WALL || target == TileType.TOXIC_POOL) return
        val interact = destination in state.interactiveObjects
        val goals = if (interact) MapConnectivity.directions.map { (dx, dy) ->
            (destination.first + dx) to (destination.second + dy)
        }.toSet() else setOf(destination)
        val blocked = state.interactiveObjects.keys + state.activeEnemies.filter { it.isAlive && !it.isAlly }
            .map { it.x.toInt() to it.y.toInt() }
        val path = MapConnectivity.shortestPath(state.mapGrid, start, goals, state.discoveredTiles, blocked)
        if (path.isEmpty()) {
            if (start !in goals) combatNotice("No known safe route")
            return
        }
        val token = ++walkGeneration
        _uiState.update { it.copy(walkingTo = destination, selectedTile = destination) }
        autoWalkJob = viewModelScope.launch {
            try {
                for (step in path) {
                    delay(130)
                    val before = _uiState.value
                    if (token != walkGeneration || !canUseWorldAction() || before.turnQueueState.isCombatActive) break
                    if (before.activeEnemies.any { it.isAlive && !it.isAlly && (it.x.toInt() to it.y.toInt()) == step }) break
                    movePlayerStep(step.first - before.player.x.toInt(), step.second - before.player.y.toInt())
                    val after = _uiState.value
                    if (after.turnQueueState.isCombatActive || after.isGameOver || after.isVictory ||
                        (after.player.x.toInt() to after.player.y.toInt()) != step) break
                }
            } finally {
                if (token == walkGeneration) {
                    _uiState.update { it.copy(walkingTo = null) }
                    autoWalkJob = null
                }
            }
        }
    }

    fun performContextAction() {
        val state = _uiState.value
        if (state.walkingTo != null) { cancelAutoWalk(); return }
        if (!canUseWorldAction()) return
        if (state.turnQueueState.isCombatActive) { attackCombatEnemy(); return }
        val px = state.player.x.toInt()
        val py = state.player.y.toInt()
        fun adjacent(pos: Pair<Int, Int>) = kotlin.math.abs(pos.first - px) <= 1 &&
            kotlin.math.abs(pos.second - py) <= 1 &&
            MapCombatRules.lineOfSight(px, py, pos.first, pos.second, state.mapGrid)
        val selected = state.selectedTile
        if (selected != null && adjacent(selected) && selected in state.interactiveObjects) {
            handleTileTap(selected.first, selected.second)
            return
        }
        val enemy = state.activeEnemies.filter { it.isAlive && !it.isAlly &&
            (it.x.toInt() to it.y.toInt()) in state.discoveredTiles && MapCombatRules.canAttack(state.player, it, state.mapGrid) }
            .minByOrNull { MapCombatRules.distance(state.player, it) }
        if (enemy != null) { handleTileTap(enemy.x.toInt(), enemy.y.toInt()); return }
        val prop = state.interactiveObjects.keys.filter { it in state.discoveredTiles && adjacent(it) }
            .minByOrNull { kotlin.math.abs(it.first - px) + kotlin.math.abs(it.second - py) }
        if (prop != null) { handleTileTap(prop.first, prop.second); return }
        if (selected != null && selected != (px to py)) handleTileTap(selected.first, selected.second)
        else combatNotice("Tap a destination or nearby equipment")
    }

    private fun canUseWorldAction(): Boolean {
        val state = _uiState.value
        return !state.isGameOver && !state.isVictory && !state.isLoadingWorld && state.activeModal == ActiveModal.NONE &&
            state.currentViewMode == ViewMode.ISOMETRIC_WORLD && MapCombatRules.playerCanAct(state.turnQueueState)
    }

    private fun combatNotice(msg: String) {
        val p = _uiState.value.player
        _uiState.update { it.copy(combatLogs = (it.combatLogs + CombatLogEntry(msg)).takeLast(200)) }
        spawnFloatingText(msg, p.x, p.y, 0xFFE4BB60)
    }

    private fun focusedHostile(): Enemy? {
        val state = _uiState.value
        val id = state.activeCombatEnemy?.id ?: return null
        return state.activeEnemies.firstOrNull { it.id == id && it.isAlive && !it.isAlly }
    }

    private fun resetMapCombat() {
        cancelAutoWalk()
        combatTurnJob?.cancel()
        combatTurnJob = null
        defending = false
        _uiState.update { it.copy(turnQueueState = TurnCombatQueueState(), activeCombatEnemy = null,
            activeModal = if (it.activeModal == ActiveModal.COMBAT) ActiveModal.NONE else it.activeModal,
            selectedTile = null) }
    }

    /** Keep the target live, follow its movement, and end only this encounter (not the entire map). */
    private fun refreshEncounter(): Boolean {
        val state = _uiState.value
        val q = state.turnQueueState
        val living = state.activeEnemies.filter { it.id in q.encounterIds && MapCombatRules.isThreat(state.player, it) }
        if (state.isGameOver || state.isVictory || !q.isCombatActive || living.isEmpty()) {
            if (q.isCombatActive || state.activeCombatEnemy != null) {
                val fresh = buildTurnCombatQueue(state.player, state.activeEnemies, q.roundNumber,
                    currentActiveId = "player", combatActive = false)
                _uiState.update { it.copy(turnQueueState = fresh, activeCombatEnemy = null, selectedTile = null,
                    activeModal = if (it.activeModal == ActiveModal.COMBAT) ActiveModal.NONE else it.activeModal,
                    combatLogs = if (!it.isGameOver && !it.isVictory) (it.combatLogs + CombatLogEntry("Encounter ended.")).takeLast(200) else it.combatLogs) }
            }
            defending = false
            if (!state.isGameOver && !state.isVictory) completeSector()
            return false
        }
        val target = living.firstOrNull { it.id == state.activeCombatEnemy?.id }
            ?: living.minByOrNull { MapCombatRules.distance(state.player, it) }!!
        _uiState.update { it.copy(activeCombatEnemy = target, selectedTile = target.x.toInt() to target.y.toInt()) }
        return true
    }

    fun movePlayerForward() {
        val p = _uiState.value.player
        val rad = Math.toRadians(p.angleDegrees.toDouble())
        val step = 0.3f
        val newX = p.x + (sin(rad) * step).toFloat()
        val newY = p.y + (cos(rad) * step).toFloat()

        checkAndApplyPosition(newX, newY)
    }

    fun movePlayerBackward() {
        val p = _uiState.value.player
        val rad = Math.toRadians(p.angleDegrees.toDouble())
        val step = 0.3f
        val newX = p.x - (sin(rad) * step).toFloat()
        val newY = p.y - (cos(rad) * step).toFloat()

        checkAndApplyPosition(newX, newY)
    }

    fun rotatePlayer(deltaDegrees: Float) {
        _uiState.update { state ->
            val newAngle = (state.player.angleDegrees + deltaDegrees) % 360f
            state.copy(player = state.player.copy(angleDegrees = newAngle))
        }
    }

    fun waitTurn() {
        cancelAutoWalk()
        if (!canUseWorldAction()) return
        val player = _uiState.value.player
        val logs = _uiState.value.combatLogs + CombatLogEntry("Turn skipped: Standing ground (Sensors active)...")
        _uiState.update { it.copy(combatLogs = logs) }
        spawnFloatingText("WAIT TURN", player.x, player.y, 0xFF94A3B8)
        if (_uiState.value.turnQueueState.isCombatActive) advanceTurnQueue() else {
            processCombatantTurnStatusEffects("player")
            updateAllNpcsAi()
            checkEnemyProximity(player.x, player.y)
        }
    }

    /**
     * Applies a status effect to the player, refreshing duration if already present.
     */
    fun applyStatusEffectToPlayer(effect: StatusEffect) {
        val player = _uiState.value.player
        val existing = player.statusEffects.toMutableList()
        val idx = existing.indexOfFirst { it.type == effect.type }
        if (idx >= 0) {
            existing[idx] = existing[idx].copy(
                durationTurns = Math.max(existing[idx].durationTurns, effect.durationTurns),
                magnitude = Math.max(existing[idx].magnitude, effect.magnitude)
            )
        } else {
            existing.add(effect)
        }
        val updatedPlayer = player.copy(statusEffects = existing)
        val refreshedQueue = buildTurnCombatQueue(updatedPlayer, _uiState.value.activeEnemies)
        val logMsg = if (effect.isDebuff) "⚠️ Afflicted with ${effect.name} (${effect.durationTurns} turns)!" else "✨ Gained ${effect.name} (${effect.durationTurns} turns)!"
        spawnFloatingText("${effect.iconGlyph} ${effect.name.take(10)}", updatedPlayer.x, updatedPlayer.y, effect.type.colorHex)
        _uiState.update {
            it.copy(
                player = updatedPlayer,
                turnQueueState = refreshedQueue,
                combatLogs = it.combatLogs + CombatLogEntry(logMsg, isCritical = effect.isDebuff)
            )
        }
    }

    /**
     * Applies a status effect to an enemy.
     */
    fun applyStatusEffectToEnemy(enemyId: String, effect: StatusEffect) {
        val enemies = _uiState.value.activeEnemies.map { enemy ->
            if (enemy.id == enemyId) {
                val existing = enemy.statusEffects.toMutableList()
                val idx = existing.indexOfFirst { it.type == effect.type }
                if (idx >= 0) {
                    existing[idx] = existing[idx].copy(
                        durationTurns = Math.max(existing[idx].durationTurns, effect.durationTurns),
                        magnitude = Math.max(existing[idx].magnitude, effect.magnitude)
                    )
                } else {
                    existing.add(effect)
                }
                enemy.copy(statusEffects = existing)
            } else enemy
        }

        val target = enemies.firstOrNull { it.id == enemyId }
        target?.let {
            spawnFloatingText("${effect.iconGlyph} ${effect.name.take(8)}", it.x, it.y, effect.type.colorHex)
        }
        val refreshedQueue = buildTurnCombatQueue(_uiState.value.player, enemies)
        val logMsg = "${target?.name ?: "Target"} afflicted with ${effect.name}!"
        _uiState.update {
            it.copy(
                activeEnemies = enemies,
                turnQueueState = refreshedQueue,
                combatLogs = it.combatLogs + CombatLogEntry(logMsg)
            )
        }
    }

    /**
     * Cleanses all negative debuffs from the player.
     */
    fun cleansePlayerStatusEffects() {
        val player = _uiState.value.player
        val purged = player.statusEffects.filter { it.isBuff }
        val updatedPlayer = player.copy(statusEffects = purged)
        val refreshedQueue = buildTurnCombatQueue(updatedPlayer, _uiState.value.activeEnemies)
        spawnFloatingText("PURGED DEBUFFS", updatedPlayer.x, updatedPlayer.y, 0xFF4FD1C5)
        _uiState.update {
            it.copy(
                player = updatedPlayer,
                turnQueueState = refreshedQueue,
                combatLogs = it.combatLogs + CombatLogEntry("🧪 Med-Gel applied: Cleansed Poison, Radiation, and Corrosion debuffs.")
            )
        }
    }

    /**
     * Processes turn-based status effects for a given combatant.
     * Returns true if the entity can act, false if stunned.
     */
    private fun processCombatantTurnStatusEffects(combatantId: String): Boolean {
        val state = _uiState.value
        val logs = state.combatLogs.toMutableList()

        if (combatantId == "player") {
            var player = state.player
            if (player.statusEffects.isEmpty()) return true

            var canAct = true
            val remainingEffects = mutableListOf<StatusEffect>()

            for (effect in player.statusEffects) {
                when (effect.type) {
                    StatusEffectType.POISON -> {
                        val newHp = (player.hp - effect.magnitude).coerceAtLeast(0)
                        player = player.copy(hp = newHp)
                        logs.add(CombatLogEntry("☣ Poison Sludge dealt ${effect.magnitude} damage! (HP: $newHp)", isCritical = true))
                        spawnFloatingText("-${effect.magnitude} POISON", player.x, player.y, 0xFF10B981)
                    }
                    StatusEffectType.RADIATION -> {
                        val newTox = (player.toxicity + effect.magnitude).coerceAtMost(player.maxToxicity)
                        val newHp = (player.hp - (effect.magnitude / 2).coerceAtLeast(1)).coerceAtLeast(0)
                        player = player.copy(toxicity = newTox, hp = newHp)
                        logs.add(CombatLogEntry("☢ Radiation Sickness: +${effect.magnitude}% Toxicity, -${effect.magnitude / 2} HP!", isCritical = true))
                        spawnFloatingText("+${effect.magnitude}% RADS", player.x, player.y, 0xFFFFB020)
                    }
                    StatusEffectType.STUN -> {
                        canAct = false
                        logs.add(CombatLogEntry("⚡ EMP Stun active! Turn action skipped.", isCritical = true))
                        spawnFloatingText("⚡ STUNNED", player.x, player.y, 0xFFF59E0B)
                    }
                    StatusEffectType.REGENERATION -> {
                        val newHp = (player.hp + effect.magnitude).coerceAtMost(player.maxHp)
                        player = player.copy(hp = newHp)
                        logs.add(CombatLogEntry("💖 Nano-Regen restored ${effect.magnitude} HP (HP: $newHp)"))
                        spawnFloatingText("+${effect.magnitude} REGEN", player.x, player.y, 0xFF4ADE80)
                    }
                    StatusEffectType.ADRENALINE -> {
                        logs.add(CombatLogEntry("💉 Adrenaline Surge active: +${effect.magnitude} ATK"))
                    }
                    StatusEffectType.CORROSION -> {
                        logs.add(CombatLogEntry("🧪 Acid Corrosion active: -${effect.magnitude} Armor DEF"))
                    }
                }

                val nextDuration = effect.durationTurns - 1
                if (nextDuration > 0) {
                    remainingEffects.add(effect.copy(durationTurns = nextDuration))
                } else {
                    logs.add(CombatLogEntry("✨ ${effect.name} effect expired."))
                }
            }

            val isGameOver = player.hp <= 0 || player.toxicity >= player.maxToxicity
            val updatedPlayer = player.copy(statusEffects = remainingEffects)
            val refreshedQueue = buildTurnCombatQueue(updatedPlayer, state.activeEnemies)

            _uiState.update {
                it.copy(
                    player = updatedPlayer,
                    combatLogs = logs,
                    isGameOver = isGameOver,
                    turnQueueState = refreshedQueue
                )
            }
            return canAct
        } else {
            // Processing for Enemy
            val enemy = state.activeEnemies.firstOrNull { it.id == combatantId && it.isAlive } ?: return true
            if (enemy.statusEffects.isEmpty()) return true

            var canAct = true
            val remainingEffects = mutableListOf<StatusEffect>()
            var enemyHp = enemy.hp

            for (effect in enemy.statusEffects) {
                when (effect.type) {
                    StatusEffectType.POISON -> {
                        enemyHp = (enemyHp - effect.magnitude).coerceAtLeast(0)
                        logs.add(CombatLogEntry("☣ ${enemy.name} suffers ${effect.magnitude} Poison damage! (HP: $enemyHp)"))
                        spawnFloatingText("-${effect.magnitude} POISON", enemy.x, enemy.y, 0xFF10B981)
                    }
                    StatusEffectType.RADIATION -> {
                        enemyHp = (enemyHp - effect.magnitude).coerceAtLeast(0)
                        logs.add(CombatLogEntry("☢ Radiation decay burns ${enemy.name} for ${effect.magnitude} DMG!"))
                        spawnFloatingText("-${effect.magnitude} RADS", enemy.x, enemy.y, 0xFFFFB020)
                    }
                    StatusEffectType.STUN -> {
                        canAct = false
                        logs.add(CombatLogEntry("⚡ ${enemy.name} is Stunned! Turn skipped."))
                        spawnFloatingText("⚡ STUNNED", enemy.x, enemy.y, 0xFFF59E0B)
                    }
                    StatusEffectType.REGENERATION -> {
                        enemyHp = (enemyHp + effect.magnitude).coerceAtMost(enemy.maxHp)
                        logs.add(CombatLogEntry("💖 ${enemy.name} regenerated ${effect.magnitude} HP."))
                    }
                    else -> {}
                }

                val nextDuration = effect.durationTurns - 1
                if (nextDuration > 0) {
                    remainingEffects.add(effect.copy(durationTurns = nextDuration))
                } else {
                    logs.add(CombatLogEntry("✨ ${effect.name} on ${enemy.name} expired."))
                }
            }

            val updatedEnemy = enemy.copy(
                hp = enemyHp,
                statusEffects = remainingEffects,
                isAlive = enemyHp > 0
            )

            val updatedEnemies = state.activeEnemies.map { if (it.id == enemy.id) updatedEnemy else it }
            val refreshedQueue = buildTurnCombatQueue(state.player, updatedEnemies)

            _uiState.update {
                it.copy(
                    activeEnemies = updatedEnemies,
                    combatLogs = logs,
                    turnQueueState = refreshedQueue
                )
            }
            return canAct && updatedEnemy.isAlive
        }
    }

    /**
     * Builds and sorts the turn queue according to combatant initiative values,
     * taking active status effects into calculation.
     */
    fun buildTurnCombatQueue(
        player: Player,
        enemies: List<Enemy>,
        round: Int = _uiState.value.turnQueueState.roundNumber.coerceAtLeast(1),
        currentActiveId: String? = null,
        combatActive: Boolean = _uiState.value.turnQueueState.isCombatActive,
        encounterIds: Set<String>? = null
    ): TurnCombatQueueState {
        val previous = _uiState.value.turnQueueState
        val ids = if (combatActive) encounterIds ?: previous.encounterIds else emptySet()
        val maxAp = MapCombatRules.BASE_AP + if (hasPerk("quick_reflexes")) 1 else 0
        val ap = if (combatActive && previous.isCombatActive && encounterIds == null)
            MapCombatRules.playerAp(previous).coerceIn(0, maxAp) else maxAp
        val stats = _uiState.value.gearStats
        val chipBonus = stats.activeChip?.damage ?: 0

        // Calculate Player Status Modifiers
        val playerAdrenaline = player.statusEffects.filter { it.type == StatusEffectType.ADRENALINE }.sumOf { it.magnitude }
        val playerCorrosion = player.statusEffects.filter { it.type == StatusEffectType.CORROSION }.sumOf { it.magnitude }
        val playerStunPenalty = if (player.statusEffects.any { it.type == StatusEffectType.STUN }) 10 else 0

        val playerInitiative = (15 + chipBonus + (player.level * 2) - playerStunPenalty).coerceAtLeast(1)
        val playerEffectiveAtk = player.attackPower + playerAdrenaline
        val playerEffectiveDef = (player.defense + stats.totalArmorDefense - playerCorrosion).coerceAtLeast(0)

        val playerCombatant = CombatQueueEntity(
            id = "player",
            name = player.name.ifBlank { "Scythe-01" },
            glyph = "@",
            type = CombatantType.PLAYER,
            hp = player.hp,
            maxHp = player.maxHp,
            initiative = playerInitiative,
            stateLabel = "PLAYER",
            isCurrentTurn = false,
            isAlive = player.hp > 0,
            actionPoints = ap,
            maxActionPoints = maxAp,
            attackPower = playerEffectiveAtk,
            defense = playerEffectiveDef,
            gridX = player.x,
            gridY = player.y,
            statusEffects = player.statusEffects
        )

        val enemyCombatants = enemies
            .filter { it.isAlive && (!combatActive || it.id in ids) }
            .map { enemy ->
                val baseSpeed = when {
                    enemy.id.contains("drone", ignoreCase = true) -> 18
                    enemy.id.contains("boss", ignoreCase = true) -> 14
                    enemy.id.contains("mutant", ignoreCase = true) -> 10 + (enemy.attack / 2)
                    else -> 12
                }

                val enemyCorrosion = enemy.statusEffects.filter { it.type == StatusEffectType.CORROSION }.sumOf { it.magnitude }
                val enemyStunPenalty = if (enemy.statusEffects.any { it.type == StatusEffectType.STUN }) 10 else 0
                val effectiveSpeed = (baseSpeed - enemyStunPenalty).coerceAtLeast(1)
                val effectiveDefense = (enemy.armor - enemyCorrosion).coerceAtLeast(0)

                CombatQueueEntity(
                    id = enemy.id,
                    name = enemy.name,
                    glyph = enemy.asciiGlyph.toString(),
                    type = if (enemy.isAlly) CombatantType.ALLY else CombatantType.ENEMY,
                    hp = enemy.hp,
                    maxHp = enemy.maxHp,
                    initiative = effectiveSpeed,
                    stateLabel = enemy.state.label,
                    isCurrentTurn = false,
                    isAlive = enemy.isAlive,
                    actionPoints = 1,
                    maxActionPoints = 1,
                    attackPower = enemy.attack,
                    defense = effectiveDefense,
                    gridX = enemy.x,
                    gridY = enemy.y,
                    statusEffects = enemy.statusEffects
                )
            }

        val allSorted = (listOf(playerCombatant) + enemyCombatants).sortedByDescending { it.initiative }
        val requested = currentActiveId ?: if (combatActive) previous.activeCombatantId else "player"
        val activeId = requested?.takeIf { candidate -> allSorted.any { it.id == candidate } } ?: "player"
        val activeIdx = allSorted.indexOfFirst { it.id == activeId }.coerceAtLeast(0)

        val finalizedList = allSorted.map { it.copy(isCurrentTurn = it.id == activeId) }
        val isEngaged = combatActive && enemyCombatants.any { it.type == CombatantType.ENEMY }

        return TurnCombatQueueState(
            roundNumber = round,
            currentTurnIndex = activeIdx,
            combatants = finalizedList,
            isCombatActive = isEngaged,
            activeCombatantId = activeId,
            turnPhase = if (activeId == "player") TurnPhase.PLAYER_INPUT else TurnPhase.NPC_ACTION,
            encounterIds = if (isEngaged) ids else emptySet()
        )
    }

    /** End player turn, then run each living NPC exactly once before opening the next player turn. */
    fun advanceTurnQueue() {
        val state = _uiState.value
        val queue = state.turnQueueState
        if (!queue.isCombatActive || queue.turnPhase != TurnPhase.PLAYER_INPUT || combatTurnJob?.isActive == true) return
        if (!refreshEncounter()) return

        val order = MapCombatRules.npcOrder(_uiState.value.turnQueueState)
        // Publish the locked phase before launching, so a rapid second tap cannot spend another action.
        _uiState.update { it.copy(turnQueueState = MapCombatRules.markTurn(it.turnQueueState,
            order.firstOrNull() ?: "player", TurnPhase.NPC_ACTION)) }

        combatTurnJob = viewModelScope.launch {
            // A stunned player loses the next turn, but the scheduler keeps running.
            while (refreshEncounter()) {
                val npcIds = MapCombatRules.npcOrder(_uiState.value.turnQueueState)
                for (id in npcIds) {
                    if (!refreshEncounter()) break
                    val enemy = _uiState.value.activeEnemies.firstOrNull { it.id == id && it.isAlive } ?: continue
                    _uiState.update { it.copy(turnQueueState = MapCombatRules.markTurn(it.turnQueueState, enemy.id, TurnPhase.NPC_ACTION)) }
                    delay(MapCombatRules.NPC_STEP_DELAY_MS)
                    if (!refreshEncounter()) break
                    if (processCombatantTurnStatusEffects(id)) executeNpcCombatantTurn(id)
                    if (!refreshEncounter()) break
                }
                if (!refreshEncounter()) break
                defending = false
                // Tick player effects once, not on every AP or queue refresh.
                val prev = _uiState.value.turnQueueState
                _uiState.update { it.copy(turnQueueState = MapCombatRules.markTurn(
                    prev.copy(roundNumber = prev.roundNumber + 1), "player", TurnPhase.ROUND_TRANSITION)) }
                val ready = processCombatantTurnStatusEffects("player")
                if (!refreshEncounter()) break
                if (ready) {
                    _uiState.update { s ->
                        val q = MapCombatRules.markTurn(s.turnQueueState, "player", TurnPhase.PLAYER_INPUT, resetAp = true)
                        s.copy(turnQueueState = q, combatLogs = (s.combatLogs + CombatLogEntry("Round ${q.roundNumber}: your turn.")).takeLast(200))
                    }
                    break
                }
                _uiState.update { it.copy(turnQueueState = MapCombatRules.markTurn(it.turnQueueState, "player", TurnPhase.NPC_ACTION)) }
            }
            combatTurnJob = null
        }
    }

    private fun executeNpcCombatantTurn(enemyId: String) {
        val state = _uiState.value
        val enemy = state.activeEnemies.firstOrNull { it.id == enemyId && it.isAlive }
        if (enemy == null) {
            val refreshed = buildTurnCombatQueue(state.player, state.activeEnemies, state.turnQueueState.roundNumber)
            _uiState.update { it.copy(turnQueueState = refreshed) }
            return
        }

        // Allied companions act on the player's side: strike a hostile instead of the player.
        if (enemy.isAlly) {
            allyAttackTurn(enemyId)
            return
        }

        val turnResult = npcStateMachineEngine.processNpcTurn(
            npc = enemy,
            player = if (defending) state.player.copy(defense = (state.player.defense * 1.5f).toInt()) else state.player,
            mapGrid = state.mapGrid,
            allNpcs = state.activeEnemies
        )

        val updatedEnemies = state.activeEnemies.map {
            if (it.id == enemyId) turnResult.updatedNpc else it
        }

        val logs = state.combatLogs.toMutableList()
        turnResult.stateChangeLog?.let { logs.add(CombatLogEntry(it)) }
        turnResult.combatLog?.let { logs.add(CombatLogEntry(it, isCritical = true)) }
        turnResult.floatingText?.takeIf { turnResult.damageDealtToPlayer == 0 }?.let { txt ->
            spawnFloatingText(txt, turnResult.updatedNpc.x, turnResult.updatedNpc.y, turnResult.floatingTextColor)
        }

        var player = state.player
        if (turnResult.damageDealtToPlayer > 0) {
            val stats = state.gearStats
            val corrosionDefLoss = player.statusEffects.filter { it.type == StatusEffectType.CORROSION }.sumOf { it.magnitude }
            val armorDef = if (stats.totalArmorDefense > 0) stats.totalArmorDefense else (player.equippedArmor?.defense ?: 0)
            val chipDef = stats.activeChip?.defense ?: 0
            val totalDef = (((armorDef + chipDef) / 2 - corrosionDefLoss).coerceAtLeast(0) * if (defending) 1.5f else 1f).toInt()
            val netDmg = ((turnResult.damageDealtToPlayer - totalDef) * if (hasPerk("tough_skin")) 0.9f else 1f).toInt().coerceAtLeast(1)
            spawnFloatingText("-$netDmg HP", player.x, player.y, 0xFFFF4150)
            triggerScreenShake(10f)
            viewModelScope.launch { inventoryRepository.degradeEquippedArmor(1) }

            val newHp = (player.hp - netDmg).coerceAtLeast(0)
            val newTox = (player.toxicity + turnResult.toxicityDealtToPlayer).coerceAtMost(player.maxToxicity)
            player = player.copy(hp = newHp, toxicity = newTox)

            // 20% Chance for mutant/toxic enemies to inflict poison on player
            if (Math.random() < 0.25 && (enemy.toxicityDamage > 0 || enemy.id.contains("mutant", ignoreCase = true))) {
                val poisonEffect = StatusEffect(type = StatusEffectType.POISON, durationTurns = 3, magnitude = 5)
                val existing = player.statusEffects.toMutableList()
                if (existing.none { it.type == StatusEffectType.POISON }) {
                    existing.add(poisonEffect)
                    player = player.copy(statusEffects = existing)
                    logs.add(CombatLogEntry("☣ Struck by toxic venom! Afflicted with Poison!", isCritical = true))
                    spawnFloatingText("☣ POISONED", player.x, player.y, 0xFF10B981)
                }
            }
        }

        val isGameOver = player.hp <= 0 || player.toxicity >= player.maxToxicity
        val refreshedQueue = buildTurnCombatQueue(player, updatedEnemies, state.turnQueueState.roundNumber, currentActiveId = enemyId)

        _uiState.update {
            it.copy(
                player = player,
                activeEnemies = updatedEnemies,
                combatLogs = logs,
                isGameOver = isGameOver,
                turnQueueState = refreshedQueue
            )
        }
        refreshAudioAtmosphere()
    }

    /** Allied companion takes its turn: strikes a hostile (preferring the player's focused target). */
    private fun allyAttackTurn(allyId: String) {
        val state = _uiState.value
        val ally = state.activeEnemies.firstOrNull { it.id == allyId && it.isAlive }
        if (ally == null) {
            val refreshed = buildTurnCombatQueue(state.player, state.activeEnemies, state.turnQueueState.roundNumber)
            _uiState.update { it.copy(turnQueueState = refreshed) }
            return
        }
        val logs = state.combatLogs.toMutableList()
        val hostiles = state.activeEnemies.filter { !it.isAlly && it.isAlive && it.id in state.turnQueueState.encounterIds }
        if (hostiles.isEmpty()) {
            logs.add(CombatLogEntry("${ally.name} stands guard — no hostiles remain."))
            val refreshed = buildTurnCombatQueue(state.player, state.activeEnemies, state.turnQueueState.roundNumber, currentActiveId = allyId)
            _uiState.update { it.copy(combatLogs = logs, turnQueueState = refreshed) }
            return
        }
        val currentTarget = state.activeCombatEnemy
        val target = if (currentTarget != null && !currentTarget.isAlly && currentTarget.isAlive && hostiles.any { it.id == currentTarget.id }) {
            hostiles.first { it.id == currentTarget.id }
        } else {
            hostiles.minByOrNull { Math.hypot((it.x - ally.x).toDouble(), (it.y - ally.y).toDouble()) } ?: hostiles.first()
        }
        if (Math.hypot((target.x - ally.x).toDouble(), (target.y - ally.y).toDouble()) > MapCombatRules.ATTACK_RANGE ||
            !MapCombatRules.lineOfSight(ally.x.toInt(), ally.y.toInt(), target.x.toInt(), target.y.toInt(), state.mapGrid)) return
        val companion = state.companions.firstOrNull { it.id == allyId }
        val loyaltyBonus = companion?.loyalty?.div(2) ?: 0
        val isCrit = Math.random() < 0.20
        val dmg = ((ally.attack + loyaltyBonus) * (if (isCrit) 1.5f else 1f)).toInt().coerceAtLeast(1)
        val newHp = (target.hp - dmg).coerceAtLeast(0)
        logs.add(CombatLogEntry("${ally.name} ${if (isCrit) "CRITS" else "strikes"} ${target.name} for $dmg damage!", isCritical = isCrit))
        spawnFloatingText(if (isCrit) "-$dmg CRIT!" else "-$dmg", target.x, target.y, 0xFF4FD1C5)

        var updatedEnemies = state.activeEnemies.map { if (it.id == target.id) it.copy(hp = newHp, isAlive = newHp > 0) else it }
        if (newHp <= 0) {
            logs.add(CombatLogEntry("${target.name} is down (finished by ${ally.name})."))
            bumpCompanionLoyalty(8)
        }
        val remainingHostiles = updatedEnemies.filter { !it.isAlly && it.isAlive && it.id in state.turnQueueState.encounterIds }
        val (endModal, endEnemy) = if (remainingHostiles.isEmpty()) {
            logs.add(CombatLogEntry("✓ Encounter cleared. ${ally.name}: \"${companion?.quip ?: "Good work."}\""))
            Pair(ActiveModal.NONE, null)
        } else {
            Pair(_uiState.value.activeModal, _uiState.value.activeCombatEnemy)
        }
        val refreshed = buildTurnCombatQueue(state.player, updatedEnemies, state.turnQueueState.roundNumber, currentActiveId = allyId)
        _uiState.update {
            it.copy(
                activeEnemies = updatedEnemies,
                activeModal = endModal,
                activeCombatEnemy = endEnemy,
                combatLogs = logs,
                turnQueueState = refreshed
            )
        }
    }

    /** Small loyalty gain for companions whenever a hostile is defeated (scales their combat edge). */
    private fun bumpCompanionLoyalty(amount: Int) {
        val companions = _uiState.value.companions
        if (companions.isEmpty()) return
        _uiState.update { st ->
            st.copy(companions = st.companions.map { c -> c.copy(loyalty = (c.loyalty + amount).coerceAtMost(100)) })
        }
    }

    private fun checkAndApplyPosition(newX: Float, newY: Float) {
        if (!canUseWorldAction()) return
        val grid = _uiState.value.mapGrid
        if (grid.isEmpty()) return

        if (newX < 0f || newY < 0f) return
        val tileC = newX.toInt()
        val tileR = newY.toInt()
        val before = _uiState.value
        val inCombat = before.turnQueueState.isCombatActive
        val occupant = before.activeEnemies.firstOrNull { it.isAlive && it.x.toInt() == tileC && it.y.toInt() == tileR }
        if (occupant != null && !occupant.isAlly) {
            if (inCombat) selectCombatTarget(occupant.id) else engageHostiles(occupant)
            return
        }
        val px = before.player.x.toInt()
        val py = before.player.y.toInt()
        if (tileC != px && tileR != py && !MapCombatRules.lineOfSight(px, py, tileC, tileR, grid)) return

        if (tileR in grid.indices && tileC in grid[tileR].indices) {
            val tile = grid[tileR][tileC]
            if (tile != TileType.WALL) {
                // Weight-based inventory: over-encumbered players are slowed by labored movement
                if (_uiState.value.isEncumbered && Math.random() < 0.35f) {
                    val encLogs = _uiState.value.combatLogs + CombatLogEntry("OVER-ENCUMBERED: movement labored (drop gear to move freely)!", isCritical = true)
                    spawnFloatingText("ENCUMBERED", newX, newY, 0xFFFF4150)
                    _uiState.update { it.copy(combatLogs = encLogs) }
                    return
                }

                var tox = _uiState.value.player.toxicity
                val logs = _uiState.value.combatLogs.toMutableList()

                val newDiscovered = _uiState.value.discoveredTiles + computeFov(tileC, tileR)

                if (tile == TileType.TOXIC_POOL) {
                    tox = (tox + 4).coerceAtMost(before.player.maxToxicity)
                    logs.add(CombatLogEntry("Stepped in Toxic Sludge! Toxicity: $tox%"))
                    spawnFloatingText("+4% TOX", newX, newY, 0xFFFF4150)
                }

                val updatedPlayer = _uiState.value.player.copy(x = newX, y = newY, toxicity = tox)
                // A companion cannot permanently block a one-cell passage.
                val movedEnemies = if (occupant?.isAlly == true) before.activeEnemies.map {
                    if (it.id == occupant.id) it.copy(x = before.player.x, y = before.player.y) else it
                } else before.activeEnemies
                val rebuilt = buildTurnCombatQueue(updatedPlayer, movedEnemies)
                val refreshedQueue = if (inCombat) MapCombatRules.spendMove(rebuilt) else rebuilt
                val refreshedQuests = updateQuestsProgress(_uiState.value.copy(player = updatedPlayer))

                _uiState.update { state ->
                    state.copy(
                        player = updatedPlayer,
                        activeEnemies = movedEnemies,
                        discoveredTiles = newDiscovered,
                        combatLogs = logs,
                        turnQueueState = refreshedQueue,
                        quests = refreshedQuests,
                        isGameOver = updatedPlayer.hp <= 0 || updatedPlayer.toxicity >= updatedPlayer.maxToxicity
                    )
                }

                if (_uiState.value.isGameOver) { refreshEncounter(); return }
                if (inCombat) {
                    if (refreshEncounter() && MapCombatRules.playerAp(_uiState.value.turnQueueState) == 0) advanceTurnQueue()
                } else {
                    checkEnemyProximity(newX, newY)
                    if (!_uiState.value.turnQueueState.isCombatActive) {
                        updateAllNpcsAi()
                        checkEnemyProximity(newX, newY)
                    }
                }

                // Check Extraction
                if (tile == TileType.EXTRACTION_LIFT) completeSector()
            }
        }
    }

    fun updateAllNpcsAi() {
        val state = _uiState.value
        if (state.isGameOver || state.isVictory || state.mapGrid.isEmpty() || state.turnQueueState.isCombatActive) return

        val currentEnemies = state.activeEnemies
        var player = state.player
        val updatedEnemies = mutableListOf<Enemy>()
        val logs = state.combatLogs.toMutableList()
        val stats = state.gearStats

        for (enemy in currentEnemies) {
            if (!enemy.isAlive || enemy.isAlly) {
                updatedEnemies.add(enemy)
                continue
            }

            val turnResult = npcStateMachineEngine.processNpcTurn(
                npc = enemy,
                player = player,
                mapGrid = state.mapGrid,
                allNpcs = currentEnemies
            )

            updatedEnemies.add(turnResult.updatedNpc)

            turnResult.stateChangeLog?.let { msg ->
                logs.add(CombatLogEntry(msg))
            }

            turnResult.combatLog?.let { msg ->
                logs.add(CombatLogEntry(msg, isCritical = true))
            }

            turnResult.floatingText?.let { txt ->
                spawnFloatingText(txt, turnResult.updatedNpc.x, turnResult.updatedNpc.y, turnResult.floatingTextColor)
            }

            if (turnResult.damageDealtToPlayer > 0) {
                val armorDef = if (stats.totalArmorDefense > 0) stats.totalArmorDefense else (player.equippedArmor?.defense ?: 0)
                val chipDef = stats.activeChip?.defense ?: 0
                val corrosionDefLoss = player.statusEffects.filter { it.type == StatusEffectType.CORROSION }.sumOf { it.magnitude }
                val totalDef = ((armorDef + chipDef) / 2 - corrosionDefLoss).coerceAtLeast(0)
            val netDmg = ((turnResult.damageDealtToPlayer - totalDef) * if (hasPerk("tough_skin")) 0.9f else 1f).toInt().coerceAtLeast(1)

                val newHp = (player.hp - netDmg).coerceAtLeast(0)
                val newTox = (player.toxicity + turnResult.toxicityDealtToPlayer).coerceAtMost(player.maxToxicity)
                player = player.copy(hp = newHp, toxicity = newTox)
                triggerScreenShake(12f)
            }
        }

        val isGameOver = player.hp <= 0 || player.toxicity >= player.maxToxicity
        val refreshedQueue = buildTurnCombatQueue(player, updatedEnemies, state.turnQueueState.roundNumber)

        _uiState.update {
            it.copy(
                player = player,
                activeEnemies = updatedEnemies,
                combatLogs = logs,
                isGameOver = isGameOver,
                turnQueueState = refreshedQueue
            )
        }
        refreshAudioAtmosphere()
    }

    private fun checkEnemyProximity(px: Float, py: Float) {
        val state = _uiState.value
        if (state.turnQueueState.isCombatActive || state.isGameOver || state.isVictory) return
        val enemies = state.activeEnemies
        val nearEnemy = enemies.filter { enemy ->
            enemy.isAlive && !enemy.isAlly && Math.hypot((enemy.x - px).toDouble(), (enemy.y - py).toDouble()) < 2.2 &&
                MapCombatRules.lineOfSight(px.toInt(), py.toInt(), enemy.x.toInt(), enemy.y.toInt(), state.mapGrid)
        }.minByOrNull { enemy -> Math.hypot((enemy.x - px).toDouble(), (enemy.y - py).toDouble()) }

        if (nearEnemy != null) {
            engageHostiles(nearEnemy)
        }
    }

    fun attackCombatEnemy() {
        if (!canUseWorldAction() || !_uiState.value.turnQueueState.isCombatActive) return
        val enemy = focusedHostile() ?: return
        val player = _uiState.value.player
        if (!MapCombatRules.canAttack(player, enemy, _uiState.value.mapGrid)) {
            combatNotice("Out of range / blocked")
            return
        }
        val stats = _uiState.value.gearStats
        val skills = _uiState.value.skills

        val gunsBonus = skills[SkillType.GUNS] ?: 0
        val meleeBonus = skills[SkillType.MELEE] ?: 0
        val weaponMasteryMult = if (hasPerk("weapon_mastery")) 1.15f else 1f
        val bladeDancerMeleeMult = if (hasPerk("blade_dancer")) 1.15f else 1f
        val perkCrit = if (hasPerk("blade_dancer")) 0.05f else 0f

        val adrenalineBonus = player.statusEffects.filter { it.type == StatusEffectType.ADRENALINE }.sumOf { it.magnitude }
        val weaponDmg = (((if (stats.totalWeaponDamage > 0) stats.totalWeaponDamage else (player.equippedWeapon?.damage ?: 10)) + gunsBonus * 2) * weaponMasteryMult).toInt()
        val chipDmg = stats.activeChip?.damage ?: 0
        val critBonus = (stats.activeChip?.criticalBonus ?: 0f) + perkCrit

        val equippedWeapon = stats.activeWeapon
        val weaponBroken = equippedWeapon?.isBroken == true
        val logs = _uiState.value.combatLogs.toMutableList()

        // Broken weapon has a chance to jam, wasting the attack entirely
        if (weaponBroken && Math.random() < 0.5f) {
            logs.add(CombatLogEntry("⚠️ WEAPON JAMMED! ${equippedWeapon?.name ?: "Weapon"} is broken and failed to fire.", isCritical = true))
            spawnFloatingText("JAMMED!", enemy.x, enemy.y, 0xFFFF4150)
            triggerScreenShake(6f)
            _uiState.update {
                it.copy(
                    combatLogs = logs,
                    turnQueueState = buildTurnCombatQueue(player, it.activeEnemies)
                )
            }
            advanceTurnQueue()
            return
        }

        val isCrit = Math.random() < (0.15 + critBonus)
        val isMiss = !weaponBroken && Math.random() < 0.10
        val enemyCorrosion = enemy.statusEffects.filter { it.type == StatusEffectType.CORROSION }.sumOf { it.magnitude }
        val effectiveEnemyArmor = (enemy.armor - enemyCorrosion).coerceAtLeast(0)

        val baseDmg = (player.attackPower + adrenalineBonus + (meleeBonus * 2 * bladeDancerMeleeMult).toInt() + weaponDmg + chipDmg - effectiveEnemyArmor).coerceAtLeast(3)
        // Broken weapons deal reduced damage (in addition to the jam chance above)
        val brokenMult = if (weaponBroken) 0.5f else 1f
        val totalDmg = if (isMiss) 0 else ((if (isCrit) (baseDmg * 1.5f) else baseDmg.toFloat()) * brokenMult).toInt()

        val newEnemyHp = (enemy.hp - totalDmg).coerceAtLeast(0)
        val hitMsg = when {
            isMiss -> "Attack against ${enemy.name} MISSED!"
            isCrit -> "CRITICAL STRIKE on ${enemy.name} for $totalDmg damage!"
            else -> "Attacked ${enemy.name} for $totalDmg damage!"
        }
        logs.add(CombatLogEntry(hitMsg, isCritical = isCrit, isMiss = isMiss))
        if (isMiss) {
            spawnFloatingText("MISS", enemy.x, enemy.y, 0xFF94A3B8)
        } else {
            spawnFloatingText(if (isCrit) "-$totalDmg CRIT!" else "-$totalDmg", enemy.x, enemy.y, 0xFFFF4150)
            triggerScreenShake(if (isCrit) 14f else 8f)
        }

        // Weapon durability degradation on a successful strike
        if (!isMiss) {
            viewModelScope.launch {
                inventoryRepository.degradeEquippedWeapon(1)
            }
        }

        // Status effect chance on strike (only on a successful hit)
        val enemyEffects = enemy.statusEffects.toMutableList()
        if (!isMiss) {
            if (isCrit && Math.random() < 0.6) {
                enemyEffects.add(StatusEffect(type = StatusEffectType.STUN, durationTurns = 1, magnitude = 1))
                logs.add(CombatLogEntry("⚡ Critical Shock stunned ${enemy.name}!", isCritical = true))
                spawnFloatingText("⚡ STUNNED", enemy.x, enemy.y, 0xFFF59E0B)
            } else if (Math.random() < 0.35) {
                val roll = Math.random()
                if (roll < 0.5) {
                    enemyEffects.add(StatusEffect(type = StatusEffectType.CORROSION, durationTurns = 3, magnitude = 5))
                    logs.add(CombatLogEntry("🧪 Acid Splash corroded ${enemy.name}'s armor (-5 DEF)!"))
                    spawnFloatingText("🧪 CORROSION", enemy.x, enemy.y, 0xFFF97316)
                } else {
                    enemyEffects.add(StatusEffect(type = StatusEffectType.POISON, durationTurns = 3, magnitude = 6))
                    logs.add(CombatLogEntry("☣ Bio-Dart poisoned ${enemy.name} (6 DMG/turn)!"))
                    spawnFloatingText("☣ POISON", enemy.x, enemy.y, 0xFF10B981)
                }
            }
        }

        if (newEnemyHp == 0) {
            val updatedEnemy = enemy.copy(
                hp = newEnemyHp,
                statusEffects = enemyEffects,
                isAlive = newEnemyHp > 0,
                state = enemy.state
            )
            val updatedEnemies = _uiState.value.activeEnemies.map { if (it.id == enemy.id) updatedEnemy else it }
            logs.add(CombatLogEntry("Defeated ${enemy.name}! +${enemy.expReward} EXP!"))
            bumpCompanionLoyalty(5)
            spawnFloatingText("+${enemy.expReward} EXP", enemy.x, enemy.y, 0xFF4FD1C5)

            var inv = _uiState.value.inventory.toMutableList()
            var lootObtained = false
            if (enemy.lootItemId != null) {
                val lootItem = parsedData?.items?.get(enemy.lootItemId)
                if (lootItem != null) {
                    inv.add(lootItem)
                    lootObtained = true
                    logs.add(CombatLogEntry("Looted item: ${lootItem.name}! (Saved to Room DB)", isHeal = true))
                    spawnFloatingText("LOOT: ${lootItem.name}", enemy.x, enemy.y, 0xFFFFD700)

                    viewModelScope.launch {
                        inventoryRepository.addItemFromDomain(
                            domainItem = lootItem,
                            rarity = ItemRarity.RARE,
                            weightKg = 1.5f
                        )
                    }
                }
            }

            val newKillCount = _uiState.value.killCount + 1
            val newItemsCollected = _uiState.value.itemsCollected + if (lootObtained) 1 else 0
            val levelUpMsg = grantExp(enemy.expReward)
            if (levelUpMsg.isNotBlank()) logs.add(CombatLogEntry(levelUpMsg, isHeal = true))
            val postPlayer = _uiState.value.player
            val creditsReward = if (hasPerk("scavenger")) 25 else 20
            val updatedPlayer = postPlayer.copy(credits = postPlayer.credits + creditsReward)
            val refreshedQuests = updateQuestsProgress(
                _uiState.value.copy(killCount = newKillCount, itemsCollected = newItemsCollected, player = updatedPlayer)
            )

            val refreshedQueue = buildTurnCombatQueue(updatedPlayer, updatedEnemies)
            _uiState.update {
                it.copy(
                    activeCombatEnemy = updatedEnemy,
                    activeModal = if (it.pendingPerkChoices.isNotEmpty()) ActiveModal.PERK_SELECT else ActiveModal.NONE,
                    inventory = inv,
                    combatLogs = logs,
                    activeEnemies = updatedEnemies,
                    turnQueueState = refreshedQueue,
                    killCount = newKillCount,
                    itemsCollected = newItemsCollected,
                    quests = refreshedQuests,
                    player = updatedPlayer
                )
            }
        } else {
            val hpRatio = newEnemyHp.toFloat() / enemy.maxHp.toFloat()
            val updatedEnemy = enemy.copy(
                hp = newEnemyHp,
                statusEffects = enemyEffects,
                isAlive = newEnemyHp > 0,
                state = if (hpRatio <= enemy.fleeThreshold) NpcState.FLEE else NpcState.AGGRESSIVE
            )

            if (hpRatio <= enemy.fleeThreshold) {
                logs.add(CombatLogEntry("⚠️ [MORALE BROKEN] ${enemy.name} panicked (HP: $newEnemyHp/${enemy.maxHp})! Fleeing!"))
                spawnFloatingText("💨 FLEEING!", enemy.x, enemy.y, 0xFFFFD700)
            } else {
                logs.add(CombatLogEntry("🚨 ${enemy.name} is enraged (AGGRESSIVE)!"))
            }

            val updatedEnemies = _uiState.value.activeEnemies.map { if (it.id == enemy.id) updatedEnemy else it }
            val refreshedQueue = buildTurnCombatQueue(player, updatedEnemies)
            _uiState.update { it.copy(activeCombatEnemy = updatedEnemy, activeEnemies = updatedEnemies,
                combatLogs = logs.takeLast(200), turnQueueState = refreshedQueue) }
        }
        // NPC damage is resolved only in the NPC phase, never as an extra immediate counterattack.
        if (refreshEncounter()) advanceTurnQueue()
    }

    fun useCombatChemEffect(type: StatusEffectType) {
        if (!canUseWorldAction()) return
        val enemy = focusedHostile()
        val targeted = type in listOf(StatusEffectType.STUN, StatusEffectType.CORROSION, StatusEffectType.POISON)
        if (targeted && (enemy == null || !MapCombatRules.canAttack(_uiState.value.player, enemy, _uiState.value.mapGrid))) {
            combatNotice("Select a hostile in range")
            return
        }
        when (type) {
            StatusEffectType.ADRENALINE -> applyStatusEffectToPlayer(StatusEffect(type = type, durationTurns = 3, magnitude = 8))
            StatusEffectType.REGENERATION -> applyStatusEffectToPlayer(StatusEffect(type = type, durationTurns = 4, magnitude = 7))
            StatusEffectType.STUN -> applyStatusEffectToEnemy(enemy!!.id, StatusEffect(type = type, durationTurns = 1, magnitude = 1))
            StatusEffectType.CORROSION -> applyStatusEffectToEnemy(enemy!!.id, StatusEffect(type = type, durationTurns = 3, magnitude = 6))
            StatusEffectType.POISON -> applyStatusEffectToEnemy(enemy!!.id, StatusEffect(type = type, durationTurns = 4, magnitude = 6))
            StatusEffectType.RADIATION -> cleansePlayerStatusEffects()
        }
        if (_uiState.value.turnQueueState.isCombatActive) advanceTurnQueue()
    }

    fun defendCombatTurn() {
        if (!canUseWorldAction() || !_uiState.value.turnQueueState.isCombatActive) return
        defending = true
        combatNotice("DEFENSE +50%")
        advanceTurnQueue()
    }

    fun useCombatStimpack() {
        if (!canUseWorldAction() || !_uiState.value.turnQueueState.isCombatActive) return
        val player = _uiState.value.player
        val medicineBonus = _uiState.value.skills[SkillType.MEDICINE] ?: 0
        val stimAmount = 35 + medicineBonus * 3 + if (hasPerk("field_medic")) 20 else 0
        val newHp = (player.hp + stimAmount).coerceAtMost(player.maxHp)
        val newTox = (player.toxicity - 15).coerceAtLeast(0)
        val logs = _uiState.value.combatLogs + CombatLogEntry("Quick Stimpack applied: +$stimAmount HP, -15% Toxicity purged.", isHeal = true)
        spawnFloatingText("+$stimAmount HP", player.x, player.y, 0xFF4FD1C5)
        spawnFloatingText("-15% TOX", player.x, player.y, 0xFF38BDF8)
        _uiState.update {
            it.copy(
                player = player.copy(hp = newHp, toxicity = newTox),
                combatLogs = logs
            )
        }
        advanceTurnQueue()
    }

    fun fleeCombat() {
        if (!canUseWorldAction() || !_uiState.value.turnQueueState.isCombatActive) return
        combatNotice("Move away from hostiles to disengage")
    }

    fun selectCombatTarget(enemyId: String) {
        if (!canUseWorldAction()) return
        val state = _uiState.value
        val enemy = state.activeEnemies.firstOrNull { it.id == enemyId && it.isAlive && !it.isAlly } ?: return
        if ((enemy.x.toInt() to enemy.y.toInt()) !in state.discoveredTiles) return
        if (!state.turnQueueState.isCombatActive) {
            if (MapCombatRules.canAttack(state.player, enemy, state.mapGrid)) engageHostiles(enemy)
            return
        }
        if (enemy.id !in state.turnQueueState.encounterIds) {
            if (!MapCombatRules.canAttack(state.player, enemy, state.mapGrid)) {
                combatNotice("Target outside the encounter")
                return
            }
            val ids = state.turnQueueState.encounterIds + enemy.id
            // Extend the encounter without resetting AP or the round.
            _uiState.update { it.copy(turnQueueState = it.turnQueueState.copy(encounterIds = ids)) }
            val q = buildTurnCombatQueue(state.player, state.activeEnemies)
            _uiState.update { it.copy(turnQueueState = q) }
        }
        _uiState.update { it.copy(activeCombatEnemy = enemy, selectedTile = enemy.x.toInt() to enemy.y.toInt()) }
    }

    /** Enter the on-map encounter once, without opening a modal or resetting an active round. */
    private fun engageHostiles(target: Enemy) {
        cancelAutoWalk()
        val state = _uiState.value
        if (!canUseWorldAction() || target.isAlly || !target.isAlive) return
        if (state.turnQueueState.isCombatActive) { selectCombatTarget(target.id); return }
        val player = state.player
        val participants = state.activeEnemies.filter {
            it.isAlive && (it.isAlly || it.id == target.id ||
                (MapCombatRules.distance(player, it) <= MapCombatRules.ATTACK_RANGE &&
                    MapCombatRules.lineOfSight(player.x.toInt(), player.y.toInt(), it.x.toInt(), it.y.toInt(), state.mapGrid)))
        }
        val ids = participants.map { it.id }.toSet()
        val queue = buildTurnCombatQueue(player, participants, round = 1, currentActiveId = "player",
            combatActive = true, encounterIds = ids)
        if (!queue.isCombatActive) return
        _uiState.update { it.copy(
            activeModal = ActiveModal.NONE,
            activeCombatEnemy = target,
            selectedTile = target.x.toInt() to target.y.toInt(),
            turnQueueState = queue,
            combatLogs = (it.combatLogs + CombatLogEntry("Combat initiated: ${target.name}. Your turn.")).takeLast(200)
        ) }
    }

    fun equipInventoryItem(itemId: String) {
        viewModelScope.launch {
            val item = _uiState.value.roomInventory.firstOrNull { it.itemId == itemId }
            val success = inventoryRepository.equipItem(itemId)
            if (success && item != null) {
                val logMsg = "Equipped ${item.name} into ${item.equipSlot} slot."
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(logMsg)) }
                spawnFloatingText("EQUIPPED: ${item.name}", _uiState.value.player.x, _uiState.value.player.y, 0xFF4FD1C5)
            }
        }
    }

    fun unequipInventoryItem(itemId: String) {
        viewModelScope.launch {
            val item = _uiState.value.roomInventory.firstOrNull { it.itemId == itemId }
            inventoryRepository.unequipItem(itemId)
            if (item != null) {
                val logMsg = "Unequipped ${item.name}."
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(logMsg)) }
                spawnFloatingText("UNEQUIPPED", _uiState.value.player.x, _uiState.value.player.y, 0xFF94A3B8)
            }
        }
    }

    fun useOrConsumeItem(itemId: String) {
        viewModelScope.launch {
            val item = inventoryRepository.consumeItem(itemId) ?: return@launch
            val player = _uiState.value.player
            val newHp = (player.hp + item.healHp).coerceAtMost(player.maxHp)
            val newTox = (player.toxicity - item.reduceToxicity).coerceAtLeast(0)

            val logMsg = "Administered ${item.name} (+${item.healHp} HP, -${item.reduceToxicity}% Toxicity)"
            _uiState.update {
                it.copy(
                    player = player.copy(hp = newHp, toxicity = newTox),
                    combatLogs = it.combatLogs + CombatLogEntry(logMsg)
                )
            }

            if (item.healHp > 0) spawnFloatingText("+${item.healHp} HP", player.x, player.y, 0xFF4FD1C5)
            if (item.reduceToxicity > 0) spawnFloatingText("-${item.reduceToxicity}% TOX", player.x, player.y, 0xFF22C55E)
        }
    }

    fun repairInventoryItem(itemId: String) {
        viewModelScope.launch {
            val result = inventoryRepository.repairItem(itemId)
            val item = _uiState.value.roomInventory.firstOrNull { it.itemId == itemId }
            if (result.first && item != null) {
                val logMsg = "Repaired ${item.name} to 100% durability (-${result.second} Credits)."
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(logMsg)) }
                spawnFloatingText("REPAIRED 100%", _uiState.value.player.x, _uiState.value.player.y, 0xFF22C55E)
            } else {
                val logMsg = "Cannot repair ${item?.name ?: "item"}: Insufficient credits (${result.second} CR needed)."
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(logMsg)) }
                spawnFloatingText("INSUFFICIENT CREDITS", _uiState.value.player.x, _uiState.value.player.y, 0xFFFF4150)
            }
        }
    }

    fun scrapInventoryItem(itemId: String) {
        viewModelScope.launch {
            val result = inventoryRepository.scrapItem(itemId)
            if (result.itemName.isNotEmpty()) {
                val scrapLog = buildString {
                    append("Scrapped ${result.itemName}: +${result.creditsGained} CR")
                    if (result.scrapMetalGained > 0) append(", +${result.scrapMetalGained} Scrap Metal")
                    if (result.chemReagentsGained > 0) append(", +${result.chemReagentsGained} Chem Reagents")
                }
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(scrapLog)) }
                spawnFloatingText("+${result.scrapMetalGained} SCRAP / +${result.creditsGained} CR", _uiState.value.player.x, _uiState.value.player.y, 0xFFFFD700)
            }
        }
    }

    fun craftWastelandRecipe(recipe: com.example.data.room.CraftingRecipe) {
        viewModelScope.launch {
            val result = inventoryRepository.craftRecipe(recipe)
            result.onSuccess { item ->
                val logMsg = "⚙️ FABRICATED: ${item.name} [${item.rarity}] via Scrap & Chemical synthesis!"
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(logMsg, isCritical = true)) }
                spawnFloatingText("CRAFTED: ${item.name}", _uiState.value.player.x, _uiState.value.player.y, 0xFF4FD1C5)
            }.onFailure { err ->
                val logMsg = "⚠️ CRAFT FAILED: ${err.message}"
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(logMsg)) }
                spawnFloatingText(err.message ?: "CRAFT FAILED", _uiState.value.player.x, _uiState.value.player.y, 0xFFFF4150)
            }
        }
    }

    fun upgradeInventoryItem(itemId: String) {
        viewModelScope.launch {
            val result = inventoryRepository.upgradeEquipment(itemId)
            result.onSuccess { upgraded ->
                val logMsg = "⚡ OVERCLOCKED & UPGRADED: ${upgraded.name} (Tech Lvl ${upgraded.techLevel})!"
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(logMsg, isCritical = true)) }
                spawnFloatingText("UPGRADED: ${upgraded.name}", _uiState.value.player.x, _uiState.value.player.y, 0xFFFFD700)
            }.onFailure { err ->
                val logMsg = "⚠️ UPGRADE FAILED: ${err.message}"
                _uiState.update { it.copy(combatLogs = it.combatLogs + CombatLogEntry(logMsg)) }
                spawnFloatingText(err.message ?: "UPGRADE FAILED", _uiState.value.player.x, _uiState.value.player.y, 0xFFFF4150)
            }
        }
    }

    fun craftOrAddCustomItem(name: String, type: String, damage: Int, defense: Int, healHp: Int, reduceTox: Int, rarity: ItemRarity = ItemRarity.RARE) {
        viewModelScope.launch {
            val cleanId = "crafted_${System.currentTimeMillis()}"
            val slot = when (type) {
                ItemType.WEAPON.name -> EquipSlot.WEAPON.name
                ItemType.ARMOR.name -> EquipSlot.ARMOR.name
                "NEURAL_CHIP" -> EquipSlot.NEURAL_CHIP.name
                else -> EquipSlot.NONE.name
            }
            val entity = InventoryItemEntity(
                itemId = cleanId,
                name = name,
                type = type,
                rarity = rarity.name,
                category = when (type) {
                    ItemType.WEAPON.name -> "Custom Plasma Weapon"
                    ItemType.ARMOR.name -> "Reinforced Hazmat Gear"
                    "NEURAL_CHIP" -> "Neural Cyber-Mod"
                    else -> "Synthesized Chem"
                },
                damage = damage,
                defense = defense,
                healHp = healHp,
                reduceToxicity = reduceTox,
                durability = 100,
                maxDurability = 100,
                weightKg = if (type == ItemType.WEAPON.name) 2.0f else 1.0f,
                creditValue = 40,
                isEquipped = false,
                equipSlot = slot,
                description = "Wasteland field-crafted $name with Room persistence."
            )
            inventoryRepository.insertOrUpdateItem(entity)
            _uiState.update {
                it.copy(combatLogs = it.combatLogs + CombatLogEntry("Crafted new item: $name!"))
            }
            spawnFloatingText("CRAFTED: $name", _uiState.value.player.x, _uiState.value.player.y, 0xFF4FD1C5)
        }
    }

    fun useItem(item: Item) {
        val inv = _uiState.value.inventory.toMutableList()
        val player = _uiState.value.player
        val logs = _uiState.value.combatLogs.toMutableList()

        if (item.type == ItemType.CONSUMABLE) {
            useOrConsumeItem(item.id)
        } else if (item.type == ItemType.WEAPON || item.type == ItemType.ARMOR) {
            equipInventoryItem(item.id)
        }
    }

    fun loadStoryScript(assetFileName: String) {
        viewModelScope.launch {
            val doc = MarkdownNarrativeParser.loadFromAssets(
                context = getApplication(),
                fileName = assetFileName,
                variableResolver = { varName ->
                    val p = _uiState.value.player
                    when (varName.uppercase()) {
                        "PLAYER_NAME" -> p.name
                        "HP" -> p.hp.toString()
                        "MAX_HP" -> p.maxHp.toString()
                        "TOXICITY" -> p.toxicity.toString()
                        "CREDITS" -> p.credits.toString()
                        else -> varName
                    }
                }
            )

            // Persist script into Room database
            storyNarrativeRepository.importMarkdownScript(
                markdownText = doc.rawText,
                scriptId = assetFileName,
                fallbackTitle = doc.title,
                category = "CAMPAIGN"
            )

            val firstNode = doc.storyNodes.values.firstOrNull()
            if (firstNode != null) {
                storyNarrativeRepository.setCurrentStoryNode(assetFileName, firstNode.id)
            }

            _uiState.update {
                it.copy(
                    currentStoryDocument = doc,
                    currentStoryAssetFileName = assetFileName,
                    currentStoryNode = firstNode,
                    rawMarkdownContent = doc.rawText,
                    combatLogs = it.combatLogs + CombatLogEntry("Loaded Narrative Script from Room: ${doc.title} ($assetFileName)")
                )
            }
        }
    }

    fun selectStoryNode(nodeId: String) {
        viewModelScope.launch {
            val scriptId = _uiState.value.currentStoryAssetFileName
            storyNarrativeRepository.setCurrentStoryNode(scriptId, nodeId)

            val currentDoc = _uiState.value.currentStoryDocument
            val targetNode = currentDoc?.storyNodes?.get(nodeId)
                ?: parsedData?.storyNodes?.get(nodeId)
                ?: storyNarrativeRepository.getNodeDirect(scriptId, nodeId)?.toDomainStoryNode()

            if (targetNode != null) {
                _uiState.update {
                    it.copy(
                        currentStoryNode = targetNode,
                        currentViewMode = ViewMode.STORY_DIALOGUE
                    )
                }
            }
        }
    }

    fun selectStoryChoice(choiceTarget: String) {
        if (choiceTarget == "action_gameview") {
            _uiState.update { it.copy(currentViewMode = ViewMode.ISOMETRIC_WORLD) }
            return
        }

        viewModelScope.launch {
            val currentNode = _uiState.value.currentStoryNode
            val matchedChoice = currentNode?.choices?.firstOrNull { it.targetNodeId == choiceTarget }
            val scriptId = _uiState.value.currentStoryAssetFileName

            if (matchedChoice != null) {
                val choiceEntity = BranchingChoiceEntity.fromDomainChoice(
                    scriptId = scriptId,
                    nodeId = currentNode.id,
                    choiceIndex = 0,
                    choice = matchedChoice
                )

                val result = storyNarrativeRepository.executeChoice(
                    choice = choiceEntity,
                    player = _uiState.value.player
                )

                var p = _uiState.value.player
                val logs = _uiState.value.combatLogs.toMutableList()

                // Apply HP delta
                if (result.hpDelta != 0) {
                    val newHp = (p.hp + result.hpDelta).coerceIn(0, p.maxHp)
                    p = p.copy(hp = newHp)
                    val text = if (result.hpDelta > 0) "+${result.hpDelta} HP" else "${result.hpDelta} HP"
                    spawnFloatingText(text, p.x, p.y, if (result.hpDelta > 0) 0xFF4FD1C5 else 0xFFFF4150)
                }

                // Apply Toxicity delta
                if (result.toxicityDelta != 0) {
                    val newTox = (p.toxicity + result.toxicityDelta).coerceIn(0, 100)
                    p = p.copy(toxicity = newTox)
                    val text = if (result.toxicityDelta > 0) "+${result.toxicityDelta}% TOX" else "${result.toxicityDelta}% TOX"
                    spawnFloatingText(text, p.x, p.y, if (result.toxicityDelta < 0) 0xFF22C55E else 0xFFFF4150)
                }

                // Apply Credits delta
                if (result.creditsDelta != 0) {
                    val newCredits = (p.credits + result.creditsDelta).coerceAtLeast(0)
                    p = p.copy(credits = newCredits)
                    spawnFloatingText("+${result.creditsDelta} CR", p.x, p.y, 0xFFFFB020)
                }

                logs.add(CombatLogEntry(result.message))

                // Handle action triggers
                when (result.actionTrigger ?: matchedChoice.actionTrigger ?: choiceTarget) {
                    "action_purge", "PURGE_VALVES" -> {
                        val newTox = (p.toxicity - 15).coerceAtLeast(0)
                        p = p.copy(toxicity = newTox)
                        logs.add(CombatLogEntry("Executed emergency purge protocol (-15% Toxicity)."))
                        spawnFloatingText("-15% TOXICITY", p.x, p.y, 0xFF22C55E)
                    }
                    "action_heal", "HEAL_FIELD" -> {
                        val newHp = (p.hp + 25).coerceAtMost(p.maxHp)
                        p = p.copy(hp = newHp)
                        logs.add(CombatLogEntry("Administered field medical stimulus (+25 HP)."))
                        spawnFloatingText("+25 HP", p.x, p.y, 0xFF4FD1C5)
                    }
                }

                val currentDoc = _uiState.value.currentStoryDocument
                val nextNode = currentDoc?.storyNodes?.get(result.targetNodeId)
                    ?: parsedData?.storyNodes?.get(result.targetNodeId)
                    ?: storyNarrativeRepository.getNodeDirect(scriptId, result.targetNodeId)?.toDomainStoryNode()

                _uiState.update { state ->
                    state.copy(
                        player = p,
                        combatLogs = logs,
                        currentStoryNode = nextNode ?: state.currentStoryNode,
                        currentViewMode = if (nextNode != null) ViewMode.STORY_DIALOGUE else ViewMode.ISOMETRIC_WORLD
                    )
                }
            } else {
                // Fallback standard choice transition
                val currentDoc = _uiState.value.currentStoryDocument
                val node = currentDoc?.storyNodes?.get(choiceTarget)
                    ?: parsedData?.storyNodes?.get(choiceTarget)
                    ?: storyNarrativeRepository.getNodeDirect(scriptId, choiceTarget)?.toDomainStoryNode()

                if (node != null) {
                    storyNarrativeRepository.setCurrentStoryNode(scriptId, choiceTarget)
                    _uiState.update {
                        it.copy(
                            currentStoryNode = node,
                            currentViewMode = ViewMode.STORY_DIALOGUE
                        )
                    }
                } else {
                    _uiState.update { it.copy(currentViewMode = ViewMode.ISOMETRIC_WORLD) }
                }
            }
        }
    }

    fun reloadFromMarkdownString(newMarkdown: String) {
        viewModelScope.launch {
            val fileName = _uiState.value.currentStoryAssetFileName
            val parsedWorld = MarkdownParser.parseString(newMarkdown, assetFileName = fileName)
            parsedData = parsedWorld

            // Ingest updated markdown into Room database
            storyNarrativeRepository.importMarkdownScript(
                markdownText = newMarkdown,
                scriptId = fileName,
                fallbackTitle = parsedWorld.document?.title ?: "Custom Script",
                category = "CAMPAIGN",
                isCustom = true
            )

            val firstNode = parsedWorld.storyNodes.values.firstOrNull()

            _uiState.update {
                it.copy(
                    currentStoryDocument = parsedWorld.document,
                    currentStoryNode = firstNode ?: it.currentStoryNode,
                    rawMarkdownContent = newMarkdown,
                    mapGrid = if (parsedWorld.mapGrid.isNotEmpty()) parsedWorld.mapGrid else it.mapGrid,
                    combatLogs = it.combatLogs + CombatLogEntry("Saved & parsed Markdown script into Room (${parsedWorld.storyNodes.size} story nodes).")
                )
            }
            spawnFloatingText("SCRIPT PERSISTED TO ROOM", _uiState.value.player.x, _uiState.value.player.y, 0xFF4FD1C5)
        }
    }

    fun deployEmergencyFlare() {
        cancelAutoWalk()
        if (!canUseWorldAction()) return
        val p = _uiState.value.player
        val flareId = "flare_${System.currentTimeMillis()}"
        val flareLight = LightSource(
            id = flareId,
            gridX = p.x,
            gridY = p.y,
            colorR = 255,
            colorG = 50,
            colorB = 80,
            intensity = 1.6f,
            radius = 6.0f,
            type = LightType.FLARE_EMERGENCY,
            flickerFrequency = 9.0f,
            flickerIntensity = 0.25f,
            pulseSpeed = 6.0f
        )
        // Reveal area around flare
        val revealed = computeFov(p.x.toInt(), p.y.toInt(), radius = 5)

        _uiState.update {
            it.copy(
                lightSources = it.lightSources + flareLight,
                discoveredTiles = it.discoveredTiles + revealed,
                combatLogs = it.combatLogs + CombatLogEntry("Deployed chemical emergency flare at [X:${p.x.toInt()}, Y:${p.y.toInt()}]!")
            )
        }
        spawnFloatingText("FLARE DEPLOYED", p.x, p.y, 0xFFFF3B5C)
        if (_uiState.value.turnQueueState.isCombatActive) advanceTurnQueue()
    }

    fun placeWallTorch(gridX: Int, gridY: Int) {
        val torchId = "torch_${gridX}_${gridY}_${System.currentTimeMillis()}"
        val torchLight = LightSource(
            id = torchId,
            gridX = gridX + 0.5f,
            gridY = gridY + 0.5f,
            colorR = 255,
            colorG = 175,
            colorB = 40,
            intensity = 1.3f,
            radius = 4.5f,
            type = LightType.POINT_TORCH,
            flickerFrequency = 6.0f,
            flickerIntensity = 0.18f
        )
        val revealed = computeFov(gridX, gridY, radius = 4)

        _uiState.update {
            it.copy(
                lightSources = it.lightSources + torchLight,
                discoveredTiles = it.discoveredTiles + revealed,
                combatLogs = it.combatLogs + CombatLogEntry("Mounted phosphor torch at [X:$gridX, Y:$gridY]!")
            )
        }
        spawnFloatingText("TORCH MOUNTED", gridX + 0.5f, gridY + 0.5f, 0xFFFFB020)
    }

    fun clearSelectedTile() {
        cancelAutoWalk()
        if (_uiState.value.turnQueueState.isCombatActive) return
        _uiState.update { it.copy(selectedTile = null) }
    }

    fun togglePalette() {
        val nextIdx = (_uiState.value.colorPaletteIndex + 1) % 7
        val modeName = when (nextIdx) {
            1 -> "ANSI-256 Colorizer (8-bit Indexed)"
            2 -> "ANSI-16 Colorizer (4-bit CGA/EGA)"
            3 -> "P1 Phosphor Green (CRT Gamma)"
            4 -> "P20 Amber Industrial Terminal"
            5 -> "Synthwave Neon Cyan (16-bit)"
            6 -> "Matrix Digital Rain (High-Contrast)"
            else -> "TrueColor HDR (24-bit RGB Filmic)"
        }
        _uiState.update {
            it.copy(
                colorPaletteIndex = nextIdx,
                combatLogs = it.combatLogs + CombatLogEntry("Switched Colorizer: $modeName")
            )
        }
        spawnFloatingText(modeName, _uiState.value.player.x, _uiState.value.player.y, 0xFF4FD1C5)
    }

    fun setViewMode(mode: ViewMode) {
        cancelAutoWalk()
        if (_uiState.value.turnQueueState.isCombatActive && mode != ViewMode.ISOMETRIC_WORLD) return
        _uiState.update { it.copy(currentViewMode = mode) }
    }

    fun openModal(modal: ActiveModal) {
        cancelAutoWalk()
        if (modal == ActiveModal.COMBAT) return
        if (_uiState.value.turnQueueState.isCombatActive && modal != ActiveModal.PERK_SELECT) {
            if (MapCombatRules.playerCanAct(_uiState.value.turnQueueState)) combatNotice("Available after combat")
            return
        }
        _uiState.update { it.copy(activeModal = modal) }
    }

    fun closeModal() {
        _uiState.update { it.copy(activeModal = ActiveModal.NONE) }
    }

    fun restartGame() {
        if (_uiState.value.isLoadingWorld) return
        cancelAutoWalk()
        _uiState.update { it.copy(isGameOver = false, isVictory = false, activeModal = ActiveModal.NONE,
            clearedZoneIds = emptySet(), killCount = 0, itemsCollected = 0, companions = emptyList(),
            selectedTile = null, floatingTexts = emptyList()) }
        loadWorldFromMarkdown()
    }

    override fun onCleared() {
        cancelAutoWalk()
        combatTurnJob?.cancel()
        super.onCleared()
        proceduralAudioManager.release()
    }
}
