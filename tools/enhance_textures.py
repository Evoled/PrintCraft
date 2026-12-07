"""A detail pass over PrintCraft's 16px block textures (from the untouched originals in tex_backup):
a soft bevel round each face, worn edges, screws in plain corners, and fine grain on flat areas, so
blocks read as machined panels instead of flat colour. Textures that are data (the cable strip,
accent tints, glass, screens) are left alone."""
import os, random, sys
from PIL import Image

SRC = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'tex_originals') + os.sep
OUT = sys.argv[1] + '/assets/printcraft/textures/block/'
SKIP = {'floor_cable.png', 'delta_accent.png', 'delta_xl_accent.png', 'printer_glass.png', 'printer_screen.png',
        'screen_slicer.png', 'printed_model.png', 'power_cable.png', 'power_cable_end.png', 'printer_plate.png',
        'large_printer_frame.png'}
NO_SCREWS = {'pc_keys.png', 'solar_top.png', 'scanner_top.png', 'area_scanner_top.png', 'basic_printer_frame.png',
             'pro_printer_frame.png', 'industrial_printer_frame.png', 'toolchanger_printer_frame.png'}

def shade(c, f):
    r, g, b, a = c
    if f >= 0:
        return (int(r + (255 - r) * f), int(g + (255 - g) * f), int(b + (255 - b) * f), a)
    return (int(r * (1 + f)), int(g * (1 + f)), int(b * (1 + f)), a)

def flat(px, x, y, w, h):
    c = px[x, y]
    n = 0
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        xx, yy = x + dx, y + dy
        if 0 <= xx < w and 0 <= yy < h and px[xx, yy] == c:
            n += 1
    return n >= 3

def enhance(name):
    im = Image.open(SRC + name).convert('RGBA')
    w, h = im.size
    frames = h // w if h > w and h % w == 0 else 1
    src = im.load()
    out = im.copy()
    px = out.load()
    rnd = random.Random(name)
    for fr in range(frames):
        oy = fr * w
        S = w
        # fine grain on flat areas
        for y in range(S):
            for x in range(S):
                if src[x, oy + y][3] == 0:
                    continue
                if flat(src, x, oy + y, w, h):
                    px[x, oy + y] = shade(src[x, oy + y], rnd.uniform(-0.05, 0.05))
        # bevel: light top-left, dark bottom-right
        for i in range(S):
            for (x, y, f) in ((i, 0, 0.16), (0, i, 0.10), (i, S - 1, -0.28), (S - 1, i, -0.20)):
                c = px[x, oy + y]
                if c[3]:
                    px[x, oy + y] = shade(c, f)
        # worn corners
        for (x, y) in ((0, 0), (S - 1, 0), (0, S - 1), (S - 1, S - 1)):
            c = px[x, oy + y]
            if c[3]:
                px[x, oy + y] = shade(c, -0.12)
        # screws in corners that are plain panel
        if name not in NO_SCREWS:
            for (x, y) in ((1, 1), (S - 2, 1), (1, S - 2), (S - 2, S - 2)):
                if src[x, oy + y][3] and flat(src, x, oy + y, w, h):
                    base = src[x, oy + y]
                    px[x, oy + y] = shade(base, 0.32)
                    xx, yy = x + (1 if x < S // 2 else -1), y + (1 if y < S // 2 else -1)
                    px[xx, oy + yy] = shade(src[xx, oy + yy], -0.22)
    out.save(OUT + name)

done = 0
for n in sorted(os.listdir(SRC)):
    if n.endswith('.png') and n not in SKIP and not n.startswith('printed_'):
        enhance(n)
        done += 1
print('enhanced', done)
