"""3D PrintCraft Phone: textures (front with lit screen, back with camera, edges), their LabPBR maps
(screen emissive under shaders) and the item model, held up in front of you like a real phone."""
import json, sys
from PIL import Image

ROOT = sys.argv[1] + '/assets/printcraft/'
T = ROOT + 'textures/item/'
# The phone face is 12 x 22 px (6 x 11 model units) drawn at (10, 5) of a 32 px texture,
# so the model's uv [5, 2.5, 11, 13.5] lands on it exactly.
OX, OY, W, H = 10, 5, 12, 22

BODY = (34, 37, 44)
BEZEL = (14, 15, 19)
EDGE = (88, 94, 106)

def canvas():
    return Image.new('RGBA', (32, 32), (0, 0, 0, 0))

def spec_canvas():
    return Image.new('RGBA', (32, 32), (0, 0, 0, 255))

def flat_normal():
    return Image.new('RGBA', (32, 32), (128, 128, 255, 255))

front, fs = canvas(), spec_canvas()
fp, sp = front.load(), fs.load()
screen = set()
for y in range(H):
    for x in range(W):
        X, Y = OX + x, OY + y
        edge = x in (0, W - 1) or y in (0, H - 1)
        c = EDGE if edge else BEZEL
        s = (215, 10, 0, 255)                      # glossy glass bezel
        if 1 <= x <= W - 2 and 2 <= y <= H - 3:   # screen area 10 x 18
            sx, sy = x - 1, y - 2
            c = (20, 42, 66)                       # screen background
            if sy == 0:
                c = (12, 26, 44)                   # status bar
                if sx in (1, 2):
                    c = (200, 220, 240)            # clock
                if sx in (7, 8):
                    c = (90, 230, 140)             # battery
            elif 3 <= sy <= 9 and 2 <= sx <= 7:    # printer icon
                if sy == 3 or sx in (2, 7):
                    c = (240, 150, 50)             # orange frame
                elif sy == 5 and 3 <= sx <= 6:
                    c = (220, 225, 235)            # gantry
                elif sy == 6 and sx in (4, 5):
                    c = (255, 110, 60)             # hot nozzle
                elif sy == 9:
                    c = (240, 150, 50)
                elif sy == 8 and 3 <= sx <= 6:
                    c = (80, 200, 255)             # print on the bed
            elif sy == 12 and 1 <= sx <= 8:
                c = (70, 200, 255) if sx <= 5 else (40, 70, 100)   # progress bar
            elif sy == 14 and 1 <= sx <= 6:
                c = (150, 175, 200) if sx % 2 else (110, 130, 150) # status text
            elif sy == 17 and 3 <= sx <= 6:
                c = (190, 205, 225)                # home bar
            s = (240, 10, 0, 180 if sum(c) > 300 else 130)          # lit glass
            screen.add((X, Y))
        elif y == 1 and x in (5, 6):
            c = (40, 44, 54)                       # earpiece
        fp[X, Y] = c + (255,)
        sp[X, Y] = s

back, bs = canvas(), spec_canvas()
bp, bsp = back.load(), bs.load()
for y in range(H):
    for x in range(W):
        X, Y = OX + x, OY + y
        edge = x in (0, W - 1) or y in (0, H - 1)
        c = EDGE if edge else BODY
        s = (150, 10, 0, 255)                      # satin plastic back
        if 2 <= x <= 5 and 2 <= y <= 6:            # camera island
            c = (22, 24, 30)
            s = (200, 10, 0, 255)
            if (x, y) in ((3, 3), (4, 5)):
                c = (60, 90, 130); s = (250, 10, 0, 255)   # lenses
            if (x, y) == (4, 3):
                c = (255, 240, 200); s = (230, 10, 0, 120) # flash
        if 4 <= x <= 7 and 11 <= y <= 13:
            c = (240, 150, 50)                     # PrintCraft logo dot
        bp[X, Y] = c + (255,)
        bsp[X, Y] = s

side, ss = canvas(), spec_canvas()
for y in range(32):
    for x in range(32):
        side.putpixel((x, y), EDGE + (255,) if (x + y) % 7 else (104, 110, 122, 255))
        ss.putpixel((x, y), (210, 232, 0, 255))     # aluminium frame (metal id 232)

# normals: raise the bezel rim and camera island a touch
def normals(img):
    n = flat_normal()
    px, np_ = img.load(), n.load()
    lum = lambda c: (c[0] * 0.3 + c[1] * 0.59 + c[2] * 0.11) / 255 if c[3] else 0
    for y in range(32):
        for x in range(32):
            if not px[x, y][3]:
                continue
            dx = lum(px[min(31, x + 1), y]) - lum(px[max(0, x - 1), y])
            dy = lum(px[x, min(31, y + 1)]) - lum(px[x, max(0, y - 1)])
            nx, ny = -dx * 1.2, -dy * 1.2
            l = (nx * nx + ny * ny + 1) ** 0.5
            np_[x, y] = (int((nx / l * 0.5 + 0.5) * 255), int((ny / l * 0.5 + 0.5) * 255), 255, 255)
    return n

