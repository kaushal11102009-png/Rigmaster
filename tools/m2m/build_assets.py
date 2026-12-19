"""Turns Mesh2Motion (MIT code, CC0 art) human clips into the compact assets Rig Master bundles.

For every clip it stores, per frame and per bone, the world rotation change from the rest pose
("delta") and the pelvis movement. The app retargets these onto its own fitted skeleton.
Usage: python3 build_assets.py <mesh2motion-app checkout> <output assets/anim folder>
"""
import json, struct, sys, os
import numpy as np

SRC, OUT = sys.argv[1], sys.argv[2]
FPS = 30
CLIPS = """idle-a idle-subtle idle-talking idle-listening idle-hurt walk walk-happy walk-relaxed walk-formal walk-backwards
walk-cautious walk-female walk-large walk-injured walk-carry jog run-anime run-female run-stealth sprint jump-2 jump-air jump-running
backflip tumbling roll jumping-jacks dance-simple dance-charleston dance-arm-pump dance-body-roll dab moonwalk
cheer-one-arms cheer-two-arms clapping salute greeting yes head-nod reject victory victory-fist-pump singing
sitting-idle sitting-talking pray bow angry confused insult kick-front punch-jab crouch-walk crouch-idle
strafe-left strafe-right turn-left-90 turn-right-90 shiver dizzy drunk-walk zombie-walk zombie-run tired-hunched help-two-arms""".split()

def load(p):
    b = open(p, 'rb').read(); n = struct.unpack('<I', b[12:16])[0]
    return json.loads(b[20:20 + n]), b[28 + n:]

def qmul(a, b):
    ax, ay, az, aw = a; bx, by, bz, bw = b
    return np.array([aw*bx + ax*bw + ay*bz - az*by, aw*by - ax*bz + ay*bw + az*bx,
                     aw*bz + ax*by - ay*bx + az*bw, aw*bw - ax*bx - ay*by - az*bz])

def qinv(a): return np.array([-a[0], -a[1], -a[2], a[3]])

def qrot(q, v):
    x, y, z, w = q; u = np.array([x, y, z]); return 2*np.dot(u, v)*u + (w*w - np.dot(u, u))*v + 2*w*np.cross(u, v)

def slerp(a, b, t):
    d = np.dot(a, b)
    if d < 0: b = -b; d = -d
    if d > 0.9995:
        r = a + t*(b - a); return r/np.linalg.norm(r)
    th = np.arccos(d); return (np.sin((1-t)*th)*a + np.sin(t*th)*b)/np.sin(th)

def accessor(j, B, i):
    a = j['accessors'][i]; v = j['bufferViews'][a['bufferView']]
    c = {'SCALAR': 1, 'VEC3': 3, 'VEC4': 4}[a['type']]
    return np.frombuffer(B, '<f4', a['count']*c, v.get('byteOffset', 0) + a.get('byteOffset', 0)).reshape(a['count'], c)

sk, _ = load(os.path.join(SRC, 'static/assets/human/skeleton.glb'))
nodes = sk['nodes']; names = [n['name'] for n in nodes]
# unique name -> first node index (the skeleton file lists 'pelvis' twice)
index = {}
for i, n in enumerate(names): index.setdefault(n, i)
parent = {}
for i, n in enumerate(nodes):
    for c in n.get('children', []): parent[c] = i
def local(n):
    return (np.array(n.get('translation', [0, 0, 0]), float), np.array(n.get('rotation', [0, 0, 0, 1]), float))
order = []  # parents before children
def visit(i):
    order.append(i)
    for c in nodes[i].get('children', []): visit(c)
visit(sk['scenes'][0]['nodes'][0])
bones = [i for i in order if names[i] not in ('Armature', 'root')]
bone_names = [names[i] for i in bones]

def fk(loc):  # loc: {node: (t, q)} -> world (pos, quat)
    W = {}
    for i in order:
        t, q = loc[i]
        if i in parent and parent[i] in W:
            pp, pq = W[parent[i]]; W[i] = (pp + qrot(pq, t), qmul(pq, q))
        else: W[i] = (t, q)
    return W

rest_loc = {i: local(nodes[i]) for i in order}
rest_w = fk(rest_loc)
skeleton = {
    'bones': bone_names,
    'restPos': [[round(float(x), 6) for x in rest_w[i][0]] for i in bones],
    'restQuat': [[float(x) for x in rest_w[i][1]] for i in bones],
    'fps': FPS,
}
os.makedirs(os.path.join(OUT, 'clips'), exist_ok=True)
manifest = []
for name in CLIPS:
    p = os.path.join(SRC, 'static/assets/human/animations', name + '.glb')
    if not os.path.exists(p): print('missing', name); continue
    j, B = load(p)
    an = j['animations'][0]
    tracks = {}
    dur = 0
    for ch in an['channels']:
        nn = j['nodes'][ch['target']['node']]['name']
        if ch['target']['path'] == 'scale': continue
        s = an['samplers'][ch['sampler']]
        times = accessor(j, B, s['input'])[:, 0]; vals = accessor(j, B, s['output'])
        tracks[(nn, ch['target']['path'])] = (times, vals); dur = max(dur, float(times[-1]))
    frames = max(2, int(round(dur*FPS)) + 1)
    D = np.zeros((frames, len(bones), 4), '<f4'); P = np.zeros((frames, 3), '<f4')
    for f in range(frames):
        t = min(f / FPS, dur); loc = {}
        for i in order:
            lt, lq = rest_loc[i]
            tr = tracks.get((names[i], 'translation'))
            if tr is not None:
                ts, vs = tr; k = max(0, min(np.searchsorted(ts, t) - 1, len(ts) - 2)); a = (t - ts[k])/max(ts[k+1]-ts[k], 1e-9)
                lt = vs[k]*(1-a) + vs[k+1]*a
            rq = tracks.get((names[i], 'rotation'))
            if rq is not None:
                ts, vs = rq; k = max(0, min(np.searchsorted(ts, t) - 1, len(ts) - 2)); a = float(np.clip((t - ts[k])/max(ts[k+1]-ts[k], 1e-9), 0, 1))
                lq = slerp(vs[k].astype(float), vs[k+1].astype(float), a)
            loc[i] = (np.array(lt, float), np.array(lq, float))
        W = fk(loc)
        for bi, i in enumerate(bones):
            D[f, bi] = qmul(W[i][1], qinv(rest_w[i][1]))
        pelvis = index['pelvis']; P[f] = W[pelvis][0] - rest_w[pelvis][0]
    # loop clips: report whether first and last frame match
    with open(os.path.join(OUT, 'clips', name + '.bin'), 'wb') as fh:
        fh.write(struct.pack('<ii', frames, len(bones))); fh.write(D.tobytes()); fh.write(P.tobytes())
    manifest.append({'name': name, 'frames': frames, 'seconds': round(dur, 3)})
skeleton['clips'] = manifest
json.dump(skeleton, open(os.path.join(OUT, 'human.json'), 'w'), indent=0)
print('bones', len(bones), 'clips', len(manifest), 'size', sum(os.path.getsize(os.path.join(OUT, 'clips', f)) for f in os.listdir(os.path.join(OUT, 'clips')))//1024, 'KB')
