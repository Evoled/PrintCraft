"""Printed-plastic block textures (tinted by the filament colour): 32px sides with layer lines and a
seam, and 32px tops with perimeter loops and diagonal top-skin lines. One pair per surface finish."""
import random, math, sys
from PIL import Image

OUT = sys.argv[1] + '/assets/printcraft/textures/block/'
N = 32

def clamp(v):
    return max(0, min(255, int(round(v))))

def side(finish, rnd):
    im = Image.new('RGBA', (N, N))
    seam = 9  # where each layer starts and ends: a faint vertical seam with the odd zit
    for y in range(N):
        layer = y // 2
        top = y % 2 == 0
        for x in range(N):
            v = 228
            # each layer is a rounded bead: lit on top, shadowed underneath
            v += 12 if top else -16
            if finish == 0:      # plain: soft lines
                v = 232 + (5 if top else -6)
            elif finish == 2:    # glossy: crisp lines and a bright streak
                v += 6 if top else -4
                d = abs((x - y * 0.55) % 26 - 13)
                if d < 2.2:
                    v += 22 - d * 6
            elif finish == 3:    # rubber (TPU): matte, slightly wobbly beads
                wob = math.sin((x + layer * 3) * 0.6) * 0.5
                v = 214 + (10 if (y + wob) % 2 < 1 else -10)
            elif finish == 4:    # metal-filled: brushed streaks along the layers
                v += rnd.randint(-10, 10) + (8 if rnd.random() < 0.08 else 0)
            elif finish == 5:    # mineral: glitter
                if rnd.random() < 0.06:
                    v = 255
                elif rnd.random() < 0.08:
                    v -= 30
            elif finish == 6:    # carbon fibre: dull, with a faint twill
                v = 205 + (8 if top else -10) + (6 if (x + layer) % 4 == 0 else 0)
            elif finish == 7:    # matte: fine grain
                v = 222 + (6 if top else -8) + rnd.randint(-5, 5)
            else:                # plastic
                v += rnd.randint(-3, 3)
            # the seam
            if x == seam or x == seam + 1:
                v -= 8
                if top and rnd.random() < 0.18:
                    v += 18  # a little zit
            # slight unevenness layer to layer
            v += ((layer * 37) % 7) - 3
            im.putpixel((x, y), (clamp(v), clamp(v), clamp(v), 255))
    return im

def topface(finish, rnd):
    im = Image.new('RGBA', (N, N))
    for y in range(N):
        for x in range(N):
            edge = min(x, y, N - 1 - x, N - 1 - y)
            if edge < 4:
                # two perimeter loops, parallel to the edge
                v = 232 if edge % 2 == 0 else 212
            else:
                # solid top skin: diagonal lines
                v = 230 if ((x + y) // 2) % 2 == 0 else 214
            if finish == 0:
                v = 228 + (v - 222) // 3
            elif finish == 2 and abs(x - y) < 2:
                v += 18
            elif finish == 3:
                v -= 8
            elif finish == 4:
                v += rnd.randint(-8, 8)
            elif finish == 5 and rnd.random() < 0.06:
                v = 255
            elif finish == 6:
                v = v - 18 + (6 if (x // 2 + y // 2) % 2 == 0 else 0)
            elif finish == 7:
                v = v - 4 + rnd.randint(-5, 5)
            im.putpixel((x, y), (clamp(v), clamp(v), clamp(v), 255))
    return im

for f in range(8):
    rnd = random.Random(100 + f)
    side(f, rnd).save(OUT + f'printed_{f}.png')
    topface(f, rnd).save(OUT + f'printed_{f}_top.png')
print("ok")
