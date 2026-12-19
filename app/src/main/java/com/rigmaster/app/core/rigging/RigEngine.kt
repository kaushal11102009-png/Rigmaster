package com.rigmaster.app.core.rigging

import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.core.model.Vec3
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A bone. Face bones have face = true and an influence radius; they are driven by the face rig. */
data class Joint(
    val name: String, val parent: Int, val x: Float, val y: Float, val z: Float,
    val face: Boolean = false, val radius: Float = 0f
)

/** World-space geometry of one mesh instance in the file. */
class Part(val node: Int, val mesh: Int, val primitives: List<FloatArray>)

class Geometry(val json: JSONObject, val bin: ByteArray, val parts: List<Part>) {
    /** Colour (ARGB) of every vertex, in the order of parts and primitives, when known. */
    var vertexColors: List<IntArray>? = null

    val positionList: List<FloatArray> get() = parts.flatMap { it.primitives }

    /** Triangle corner indices of every primitive, in the same order. */
    val triangles: List<IntArray> by lazy {
        val accessors = json.getJSONArray("accessors")
        val views = json.getJSONArray("bufferViews")
        val data = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        parts.flatMap { part ->
            val prims = json.getJSONArray("meshes").getJSONObject(part.mesh).getJSONArray("primitives")
            part.primitives.indices.map { p ->
                val prim = prims.getJSONObject(p)
                val vertices = part.primitives[p].size / 3
                if (prim.optInt("mode", 4) != 4) IntArray(0)
                else if (!prim.has("indices")) IntArray(vertices / 3 * 3) { it }
                else {
                    val a = accessors.getJSONObject(prim.getInt("indices"))
                    val v = views.getJSONObject(a.getInt("bufferView"))
                    val start = v.optInt("byteOffset") + a.optInt("byteOffset")
                    val type = a.getInt("componentType")
                    val size = if (type == 5121) 1 else if (type == 5123) 2 else 4
                    IntArray(a.getInt("count") / 3 * 3) {
                        val at = start + it * size
                        when (type) {
                            5121 -> data.get(at).toInt() and 255
                            5123 -> data.getShort(at).toInt() and 65535
                            else -> data.getInt(at)
                        }
                    }
                }
            }
        }
    }

    val surface: Surface by lazy { Surface(positionList, triangles) }

    /** Colour of every surface point (first vertex that maps to it). */
    fun pointColors(): IntArray? {
        val colors = vertexColors ?: return null
        val out = IntArray(surface.count)
        for ((k, map) in surface.pointOf.withIndex()) for (v in map.indices) out[map[v]] = colors[k][v]
        return out
    }

    val lo = FloatArray(3) { Float.MAX_VALUE }
    val hi = FloatArray(3) { -Float.MAX_VALUE }

    init {
        for (part in parts) for (p in part.primitives) for (i in p.indices) {
            lo[i % 3] = min(lo[i % 3], p[i])
            hi[i % 3] = max(hi[i % 3], p[i])
        }
    }
}

/**
 * Fits a skeleton to the mesh, computes distance-based skin weights and writes a rigged GLB.
 * Pure maths, no AI. The model is expected to be upright (+Y) and facing +Z, as glTF specifies.
 */
object RigEngine {

