package com.rigmaster.app.core.rigging

import kotlin.math.sqrt

/** Points with neighbours: the mesh surface, or the cubes inside the hand. */
abstract class Nodes {
    abstract val count: Int
    abstract fun x(i: Int): Float
    abstract fun y(i: Int): Float
    abstract fun z(i: Int): Float
    abstract fun first(i: Int): Int
    abstract fun neighbour(e: Int): Int

    inline fun forNeighbours(i: Int, action: (Int) -> Unit) {
        for (e in first(i) until first(i + 1)) action(neighbour(e))
    }

    fun length(a: Int, b: Int): Float {
        val dx = x(a) - x(b)
        val dy = y(a) - y(b)
        val dz = z(a) - z(b)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /** Shortest distance from the sources, staying on allowed points. */
    fun distances(sources: List<Int>, allowed: (Int) -> Boolean = { true }): FloatArray {
        val d = FloatArray(count) { Float.MAX_VALUE }
        val queue = MinQueue()
        for (s in sources) { d[s] = 0f; queue.add(0f, s) }
        while (!queue.isEmpty()) {
            val key = queue.minKey()
            val i = queue.poll()
            if (key > d[i]) continue
            forNeighbours(i) { n ->
                val nd = key + length(i, n)
                if (nd < d[n] && allowed(n)) { d[n] = nd; queue.add(nd, n) }
            }
        }
        return d
    }
}

/** Surface connectivity of the mesh. Vertices at the same place (UV seams) are one point. */
class Surface(positions: List<FloatArray>, triangles: List<IntArray>) : Nodes() {
    /** Point index for every vertex of every primitive. */
    val pointOf: List<IntArray>
    val points: FloatArray
    override val count: Int
    private val start: IntArray
    private val next: IntArray

    init {
        val scale = 100000f
        val ids = HashMap<Triple<Int, Int, Int>, Int>(positions.sumOf { it.size / 3 } * 2)
        val store = ArrayList<Float>()
        pointOf = positions.map { p ->
            IntArray(p.size / 3) { v ->
                val key = Triple(
                    Math.round(p[v * 3] * scale), Math.round(p[v * 3 + 1] * scale), Math.round(p[v * 3 + 2] * scale)
                )
                ids.getOrPut(key) {
                    store.add(p[v * 3]); store.add(p[v * 3 + 1]); store.add(p[v * 3 + 2])
                    ids.size
                }
            }
        }
        count = ids.size
        points = store.toFloatArray()
        val degree = IntArray(count + 1)
        fun edges(action: (Int, Int) -> Unit) {
            for ((part, t) in triangles.withIndex()) for (i in 0 until t.size / 3) for (k in 0..2) {
                val a = pointOf[part][t[i * 3 + k]]
                val b = pointOf[part][t[i * 3 + (k + 1) % 3]]
                if (a != b) { action(a, b); action(b, a) }
            }
        }
        edges { a, _ -> degree[a + 1]++ }
        for (i in 1..count) degree[i] += degree[i - 1]
        start = degree
        next = IntArray(start[count])
        val fill = start.copyOf()
        edges { a, b -> next[fill[a]++] = b }
    }

    override fun x(i: Int) = points[i * 3]
    override fun y(i: Int) = points[i * 3 + 1]
    override fun z(i: Int) = points[i * 3 + 2]
    override fun first(i: Int) = start[i]
    override fun neighbour(e: Int) = next[e]
}

/** Small binary heap of (distance, index). */
class MinQueue {
    private var keys = FloatArray(1024)
    private var values = IntArray(1024)
    private var size = 0

    fun isEmpty() = size == 0
    fun minKey() = keys[0]

    fun add(key: Float, value: Int) {
        if (size == keys.size) {
            keys = keys.copyOf(size * 2)
            values = values.copyOf(size * 2)
        }
        var i = size++
        while (i > 0) {
            val p = (i - 1) / 2
            if (keys[p] <= key) break
            keys[i] = keys[p]
            values[i] = values[p]
            i = p
        }
        keys[i] = key
        values[i] = value
    }

    fun poll(): Int {
        val result = values[0]
        val key = keys[--size]
        val value = values[size]
        var i = 0
        while (i * 2 + 1 < size) {
            var c = i * 2 + 1
            if (c + 1 < size && keys[c + 1] < keys[c]) c++
            if (keys[c] >= key) break
            keys[i] = keys[c]
            values[i] = values[c]
            i = c
        }
        keys[i] = key
        values[i] = value
        return result
    }
}
