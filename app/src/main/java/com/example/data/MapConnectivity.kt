package com.example.data

/** Cardinal movement is sufficient to traverse every valid level. */
object MapConnectivity {
    val directions = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

    fun safeCells(grid: List<List<TileType>>): Set<Pair<Int, Int>> = buildSet {
        for (y in grid.indices) for (x in grid[y].indices) {
            if (grid[y][x] != TileType.WALL && grid[y][x] != TileType.TOXIC_POOL) add(x to y)
        }
    }

    fun reachable(
        grid: List<List<TileType>>,
        start: Pair<Int, Int>,
        blocked: Set<Pair<Int, Int>> = emptySet()
    ): Set<Pair<Int, Int>> {
        val allowed = safeCells(grid) - blocked
        if (start !in allowed) return emptySet()
        val seen = mutableSetOf(start)
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.addLast(start)
        while (queue.isNotEmpty()) {
            val (x, y) = queue.removeFirst()
            for ((dx, dy) in directions) {
                val next = (x + dx) to (y + dy)
                if (next in allowed && seen.add(next)) queue.addLast(next)
            }
        }
        return seen
    }

    fun resolveStart(grid: List<List<TileType>>, preferred: Pair<Float, Float>?): Pair<Float, Float> {
        val safe = safeCells(grid)
        val requested = preferred?.let { it.first.toInt() to it.second.toInt() } ?: (1 to 1)
        val (x, y) = if (requested in safe) requested else safe.firstOrNull() ?: requested
        return (x + 0.5f) to (y + 0.5f)
    }

    /** Keep tap-interactive props out of doorways and avoid severing paths even in combination. */
    fun propCandidates(
        grid: List<List<TileType>>,
        reserved: Set<Pair<Int, Int>>
    ): List<Pair<Int, Int>> {
        val safe = safeCells(grid)
        return safe.filter { (x, y) ->
            grid[y][x] == TileType.FLOOR && (x to y) !in reserved &&
                directions.count { (dx, dy) -> (x + dx to y + dy) in safe } >= 3
        }
    }

    /** Shortest safe cardinal route through known cells, excluding touch-blocking props and hostiles. */
    fun shortestPath(
        grid: List<List<TileType>>,
        start: Pair<Int, Int>,
        goals: Set<Pair<Int, Int>>,
        discovered: Set<Pair<Int, Int>>,
        blocked: Set<Pair<Int, Int>> = emptySet()
    ): List<Pair<Int, Int>> {
        val allowed = ((safeCells(grid) intersect discovered) - blocked) + start
        val previous = mutableMapOf<Pair<Int, Int>, Pair<Int, Int>?>()
        previous[start] = null
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.add(start)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current in goals) {
                val path = mutableListOf<Pair<Int, Int>>()
                var step: Pair<Int, Int>? = current
                while (step != null && step != start) {
                    path.add(step)
                    step = previous[step]
                }
                return path.asReversed()
            }
            for ((dx, dy) in directions) {
                val next = (current.first + dx) to (current.second + dy)
                if (next in allowed && next !in previous) {
                    previous[next] = current
                    queue.addLast(next)
                }
            }
        }
        return emptyList()
    }

    /** Screen arrows mapped onto the two projected isometric grid axes. */
    fun screenDirection(dx: Int, dy: Int): Pair<Int, Int> =
        (dx + dy).coerceIn(-1, 1) to (dy - dx).coerceIn(-1, 1)
}
