package com.rigmaster.app.core.rigging

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Finds the body parts of an upright, front-facing (+Z) humanoid from its shape:
 * crotch, neck, arms, wrists, fingers and ankles are measured, not assumed.
 */
class HumanFit(
    private val positions: List<FloatArray>, private val triangles: List<IntArray>,
    private val surface: Surface, private val voxels: Voxels, private val lo: FloatArray, private val hi: FloatArray
) {
    private val joints = ArrayList<Joint>()
    val warnings = ArrayList<String>()
    private val height = hi[1] - lo[1]
    /** Height of the chin (where the neck ends), set by fit(). */
    var chin = 0f
        private set
    var centreX = 0f
        private set

    private class Section(val x: Float, val z: Float, val minX: Float, val maxX: Float, val area: Int)

    private fun sections(y: Float): List<Section> = voxels.layer(voxels.cell(y, 1)).map { cells ->
        var sx = 0f
        var sz = 0f
        var a = Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        for (c in cells) {
            val x = voxels.position(c % voxels.nx, 0)
            sx += x
            sz += voxels.position(c / voxels.nx, 2)
            a = min(a, x)
            b = max(b, x)
        }
        Section(sx / cells.size, sz / cells.size, a, b, cells.size)
    }

    private fun add(name: String, parent: Int, x: Float, y: Float, z: Float): Int {
        joints.add(Joint(name, parent, x, y, z))
        return joints.size - 1
    }

    fun fit(): List<Joint> {
        val cx = (lo[0] + hi[0]) / 2
        val level = { t: Float -> lo[1] + t * height }

        // Crotch: the lowest height at which the middle of the body is filled.
        var crotch = level(0.45f)
        var t = 0.08f
        while (t < 0.7f) {
            if (sections(level(t)).any { it.minX < cx && it.maxX > cx }) { crotch = level(t); break }
            t += 0.006f
        }

        // Neck: the thinnest part of the middle column, between the trunk and the head.
        fun middle(y: Float) = sections(y).filter { it.minX - voxels.size <= cx && it.maxX + voxels.size >= cx }
            .maxByOrNull { it.area }
        var neckY = level(0.82f)
        var neckArea = Int.MAX_VALUE
        var y = crotch + (hi[1] - crotch) * 0.3f
        while (y < hi[1] - height * 0.1f) {
            val s = middle(y)
            if (s != null && s.area < neckArea) { neckArea = s.area; neckY = y }
            y += voxels.size
        }
        var chinY = neckY
        while (chinY < neckY + height * 0.12f && (middle(chinY)?.area ?: 0) < neckArea * 1.45f) chinY += voxels.size

        chin = chinY
        centreX = cx
        val trunk = neckY - crotch
        fun depth(at: Float) = middle(at)?.z ?: ((lo[2] + hi[2]) / 2)
        val hipY = crotch + trunk * 0.13f
        val root = add("Root", -1, cx, lo[1], (lo[2] + hi[2]) / 2)
        val hips = add("Hips", root, cx, hipY, depth(hipY))
        val spine = add("Spine", hips, cx, crotch + trunk * 0.38f, depth(crotch + trunk * 0.38f))
        val chest = add("Chest", spine, cx, crotch + trunk * 0.63f, depth(crotch + trunk * 0.63f))
        val neck = add("Neck", chest, cx, neckY - height * 0.015f, depth(neckY))
        val head = add("Head", neck, cx, chinY + height * 0.02f, depth(neckY))
        add("HeadTop", head, cx, hi[1] - height * 0.04f, depth(neckY))

        val shoulderY = neckY - trunk * 0.15f
        val chestWidth = shoulderHalfWidth(cx, crotch, shoulderY)
        for ((side, s) in listOf("Left" to 1f, "Right" to -1f)) {
            arm(side, s, cx, chest, crotch, shoulderY, chestWidth, depth(shoulderY))
        }
        for ((side, s) in listOf("Left" to 1f, "Right" to -1f)) leg(side, s, cx, hips, crotch, hipY)
        return joints
    }

    /** Half width of the trunk where the shoulder joints sit (arms not counted). */
    private fun shoulderHalfWidth(cx: Float, crotch: Float, shoulderY: Float): Float {
        var best = 0f
        var y = shoulderY
        // The highest layer where both arms are still separate from the trunk.
        while (y > crotch) {
            val all = sections(y).filter { it.area > 3 }
            val mid = all.firstOrNull { it.minX <= cx && it.maxX >= cx }
            if (mid != null && all.any { it.x > mid.maxX } && all.any { it.x < mid.minX }) {
                return (mid.maxX - mid.minX) / 2
            }
            y -= voxels.size
        }
        val mid = sections(crotch + (shoulderY - crotch) * 0.5f).firstOrNull { it.minX <= cx && it.maxX >= cx }
        if (mid != null) best = (mid.maxX - mid.minX) / 2
        return if (best > 0f) best else height * 0.1f
    }

    /** Cells of an arm that hangs free of the body: 1 = left, 2 = right. Filled while fitting. */
    val armCells = ByteArray(voxels.solid.size)
    /** Below this height a free arm and the trunk are separate pieces. */
    var armpitY = lo[1]
        private set

    private class Slice(val y: Float, val x: Float, val z: Float, val inner: Float, val area: Int)

    /** Walks up from the hand through the layers where the arm is a separate piece. */
    private fun freeArm(s: Float, cx: Float, crotch: Float, shoulderY: Float, halfWidth: Float): List<Slice> {
        var best = emptyList<Slice>()
        var chain = ArrayList<Slice>()
        var cells = ArrayList<IntArray>()
        var bestCells = emptyList<IntArray>()
        var missed = 0
        var layer = voxels.cell(max(lo[1], crotch - height * 0.2f), 1)
        while (layer <= voxels.cell(shoulderY, 1)) {
            val y = voxels.position(layer, 1)
            var found: IntArray? = null
            for (c in voxels.layer(layer)) {
                if (c.size < 3) continue
                var sx = 0f
                var sz = 0f
                var inner = Float.MAX_VALUE
                for (i in c) {
                    val x = voxels.position(i % voxels.nx, 0)
                    sx += x
                    sz += voxels.position(i / voxels.nx, 2)
                    inner = min(inner, (x - cx) * s)
                }
                // Entirely to one side and clearly away from the middle: not a leg or the trunk.
                if (inner < halfWidth * 0.75f) continue
                val x = sx / c.size
                val previous = chain.lastOrNull()
                if (previous != null && abs(previous.x - x) > height * 0.05f) continue
                if (found == null || c.size > found.size) {
                    found = c
                    val slice = Slice(y, x, sz / c.size, inner, c.size)
                    if (chain.lastOrNull()?.y == y) chain[chain.size - 1] = slice else chain.add(slice)
                }
            }
            if (found != null) {
                cells.add(IntArray(found.size) { val i = found[it]; voxels.index(i % voxels.nx, layer, i / voxels.nx) })
                missed = 0
            } else if (chain.isNotEmpty() && ++missed > 2) {
                if (chain.size > best.size) { best = chain; bestCells = cells }
                chain = ArrayList()
                cells = ArrayList()
                missed = 0
            }
            layer++
        }
        if (chain.size > best.size) { best = chain; bestCells = cells }
        if (best.size * voxels.size < height * 0.08f) return emptyList()
        for (c in bestCells) for (i in c) armCells[i] = if (s > 0) 1 else 2
        armpitY = max(armpitY, best.last().y)
        return best
    }

    private fun arm(
        side: String, s: Float, cx: Float, chest: Int, crotch: Float,
        shoulderY: Float, halfWidth: Float, z: Float
    ) {
        val clavicle = add("${side}Shoulder", chest, cx + s * halfWidth * 0.3f, shoulderY, z)
        val sx = cx + s * halfWidth * 0.92f
        val reach = if (s > 0) hi[0] - cx else cx - lo[0]
        val free = if (reach > height * 0.33f) emptyList() else freeArm(s, cx, crotch, shoulderY, halfWidth)

        // Points along the arm from the finger tips towards the shoulder.
        val path = ArrayList<FloatArray>()
        val thick = ArrayList<Float>()
        if (free.isNotEmpty()) {
            for (p in free) { path.add(floatArrayOf(p.x, p.y, p.z)); thick.add(p.area.toFloat()) }
        } else if (reach > height * 0.25f) {
            // Arms held out: cut the arm into upright slices instead.
            var t = reach - voxels.size
            while (t > halfWidth) {
                val x = cx + s * t
                var sy = 0f
                var sz = 0f
                var n = 0
                for (i in 0 until surface.count) {
                    if (abs(surface.x(i) - x) > voxels.size || surface.y(i) < crotch) continue
                    sy += surface.y(i); sz += surface.z(i); n++
                }
                if (n > 0) {
                    var r = 0f
                    for (i in 0 until surface.count) {
                        if (abs(surface.x(i) - x) > voxels.size || surface.y(i) < crotch) continue
                        r += dist(0f, surface.y(i), surface.z(i), 0f, sy / n, sz / n)
                    }
                    path.add(floatArrayOf(x, sy / n, sz / n))
                    thick.add(r / n)
                }
                t -= voxels.size
            }
        }
        if (path.size < 4) {
            warnings.add("$side arm was not found. Move its joints by hand.")
            val upper = add("${side}UpperArm", clavicle, sx, shoulderY, z)
            val elbow = add("${side}Elbow", upper, sx + s * height * 0.14f, shoulderY, z)
            val wrist = add("${side}Wrist", elbow, sx + s * height * 0.28f, shoulderY, z)
            add("${side}Hand", wrist, sx + s * height * 0.34f, shoulderY, z)
            return
        }
        val start = path[0]
        val total = dist(start[0], start[1], start[2], sx, shoulderY, z)
        fun from(p: FloatArray) = dist(start[0], start[1], start[2], p[0], p[1], p[2])
        // Wrist: the thinnest slice a quarter to under half of the way up the arm.
        var w = -1
        for (i in path.indices) {
            val t = from(path[i]) / total
            if (t in 0.2f..0.45f && (w < 0 || thick[i] < thick[w])) w = i
        }
        if (w < 0) w = path.size * 3 / 10
        val wp = path[w]
        // Elbow: half way from shoulder to wrist, pulled towards the measured centre line.
        val mx = (sx + wp[0]) / 2
        val my = (shoulderY + wp[1]) / 2
        var ex = mx
        var ey = my
        var ez = (z + wp[2]) / 2
        var near = height * 0.06f
        for (i in w until path.size) {
            val p = path[i]
            val d = dist(p[0], p[1], 0f, mx, my, 0f)
            if (d < near) { near = d; ex = p[0]; ey = p[1]; ez = p[2] }
        }
        val upper = add("${side}UpperArm", clavicle, sx, shoulderY, z)
        val elbow = add("${side}Elbow", upper, ex, ey, ez)
        val wrist = add("${side}Wrist", elbow, wp[0], wp[1], wp[2])
        hand(side, s, cx, wrist, wp, floatArrayOf(ex, ey, ez), free.filter { it.y < wp[1] }.minOfOrNull { it.inner })
    }

    /** Points that belong to each hand, for the skin weights. */
    val handPoints = HashMap<String, IntArray>()
    val fingerPoints = HashMap<String, List<Fingers.Finger>>()

    private fun hand(side: String, s: Float, cx: Float, wrist: Int, w: FloatArray, elbow: FloatArray, inner: Float?) {
        var ux = w[0] - elbow[0]
        var uy = w[1] - elbow[1]
        var uz = w[2] - elbow[2]
        val n = sqrt(ux * ux + uy * uy + uz * uz)
        ux /= n; uy /= n; uz /= n
        val reach = dist(w[0], w[1], w[2], elbow[0], elbow[1], elbow[2]) * 1.2f
        val gap = if (inner != null) inner - voxels.size else 0f
        fun inHand(i: Int) = (surface.x(i) - w[0]) * ux + (surface.y(i) - w[1]) * uy + (surface.z(i) - w[2]) * uz > 0f &&
            (surface.x(i) - cx) * s > gap &&
            dist(surface.x(i), surface.y(i), surface.z(i), w[0], w[1], w[2]) < reach

        // A much finer voxel box around the hand separates fingers that the body grid would merge.
        val boxLo = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        val boxHi = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        val own = (0 until surface.count).filter { inHand(it) }
        if (own.isEmpty()) {
            add("${side}Hand", wrist, w[0] + ux * height * 0.05f, w[1] + uy * height * 0.05f, w[2] + uz * height * 0.05f)
            return
        }
        for (i in own) {
            val p = floatArrayOf(surface.x(i), surface.y(i), surface.z(i))
            for (k in 0..2) { boxLo[k] = min(boxLo[k], p[k]); boxHi[k] = max(boxHi[k], p[k]) }
        }
        boxHi[1] = max(boxHi[1], w[1] + height * 0.01f)
        val box = Voxels(positions, triangles, boxLo, boxHi, 130, openTop = true)
        val cells = VoxelNodes(box) { x, y, z ->
            (x - w[0]) * ux + (y - w[1]) * uy + (z - w[2]) * uz > 0f && (x - cx) * s > gap &&
                dist(x, y, z, w[0], w[1], w[2]) < reach
        }
        val start = (0 until cells.count).filter {
            (cells.x(it) - w[0]) * ux + (cells.y(it) - w[1]) * uy + (cells.z(it) - w[2]) * uz < box.size * 2.5f
        }
        val region = cells.distances(start)
        val fingers = if (start.isEmpty()) emptyList() else Fingers.find(cells, start, region, height)
        var tip = own[0]
        fun along(i: Int) = (surface.x(i) - w[0]) * ux + (surface.y(i) - w[1]) * uy + (surface.z(i) - w[2]) * uz
        for (i in own) if (along(i) > along(tip)) tip = i
        handPoints[side] = own.toIntArray()
        fingerPoints[side] = fingers.map { f ->
            // Surface points that lie on this finger.
            val mask = HashSet<Int>()
            for (c in f.points) mask.add(box.at(cells.x(c), cells.y(c), cells.z(c)))
            f.copy(points = own.filter { i ->
                val x = box.cell(surface.x(i), 0)
                val y = box.cell(surface.y(i), 1)
                val z = box.cell(surface.z(i), 2)
                (-1..1).any { dx -> (-1..1).any { dy -> (-1..1).any { dz ->
                    x + dx in 0 until box.nx && y + dy in 0 until box.ny && z + dz in 0 until box.nz &&
                        box.index(x + dx, y + dy, z + dz) in mask
                } } }
            }.toIntArray())
        }
        var mx = 0f
        var my = 0f
        var mz = 0f
        if (fingers.isEmpty()) {
            mx = surface.x(tip); my = surface.y(tip); mz = surface.z(tip)
        } else {
            for (f in fingers) { mx += f.base[0] / fingers.size; my += f.base[1] / fingers.size; mz += f.base[2] / fingers.size }
        }
        val hand = add("${side}Hand", wrist, (w[0] + mx) / 2, (w[1] + my) / 2, (w[2] + mz) / 2)
        if (fingers.size < 3) warnings.add("$side hand has no separate fingers in the mesh, so no finger bones were made for it.")
        if (fingers.size < 3) {
            add("${side}HandEnd", hand, surface.x(tip), surface.y(tip), surface.z(tip))
            return
        }
        val thumb = fingers.minByOrNull { it.saddle }!!
        val others = fingers.filter { it !== thumb }.sortedBy {
            dist(it.base[0], it.base[1], it.base[2], thumb.base[0], thumb.base[1], thumb.base[2])
        }
        val names = listOf("Thumb", "Index", "Middle", "Ring", "Pinky")
        for ((k, f) in (listOf(thumb) + others).withIndex()) {
            if (k >= names.size) break
            var parent = hand
            val chain = listOf(f.base, f.lower, f.upper, f.tip)
            for ((step, p) in chain.withIndex()) {
                val suffix = if (step == 3) "Tip" else "${step + 1}"
                parent = add(side + names[k] + suffix, parent, p[0], p[1], p[2])
            }
        }
    }

    private fun leg(side: String, s: Float, cx: Float, hips: Int, crotch: Float, hipY: Float) {
        fun section(y: Float): Section? = sections(y).filter { (it.x - cx) * s > 0f }.maxByOrNull { it.area }
        val span = crotch - lo[1]
        // Ankle: the thinnest layer in the lower part of the leg.
        var ankleY = lo[1] + span * 0.25f
        var area = Int.MAX_VALUE
        var y = lo[1] + span * 0.18f
        while (y < lo[1] + span * 0.45f) {
            val a = section(y)
            if (a != null && a.area < area) { area = a.area; ankleY = y }
            y += voxels.size
        }
        val top = section(crotch - height * 0.02f) ?: section(crotch - height * 0.05f)
        val ankle = section(ankleY)
        val kneeY = ankleY + (hipY - ankleY) * 0.48f
        val knee = section(min(kneeY, crotch - height * 0.02f))
        if (top == null || ankle == null) warnings.add("$side leg was not clear. Check its joints.")
        val tx = top?.x ?: (cx + s * height * 0.06f)
        val tz = top?.z ?: ((lo[2] + hi[2]) / 2)
        val ax = ankle?.x ?: tx
        val az = ankle?.z ?: tz
        val upper = add("${side}UpperLeg", hips, tx, hipY - (hipY - crotch) * 0.25f, tz)
        val k = add("${side}Knee", upper, knee?.x ?: (tx + ax) / 2, kneeY, knee?.z ?: (tz + az) / 2)
        val a = add("${side}Ankle", k, ax, ankleY, az)
        var front = az
        for (i in 0 until surface.count) {
            if ((surface.x(i) - cx) * s > 0f && surface.y(i) < ankleY) front = max(front, surface.z(i))
        }
        val footY = lo[1] + (ankleY - lo[1]) * 0.3f
        val foot = add("${side}Foot", a, ax, footY, az + (front - az) * 0.55f)
        add("${side}ToeEnd", foot, ax, footY, az + (front - az) * 0.92f)
    }

    private fun dist(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float) =
        sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by) + (az - bz) * (az - bz))
}
