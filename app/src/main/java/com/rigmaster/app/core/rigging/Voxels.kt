package com.rigmaster.app.core.rigging

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The inside of the model as small cubes, so distances can be measured through the body only. */
class Voxels(
    positions: List<FloatArray>, triangles: List<IntArray>, lo: FloatArray, hi: FloatArray,
    resolution: Int = 150, openTop: Boolean = false
) {
    val size = max(max(hi[0] - lo[0], hi[1] - lo[1]), hi[2] - lo[2]) / resolution
    private val origin = FloatArray(3) { lo[it] - 2 * size }
    val nx = ceil((hi[0] - lo[0]) / size).toInt() + 5
    val ny = ceil((hi[1] - lo[1]) / size).toInt() + 5
    val nz = ceil((hi[2] - lo[2]) / size).toInt() + 5
    val solid = BooleanArray(nx * ny * nz)

    private fun within(v: Float, axis: Int): Boolean {
        val i = Math.floor(((v - origin[axis]) / size).toDouble()).toInt()
        return i >= 0 && i < (if (axis == 0) nx else if (axis == 1) ny else nz)
    }

    fun index(x: Int, y: Int, z: Int) = x + nx * (y + ny * z)
    fun cell(v: Float, axis: Int) = ((v - origin[axis]) / size).toInt()
        .coerceIn(0, (if (axis == 0) nx else if (axis == 1) ny else nz) - 1)
    fun position(c: Int, axis: Int) = origin[axis] + (c + 0.5f) * size
    fun at(x: Float, y: Float, z: Float) = index(cell(x, 0), cell(y, 1), cell(z, 2))
    fun inside(x: Float, y: Float, z: Float) = solid[at(x, y, z)]

    init {
        val shell = BooleanArray(solid.size)
        for ((part, t) in triangles.withIndex()) {
            val p = positions[part]
            for (i in 0 until t.size / 3) {
                val a = t[i * 3] * 3
                val b = t[i * 3 + 1] * 3
                val c = t[i * 3 + 2] * 3
                fun edge(u: Int, v: Int): Float {
                    val dx = p[u] - p[v]
                    val dy = p[u + 1] - p[v + 1]
                    val dz = p[u + 2] - p[v + 2]
                    return sqrt(dx * dx + dy * dy + dz * dz)
                }
                // Triangles far outside the box are skipped.
                if ((0..2).any { k ->
                        min(p[a + k], min(p[b + k], p[c + k])) > hi[k] + size || max(p[a + k], max(p[b + k], p[c + k])) < lo[k] - size
                    }) continue
                val steps = max(1, ceil(max(edge(a, b), max(edge(b, c), edge(c, a))) / (size * 0.5f)).toInt())
                for (u in 0..steps) for (v in 0..steps - u) {
                    val s = u.toFloat() / steps
                    val r = v.toFloat() / steps
                    val px = p[a] + (p[b] - p[a]) * s + (p[c] - p[a]) * r
                    val py = p[a + 1] + (p[b + 1] - p[a + 1]) * s + (p[c + 1] - p[a + 1]) * r
                    val pz = p[a + 2] + (p[b + 2] - p[a + 2]) * s + (p[c + 2] - p[a + 2]) * r
                    if (within(px, 0) && within(py, 1) && within(pz, 2)) shell[at(px, py, pz)] = true
                }
            }
        }
        // Everything that cannot be reached from the outside is part of the body.
        val outside = BooleanArray(solid.size)
        val stack = IntArray(solid.size)
        var top = 0
        // Flood from the faces of the box. With openTop the box cuts through a limb, so only
        // the lower faces are used and the inside of the cut limb stays part of the body.
        for (i in solid.indices) {
            val x = i % nx
            val y = i / nx % ny
            val z = i / (nx * ny)
            val face = x == 0 || x == nx - 1 || y == 0 || z == 0 || z == nz - 1 || (!openTop && y == ny - 1)
            if (face && !shell[i]) { outside[i] = true; stack[top++] = i }
        }
        val step = intArrayOf(1, -1, nx, -nx, nx * ny, -nx * ny)
        while (top > 0) {
            val i = stack[--top]
            val x = i % nx
            val y = i / nx % ny
            val z = i / (nx * ny)
            for (d in 0..5) {
                if (d == 0 && x == nx - 1 || d == 1 && x == 0 || d == 2 && y == ny - 1 ||
                    d == 3 && y == 0 || d == 4 && z == nz - 1 || d == 5 && z == 0
                ) continue
                val n = i + step[d]
                if (!outside[n] && !shell[n]) { outside[n] = true; stack[top++] = n }
            }
        }
        for (i in solid.indices) solid[i] = !outside[i]
    }

    /** Distance through the body from the cells on a bone to every cell. */
    fun distances(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, out: FloatArray) {
        out.fill(Float.MAX_VALUE)
        val queue = MinQueue()
        val length = sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az))
        val steps = max(1, (length / (size * 0.5f)).toInt())
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val c = at(ax + (bx - ax) * t, ay + (by - ay) * t, az + (bz - az) * t)
            if (solid[c] && out[c] > 0f) { out[c] = 0f; queue.add(0f, c) }
        }
        while (!queue.isEmpty()) {
            val key = queue.minKey()
            val i = queue.poll()
            if (key > out[i]) continue
            val x = i % nx
            val y = i / nx % ny
            val z = i / (nx * ny)
            for (dz in -1..1) for (dy in -1..1) for (dx in -1..1) {
                val kind = dx * dx + dy * dy + dz * dz
                if (kind == 0 || x + dx !in 0 until nx || y + dy !in 0 until ny || z + dz !in 0 until nz) continue
                val n = i + dx + nx * (dy + ny * dz)
                if (!solid[n]) continue
                val nd = key + size * if (kind == 1) 1f else if (kind == 2) 1.414f else 1.732f
                if (nd < out[n]) { out[n] = nd; queue.add(nd, n) }
            }
        }
    }

    /** Connected areas of one horizontal layer: list of cell lists (x, z packed as x + nx*z). */
    fun layer(y: Int): List<IntArray> {
        val seen = BooleanArray(nx * nz)
        val out = ArrayList<IntArray>()
        for (s in 0 until nx * nz) {
            if (seen[s] || !solid[index(s % nx, y, s / nx)]) continue
            val found = ArrayList<Int>()
            val stack = ArrayList<Int>()
            stack.add(s)
            seen[s] = true
            while (stack.isNotEmpty()) {
                val i = stack.removeAt(stack.size - 1)
                found.add(i)
                val x = i % nx
                val z = i / nx
                for (n in intArrayOf(if (x > 0) i - 1 else -1, if (x < nx - 1) i + 1 else -1,
                    if (z > 0) i - nx else -1, if (z < nz - 1) i + nx else -1)) {
                    if (n >= 0 && !seen[n] && solid[index(n % nx, y, n / nx)]) { seen[n] = true; stack.add(n) }
                }
            }
            out.add(found.toIntArray())
        }
        return out
    }
}