for name, img, spec in (('print_phone_front', front, fs), ('print_phone_back', back, bs), ('print_phone_side', side, ss)):
    img.save(T + name + '.png')
    spec.save(T + name + '_s.png')
    normals(img).save(T + name + '_n.png')

# ---------------------------------------------------------------- model
UV = [5, 2.5, 11, 13.5]
model = {
    "credit": "PrintCraft - 3D phone, screen glows with LabPBR shaders",
    "textures": {
        "front": "printcraft:item/print_phone_front",
        "back": "printcraft:item/print_phone_back",
        "side": "printcraft:item/print_phone_side",
        "particle": "printcraft:item/print_phone_front"
    },
    "elements": [
        {   # body: screen on the south face, the one that faces you in hand and in the inventory
            "from": [5, 2.5, 7.4], "to": [11, 13.5, 8.6],
            "faces": {
                "south": {"uv": UV, "texture": "#front"},
                "north": {"uv": [11, 2.5, 5, 13.5], "texture": "#back"},
                "east": {"uv": [2, 2, 3.2, 13], "texture": "#side"},
                "west": {"uv": [2, 2, 3.2, 13], "texture": "#side"},
                "up": {"uv": [2, 2, 8, 3.2], "texture": "#side"},
                "down": {"uv": [2, 2, 8, 3.2], "texture": "#side"}
            }
        },
        {   # camera island bumps out of the back
            "from": [5.9, 10.4, 7.1], "to": [7.6, 12.6, 7.4],
            "faces": {
                "north": {"uv": [6.5, 3.5, 8.5, 6], "texture": "#back"},
                "east": {"uv": [2, 2, 2.3, 4], "texture": "#side"},
                "west": {"uv": [2, 2, 2.3, 4], "texture": "#side"},
                "up": {"uv": [2, 2, 4, 2.3], "texture": "#side"},
                "down": {"uv": [2, 2, 4, 2.3], "texture": "#side"}
            }
        },
        {   # volume / power buttons on the right edge
            "from": [11, 8.5, 7.8], "to": [11.25, 11.5, 8.2],
            "faces": {
                "east": {"uv": [2, 2, 2.4, 5], "texture": "#side"},
                "up": {"uv": [2, 2, 2.4, 2.4], "texture": "#side"},
                "down": {"uv": [2, 2, 2.4, 2.4], "texture": "#side"},
                "north": {"uv": [2, 2, 2.4, 5], "texture": "#side"},
                "south": {"uv": [2, 2, 2.4, 5], "texture": "#side"}
            }
        }
    ],
    "gui_light": "front",
    "display": {
        # held up in front of you, screen towards your face, slightly tilted like reading it
        "firstperson_righthand": {"rotation": [-12, -14, 3], "translation": [-3.2, 4.2, -2.5], "scale": [1.1, 1.1, 1.1]},
        "firstperson_lefthand": {"rotation": [-12, -14, 3], "translation": [-3.2, 4.2, -2.5], "scale": [1.1, 1.1, 1.1]},
        # held up in the fist, screen turned to the player's face
        "thirdperson_righthand": {"rotation": [-25, 90, 0], "translation": [0, 3, 1.5], "scale": [0.6, 0.6, 0.6]},
        "thirdperson_lefthand": {"rotation": [-25, 90, 0], "translation": [0, 3, 1.5], "scale": [0.6, 0.6, 0.6]},
        "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.3, 1.3, 1.3]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.6, 0.6, 0.6]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1.2, 1.2, 1.2]},
        "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]}
    }
}
with open(ROOT + 'models/item/print_phone.json', 'w') as f:
    json.dump(model, f, indent=2)
print('phone 3d done, screen pixels:', len(screen))

# ---------------------------------------------------------------- flashlight on: lit flash on the back
back_on, bs_on = back.copy(), bs.copy()
for (x, y) in ((4, 3), (4, 2), (5, 3)):
    X, Y = OX + x, OY + y
    if (x, y) == (4, 3):
        back_on.putpixel((X, Y), (255, 255, 245, 255))
        bs_on.putpixel((X, Y), (240, 10, 0, 254))          # full emission
    else:
        back_on.putpixel((X, Y), (255, 244, 200, 255))      # halo around the LED
        bs_on.putpixel((X, Y), (220, 10, 0, 200))
back_on.save(T + 'print_phone_back_on.png')
bs_on.save(T + 'print_phone_back_on_s.png')
normals(back_on).save(T + 'print_phone_back_on_n.png')

flash = json.loads(json.dumps(model))
flash["textures"]["back"] = "printcraft:item/print_phone_back_on"
del flash["credit"]
with open(ROOT + 'models/item/print_phone_flash.json', 'w') as f:
    json.dump(flash, f, indent=2)
model["overrides"] = [{"predicate": {"printcraft:flashlight": 1}, "model": "printcraft:item/print_phone_flash"}]
with open(ROOT + 'models/item/print_phone.json', 'w') as f:
    json.dump(model, f, indent=2)
print('flashlight model done')
