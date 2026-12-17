"""Writes a simple box-built humanoid (T-pose, 1.8 m, unrigged) as GLB for smoke tests."""
import json, struct, sys

pos, idx = [], []

def box(cx, cy, cz, sx, sy, sz, n=8):
    # six faces, each an n x n grid
    for axis in range(3):
        for sign in (-1, 1):
            base = len(pos)
            u, v = [a for a in range(3) if a != axis]
            for i in range(n + 1):
                for j in range(n + 1):
                    p = [0.0, 0.0, 0.0]
                    p[axis] = sign / 2
                    p[u] = i / n - 0.5
                    p[v] = j / n - 0.5
                    pos.append((cx + p[0] * sx, cy + p[1] * sy, cz + p[2] * sz))
            flip = (sign > 0) == (axis == 1)
            for i in range(n):
                for j in range(n):
                    a = base + i * (n + 1) + j
                    b, c, d = a + n + 1, a + n + 2, a + 1
                    idx.extend([a, c, b, a, d, c] if flip else [a, b, c, a, c, d])

box(0, 1.65, 0, .22, .30, .22)      # head
box(0, 1.20, 0, .36, .60, .20)      # torso
for s in (-1, 1):
    box(s * .53, 1.42, 0, .70, .10, .10)   # arm
    box(s * .11, .45, 0, .14, .90, .14)    # leg

vb = b"".join(struct.pack("<3f", *p) for p in pos)
ib = b"".join(struct.pack("<I", i) for i in idx)
gltf = {
    "asset": {"version": "2.0"},
    "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"mesh": 0}],
    "meshes": [{"primitives": [{"attributes": {"POSITION": 0}, "indices": 1}]}],
    "buffers": [{"byteLength": len(vb) + len(ib)}],
    "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": len(vb)},
                    {"buffer": 0, "byteOffset": len(vb), "byteLength": len(ib)}],
    "accessors": [
        {"bufferView": 0, "componentType": 5126, "count": len(pos), "type": "VEC3",
         "min": [min(p[k] for p in pos) for k in range(3)],
         "max": [max(p[k] for p in pos) for k in range(3)]},
        {"bufferView": 1, "componentType": 5125, "count": len(idx), "type": "SCALAR"}],
}
j = json.dumps(gltf).encode()
j += b" " * (-len(j) % 4)
body = vb + ib
with open(sys.argv[1], "wb") as f:
    f.write(struct.pack("<4sII", b"glTF", 2, 28 + len(j) + len(body)))
    f.write(struct.pack("<I4s", len(j), b"JSON") + j)
    f.write(struct.pack("<I4s", len(body), b"BIN\0") + body)