    fun read(glb: ByteArray, allowRig: Boolean = false): Geometry {
        val b = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLength = b.getInt(12)
        val json = JSONObject(String(glb, 20, jsonLength, Charsets.UTF_8))
        val binStart = 20 + jsonLength + 8
        require(glb.size >= binStart) { "This GLB has no embedded geometry." }
        val bin = glb.copyOfRange(binStart, binStart + b.getInt(20 + jsonLength))
        val required = json.optJSONArray("extensionsRequired")?.toString() ?: ""
        require(listOf("draco", "meshopt", "quantization").none { it in required }) { "Compressed models (Draco / meshopt / quantized) cannot be rigged yet." }
        require(allowRig || (json.optJSONArray("skins")?.length() ?: 0) == 0) {
            "This model already has a rig. It has been left unchanged."
        }

        val nodes = json.getJSONArray("nodes")
        val meshes = json.getJSONArray("meshes")
        val accessors = json.getJSONArray("accessors")
        val views = json.getJSONArray("bufferViews")
        val data = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        val parts = ArrayList<Part>()

        fun positions(index: Int): FloatArray {
            val a = accessors.getJSONObject(index)
            require(a.getInt("componentType") == 5126 && a.has("bufferView") && !a.has("sparse")) {
                "This vertex format is not supported yet."
            }
            val v = views.getJSONObject(a.getInt("bufferView"))
            val start = v.optInt("byteOffset") + a.optInt("byteOffset")
            val stride = v.optInt("byteStride", 12)
            return FloatArray(a.getInt("count") * 3) { data.getFloat(start + it / 3 * stride + it % 3 * 4) }
        }

        fun visit(index: Int, parent: FloatArray, depth: Int) {
            require(depth < 256) { "Node tree is too deep." }
            val node = nodes.getJSONObject(index)
            val world = multiply(parent, local(node))
            if (node.has("mesh")) {
                val mesh = node.getInt("mesh")
                val prims = meshes.getJSONObject(mesh).getJSONArray("primitives")
                // A skinned mesh ignores its node transform (glTF rule).
                val matrix = if (node.has("skin")) identity() else world
                parts.add(Part(index, mesh, List(prims.length()) { i ->
                    val p = positions(prims.getJSONObject(i).getJSONObject("attributes").getInt("POSITION"))
                    transform(matrix, p)
                }))
            }
            val children = node.optJSONArray("children") ?: return
            for (i in 0 until children.length()) visit(children.getInt(i), world, depth + 1)
        }

        val roots = json.getJSONArray("scenes").getJSONObject(json.optInt("scene")).getJSONArray("nodes")
        for (i in 0 until roots.length()) visit(roots.getInt(i), identity(), 0)
        require(parts.isNotEmpty()) { "No mesh found in this file." }
        return Geometry(json, bin, parts)
    }

    // ---------------- skeleton fitting ----------------

    /** Warnings from the last fit, shown to the user. */
    var warnings: List<String> = emptyList()
        private set

    fun fit(g: Geometry, type: ModelType): List<Joint> {
        warnings = emptyList()
        if (type != ModelType.HUMAN && type != ModelType.ROBOT) return fitTemplate(g, type)
        return try {
            fitMeasured(g)
        } catch (e: Exception) {
            warnings = listOf("The shape could not be measured, so a simple fit was used: check every joint.")
            fitHumanoid(g)
        }
    }

    private fun fitMeasured(g: Geometry): List<Joint> {
        val voxels = Voxels(g.positionList, g.triangles, g.lo, g.hi)
        val body = HumanFit(g.positionList, g.triangles, g.surface, voxels, g.lo, g.hi)
        val joints = ArrayList(body.fit())
        val notes = ArrayList(body.warnings)
        val head = joints.indexOfFirst { it.name == "Head" }
        val top = g.hi[1]
        val face = FaceFit(g.surface, g.pointColors(), body.chin, top, body.centreX)
        face.fit(joints, head)
        notes.addAll(face.warnings)
        warnings = notes
        return joints
    }

