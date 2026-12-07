"""LabPBR 1.3 maps for PrintCraft, read by shader packs on Iris / OptiFine (ignored without shaders):

  <name>_s.png  R smoothness, G F0 or metal id (230 iron, 231 gold, 232 aluminium, 234 copper,
                255 = metal using its own colour, <=229 non-metal F0), B porosity, A emission (255 = none)
  <name>_n.png  RG normal (DirectX), B ambient occlusion (255 = none), A height (255 = flat)

Metal parts look like metal, plastic like plastic, glass and screens like glass, and lights, screens,
heaters and fire glow."""
import colorsys, os, sys
from PIL import Image

ROOT = sys.argv[1] + '/assets/printcraft/textures/'
IRON, GOLD, ALU, COPPER, OWN = 230, 231, 232, 234, 255
DIELECTRIC = 10  # F0 0.04: plastic, paint, glass, rubber

def hsv(c):
    return colorsys.rgb_to_hsv(c[0] / 255, c[1] / 255, c[2] / 255)

def lum(c):
    return (0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]) / 255

# ---------------------------------------------------------------- materials, per texture

GLOWING = {'uv_lamp_tube', 'printer_screen', 'screen_slicer', 'generator_front_on', 'filament_dryer_front_on', 'filament_dryer_quad_front_on',
           'filament_extruder_front_on', 'grinder_front_on', 'scanner_head', 'area_scanner_column', 'area_scanner_top',
           'battery_front_0', 'battery_front_1', 'battery_front_2', 'battery_front_3', 'battery_front_4',
           'creative_battery_front', 'pc_tower', 'pc_keys', 'solar_top'}
PLASTIC = {'pc_dark', 'printer_dark', 'pc_keys', 'pc_tower', 'ams_side', 'ams_top', 'printer_plate', 'printed_model',
           'creative_battery_front', 'creative_battery_side'}
ALUMINIUM = {'printer_metal', 'solar_side', 'scanner_side', 'scanner_top', 'area_scanner_side'}
GLASSY = {'printer_glass', 'printer_screen', 'screen_slicer', 'solar_top'}
RUBBER = {'floor_cable', 'power_cable', 'power_cable_end'}

def block_material(name, c, x, y, w):
    """(smoothness, f0/metal id, porosity, emission 0..1) for one pixel of a block texture."""
    h, s, v = hsv(c)
    L = lum(c)
    glow = 0.0
    if name in GLOWING and s > 0.35 and v > 0.5:
        glow = 0.55 + 0.4 * v
    elif name in GLOWING and name in GLASSY and L > 0.35:
        glow = 0.45 * L
    elif s > 0.55 and v > 0.7 and 0.22 < h < 0.6:
        glow = 0.6  # small green / cyan status lights on any machine
    if name in GLASSY:
        return 240, DIELECTRIC, 0, glow
    if name in RUBBER:
        if 0.02 < h < 0.11 and s > 0.4 and v > 0.45:
            return 175, COPPER, 0, 0  # bare copper strands
        return 55 if L < 0.35 else 110, DIELECTRIC, 20, 0
    if name in PLASTIC:
        return 125 if L > 0.15 else 95, DIELECTRIC, 0, glow
    if 0.02 < h < 0.11 and s > 0.45 and v > 0.45 and name not in {'creative_battery_side'}:
        return 170, COPPER, 0, glow  # copper trim
    if s > 0.3:
        return 150, DIELECTRIC, 0, glow  # paint, labels, coloured panels
    if L < 0.2:
        return 70, DIELECTRIC, 10, glow  # rubber, dark plastic, holes
    if name in ALUMINIUM:
        return 205, ALU, 0, glow
    # bare and brushed steel: brighter = more polished
    return int(120 + 80 * L), IRON, 0, glow

PRINTED = {0: (140, DIELECTRIC), 1: (165, DIELECTRIC), 2: (235, DIELECTRIC), 3: (55, DIELECTRIC), 4: (175, OWN),
           5: (120, DIELECTRIC), 6: (110, DIELECTRIC), 7: (70, DIELECTRIC)}

def printed_material(finish, c, x, y, w):
    sm, f0 = PRINTED[finish]
    if finish == 5 and lum(c) > 0.97:
        return 230, OWN, 0, 0  # mica glitter
    return sm, f0, 0, 0

