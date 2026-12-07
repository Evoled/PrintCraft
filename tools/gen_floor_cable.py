"""Generates the floor/wall/ceiling cable bundle: textures, pre-rotated piece models and the multipart blockstate."""
import json, os, random, copy, sys
from PIL import Image

ROOT = sys.argv[1]
A = ROOT + '/assets/printcraft/'
MD = A + 'models/block/floor_cable/'
random.seed(7)

# ------------------------------------------------------------------ texture: messier bundle
# rows (2px strips, as before): 0 dark jacket, 2 red, 4 grey, 6 white tie, 8 knot, 10 yellow tape,
# 12 blue wire, 14 frayed copper
def noisy(base, n):
    return tuple(max(0, min(255, c + random.randint(-n, n))) for c in base)
im = Image.new('RGBA', (16, 16))
rows = [((52, 55, 60), (34, 36, 40)), ((190, 50, 44), (150, 32, 30)), ((120, 124, 132), (92, 96, 104)),
        ((245, 245, 240), (225, 225, 220)), None, ((232, 196, 52), (196, 160, 30)), ((52, 104, 196), (36, 76, 150)),
        ((196, 122, 64), (150, 88, 44))]
for r, cols in enumerate(rows):
    for x in range(16):
        for dy in range(2):
            y = r * 2 + dy
            if cols is None:  # knot: twisted mix of the wires
                pal = [(150, 32, 30), (70, 30, 28), (40, 42, 46), (92, 96, 104), (30, 31, 34)]
                c = pal[(x + dy * 2 + random.randint(0, 1)) % len(pal)]
            else:
                c = cols[dy]
                # scuffs, dust and the odd nick in the jacket
                if random.random() < 0.08:
                    c = noisy(c, 14)
                if r in (0, 1, 2) and random.random() < 0.025:
                    c = (150, 140, 120)  # dust
                if r == 7 and random.random() < 0.3:
                    c = (230, 170, 100)  # bright copper strands
            im.putpixel((x, y), c + (255,))
im.save(A + 'textures/block/floor_cable.png')

# ------------------------------------------------------------------ pieces (local frame: lying on the floor)
def face_all(uv):
    return {f: {"uv": uv, "texture": "#t"} for f in ("north", "south", "east", "west", "up", "down")}

def box(f, t, row, rot=None):
    e = {"from": f, "to": t, "faces": face_all([0, row * 2, 16, row * 2 + 2])}
    if rot:
        e["rotation"] = rot
    return e

def load(name):
    return json.load(open(MD + name + '.json'))

# Clean pieces: nothing overlaps on a shared plane, so nothing flickers or pokes through.
# A bundle is a dark jacket (x 6..10, y 0..2) with a red wire lying on top (x 6.8..9.2, y 2..2.5).
# Arms run from the block edge to the hub square (z 0..6); their red runs on to 6.8, where the hub's
# own red patch starts. Decorations (ties, tape, loose wires) are always bigger or offset, never flush.
JACKET, RED, GREY, TIE, KNOT, TAPE, BLUE, COPPER = 0, 1, 2, 3, 4, 5, 6, 7
def base_arm():
    return [box([6, 0, 0], [10, 2, 6], JACKET), box([6.8, 2, 0], [9.2, 2.5, 6.8], RED)]
tie = box([5.7, 0, 2.0], [10.3, 2.9, 3.0], TIE)
tape = box([5.8, 0, 3.6], [10.2, 2.75, 5.0], TAPE)
grey_wire = box([9.6, 0, 0], [10.8, 1.2, 6], GREY)
blue_wire = box([5.2, 0, 0], [6.4, 1.0, 6], BLUE)
pieces = {
    "arm_plain": base_arm(),
    "arm_a": base_arm() + [tie],
    "arm_b": base_arm() + [grey_wire],
    "arm_c": base_arm() + [tape],
    "arm_d": base_arm() + [blue_wire],
    "arm_e": base_arm() + [tie, blue_wire],
    "arm_f": base_arm() + [grey_wire, tape],
    "hub": [box([6, 0, 6], [10, 2, 10], JACKET), box([6.8, 2, 6.8], [9.2, 2.5, 9.2], RED)],
    "knot": [box([5.4, 0, 5.4], [10.6, 3, 10.6], KNOT), box([5.05, 0.7, 5.05], [10.95, 1.8, 10.95], TIE)],
    # riser: the arm to the north edge, then straight up the wall above it
    "riser": base_arm() + [box([6, 2, 0], [10, 16, 2], JACKET), box([6.8, 2.5, 2], [9.2, 16, 2.5], RED),
                           box([5.7, 8, 0], [10.3, 9.2, 2.9], TIE)],
    # stem: straight up from the hub (to a boxed cable or a machine above)
    "stem": [box([6, 2, 6], [10, 16, 10], JACKET), box([6.8, 2.5, 10], [9.2, 16, 10.5], RED),
             box([5.7, 6, 5.7], [10.3, 7.2, 10.3], TIE)],
    # wrap: over an outside edge, onto the run on the next face of the same block
    "wrap": [box([6, 0, -2.5], [10, 2, 0], JACKET), box([6.8, 2, -2.5], [9.2, 2.5, 0], RED)],
    # coil: a loose loop when nothing's connected
    "coil": [box([4, 0, 4], [12, 1.6, 5.6], JACKET), box([4, 0, 10.4], [12, 1.6, 12], JACKET),
             box([4, 0, 5.6], [5.6, 1.6, 10.4], JACKET), box([10.4, 0, 5.6], [12, 1.6, 10.4], JACKET),
             box([4.6, 1.6, 4.4], [11.4, 2.1, 5.2], RED), box([3.6, 0, 7.0], [6.0, 2.2, 8.4], TIE)],
}