    private fun fitHumanoid(g: Geometry): List<Joint> {
        val pts = g.parts.flatMap { it.primitives }
        val h = g.hi[1] - g.lo[1]
        val cx = (g.lo[0] + g.hi[0]) / 2
        val cz = (g.lo[2] + g.hi[2]) / 2

        /** Centre of the vertices that pass the filter, or null if there are none. */
        fun centre(filter: (Float, Float, Float) -> Boolean): FloatArray? {
            val lo = FloatArray(3) { Float.MAX_VALUE }
            val hi = FloatArray(3) { -Float.MAX_VALUE }
            for (p in pts) for (i in p.indices step 3) {
                if (!filter(p[i] - cx, (p[i + 1] - g.lo[1]) / h, p[i + 2])) continue
                for (k in 0..2) {
                    lo[k] = min(lo[k], p[i + k])
                    hi[k] = max(hi[k], p[i + k])
                }
            }
            return if (lo[0] > hi[0]) null else FloatArray(3) { (lo[it] + hi[it]) / 2 }
        }

        fun torsoZ(y: Float) = centre { x, ny, _ -> abs(x) < 0.08f * h && abs(ny - y) < 0.03f }?.get(2) ?: cz

        val joints = ArrayList<Joint>()
        fun add(name: String, parent: Int, x: Float, y: Float, z: Float): Int {
            joints.add(Joint(name, parent, x, g.lo[1] + y * h, z))
            return joints.size - 1
        }

        val root = add("Root", -1, cx, 0f, cz)
        val hips = add("Hips", root, cx, 0.52f, torsoZ(0.52f))
        val spine = add("Spine", hips, cx, 0.60f, torsoZ(0.60f))
        val chest = add("Chest", spine, cx, 0.70f, torsoZ(0.70f))
        val neck = add("Neck", chest, cx, 0.83f, torsoZ(0.83f))
        add("Head", neck, cx, 0.89f, torsoZ(0.91f))

        // Arms: the hand is the part of the mesh furthest from the middle on each side.
        val half = (g.hi[0] - g.lo[0]) / 2
        for ((side, s) in listOf("Left" to 1f, "Right" to -1f)) {
            val shoulderX = cx + s * 0.11f * h
            val shoulderY = 0.79f
            val tip = centre { x, ny, _ -> x * s > half * 0.93f && ny > 0.3f }
            val handX = tip?.get(0) ?: (cx + s * half)
            val handY = if (tip != null) (tip[1] - g.lo[1]) / h else 0.5f
            val handZ = tip?.get(2) ?: cz
            val z = torsoZ(shoulderY)
            fun along(t: Float, name: String, parent: Int) = add(
                side + name, parent,
                shoulderX + (handX - shoulderX) * t,
                shoulderY + (handY - shoulderY) * t,
                z + (handZ - z) * t
            )
            val clavicle = add("${side}Shoulder", chest, cx + s * 0.04f * h, 0.79f, z)
            val upper = along(0f, "UpperArm", clavicle)
            val elbow = along(0.45f, "Elbow", upper)
            val wrist = along(0.85f, "Wrist", elbow)
            along(1f, "Hand", wrist)
        }

        // Legs: centre of each half of the body at hip, knee and ankle height.
        for ((side, s) in listOf("Left" to 1f, "Right" to -1f)) {
            fun leg(y: Float) = centre { x, ny, _ -> x * s > 0f && x * s < 0.2f * h && abs(ny - y) < 0.03f }
                ?: floatArrayOf(cx + s * 0.06f * h, 0f, cz)
            val knee = leg(0.28f)
            val ankle = leg(0.07f)
            val top = leg(0.40f)
            val upper = add("${side}UpperLeg", hips, top[0], 0.50f, top[2])
            val k = add("${side}Knee", upper, knee[0], 0.28f, knee[2])
            val a = add("${side}Ankle", k, ankle[0], 0.06f, ankle[2])
            val foot = centre { x, ny, _ -> x * s > 0f && ny < 0.04f }
            add("${side}Foot", a, foot?.get(0) ?: ankle[0], 0.015f, foot?.get(2) ?: ankle[2])
        }
        return joints
    }

    /** Animals and others: a proportional template scaled to the model's bounding box. */
    private fun fitTemplate(g: Geometry, type: ModelType): List<Joint> {
        val bones = SkeletonGenerator.generate(type, 1f, 1f, 1f).bones
        val lo = FloatArray(3) { axis -> bones.minOf { it.position.axis(axis) } }
        val hi = FloatArray(3) { axis -> bones.maxOf { it.position.axis(axis) } }
        fun place(v: Vec3, axis: Int): Float {
            val span = hi[axis] - lo[axis]
            val t = if (span < 1e-6f) 0.5f else (v.axis(axis) - lo[axis]) / span
            return g.lo[axis] + (g.hi[axis] - g.lo[axis]) * (0.08f + 0.84f * t)
        }
        return bones.map { bone ->
            Joint(
                bone.name, bones.indexOfFirst { it.name == bone.parentName },
                place(bone.position, 0), place(bone.position, 1), place(bone.position, 2)
            )
        }
    }

