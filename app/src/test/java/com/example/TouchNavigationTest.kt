package com.example

import com.example.data.MapConnectivity
import com.example.data.TileType
import org.junit.Assert.*
import org.junit.Test

class TouchNavigationTest {
    private val grid = listOf(
        listOf(TileType.WALL, TileType.WALL, TileType.WALL, TileType.WALL, TileType.WALL),
        listOf(TileType.WALL, TileType.FLOOR, TileType.DOOR, TileType.FLOOR, TileType.WALL),
        listOf(TileType.WALL, TileType.FLOOR, TileType.TOXIC_POOL, TileType.FLOOR, TileType.WALL),
        listOf(TileType.WALL, TileType.WALL, TileType.WALL, TileType.WALL, TileType.WALL)
    )
    private val discovered = (1..3).flatMap { x -> (1..2).map { y -> x to y } }.toSet()

    @Test fun routeUsesDoorInsteadOfToxicPool() {
        assertEquals(listOf(1 to 1, 2 to 1, 3 to 1, 3 to 2),
            MapConnectivity.shortestPath(grid, 1 to 2, setOf(3 to 2), discovered))
    }

    @Test fun routeDoesNotCrossUnknownOrBlockedCells() {
        assertTrue(MapConnectivity.shortestPath(grid, 1 to 2, setOf(3 to 2),
            discovered - (2 to 1)).isEmpty())
        assertTrue(MapConnectivity.shortestPath(grid, 1 to 2, setOf(3 to 2),
            discovered, setOf(2 to 1)).isEmpty())
    }

    @Test fun screenArrowMappingMatchesIsometricProjection() {
        assertEquals(-1 to -1, MapConnectivity.screenDirection(0, -1))
        assertEquals(1 to -1, MapConnectivity.screenDirection(1, 0))
        assertEquals(-1 to 0, MapConnectivity.screenDirection(-1, -1))
        assertEquals(1 to 0, MapConnectivity.screenDirection(1, 1))
        assertEquals(0 to 1, MapConnectivity.screenDirection(-1, 1))
    }
}