def rot_pt(x, z, r):
    for _ in range(r // 90):
        x, z = 16 - z, x
    return x, z

def rotate(elements, r):
    out = []
    for e in elements:
        e = copy.deepcopy(e)
        x0, z0 = rot_pt(e["from"][0], e["from"][2], r)
        x1, z1 = rot_pt(e["to"][0], e["to"][2], r)
        e["from"] = [round(min(x0, x1), 4), e["from"][1], round(min(z0, z1), 4)]
        e["to"] = [round(max(x0, x1), 4), e["to"][1], round(max(z0, z1), 4)]
        for fname in ("up", "down"):
            f = e["faces"].get(fname)
            if f is not None and r:
                turn = r if fname == "up" else (360 - r) % 360
                f["rotation"] = (f.get("rotation", 0) + turn) % 360
        if "rotation" in e:
            ox, oz = rot_pt(e["rotation"]["origin"][0], e["rotation"]["origin"][2], r)
            e["rotation"]["origin"] = [round(ox, 4), e["rotation"]["origin"][1], round(oz, 4)]
        fix_uv(e)
        out.append(e)
    return out

def fix_uv(e):
    """UVs that fit each face: the 2px wire strip runs along the face's long side at 1 texel per
    pixel, instead of the whole 16px strip squeezed or stretched onto every face (that's what made
    the sides shimmer)."""
    f, t = e["from"], e["to"]
    dx, dy, dz = t[0] - f[0], t[1] - f[1], t[2] - f[2]
    dims = {"north": (dx, dy), "south": (dx, dy), "east": (dz, dy), "west": (dz, dy), "up": (dx, dz), "down": (dx, dz)}
    for name, face in e["faces"].items():
        row = int(face["uv"][1]) // 2
        h, v = dims[name]
        length = max(1.0, min(16.0, max(h, v)))
        face["uv"] = [0, row * 2, round(length, 3), row * 2 + 2]
        face.pop("rotation", None)
        if v > h:
            face["rotation"] = 90

tex = {"t": "printcraft:block/floor_cable", "particle": "printcraft:block/floor_cable"}
for name, els in pieces.items():
    for r in (0, 90, 180, 270):
        json.dump({"textures": tex, "elements": rotate(els, r)}, open(MD + f"{name}_r{r}.json", "w"), indent=1)

# ------------------------------------------------------------------ face rotations
# MC applies the variant's x rotation, then y. x=270 turns the floor model onto the north wall.
FACE_ROT = {"down": (0, 0), "up": (180, 0), "north": (270, 0), "east": (270, 90), "south": (270, 180), "west": (270, 270)}
VEC = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
NAME = {v: k for k, v in VEC.items()}

def mc_rot(v, x, y):
    import math
    a = math.radians(-x)
    vx, vy, vz = v
    vy, vz = vy * math.cos(a) - vz * math.sin(a), vy * math.sin(a) + vz * math.cos(a)
    b = math.radians(-y)
    vx, vz = vx * math.cos(b) + vz * math.sin(b), -vx * math.sin(b) + vz * math.cos(b)
    return NAME[(round(vx), round(vy), round(vz))]

KEYS = ["n", "e", "s", "w"]
LROT = {"n": 0, "e": 90, "s": 180, "w": 270}
ON = "side|wrap"

parts = []
for face, (fx, fy) in FACE_ROT.items():
    assert mc_rot(VEC["down"], fx, fy) == face, face
    def apply(model, w=1):
        a = {"model": f"printcraft:block/floor_cable/{model}"}
        if fx: a["x"] = fx
        if fy: a["y"] = fy
        if w != 1: a["weight"] = w
        return a
    combos = [{k: bool(m >> i & 1) for i, k in enumerate(KEYS)} for m in range(16)]
    def when(ons):
        return {"OR": [dict({"face": face}, **{k: (ON if c[k] else "none") for k in KEYS}) for c in ons]}
    def is_corner(c):
        t = [k for k in KEYS if c[k]]
        return len(t) == 2 and KEYS.index(t[1]) - KEYS.index(t[0]) in (1, 3)
    for k in KEYS:
        r = LROT[k]
        parts.append({"when": {"face": face, k: ON},
                      "apply": [apply(f"arm_plain_r{r}", 3), apply(f"arm_a_r{r}", 3), apply(f"arm_b_r{r}", 2),
                                apply(f"arm_c_r{r}", 2), apply(f"arm_d_r{r}", 2), apply(f"arm_e_r{r}", 1),
                                apply(f"arm_f_r{r}", 1)]})
        parts.append({"when": {"face": face, k: "wrap"}, "apply": apply(f"wrap_r{r}")})
        parts.append({"when": {"face": face, "bend": k}, "apply": apply(f"riser_r{r}")})
    # the hub joins everything in the middle: straight runs, square corners, tees and crosses
    parts.append({"when": {"OR": [{"face": face, k: ON} for k in KEYS] + [{"face": face, "bend": "n|e|s|w|stem"}]},
                  "apply": apply("hub_r0")})
    # a knot where a run ends or splits
    knots = [c for c in combos if sum(c.values()) in (1, 3, 4)]
    parts.append({"when": when(knots), "apply": [apply(f"knot_r{r}") for r in (0, 90, 180, 270)]})
    parts.append({"when": dict({"face": face, "bend": "none"}, **{k: "none" for k in KEYS}),
                  "apply": [apply(f"coil_r{r}") for r in (0, 90, 180, 270)]})
    parts.append({"when": {"face": face, "bend": "stem"}, "apply": apply("stem_r0")})

json.dump({"multipart": parts}, open(A + 'blockstates/floor_cable.json', 'w'), indent=1)
print("parts", len(parts))