    private fun Vec3.axis(i: Int) = when (i) { 0 -> x; 1 -> y; else -> z }

    // ---------------- skin weights ----------------

    private class Segment(val joint: Int, val a: Joint, val bx: Float, val by: Float, val bz: Float)

    /** Each joint drives the bone running from it to each of its children. */
    private fun segments(joints: List<Joint>): List<Segment> {
        val out = ArrayList<Segment>()
        for ((i, j) in joints.withIndex()) {
            if (j.name == "Root" && joints.size > 1) continue
            val children = joints.filter { it.parent == i }
            if (children.isEmpty()) out.add(Segment(i, j, j.x, j.y, j.z))
            else children.forEach { out.add(Segment(i, j, it.x, it.y, it.z)) }
        }
        return out
    }

    /** Four joint indices and four weights (summing to 1) for every vertex. */
    fun weights(positions: FloatArray, joints: List<Joint>): Pair<ShortArray, FloatArray> {
        val segments = segments(joints)
        val count = positions.size / 3
        val ids = ShortArray(count * 4)
        val values = FloatArray(count * 4)
        val best = FloatArray(joints.size)
        for (v in 0 until count) {
            val px = positions[v * 3]
            val py = positions[v * 3 + 1]
            val pz = positions[v * 3 + 2]
            best.fill(Float.MAX_VALUE)
            for (s in segments) {
                val dx = s.bx - s.a.x
                val dy = s.by - s.a.y
                val dz = s.bz - s.a.z
                val len = dx * dx + dy * dy + dz * dz
                val t = if (len < 1e-12f) 0f else
                    (((px - s.a.x) * dx + (py - s.a.y) * dy + (pz - s.a.z) * dz) / len).coerceIn(0f, 1f)
                val ex = px - s.a.x - dx * t
                val ey = py - s.a.y - dy * t
                val ez = pz - s.a.z - dz * t
                best[s.joint] = min(best[s.joint], ex * ex + ey * ey + ez * ez)
            }
            val nearest = IntArray(4) { -1 }
            for (j in best.indices) {
                if (best[j] == Float.MAX_VALUE) continue
                var k = 3
                if (nearest[k] >= 0 && best[nearest[k]] <= best[j]) continue
                while (k > 0 && (nearest[k - 1] < 0 || best[nearest[k - 1]] > best[j])) {
                    nearest[k] = nearest[k - 1]
                    k--
                }
                nearest[k] = j
            }
            val first = max(best[nearest[0]], 1e-12f)
            var total = 0f
            for (k in 0..3) {
                val j = nearest[k]
                if (j < 0) continue
                // Fast fall-off so that each limb follows mainly its own bone.
                val r = first / max(best[j], 1e-12f)
                var w = r * r * r * r
                if (w < 0.01f) w = 0f
                ids[v * 4 + k] = if (w > 0f) j.toShort() else 0
                values[v * 4 + k] = w
                total += w
            }
            for (k in 0..3) values[v * 4 + k] /= total
        }
        return ids to values
    }

    private var cached: Triple<Geometry, Pair<List<Joint>, Map<String, Int>>, Pair<ShortArray, FloatArray>>? = null

    /** Skin weights of every welded surface point (4 per point). Cached, so the preview and the export share them. */
    fun surfaceWeights(g: Geometry, joints: List<Joint>): Pair<ShortArray, FloatArray> {
        var c = cached
        val key = joints.toList() to FaceSettings.values.toMap()
        if (c == null || c.first !== g || c.second != key) {
            c = Triple(g, key, Skinning.compute(g.surface, joints, g.hi[1] - g.lo[1]))
            cached = c
        }
        return c.third
    }

