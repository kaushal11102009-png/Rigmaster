package com.rigmaster.app.core.rigging

/**
 * Fingers are the parts of the hand that stick out: walking from the tips back towards the
 * wrist, each tip grows its own patch until two patches meet between the fingers.
 */
object Fingers {
    data class Finger(
        val points: IntArray, val saddle: Float, val tipDistance: Float,
        val base: FloatArray, val lower: FloatArray, val upper: FloatArray, val tip: FloatArray
    )

    /** Local maxima of a distance field that stick out by at least the given length. */
    fun peaks(surface: Nodes, d: FloatArray, minLength: Float): List<Int> {
        val order = (0 until surface.count).filter { d[it] < Float.MAX_VALUE }.sortedByDescending { d[it] }
        val parent = IntArray(surface.count) { -1 }
        fun root(i: Int): Int {
            var r = i
            while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }
            return r
        }
        val out = ArrayList<Int>()
        for (i in order) {
            parent[i] = i
            var top = i // the root of a branch is its highest point
            surface.forNeighbours(i) { n ->
                if (parent[n] < 0) return@forNeighbours
                var other = root(n)
                top = root(top)
                if (other == top) return@forNeighbours
                if (d[other] > d[top]) { val t = other; other = top; top = t }
                if (d[other] - d[i] > minLength) out.add(other)
                parent[other] = top
            }
        }
        if (order.isNotEmpty()) out.add(order[0])
        return out
    }

    fun find(surface: Nodes, wrist: List<Int>, region: FloatArray, height: Float): List<Finger> {
        val d = surface.distances(wrist) { region[it] < Float.MAX_VALUE }
        val order = (0 until surface.count).filter { region[it] < Float.MAX_VALUE && d[it] < Float.MAX_VALUE }
            .sortedByDescending { d[it] }
        if (order.isEmpty()) return emptyList()
        val longest = d[order[0]]
        val minLength = longest * 0.06f

        val parent = IntArray(surface.count) { -1 }
        fun find(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            var c = i
            while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }
            return r
        }
        val members = HashMap<Int, ArrayList<Int>>()
        val peak = HashMap<Int, Float>()
        val frozen = HashSet<Int>()
        val found = ArrayList<Pair<List<Int>, Float>>()

        for (i in order) {
            parent[i] = i
            members[i] = arrayListOf(i)
            peak[i] = d[i]
            var root = i
            surface.forNeighbours(i) { n ->
                if (parent[n] < 0) return@forNeighbours
                var other = find(n)
                root = find(root)
                if (other == root) return@forNeighbours
                if (peak[other]!! > peak[root]!!) { val t = other; other = root; root = t }
                // "other" is the shorter branch and ends here.
                val lengthOther = peak[other]!! - d[i]
                if (lengthOther > minLength && other !in frozen) {
                    found.add(members[other]!!.toList() to d[i])
                    if (root !in frozen && peak[root]!! - d[i] > minLength) {
                        found.add(members[root]!!.toList() to d[i])
                        frozen.add(root)
                    }
                }
                if (other in frozen) frozen.add(root)
                parent[other] = root
                members[root]!!.addAll(members[other]!!)
                members.remove(other)
            }
        }

        return found.map { (points, saddle) ->
            val tipD = points.maxOf { d[it] }
            fun ring(from: Float, to: Float): FloatArray {
                val sum = FloatArray(3)
                var n = 0
                for (i in points) {
                    val f = (d[i] - saddle) / (tipD - saddle)
                    if (f < from || f > to) continue
                    sum[0] += surface.x(i); sum[1] += surface.y(i); sum[2] += surface.z(i); n++
                }
                return FloatArray(3) { sum[it] / maxOf(n, 1) }
            }
            val base = ring(0f, 0.12f)
            Finger(
                points.toIntArray(), saddle, tipD,
                base, ring(0.34f, 0.46f), ring(0.62f, 0.74f), ring(0.9f, 1f)
            )
        }.sortedByDescending { it.tipDistance - it.saddle }.take(5)
    }
}
