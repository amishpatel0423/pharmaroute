package com.pharmaroute.route

/**
 * Straight-line heuristic used with no API key, no network, or an API error:
 * nearest-neighbour construction followed by 2-opt improvement.
 *
 * It also runs 2-opt from the input order and keeps the shorter result, so it is never worse
 * than the order it was given.
 */
class OfflineSolver(private val maxPasses: Int = 50) : SegmentSolver {

    override suspend fun solve(origin: LatLng, stops: List<RouteStop>, fixedEnd: LatLng?): SegmentResult =
        solveNow(origin, stops, fixedEnd)

    fun solveNow(origin: LatLng, stops: List<RouteStop>, fixedEnd: LatLng?): SegmentResult {
        if (stops.isEmpty()) {
            return SegmentResult(emptyList(), emptyList(), fixedEnd?.let { Geo.estimateLeg(origin, it) })
        }
        val points = stops.map { requireNotNull(it.location) { "stop ${it.id} has no location" } }
        val n = points.size
        // Node 0 = origin, 1..n = stops, n+1 = fixed end (if any).
        val nodes = buildList { add(origin); addAll(points); fixedEnd?.let { add(it) } }
        val dist = Array(nodes.size) { i -> DoubleArray(nodes.size) { j -> Geo.haversineMeters(nodes[i], nodes[j]) } }

        val fromNearest = twoOpt(nearestNeighbour(n, dist), dist, fixedEnd != null)
        val fromInput = twoOpt((1..n).toList(), dist, fixedEnd != null)
        val best = if (pathLength(fromInput, dist, fixedEnd != null) < pathLength(fromNearest, dist, fixedEnd != null)) {
            fromInput
        } else {
            fromNearest
        }

        val order = best.map { stops[it - 1] }
        val legs = mutableListOf<Leg>()
        var prev = origin
        for (s in order) {
            legs += Geo.estimateLeg(prev, s.location!!)
            prev = s.location
        }
        return SegmentResult(order, legs, fixedEnd?.let { Geo.estimateLeg(prev, it) })
    }

    private fun nearestNeighbour(n: Int, dist: Array<DoubleArray>): List<Int> {
        val visited = BooleanArray(n + 1)
        val path = ArrayList<Int>(n)
        var cur = 0
        repeat(n) {
            var best = -1
            for (j in 1..n) if (!visited[j] && (best == -1 || dist[cur][j] < dist[cur][best])) best = j
            visited[best] = true
            path += best
            cur = best
        }
        return path
    }

    /** Length of origin -> path -> (fixed end). Node n+1 is the fixed end when [hasEnd]. */
    internal fun pathLength(path: List<Int>, dist: Array<DoubleArray>, hasEnd: Boolean): Double {
        var total = 0.0
        var prev = 0
        for (p in path) {
            total += dist[prev][p]
            prev = p
        }
        if (hasEnd) total += dist[prev][dist.size - 1]
        return total
    }

    private fun twoOpt(start: List<Int>, dist: Array<DoubleArray>, hasEnd: Boolean): List<Int> {
        // Work on the full sequence: [0, stops..., end?]. Only the stop positions may move.
        val endNode = if (hasEnd) dist.size - 1 else -1
        val seq = IntArray(start.size + 1 + if (hasEnd) 1 else 0)
        seq[0] = 0
        start.forEachIndexed { i, v -> seq[i + 1] = v }
        if (hasEnd) seq[seq.size - 1] = endNode
        val lastMovable = start.size // index of the last stop in seq
        val eps = 1e-9

        var improved = true
        var passes = 0
        while (improved && passes < maxPasses) {
            improved = false
            passes++
            for (i in 1 until lastMovable) {
                for (j in i + 1..lastMovable) {
                    val a = seq[i - 1]
                    val b = seq[i]
                    val c = seq[j]
                    val hasNext = j + 1 < seq.size
                    val before = dist[a][b] + if (hasNext) dist[c][seq[j + 1]] else 0.0
                    val after = dist[a][c] + if (hasNext) dist[b][seq[j + 1]] else 0.0
                    if (after + eps < before) {
                        seq.reverse(i, j + 1)
                        improved = true
                    }
                }
            }
        }
        return (1..lastMovable).map { seq[it] }
    }
}