    /** Weights for one primitive: surface based when the model was measured, distance based otherwise. */
    private fun vertexWeights(
        g: Geometry, part: Part, primitive: Int, positions: FloatArray, joints: List<Joint>, skin: Any
    ): Pair<ShortArray, FloatArray> {
        if (joints.none { it.name == "Hips" } || joints.size < 20) return weights(positions, joints)
        val (pid, pw) = surfaceWeights(g, joints)
        val index = g.parts.take(g.parts.indexOf(part)).sumOf { it.primitives.size } + primitive
        val map = g.surface.pointOf[index]
        val ids = ShortArray(map.size * 4)
        val values = FloatArray(map.size * 4)
        for (v in map.indices) for (k in 0..3) {
            ids[v * 4 + k] = pid[map[v] * 4 + k]
            values[v * 4 + k] = pw[map[v] * 4 + k]
        }
        return ids to values
    }

    // ---------------- export ----------------

    /** Returns a new GLB. The input bytes are never modified. */
    fun export(g: Geometry, joints: List<Joint>, clips: List<com.rigmaster.app.core.animation.AnimClip> = emptyList()): ByteArray {
        val json = JSONObject(g.json.toString())
        val nodes = json.getJSONArray("nodes")
        val meshes = json.getJSONArray("meshes")
        val accessors = json.getJSONArray("accessors")
        val views = json.getJSONArray("bufferViews")
        val bin = ByteArrayOutputStream()
        bin.write(g.bin)

        fun accessor(bytes: ByteArray, componentType: Int, count: Int, type: String, range: Pair<Float, Float>? = null): Int {
            while (bin.size() % 4 != 0) bin.write(0)
            views.put(JSONObject().put("buffer", 0).put("byteOffset", bin.size()).put("byteLength", bytes.size))
            bin.write(bytes)
            val a = JSONObject().put("bufferView", views.length() - 1).put("componentType", componentType)
                .put("count", count).put("type", type)
            if (range != null) a.put("min", JSONArray(listOf(range.first.toDouble()))).put("max", JSONArray(listOf(range.second.toDouble())))
            accessors.put(a)
            return accessors.length() - 1
        }

        fun buffer(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

        // Joint nodes (translation relative to the parent).
        val base = nodes.length()
        for ((i, j) in joints.withIndex()) {
            val p = if (j.parent >= 0) joints[j.parent] else Joint("", -1, 0f, 0f, 0f)
            val node = JSONObject().put("name", j.name)
                .put("translation", JSONArray(listOf((j.x - p.x).toDouble(), (j.y - p.y).toDouble(), (j.z - p.z).toDouble())))
            val children = joints.indices.filter { joints[it].parent == i }
            if (children.isNotEmpty()) node.put("children", JSONArray(children.map { base + it }))
            nodes.put(node)
        }
        val inverse = buffer(joints.size * 64)
        for (j in joints) {
            val m = identity()
            m[12] = -j.x
            m[13] = -j.y
            m[14] = -j.z
            m.forEach { inverse.putFloat(it) }
        }
        val skin = JSONObject()
            .put("joints", JSONArray(joints.indices.map { base + it }))
            .put("inverseBindMatrices", accessor(inverse.array(), 5126, joints.size, "MAT4"))
            .put("skeleton", base)
        json.put("skins", JSONArray().put(skin))

        // A skinned mesh ignores its node transform, so vertices are rewritten in world space.
        val used = HashSet<Int>()
        val mouth = MouthInterior.plan(g, joints)
        var primitiveNumber = 0
        for (part in g.parts) {
            val node = nodes.getJSONObject(part.node)
            var meshIndex = part.mesh
            if (!used.add(meshIndex)) {
                meshes.put(JSONObject(meshes.getJSONObject(part.mesh).toString()))
                meshIndex = meshes.length() - 1
                node.put("mesh", meshIndex)
            }
            val world = worldOf(g.json, part.node)
            val prims = meshes.getJSONObject(meshIndex).getJSONArray("primitives")
            for ((p, positions) in part.primitives.withIndex()) {
                val prim = prims.getJSONObject(p)
                val number = primitiveNumber++
                // Cut the lip slit: the triangles inside it are left out of the index list.
                mouth?.removed?.getOrNull(number)?.let { gone ->
                    val tri = g.triangles[number]
                    if (gone.any { it } && tri.size == gone.size * 3) {
                        val kept = ArrayList<Int>()
                        for (t in gone.indices) if (!gone[t]) { kept.add(tri[t * 3]); kept.add(tri[t * 3 + 1]); kept.add(tri[t * 3 + 2]) }
                        val bytes = buffer(kept.size * 4)
                        kept.forEach { bytes.putInt(it) }
                        prim.put("indices", accessor(bytes.array(), 5125, kept.size, "SCALAR"))
                    }
                }
                val attr = JSONObject(prim.getJSONObject("attributes").toString())
                val count = positions.size / 3
                val pos = buffer(positions.size * 4)
                positions.forEach { pos.putFloat(it) }
                val posAccessor = accessor(pos.array(), 5126, count, "VEC3")
                accessors.getJSONObject(posAccessor)
                    .put("min", JSONArray(List(3) { a -> (0 until count).minOf { positions[it * 3 + a] }.toDouble() }))
                    .put("max", JSONArray(List(3) { a -> (0 until count).maxOf { positions[it * 3 + a] }.toDouble() }))
                attr.put("POSITION", posAccessor)

                // Normals and tangents must be turned the same way as the positions.
                for ((key, size) in listOf("NORMAL" to 3, "TANGENT" to 4)) {
                    if (!attr.has(key)) continue
                    val source = readFloats(g, attr.getInt(key), size)
                    if (source == null) {
                        attr.remove(key)
                        continue
                    }
                    val m = if (key == "NORMAL") normalMatrix(world) else world
                    for (i in 0 until count) {
                        val o = i * size
                        val x = source[o]
                        val y = source[o + 1]
                        val z = source[o + 2]
                        val nx = m[0] * x + m[4] * y + m[8] * z
                        val ny = m[1] * x + m[5] * y + m[9] * z
                        val nz = m[2] * x + m[6] * y + m[10] * z
                        val len = max(kotlin.math.sqrt(nx * nx + ny * ny + nz * nz), 1e-12f)
                        source[o] = nx / len
                        source[o + 1] = ny / len
                        source[o + 2] = nz / len
                    }
                    val out = buffer(source.size * 4)
                    source.forEach { out.putFloat(it) }
                    attr.put(key, accessor(out.array(), 5126, count, if (size == 3) "VEC3" else "VEC4"))
                }

                val (ids, values) = vertexWeights(g, part, p, positions, joints, skin)
                val idBytes = buffer(ids.size * 2)
                ids.forEach { idBytes.putShort(it) }
                val weightBytes = buffer(values.size * 4)
                values.forEach { weightBytes.putFloat(it) }
                attr.put("JOINTS_0", accessor(idBytes.array(), 5123, count, "VEC4"))
                attr.put("WEIGHTS_0", accessor(weightBytes.array(), 5126, count, "VEC4"))
                prim.put("attributes", attr)
            }
            node.put("skin", 0)
        }

        if (mouth != null) {
            val materials = json.optJSONArray("materials") ?: JSONArray().also { json.put("materials", it) }
            val primitives = JSONArray()
            for (part in mouth.parts) {
                val n = part.positions.size / 3
                val pos = buffer(part.positions.size * 4)
                part.positions.forEach { pos.putFloat(it) }
                val posAccessor = accessor(pos.array(), 5126, n, "VEC3")
                accessors.getJSONObject(posAccessor)
                    .put("min", JSONArray(List(3) { a -> (0 until n).minOf { part.positions[it * 3 + a] }.toDouble() }))
                    .put("max", JSONArray(List(3) { a -> (0 until n).maxOf { part.positions[it * 3 + a] }.toDouble() }))
                val nor = buffer(part.normals.size * 4)
                part.normals.forEach { nor.putFloat(it) }
                val ids = buffer(n * 8)
                val weights = buffer(n * 16)
                for (i in 0 until n) {
                    ids.putShort(part.joint.toShort()); ids.putShort(0); ids.putShort(0); ids.putShort(0)
                    weights.putFloat(1f); weights.putFloat(0f); weights.putFloat(0f); weights.putFloat(0f)
                }
                val idx = buffer(part.indices.size * 4)
                part.indices.forEach { idx.putInt(it) }
                materials.put(
                    JSONObject().put("name", part.name).put("doubleSided", true).put(
                        "pbrMetallicRoughness",
                        JSONObject().put("baseColorFactor", JSONArray(part.color.map { it.toDouble() }))
                            .put("metallicFactor", 0.0).put("roughnessFactor", part.roughness.toDouble())
                    )
                )
                primitives.put(
                    JSONObject().put(
                        "attributes", JSONObject().put("POSITION", posAccessor)
                            .put("NORMAL", accessor(nor.array(), 5126, n, "VEC3"))
                            .put("JOINTS_0", accessor(ids.array(), 5123, n, "VEC4"))
                            .put("WEIGHTS_0", accessor(weights.array(), 5126, n, "VEC4"))
                    ).put("indices", accessor(idx.array(), 5125, part.indices.size, "SCALAR"))
                        .put("material", materials.length() - 1).put("mode", 4)
                )
            }
            meshes.put(JSONObject().put("name", "MouthInterior").put("primitives", primitives))
            nodes.put(JSONObject().put("name", "MouthInterior").put("mesh", meshes.length() - 1).put("skin", 0))
            json.getJSONArray("scenes").getJSONObject(json.optInt("scene")).getJSONArray("nodes").put(nodes.length() - 1)
        }

        if (clips.isNotEmpty()) {
            val animations = JSONArray()
            for (clip in clips) {
                val times = buffer(clip.frames * 4)
                for (f in 0 until clip.frames) times.putFloat(f / clip.fps)
                val timeAccessor = accessor(times.array(), 5126, clip.frames, "SCALAR", 0f to (clip.frames - 1) / clip.fps)
                val samplers = JSONArray()
                val channels = JSONArray()
                fun add(joint: Int, path: String, data: FloatArray, type: String) {
                    val bytes = buffer(data.size * 4)
                    data.forEach { bytes.putFloat(it) }
                    val out = accessor(bytes.array(), 5126, clip.frames, type)
                    samplers.put(JSONObject().put("input", timeAccessor).put("output", out).put("interpolation", "LINEAR"))
                    channels.put(
                        JSONObject().put("sampler", samplers.length() - 1)
                            .put("target", JSONObject().put("node", base + joint).put("path", path))
                    )
                }
                for (t in clip.tracks) {
                    require(t.joint in joints.indices) { "Animation ${clip.name} uses a bone that does not exist." }
                    t.rotations?.let { add(t.joint, "rotation", it, "VEC4") }
                    t.translations?.let { add(t.joint, "translation", it, "VEC3") }
                }
                if (channels.length() > 0) animations.put(
                    JSONObject().put("name", clip.name).put("samplers", samplers).put("channels", channels)
                )
            }
            if (animations.length() > 0) json.put("animations", animations)
        }

        val scene = json.getJSONArray("scenes").getJSONObject(json.optInt("scene"))
        scene.getJSONArray("nodes").put(base)
        while (bin.size() % 4 != 0) bin.write(0)
        json.getJSONArray("buffers").getJSONObject(0).put("byteLength", bin.size())

        var text = json.toString().toByteArray(Charsets.UTF_8)
        text += ByteArray((4 - text.size % 4) % 4) { ' '.code.toByte() }
        val out = buffer(28 + text.size + bin.size())
        out.putInt(0x46546C67).putInt(2).putInt(out.capacity())
        out.putInt(text.size).putInt(0x4E4F534A).put(text)
        out.putInt(bin.size()).putInt(0x004E4942).put(bin.toByteArray())
        return out.array()
    }

    private fun readFloats(g: Geometry, index: Int, size: Int): FloatArray? {
        val a = g.json.getJSONArray("accessors").getJSONObject(index)
        if (a.getInt("componentType") != 5126 || !a.has("bufferView") || a.has("sparse")) return null
        val v = g.json.getJSONArray("bufferViews").getJSONObject(a.getInt("bufferView"))
        val start = v.optInt("byteOffset") + a.optInt("byteOffset")
        val stride = v.optInt("byteStride", size * 4)
        val data = ByteBuffer.wrap(g.bin).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(a.getInt("count") * size) { data.getFloat(start + it / size * stride + it % size * 4) }
    }

    // ---------------- matrices (column major) ----------------

    private fun identity() = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

    private fun multiply(a: FloatArray, b: FloatArray) = FloatArray(16) { i ->
        val c = i / 4
        val r = i % 4
        a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3]
    }

