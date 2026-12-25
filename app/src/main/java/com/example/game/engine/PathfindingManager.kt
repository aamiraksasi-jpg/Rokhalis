package com.example.game.engine

import com.example.game.model.Vec2
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.hypot

class PathfindingManager {

    private data class Node(
        val x: Int,
        val y: Int,
        val g: Float,
        val f: Float
    ) : Comparable<Node> {
        override fun compareTo(other: Node): Int = f.compareTo(other.f)
    }

    private val dirs = arrayOf(
        1 to 0, -1 to 0, 0 to 1, 0 to -1,
        1 to 1, 1 to -1, -1 to 1, -1 to -1
    )

    fun findPath(
        chunks: ChunkManager,
        startX: Float,
        startY: Float,
        goalX: Float,
        goalY: Float,
        maxNodes: Int = 260
    ): List<Vec2> {
        val sx = startX.toInt().coerceIn(0, chunks.worldWidth - 1)
        val sy = startY.toInt().coerceIn(0, chunks.worldHeight - 1)
        var gx = goalX.toInt().coerceIn(0, chunks.worldWidth - 1)
        var gy = goalY.toInt().coerceIn(0, chunks.worldHeight - 1)

        if (sx == gx && sy == gy) return listOf(Vec2(goalX, goalY))

        // If goal tile is impassable, snap to nearest walkable tile
        if (!chunks.getTerrain(gx, gy).walkable) {
            findNearestWalkable(chunks, gx, gy)?.let { (wx, wy) ->
                gx = wx
                gy = wy
            } ?: return listOf(Vec2(goalX, goalY))
        }

        // Short direct line optimization when unobstructed
        if (hypot(goalX - startX, goalY - startY) < 6f && isLineWalkable(chunks, startX, startY, gx + 0.5f, gy + 0.5f)) {
            return listOf(Vec2(gx + 0.5f, gy + 0.5f))
        }

        val open = PriorityQueue<Node>()
        val cameFrom = HashMap<Int, Int>()
        val gScore = HashMap<Int, Float>()
        val w = chunks.worldWidth

        fun key(x: Int, y: Int) = y * w + x
        val startKey = key(sx, sy)
        val goalKey = key(gx, gy)
        gScore[startKey] = 0f
        open.add(Node(sx, sy, 0f, heuristic(sx, sy, gx, gy)))

        var bestKey = startKey
        var bestH = heuristic(sx, sy, gx, gy)
        var visited = 0

        while (open.isNotEmpty() && visited < maxNodes) {
            val cur = open.poll() ?: break
            val ck = key(cur.x, cur.y)
            if (ck == goalKey) {
                bestKey = ck
                break
            }
            visited++

            val ch = heuristic(cur.x, cur.y, gx, gy)
            if (ch < bestH) {
                bestH = ch
                bestKey = ck
            }

            for ((dx, dy) in dirs) {
                val nx = cur.x + dx
                val ny = cur.y + dy
                if (nx < 0 || ny < 0 || nx >= chunks.worldWidth || ny >= chunks.worldHeight) continue
                if (!chunks.getTerrain(nx, ny).walkable) continue

                val stepCost = if (dx != 0 && dy != 0) 1.414f else 1f
                val tentativeG = cur.g + stepCost
                val nk = key(nx, ny)
                if (tentativeG < (gScore[nk] ?: Float.POSITIVE_INFINITY)) {
                    cameFrom[nk] = ck
                    gScore[nk] = tentativeG
                    val f = tentativeG + heuristic(nx, ny, gx, gy)
                    open.add(Node(nx, ny, tentativeG, f))
                }
            }
        }

        val path = mutableListOf<Vec2>()
        var curr: Int? = bestKey
        while (curr != null && curr != startKey) {
            val px = curr % w
            val py = curr / w
            path.add(Vec2(px + 0.5f, py + 0.5f))
            curr = cameFrom[curr]
        }
        path.reverse()
        return if (path.isEmpty()) listOf(Vec2(gx + 0.5f, gy + 0.5f)) else path
    }

    private fun heuristic(ax: Int, ay: Int, bx: Int, by: Int): Float =
        abs(ax - bx).toFloat() + abs(ay - by).toFloat()

    private fun isLineWalkable(chunks: ChunkManager, x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
        val dist = hypot(x1 - x0, y1 - y0)
        val steps = (dist * 2f).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val tx = (x0 + (x1 - x0) * t).toInt()
            val ty = (y0 + (y1 - y0) * t).toInt()
            if (!chunks.getTerrain(tx, ty).walkable) return false
        }
        return true
    }

    private fun findNearestWalkable(chunks: ChunkManager, gx: Int, gy: Int): Pair<Int, Int>? {
        for (r in 1..5) {
            for (dy in -r..r) {
                for (dx in -r..r) {
                    val nx = gx + dx
                    val ny = gy + dy
                    if (nx in 0 until chunks.worldWidth && ny in 0 until chunks.worldHeight) {
                        if (chunks.getTerrain(nx, ny).walkable) return nx to ny
                    }
                }
            }
        }
        return null
    }
}
