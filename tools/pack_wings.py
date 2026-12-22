"""Packs tools/demon_wings.bbmodel (Blockbench) for the game.

python tools/pack_wings.py

Writes wings/demon.mesh, wings/demon.png and the constants of the skeleton in shaders/core/demon.vsh.
The texture "shape" is what the game reads: red is the way to the free edge, green the light and the veins, alpha the outline.
The model is one wing for the right side of somebody seen from behind: x outwards, y up, z backwards.
"""
import base64, json, pathlib, re, struct
import numpy as np

HERE = pathlib.Path(__file__).parent
ASSETS = HERE.parent / "src/main/resources/assets/nova_visuals"
model = json.loads((HERE / "demon_wings.bbmodel").read_text(encoding="utf-8"))
HARMONICS = 4

# ---- Skeleton. Parents come before their children.
groups = {g["uuid"]: g for g in model["groups"]}
elements = {e["uuid"]: e for e in model["elements"]}
bones, parent, owner = [], [], {}
def walk(nodes, above):
    for node in nodes:
        if isinstance(node, str):
            owner[node] = above
            continue
        at = len(bones)
        bones.append(groups[node["uuid"]])
        parent.append(above)
        walk(node["children"], at)
walk(model["outliner"], -1)
index = {b["name"]: i for i, b in enumerate(bones)}

# ---- Bones as lines: the centers of both ends of every box.
def points(mesh):
    names = list(mesh["vertices"])
    return names, np.array([np.add(mesh["vertices"][n], mesh["origin"]) for n in names])
lines, joints = {}, {}
for uuid, mesh in elements.items():
    if mesh["name"].startswith("membrane"): continue
    names, p = points(mesh)
    kind = mesh["name"].rsplit("_", 1)[0]
    a, b = p[:4].mean(0), p[4:].mean(0)
    lines.setdefault(kind, []).append((a, b, owner[uuid], np.linalg.norm(p[0, :2] - p[1, :2]) / 2))
    for end in (a, b): joints.setdefault(kind, []).append((end, owner[uuid]))
def near(p, kind):
    best = None
    for a, b, bone, half in lines[kind]:
        way = (b - a)[:2]
        t = np.clip((p[:2] - a[:2]) @ way / (way @ way), 0, 1)
        d = np.linalg.norm(p[:2] - a[:2] - way * t)
        if best is None or d < best[0] - 1e-9: best = (d, bone, half)
    return best
HELD = {"membrane_upper": ("upper", "middle"), "membrane_middle": ("middle", "lower", "spine"), "membrane_lower": ("lower", "spine")}

# ---- Vertices: position and side, texture place, slack, distance to a bone, four bones and their weights,
# the lean of the resting skin, and where its slack grows.
size = model["resolution"]["width"], model["resolution"]["height"]
corners = []
for uuid, mesh in elements.items():
    names, p = points(mesh)
    kind = mesh["name"].rsplit("_", 1)[0]
    data, weight = {}, {}
    for name, q in zip(names, p):
        if mesh["name"] in HELD:
            held = [near(q, k) for k in HELD[mesh["name"]]]
            w = np.array([1 / (h[0] + .05) ** 1.5 for h in held])
            pairs = [(h[1], v) for h, v in zip(held, w / w.sum())]
            gap = min(h[0] - h[2] for h in held)
            slack = np.clip((gap + .3) / 5, 0, 1)
            slack = slack * slack * (3 - 2 * slack)
        else:
            # Where two boxes of one bone chain meet, both ends follow both, so the joint stays closed.
            end = p[:4].mean(0) if names.index(name) < 4 else p[4:].mean(0)
            meet = sorted({b for e, b in joints[kind] if np.linalg.norm(e - end) < .01})
            tip = 0
            if kind != "spine":
                # Claws take the color of the edge: 9 is plain bone, 10 the very end.
                chain = lines[kind]
                way = np.cumsum([0] + [np.linalg.norm(b - a) for a, b, _, _ in chain])
                here = min(range(len(way)), key=lambda i: np.linalg.norm((chain[i][0] if i < len(chain) else chain[-1][1]) - end))
                tip = np.clip((way[here] - way[1]) / (way[-1] - way[1]), 0, 1)
            pairs, gap, slack = [(b, 1 / len(meet)) for b in meet], 9 + tip, 0
        total = {}
        for b, v in pairs: total[b] = total.get(b, 0) + v
        pairs = list(total.items()) + [(0, 0)] * (4 - len(total))
        data[name] = (q, slack, gap, [b for b, _ in pairs], [v for _, v in pairs])
    # The skin is lit as one smooth surface. Slack becomes a bulge when the air fills it, so its slope is needed too.
    lean = {n: np.zeros(4) for n in names}
    if mesh["name"] in HELD:
        for face in mesh["faces"].values():
            v = face["vertices"]
            for tri in (v[:3], (v[2], v[3], v[0])):
                a, b, c = (data[n][0] for n in tri)
                flat = np.array([(b - a)[:2], (c - a)[:2]])
                area = abs(np.linalg.det(flat))
                if area < 1e-6: continue
                rise = np.linalg.solve(flat, [(b - a)[2], (c - a)[2]])
                slope = np.linalg.solve(flat, [data[tri[1]][1] - data[tri[0]][1], data[tri[2]][1] - data[tri[0]][1]])
                for n in tri: lean[n] += area * np.array([*rise, *slope])
                for n in tri: weight[n] = weight.get(n, 0) + area
        for n in names: lean[n] /= max(weight.get(n, 0), 1e-9)
    for face in mesh["faces"].values():
        for c in (0, 1, 2, 2, 3, 0):
            name = face["vertices"][c]
            q, slack, gap, b, v = data[name]
            uv = face["uv"][name]
            corners.append((*q, uv[0] / size[0], uv[1] / size[1], slack, gap, *b, *v, *lean[name]))