    private fun transform(m: FloatArray, p: FloatArray) = FloatArray(p.size) { i ->
        val o = i - i % 3
        val r = i % 3
        m[r] * p[o] + m[4 + r] * p[o + 1] + m[8 + r] * p[o + 2] + m[12 + r]
    }

    private fun normalMatrix(m: FloatArray): FloatArray {
        val out = identity()
        // Cofactor matrix of the upper 3x3.
        for (c in 0..2) for (r in 0..2) {
            val c1 = (c + 1) % 3
            val c2 = (c + 2) % 3
            val r1 = (r + 1) % 3
            val r2 = (r + 2) % 3
            out[c * 4 + r] = m[c1 * 4 + r1] * m[c2 * 4 + r2] - m[c2 * 4 + r1] * m[c1 * 4 + r2]
        }
        return out
    }

    private fun worldOf(json: JSONObject, index: Int): FloatArray {
        val nodes = json.getJSONArray("nodes")
        val parent = IntArray(nodes.length()) { -1 }
        for (i in 0 until nodes.length()) {
            val c = nodes.getJSONObject(i).optJSONArray("children") ?: continue
            for (k in 0 until c.length()) parent[c.getInt(k)] = i
        }
        var m = local(nodes.getJSONObject(index))
        var i = parent[index]
        while (i >= 0) {
            m = multiply(local(nodes.getJSONObject(i)), m)
            i = parent[i]
        }
        return m
    }