/** The solid cubes of a voxel box as a graph. */
class VoxelNodes(private val v: Voxels, allowed: (Float, Float, Float) -> Boolean) : Nodes() {
    private val cells = v.solid.indices.filter {
        v.solid[it] && allowed(v.position(it % v.nx, 0), v.position(it / v.nx % v.ny, 1), v.position(it / (v.nx * v.ny), 2))
    }.toIntArray()
    override val count = cells.size
    private val start = IntArray(count + 1)
    private val next: IntArray

    init {
        val id = IntArray(v.solid.size) { -1 }
        for ((i, c) in cells.withIndex()) id[c] = i
        val list = ArrayList<Int>(count * 8)
        for ((i, c) in cells.withIndex()) {
            val x = c % v.nx
            val y = c / v.nx % v.ny
            val z = c / (v.nx * v.ny)
            start[i] = list.size
            for (dz in -1..1) for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0 && dz == 0) continue
                if (x + dx !in 0 until v.nx || y + dy !in 0 until v.ny || z + dz !in 0 until v.nz) continue
                val n = id[c + dx + v.nx * (dy + v.ny * dz)]
                if (n >= 0) list.add(n)
            }
        }
        start[count] = list.size
        next = list.toIntArray()
    }

    override fun x(i: Int) = v.position(cells[i] % v.nx, 0)
    override fun y(i: Int) = v.position(cells[i] / v.nx % v.ny, 1)
    override fun z(i: Int) = v.position(cells[i] / (v.nx * v.ny), 2)
    override fun first(i: Int) = start[i]
    override fun neighbour(e: Int) = next[e]
}