out = bytearray()
for side in (1, -1):
    for c in corners: out += struct.pack("<20f", *c[:3], side, *c[3:])
(ASSETS / "wings/demon.mesh").write_bytes(out)
(ASSETS / "wings/demon.png").write_bytes(base64.b64decode(next(t for t in model["textures"] if t["name"].startswith("shape"))["source"].split(",", 1)[1]))

# ---- One beat. Every hinge becomes a middle position and a few waves, which the strength slider scales.
flap = model["animations"][0]
def curve(keys, t):
    """Catmull-Rom like in Blockbench, closed into a loop."""
    n, length = len(keys), flap["length"]
    i = max(k for k in range(n) if keys[k][0] <= t + 1e-9)
    at = lambda k: keys[k % n][0] + length * (k // n)
    a, b, c, d = (keys[k % n][1] for k in (i - 1, i, i + 1, i + 2))
    s = (t - at(i)) / (at(i + 1) - at(i))
    return .5 * (2 * b + (c - a) * s + (2 * a - 5 * b + 4 * c - d) * s * s + (3 * b - a - 3 * c + d) * s ** 3)
def waves(keys):
    phase = np.arange(256) / 256
    values = np.array([curve(keys, p * flap["length"]) for p in phase])
    basis = [np.ones(256)]
    for h in range(1, HARMONICS + 1): basis += [np.cos(2 * np.pi * h * phase), np.sin(2 * np.pi * h * phase)]
    return np.linalg.lstsq(np.array(basis).T, values, rcond=None)[0]
rows = []
for bone in bones:
    keys = flap["animators"].get(bone["uuid"], {}).get("keyframes", [])
    keys = sorted((k["time"], np.array([float(k["data_points"][0][a]) for a in "xyz"])) for k in keys) if keys else []
    keys = [k for k in keys if k[0] < flap["length"] - 1e-6]
    rows += list(np.radians(waves(keys))) if keys else [np.zeros(3)] * (1 + 2 * HARMONICS)
# The air fills the membrane against the stroke. Units of the model.
AIR = [(0, .6), (.12, 2.6), (.26, 3.8), (.4, 2.4), (.5, .1), (.62, -1.7), (.76, -2.4), (.9, -1.1)]
air = waves([(t * flap["length"], np.array([v])) for t, v in AIR])[:, 0]

number = lambda v: re.sub(r"^(-?)0\.", r"\1.", f"{v:.4f}".rstrip("0")) if abs(v) > 5e-5 else "0."
vec = lambda v: "vec3(" + ",".join(map(number, v)) + ")"
def table(kind, name, items, per):
    text = [", ".join(items[i:i + per]) for i in range(0, len(items), per)]
    return f"const {kind} {name}[{len(items)}]={kind}[](\n    " + ",\n    ".join(text) + ");"
constants = "\n".join([
    f"const int BONES={len(bones)};",
    f"const int PARENT[BONES]=int[]({','.join(map(str, parent))});",
    "const vec3 HINGE[BONES]=vec3[](" + ", ".join(vec(b["origin"]) for b in bones) + ");",
    "// Per bone: the middle, then cosine and sine of four waves.",
    table("vec3", "BEAT", [vec(r) for r in rows], 9),
    f"const float AIR[{len(air)}]=float[](" + ",".join(map(number, air)) + ");"])
shader = ASSETS / "shaders/core/demon.vsh"
text = shader.read_text(encoding="utf-8")
text = re.sub(r"(// <pack_wings\.py>\n).*?(// </pack_wings\.py>)", lambda m: m[1] + constants + "\n" + m[2], text, flags=re.S)
shader.write_text(text, encoding="utf-8", newline="\n")
print(len(bones), "bones,", len(corners) * 2, "vertices,", len(out), "bytes")