    fun local(node: JSONObject): FloatArray {
        node.optJSONArray("matrix")?.let { a -> return FloatArray(16) { a.getDouble(it).toFloat() } }
        val t = node.optJSONArray("translation")
        val r = node.optJSONArray("rotation")
        val s = node.optJSONArray("scale")
        fun get(a: JSONArray?, i: Int, d: Float) = a?.getDouble(i)?.toFloat() ?: d
        val x = get(r, 0, 0f)
        val y = get(r, 1, 0f)
        val z = get(r, 2, 0f)
        val w = get(r, 3, 1f)
        val sx = get(s, 0, 1f)
        val sy = get(s, 1, 1f)
        val sz = get(s, 2, 1f)
        return floatArrayOf(
            (1 - 2 * (y * y + z * z)) * sx, 2 * (x * y + z * w) * sx, 2 * (x * z - y * w) * sx, 0f,
            2 * (x * y - z * w) * sy, (1 - 2 * (x * x + z * z)) * sy, 2 * (y * z + x * w) * sy, 0f,
            2 * (x * z + y * w) * sz, 2 * (y * z - x * w) * sz, (1 - 2 * (x * x + y * y)) * sz, 0f,
            get(t, 0, 0f), get(t, 1, 0f), get(t, 2, 0f), 1f
        )
    }
}
