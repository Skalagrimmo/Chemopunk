package com.example

import com.example.data.GameEvent
import com.example.data.MapConnectivity
import com.example.data.MarkdownParser
import com.example.data.TileType
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class CampaignMapTest {
    @Test
    fun shippedCampaignHasReachableRoomsAndCorrectEnemyMarkers() {
        val asset = listOf(File("src/main/assets/chemopank_world.md"),
            File("app/src/main/assets/chemopank_world.md")).first { it.exists() }
        val world = MarkdownParser.parseString(asset.readText())
        val start = world.playerStart.first.toInt() to world.playerStart.second.toInt()
        val reachable = MapConnectivity.reachable(world.mapGrid, start)
        assertEquals(1 to 1, start)
        assertEquals(MapConnectivity.safeCells(world.mapGrid), reachable)
        assertEquals(103, reachable.size)
        assertEquals(7, world.mapGrid.sumOf { row -> row.count { it == TileType.DOOR } })
        assertTrue((18 to 7) in reachable)
        assertEquals(TileType.EXTRACTION_LIFT, world.mapGrid[7][18])
        assertEquals(4, world.enemies.size)
        assertEquals(4, world.enemies.map { it.id }.toSet().size)
        assertEquals(2, world.enemies.count { it.asciiGlyph == 'S' })
        assertEquals(10 to 6, world.enemies.single { it.asciiGlyph == 'M' }.let { it.x.toInt() to it.y.toInt() })
        assertFalse(world.events.filterIsInstance<GameEvent.ScriptLog>().any { it.isCritical })
    }

    @Test
    fun disconnectedCustomLayoutIsReported() {
        val script = "# Test\n## MAP_LAYOUT: Floor 1\n" + "```\n#####\n#P#E#\n#####\n```"
        val world = MarkdownParser.parseString(script)
        assertTrue(world.events.filterIsInstance<GameEvent.ScriptLog>().any { it.isCritical })
    }
}
