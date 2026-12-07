"""Item textures for the big printers' parts and printed parts (16x16, matching the mod's style)."""
import sys
from PIL import Image
OUT = sys.argv[1] + '/assets/printcraft/textures/item/'
_ = None

def draw(rows, pal, name):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != '.':
                im.putpixel((x, y), pal[ch] + (255,))
    im.save(OUT + name + '.png')

# palette letters
P = {
    'k': (24, 26, 30), 'd': (52, 56, 64), 'g': (96, 102, 112), 'l': (150, 156, 166), 'w': (214, 218, 224),
    'b': (186, 140, 56), 'B': (226, 184, 86), 'o': (120, 86, 30),       # brass
    'r': (204, 52, 44), 'R': (240, 96, 70),                             # red sock / wires
    's': (120, 130, 146), 'S': (172, 182, 198), 't': (82, 90, 104),     # steel
    'a': (232, 137, 43), 'A': (250, 178, 96), 'm': (176, 96, 24),       # orange printed plastic
    'y': (240, 196, 40), 'n': (70, 58, 76), 'N': (104, 90, 112), 'c': (60, 200, 230),
}

# High-Flow Hotend (Delta XL): finned sink, ducted fan, tall volcano block in a red sock, long nozzle
draw([
    "....kkkkkkk.....",
    "....dgggggd.....",
    "....kkkkkkk.....",
    "....dgggggd.....",
    "...akkkkkkka....",
    "..aAdgggggdAa...",
    "..aakkkkkkkaa...",
    "...a.lwwwl.a....",
    ".....rRRRr......",
    ".....rrRrr..rR..",
    ".....rRRRr.r....",
    ".....rrrrrr.....",
    "......bBBb......",
    "......bBBb......",
    ".......Bb.......",
    ".......o........",
], P, 'high_flow_hotend')

# Gantry Hotend (Large-Format): a big block with hazard stripes, huge heater, 2 mm nozzle mount
draw([
    "...kkkkkkkkkk...",
    "...dggggggggd...",
    "...kkkkkkkkkk...",
    "...dggggggggd...",
    "..ykkykkykkykk..",
    "..kyykkyykkyyk..",
    "..ddddddddddd...",
    "...lwwwwwwwwl...",
    "..rrRRRRRRRRrr..",
    "..rRRRRRRRRRRr.R",
    "..rrRRRRRRRRrrR.",
    "..rrrrrrrrrrrr..",
    ".....bBBBBb.....",
    ".....bBBBBb.....",
    "......bBBb......",
    ".......oo.......",
], P, 'gantry_hotend')

nozzle = [
    "................",
    "...bbbbbbbbbb...",
    "..bBBBBBBBBBBb..",
    "..bBBbBBbBBbBb..",
    "..bbbbbbbbbbbb..",
    "...rrrrrrrrrr...",
    "...rRRRRRRRRr...",
    "....bBBBBBBb....",
    "....bBBBBBBb....",
    ".....bBBBBb.....",
    ".....bBBBBb.....",
    "......bBBb......",
    "......bBBb......",
    ".......bb.......",
    ".......oo.......",
    "................",
]
draw(nozzle, P, 'gantry_nozzle')
steel = dict(P)
steel['b'], steel['B'], steel['o'] = P['t'], P['s'], P['k']
hardened = [r for r in nozzle]
hardened[0] = "..cc............"
draw(hardened, steel, 'hardened_gantry_nozzle')

# Printed Fan Duct: an orange shroud with a round fan hole and the outlet ring
draw([
    "................",
    "..aaaaaaaaaaaa..",
    "..aAAAAAAAAAAa..",
    "..aAAmmmmmmAAa..",
    "..aAmk....kmAa..",
    "..aAm......mAa..",
    "..aAm......mAa..",
    "..aAmk....kmAa..",
    "..aAAmmmmmmAAa..",
    "..aAAAAAAAAAAa..",
    "..maaaaaaaaaam..",
    "...maa....aam...",
    "....maa..aam....",
    ".....mammam.....",
    "......mmmm......",
    "................",
], P, 'printed_fan_duct')