def finishes_material(c, x, y, w):
    tile = x // 16
    if tile < 8:
        return printed_material(tile, c, x % 16, y, 16)
    if tile == 8:
        return 200, OWN, 0, 0      # machine hardware: bright metal (rails, rods, frames)
    if tile == 9:
        return 120, DIELECTRIC, 0, 0  # dark machine parts: powder-coat, rubber, plastic
    if tile == 10:
        return 200, DIELECTRIC, 0, 0.9  # lights and screens
    return 140, DIELECTRIC, 0, 0

ITEM_METAL = ('nozzle', 'hotend', 'ingot', 'alloy', 'scraper', 'flash_drive', 'antenna', 'gantry_monitor')

def item_material(name, c, x, y, w):
    h, s, v = hsv(c)
    L = lum(c)
    if 'nozzle' in name and 'hardened' not in name and 0.06 < h < 0.18 and s > 0.3:
        return 215, OWN, 0, 0      # brass
    if 0.02 < h < 0.11 and s > 0.45 and v > 0.45:
        return 180, COPPER, 0, 0
    if s < 0.25 and 0.25 < L < 0.95:
        return int(140 + 70 * L), IRON, 0, 0
    if s > 0.5 and v > 0.75 and ('phone' in name or 'monitor' in name or 'link' in name or 'antenna' in name):
        return 220, DIELECTRIC, 0, 0.7  # screens and LEDs
    return 120, DIELECTRIC, 0, 0

# ---------------------------------------------------------------- writing

def write_maps(path, material, strength=2.0):
    im = Image.open(path).convert('RGBA')
    w, h = im.size
    px = im.load()
    spec = Image.new('RGBA', (w, h))
    norm = Image.new('RGBA', (w, h))
    sp, nm = spec.load(), norm.load()
    frame = w  # animated strips: neighbours stay within a frame
    def height(x, y):
        x = min(w - 1, max(0, x))
        yy = min(h - 1, max(0, y))
        if yy // frame != y // frame if 0 <= y < h else False:
            yy = y
        c = px[x, min(h - 1, max(0, yy))]
        return lum(c) if c[3] else 0.0
    for y in range(h):
        for x in range(w):
            c = px[x, y]
            if c[3] == 0:
                sp[x, y] = (0, 0, 0, 255)
                nm[x, y] = (128, 128, 255, 255)
                continue
            sm, f0, por, glow = material(c, x, y, w)
            sp[x, y] = (max(0, min(255, sm)), f0, por, 255 if glow <= 0 else max(1, min(254, int(254 * glow))))
            # normals from brightness (darker reads as lower), DirectX: green points down the image
            dx = (height(x + 1, y) - height(x - 1, y)) * strength
            dy = (height(x, y + 1) - height(x, y - 1)) * strength
            nx, ny, nz = -dx, -dy, 1.0
            n = (nx * nx + ny * ny + nz * nz) ** 0.5
            nx, ny, nz = nx / n, ny / n, nz / n
            ao = 255 - int(max(0.0, 0.25 - lum(c)) * 220)  # dark crevices a touch occluded
            nm[x, y] = (int((nx * 0.5 + 0.5) * 255), int((ny * 0.5 + 0.5) * 255), max(0, ao), 255)
    base = path[:-4]
    spec.save(base + '_s.png')
    norm.save(base + '_n.png')
    # animated textures share the base texture's .mcmeta so the maps animate in step
    if os.path.exists(path + '.mcmeta'):
        for suf in ('_s', '_n'):
            with open(path + '.mcmeta') as a, open(base + suf + '.png.mcmeta', 'w') as b:
                b.write(a.read())

count = 0
bdir = ROOT + 'block/'
for n in sorted(os.listdir(bdir)):
    if not n.endswith('.png') or n.endswith('_s.png') or n.endswith('_n.png'):
        continue
    name = n[:-4]
    if name.startswith('printed_') and name[8:9].isdigit():
        finish = int(name[8])
        write_maps(bdir + n, lambda c, x, y, w, f=finish: printed_material(f, c, x, y, w), strength=3.0)
    else:
        write_maps(bdir + n, lambda c, x, y, w, nm=name: block_material(nm, c, x, y, w), strength=1.8)
    count += 1
write_maps(ROOT + 'misc/finishes.png', finishes_material, strength=2.5)
count += 1
idir = ROOT + 'item/'
for n in sorted(os.listdir(idir)):
    if n.endswith('.png') and not n.endswith(('_s.png', '_n.png')) and any(k in n for k in ITEM_METAL):
        write_maps(idir + n, lambda c, x, y, w, nm=n: item_material(nm, c, x, y, w), strength=1.5)
        count += 1
print('pbr maps for', count, 'textures')
