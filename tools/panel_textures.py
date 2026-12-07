"""Hand-built 16px panel textures for PrintCraft's plain machine surfaces: brushed sheet metal with a
raised rim, corner screws, seams and vents, in each block's own colour."""
import os, random, sys
from PIL import Image

OUT = sys.argv[1] + '/assets/printcraft/textures/block/'
N = 16

def clamp(v):
    return max(0, min(255, int(v)))

def tone(c, f):
    return tuple(clamp(v + (255 - v) * f) if f > 0 else clamp(v * (1 + f)) for v in c)

def panel(name, base, seed, rim=True, screws=True, seams=(), vents=None, brushed=True, accent=None):
    rnd = random.Random(seed)
    im = Image.new('RGBA', (N, N))
    px = im.load()
    for y in range(N):
        row = rnd.uniform(-0.03, 0.03) if brushed else 0  # brushed: streaks run across
        for x in range(N):
            c = tone(base, row + rnd.uniform(-0.035, 0.035))
            px[x, y] = c + (255,)
    if rim:
        for i in range(N):
            px[i, 0] = tone(base, 0.22) + (255,)
            px[0, i] = tone(base, 0.14) + (255,)
            px[i, N - 1] = tone(base, -0.42) + (255,)
            px[N - 1, i] = tone(base, -0.32) + (255,)
            px[i, 1] = tone(base, -0.18) + (255,) if 0 < i < N - 1 else px[i, 1]
            px[1, i] = tone(base, -0.12) + (255,) if 0 < i < N - 1 else px[1, i]
    for sy in seams:
        for x in range(2, N - 2):
            px[x, sy] = tone(base, -0.35) + (255,)
            px[x, sy + 1] = tone(base, 0.12) + (255,)
    if vents:
        y0, y1 = vents
        for y in range(y0, y1, 2):
            for x in range(4, N - 4):
                px[x, y] = tone(base, -0.55) + (255,)
                px[x, y + 1] = tone(base, 0.08) + (255,)
    if screws:
        for (x, y) in ((2, 2), (N - 3, 2), (2, N - 3), (N - 3, N - 3)):
            px[x, y] = tone(base, 0.45) + (255,)
            px[x + 1, y] = tone(base, -0.25) + (255,)
            px[x, y + 1] = tone(base, -0.25) + (255,)
            px[x + 1, y + 1] = tone(base, -0.45) + (255,)
    if accent:
        y, col = accent
        for x in range(1, N - 1):
            px[x, y] = col + (255,)
    im.save(OUT + name)

DARK = (52, 56, 64)
panel('machine_side.png', (88, 92, 100), 1, seams=(7,))
panel('machine_top.png', (96, 100, 108), 2, vents=(5, 11))
panel('generator_side.png', (78, 82, 90), 3)
panel('generator_top.png', (86, 90, 98), 4)
panel('battery_side.png', (62, 66, 74), 5, seams=(4, 10), accent=(14, (200, 120, 40)))
panel('battery_top.png', (70, 74, 82), 6, accent=(14, (200, 120, 40)))
panel('printer_dark.png', (40, 43, 50), 7, screws=False)
panel('pc_dark.png', (34, 37, 43), 8, screws=False, brushed=False)
panel('printer_metal.png', (190, 194, 200), 9, seams=(5, 10), screws=False)
panel('solar_side.png', (168, 172, 178), 10, seams=(7,))
panel('scanner_side.png', (178, 182, 188), 11, seams=(4,))
panel('area_scanner_side.png', (64, 68, 76), 12, seams=(4,))
panel('ams_top.png', (60, 64, 72), 13)
print('panels ok')

# Keep each block's own features (terminals, stripes, lights, fans, windows): copy any pixel of the
# original that stands out from its main colour onto the new panel.
from statistics import median
def keep_features(name, threshold=38):
    orig = Image.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'tex_originals', name)).convert('RGBA')
    orig = orig.crop((0, 0, orig.width, orig.width))
    new = Image.open(OUT + name).convert('RGBA')
    op, np_ = orig.load(), new.load()
    vals = [op[x, y] for y in range(N) for x in range(N)]
    med = tuple(median(v[i] for v in vals) for i in range(3))
    for y in range(N):
        for x in range(N):
            c = op[x, y]
            if sum(abs(c[i] - med[i]) for i in range(3)) > threshold:
                np_[x, y] = c
    new.save(OUT + name)

keep_features('generator_top.png', 18)
for n in ['machine_top.png', 'battery_side.png', 'battery_top.png', 'scanner_side.png',
          'area_scanner_side.png', 'ams_top.png', 'generator_side.png']:
    keep_features(n)
print('features kept')