# Printed Gantry Bracket: an orange L bracket with ribs and bolt holes
draw([
    "................",
    "..aaaa..........",
    "..aAAa..........",
    "..aAka..........",
    "..aAAa..........",
    "..aAAaa.........",
    "..aAkaAa........",
    "..aAAaAAa.......",
    "..aAAaAAAa......",
    "..aAAaAAAAa.....",
    "..aAAaaaaaaaaa..",
    "..aAAAAAAAAAAAm.",
    "..aAAkAAAAAkAAm.",
    "..aAAAAAAAAAAAm.",
    "..mmmmmmmmmmmmm.",
    "................",
], P, 'printed_gantry_bracket')

# Reinforced Alloy: a dark netherite-and-steel ingot with a bright steel band
draw([
    "................",
    "................",
    "................",
    "................",
    "......kkkkkkkk..",
    ".....kNNNNNNSk..",
    "....knNNSSNNNk..",
    "...knnNSSSNNkk..",
    "..knnnSSSnnnk...",
    "..knnSSSnnnnk...",
    "..knSSSnnnnk....",
    "..kkkkkkkkkk....",
    "................",
    "................",
    "................",
    "................",
], P, 'reinforced_alloy')
print('ok')

# Printed Structure: a small stepped build of orange printed blocks on a crate base
draw([
    "................",
    "......aaaa......",
    "......aAAa......",
    "......aAAm......",
    "...aaaaaaaaaa...",
    "...aAAaAAaAAa...",
    "...aAAaAAaAAm...",
    "...ammammamm....",
    "..oooooooooooo..",
    "..oBBBBBBBBBBo..",
    "..oBooBBBBooBo..",
    "..oBBBBBBBBBBo..",
    "..oooooooooooo..",
    "................",
    "................",
    "................",
], P, 'printed_structure')

# Gantry Monitor: a screen on a pole with a yellow bezel corner and ports
draw([
    "................",
    ".kkkkkkkkkkkkkk.",
    ".kccccccccccccdk",
    ".kcwwwccccccccdk",
    ".kcccccrrrcccc.k",
    ".kccccrRRRrccc.k",
    ".kcgggggggggcc.k",
    ".kkkkkkkkkkkkkk.",
    "...kBk.kBk.kBk..",
    "......kddk......",
    "......kddk......",
    "......kddk......",
    "....kkkkkkkk....",
    "....dddddddd....",
    "................",
    "................",
], P, 'gantry_monitor')

# Printer Link: a small green circuit card with an antenna
draw([
    "...........l....",
    "..........lw....",
    ".........lw.....",
    "........kl......",
    "...kkkkkkkkkk...",
    "...kGGGGGGGGk...",
    "...kGddddGGGk...",
    "...kGdccdGyGk...",
    "...kGddddGGGk...",
    "...kGGGGGGGGk...",
    "...kkkkkkkkkk...",
    "....B.B.B.B.....",
    "................",
    "................",
    "................",
    "................",
], dict(P, G=(46, 120, 70)), 'printer_link')
print('ok2')

# PrintCraft Phone: a dark handset with a blue screen and an orange logo
draw([
    "................",
    ".....kkkkkk.....",
    "....kddkkddk....",
    "....kccccccdk...",
    "....kcwcccc.k...",
    "....kccaacc.k...",
    "....kcaAAac.k...",
    "....kccaacc.k...",
    "....kcgggcc.k...",
    "....kccccccdk...",
    "....kccccccdk...",
    "....kdddddddk...",
    "....kddkkdddk...",
    ".....kkkkkkk....",
    "................",
    "................",
], P, 'print_phone')
print('ok3')

# PrintCraft Antenna: a whip antenna on a small base with a red tip
draw([
    "..........rR....",
    "..........Rr....",
    ".........kd.....",
    "........kd......",
    ".......kd.......",
    "......kd........",
    ".....kd.........",
    "....kd..........",
    "...kdd..........",
    "..kkkkkk........",
    "..kggggk........",
    "..kgccgk........",
    "..kggggk........",
    "..kkkkkk........",
    "................",
    "................",
], P, 'print_antenna')
print('ok4')
