"""Assets and data for PrintCraft's ores, glow-in-the-dark filament and UV lights."""
import json, os, random, sys
from PIL import Image

R = sys.argv[1]
A = R + '/assets/printcraft/'
D = R + '/data/'

def w(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)

def clamp(v):
    return max(0, min(255, int(v)))

# ---------------------------------------------------------------- textures
def stone(seed, deep=False):
    rnd = random.Random(seed)
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            if deep:
                base = 72 + rnd.randint(-10, 10) + (8 if (y + (x // 5)) % 4 == 0 else 0) - (10 if y % 4 == 3 else 0)
                c = (base, base, base + 4)
            else:
                base = 124 + rnd.randint(-16, 16)
                if rnd.random() < 0.12:
                    base -= 22
                c = (base, base, base)
            im.putpixel((x, y), tuple(clamp(v) for v in c) + (255,))
    return im

def ore(seed, deep, colors, clusters):
    im = stone(seed + 7, deep)
    rnd = random.Random(seed)
    for cx, cy in clusters:
        pts = [(cx, cy), (cx + 1, cy), (cx, cy + 1), (cx + 1, cy + 1)]
        if rnd.random() < 0.6:
            pts.append((cx - 1, cy) if rnd.random() < 0.5 else (cx, cy - 1))
        for i, (x, y) in enumerate(pts):
            if 0 <= x < 16 and 0 <= y < 16:
                im.putpixel((x, y), colors[(i + rnd.randint(0, 1)) % len(colors)] + (255,))
    return im

PH = [(214, 255, 168), (160, 232, 110), (238, 255, 214), (120, 200, 96)]
RE = [(176, 126, 160), (142, 98, 132), (205, 160, 120), (118, 86, 112)]
C1 = [(3, 2), (10, 3), (6, 7), (12, 10), (2, 12), (8, 13)]
C2 = [(2, 3), (11, 2), (7, 8), (13, 11), (4, 12)]
T = A + 'textures/'
os.makedirs(T + 'block', exist_ok=True)
os.makedirs(T + 'item', exist_ok=True)
ore(11, False, PH, C1).save(T + 'block/phosphor_ore.png')
ore(12, True, PH, C1).save(T + 'block/deepslate_phosphor_ore.png')
ore(21, False, RE, C2).save(T + 'block/rare_earth_ore.png')
ore(22, True, RE, C2).save(T + 'block/deepslate_rare_earth_ore.png')

def sprite(rows, palette):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != '.':
                im.putpixel((x, y), palette[ch] + (255,))
    return im

crystal = sprite([
    "................", "................", ".........w......", "........wLg.....", ".......wLLg.....", "......wLLgG.....",
    ".....wLLLgG.....", "....wLLLgGG.....", "....LLLgGGd.....", "...wLLgGGd......", "...LLgGGd.......",
    "..wLgGGd........", "..LgGGd.........", "...dGd..........", "....d...........", "................"],
    {'w': (244, 255, 226), 'L': (200, 255, 150), 'g': (150, 228, 104), 'G': (104, 186, 82), 'd': (62, 120, 58)})
crystal.save(T + 'item/phosphor_crystal.png')
rnd = random.Random(5)
powder = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
for y in range(7, 15):
    half = (y - 6) * 0.95
    for x in range(16):
        if abs(x - 7.5) <= half and rnd.random() < 0.92:
            v = rnd.random()
            c = (236, 255, 222) if v < 0.3 else (198, 246, 170) if v < 0.75 else (150, 214, 126)
            powder.putpixel((x, y), c + (255,))
powder.save(T + 'item/glow_powder.png')
raw = sprite([
    "................", "................", "................", ".....aab........", "....aBBbb.......", "...aBcBBbd......",
    "...BBBcBbd......", "..aBcBBBbbd.....", "..BBBBcBbdd.....", "..bBBBBbbd......", "...bbBbbdd......",
    "....bbbdd.......", ".....ddd........", "................", "................", "................"],
    {'a': (214, 172, 160), 'B': (170, 124, 140), 'b': (138, 98, 118), 'c': (212, 168, 118), 'd': (96, 70, 88)})
raw.save(T + 'item/raw_rare_earth.png')
ingot = sprite([
    "................", "................", "................", "................", "................",
    "......wwwwww....", "....wLLLLLLLg...", "..wLLLLLLLLgG...", "..LLLLLLLLgGG...", "..gLLLLLLgGGd...",
    "..ggggggggGd....", "...dddddddd.....", "................", "................", "................", "................"],
    {'w': (246, 240, 252), 'L': (212, 204, 226), 'g': (172, 162, 194), 'G': (138, 126, 164), 'd': (96, 86, 120)})
ingot.save(T + 'item/rare_earth_ingot.png')
led = sprite([
    "................", "......vvv.......", ".....vWVVv......", ".....VVVVV......", ".....VVVVV......", ".....pVVVp......",
    "....ssssssss....", "....ssssssss....", "......k..k......", "......k..k......", "......k..k......",
    "......k...k.....", "......k...k.....", "......k...k.....", "................", "................"],
    {'v': (190, 150, 255), 'W': (246, 236, 255), 'V': (150, 90, 250), 'p': (110, 60, 200), 's': (190, 196, 204), 'k': (150, 156, 166)})
led.save(T + 'item/uv_led.png')

def torch(on):
    lens = (196, 150, 255) if on else (98, 70, 150)
    lens2 = (250, 240, 255) if on else (130, 100, 180)
    rows = [
        "................", ".........LLL....", "........LWLL....", "........sLLLs...", ".......ssssss...", "......bbbbb.....",
        ".....bBbbb......", "....bBbbb.......", "...bBbbb........", "..bBbrb.........", "..bbbb..........",
        "..bbb...........", "................", "................", "................", "................"]
    im = sprite(rows, {'L': lens, 'W': lens2, 's': (170, 176, 186), 'b': (52, 54, 62), 'B': (92, 96, 108), 'r': (200, 70, 70) if on else (120, 50, 50)})
    if on:
        for (x, y) in ((13, 0), (14, 1), (12, 0), (15, 2), (14, 0)):
            im.putpixel((x, y), (200, 160, 255, 170))
    return im
torch(False).save(T + 'item/uv_flashlight.png')
torch(True).save(T + 'item/uv_flashlight_on.png')

def lamp_tex(name, on):
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            v = 58 + (6 if (x + y) % 5 == 0 else 0)
            im.putpixel((x, y), (v, v, v + 6, 255))
    im.save(T + 'block/uv_lamp_body.png')
    tube = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            if on:
                core = 1.0 - abs(y - 7.5) / 8
                c = (int(150 + 90 * core), int(90 + 120 * core * core), 255)
            else:
                c = (96, 80, 128) if y % 3 else (110, 94, 146)
            tube.putpixel((x, y), c + (255,))
    tube.save(T + f'block/{name}.png')
lamp_tex('uv_lamp_tube', True)
lamp_tex('uv_lamp_tube_off', False)

# ---------------------------------------------------------------- models and blockstates
M = A + 'models/'
for b in ('phosphor_ore', 'deepslate_phosphor_ore', 'rare_earth_ore', 'deepslate_rare_earth_ore'):
    w(M + f'block/{b}.json', {"parent": "minecraft:block/cube_all", "textures": {"all": f"printcraft:block/{b}"}})
    w(A + f'blockstates/{b}.json', {"variants": {"": {"model": f"printcraft:block/{b}"}}})
    w(M + f'item/{b}.json', {"parent": f"printcraft:block/{b}"})
for it in ('phosphor_crystal', 'glow_powder', 'raw_rare_earth', 'rare_earth_ingot', 'uv_led'):
    w(M + f'item/{it}.json', {"parent": "minecraft:item/generated", "textures": {"layer0": f"printcraft:item/{it}"}})
w(M + 'item/uv_flashlight_on.json', {"parent": "minecraft:item/handheld", "textures": {"layer0": "printcraft:item/uv_flashlight_on"}})
w(M + 'item/uv_flashlight.json', {"parent": "minecraft:item/handheld", "textures": {"layer0": "printcraft:item/uv_flashlight"},
                                   "overrides": [{"predicate": {"printcraft:flashlight": 1}, "model": "printcraft:item/uv_flashlight_on"}]})

def lamp_model(tube):
    return {"parent": "minecraft:block/block",
            "textures": {"particle": "printcraft:block/uv_lamp_body", "body": "printcraft:block/uv_lamp_body", "tube": f"printcraft:block/{tube}"},
            "elements": [
                {"from": [2, 0, 5], "to": [14, 1, 11],
                 "faces": {d: {"texture": "#body"} for d in ("north", "south", "east", "west", "up", "down")}},
                {"from": [2.5, 1, 6], "to": [13.5, 3, 10], "shade": False,
                 "faces": {d: {"texture": "#tube"} for d in ("north", "south", "east", "west", "up")}},
                {"from": [2, 1, 5.5], "to": [3, 3, 10.5], "faces": {d: {"texture": "#body"} for d in ("north", "south", "east", "west", "up")}},
                {"from": [13, 1, 5.5], "to": [14, 3, 10.5], "faces": {d: {"texture": "#body"} for d in ("north", "south", "east", "west", "up")}},
            ],
            "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 3, 0], "scale": [0.8, 0.8, 0.8]}}}
w(M + 'block/uv_lamp.json', lamp_model('uv_lamp_tube'))
w(M + 'block/uv_lamp_off.json', lamp_model('uv_lamp_tube_off'))
w(M + 'item/uv_lamp.json', {"parent": "printcraft:block/uv_lamp"})
rot = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180}, "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}
variants = {}
for f, r in rot.items():
    for lit in ("true", "false"):
        variants[f"facing={f},lit={lit}"] = dict({"model": "printcraft:block/uv_lamp" + ("" if lit == "true" else "_off")}, **r)
w(A + 'blockstates/uv_lamp.json', {"variants": variants})

# ---------------------------------------------------------------- loot tables
def silk(ore_id, drop, count=None):
    fns = []
    if count:
        fns.append({"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": count[0], "max": count[1]}, "add": False})
    fns += [{"function": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:ore_drops"},
            {"function": "minecraft:explosion_decay"}]
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0, "entries": [{"type": "minecraft:alternatives", "children": [
        {"type": "minecraft:item", "name": f"printcraft:{ore_id}", "conditions": [{"condition": "minecraft:match_tool", "predicate": {
            "predicates": {"minecraft:enchantments": [{"enchantments": "minecraft:silk_touch", "levels": {"min": 1}}]}}}]},
        {"type": "minecraft:item", "name": f"printcraft:{drop}", "functions": fns}]}]}],
        "random_sequence": f"printcraft:blocks/{ore_id}"}
L = D + 'printcraft/loot_table/blocks/'
w(L + 'phosphor_ore.json', silk('phosphor_ore', 'phosphor_crystal', (2, 4)))
w(L + 'deepslate_phosphor_ore.json', silk('deepslate_phosphor_ore', 'phosphor_crystal', (2, 4)))
w(L + 'rare_earth_ore.json', silk('rare_earth_ore', 'raw_rare_earth'))
w(L + 'deepslate_rare_earth_ore.json', silk('deepslate_rare_earth_ore', 'raw_rare_earth'))
w(L + 'uv_lamp.json', {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "printcraft:uv_lamp"}],
                                                                "conditions": [{"condition": "minecraft:survives_explosion"}]}]})

# ---------------------------------------------------------------- tags
def tag(path, values, merge=True):
    if merge and os.path.exists(path):
        old = json.load(open(path))
        vals = old.get('values', [])
        for v in values:
            if v not in vals:
                vals.append(v)
        old['values'] = vals
        w(path, old)
    else:
        w(path, {"replace": False, "values": values})
ores_ph = ["printcraft:phosphor_ore", "printcraft:deepslate_phosphor_ore"]
ores_re = ["printcraft:rare_earth_ore", "printcraft:deepslate_rare_earth_ore"]
tag(D + 'minecraft/tags/block/mineable/pickaxe.json', ores_ph + ores_re + ["printcraft:uv_lamp"])
tag(D + 'minecraft/tags/block/needs_stone_tool.json', ores_ph)
tag(D + 'minecraft/tags/block/needs_iron_tool.json', ores_re)
for kind in ('block', 'item'):
    tag(D + f'c/tags/{kind}/ores.json', ["#c:ores/phosphor", "#c:ores/rare_earth"])
    tag(D + f'c/tags/{kind}/ores/phosphor.json', ores_ph)
    tag(D + f'c/tags/{kind}/ores/rare_earth.json', ores_re)
    tag(D + f'c/tags/{kind}/ores_in_ground/stone.json', ["printcraft:phosphor_ore", "printcraft:rare_earth_ore"])
    tag(D + f'c/tags/{kind}/ores_in_ground/deepslate.json', ["printcraft:deepslate_phosphor_ore", "printcraft:deepslate_rare_earth_ore"])
tag(D + 'c/tags/item/raw_materials.json', ["#c:raw_materials/rare_earth"])
tag(D + 'c/tags/item/raw_materials/rare_earth.json', ["printcraft:raw_rare_earth"])
tag(D + 'c/tags/item/ingots.json', ["#c:ingots/rare_earth"])
tag(D + 'c/tags/item/ingots/rare_earth.json', ["printcraft:rare_earth_ingot"])
tag(D + 'c/tags/item/gems.json', ["#c:gems/phosphor"])
tag(D + 'c/tags/item/gems/phosphor.json', ["printcraft:phosphor_crystal"])
tag(D + 'c/tags/item/dusts.json', ["#c:dusts/glow"])
tag(D + 'c/tags/item/dusts/glow.json', ["printcraft:glow_powder"])
tag(D + 'printcraft/tags/item/glow_pigments.json', ["#c:dusts/glow", "minecraft:glow_ink_sac"])
tag(D + 'ymvilc/tags/block/non_occluding.json', ["printcraft:uv_lamp"])
tag(D + 'veil_iris_lights/tags/block/non_occluding.json', ["printcraft:uv_lamp"])

# ---------------------------------------------------------------- world generation
WG = D + 'printcraft/worldgen/'
def ore_feature(name, stone_block, deep_block, size, air):
    w(WG + f'configured_feature/{name}.json', {"type": "minecraft:ore", "config": {"size": size, "discard_chance_on_air_exposure": air, "targets": [
        {"target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:stone_ore_replaceables"}, "state": {"Name": stone_block}},
        {"target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:deepslate_ore_replaceables"}, "state": {"Name": deep_block}}]}})
# phosphor: common, mid depths, like copper/lapis
ore_feature('ore_phosphor', 'printcraft:phosphor_ore', 'printcraft:deepslate_phosphor_ore', 7, 0.0)
w(WG + 'placed_feature/ore_phosphor.json', {"feature": "printcraft:ore_phosphor", "placement": [
    {"type": "minecraft:count", "count": 9}, {"type": "minecraft:in_square"},
    {"type": "minecraft:height_range", "height": {"type": "minecraft:trapezoid", "min_inclusive": {"absolute": -32}, "max_inclusive": {"absolute": 80}}},
    {"type": "minecraft:biome"}]})
# rare earth: deeper and scarcer, like gold, half hidden from caves
ore_feature('ore_rare_earth', 'printcraft:rare_earth_ore', 'printcraft:deepslate_rare_earth_ore', 6, 0.4)
w(WG + 'placed_feature/ore_rare_earth.json', {"feature": "printcraft:ore_rare_earth", "placement": [
    {"type": "minecraft:count", "count": 5}, {"type": "minecraft:in_square"},
    {"type": "minecraft:height_range", "height": {"type": "minecraft:trapezoid", "min_inclusive": {"above_bottom": 0}, "max_inclusive": {"absolute": 24}}},
    {"type": "minecraft:biome"}]})

# ---------------------------------------------------------------- recipes
RC = D + 'printcraft/recipe/'
def item(i, n=1):
    return {"id": i, "count": n}
w(RC + 'glow_powder.json', {"type": "minecraft:crafting_shapeless", "category": "misc",
                             "ingredients": [{"tag": "c:gems/phosphor"}], "result": item("printcraft:glow_powder", 2)})
for src, name in (("printcraft:raw_rare_earth", "rare_earth_ingot"), ("#c:ores/rare_earth", "rare_earth_ingot_from_ore")):
    ing = {"tag": src[1:]} if src.startswith('#') else {"item": src}
    w(RC + f'{name}.json', {"type": "minecraft:smelting", "category": "misc", "ingredient": ing,
                             "result": {"id": "printcraft:rare_earth_ingot"}, "experience": 0.7, "cookingtime": 200, "group": "rare_earth_ingot"})
    w(RC + f'{name}_blasting.json', {"type": "minecraft:blasting", "category": "misc", "ingredient": ing,
                                      "result": {"id": "printcraft:rare_earth_ingot"}, "experience": 0.7, "cookingtime": 100, "group": "rare_earth_ingot"})
w(RC + 'phosphor_crystal_from_ore.json', {"type": "minecraft:smelting", "category": "misc", "ingredient": {"tag": "c:ores/phosphor"},
                                           "result": {"id": "printcraft:phosphor_crystal"}, "experience": 0.3, "cookingtime": 200})
w(RC + 'uv_led.json', {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": [" A ", "RIR", " C "],
                        "key": {"A": {"tag": "c:gems/amethyst"}, "R": {"tag": "c:dusts/redstone"},
                                "I": {"tag": "c:ingots/rare_earth"}, "C": {"tag": "c:ingots/copper"}},
                        "result": item("printcraft:uv_led", 4)})
w(RC + 'uv_flashlight.json', {"type": "minecraft:crafting_shaped", "category": "equipment", "pattern": ["L", "I", "R"],
                               "key": {"L": {"item": "printcraft:uv_led"}, "I": {"tag": "c:ingots/iron"}, "R": {"tag": "c:dusts/redstone"}},
                               "result": item("printcraft:uv_flashlight")})
w(RC + 'uv_lamp.json', {"type": "minecraft:crafting_shaped", "category": "building", "pattern": ["GGG", "LLL", "IRI"],
                         "key": {"G": {"tag": "c:glass_blocks"}, "L": {"item": "printcraft:uv_led"},
                                 "I": {"tag": "c:ingots/iron"}, "R": {"tag": "c:dusts/redstone"}},
                         "result": item("printcraft:uv_lamp", 2)})
print('glow/uv assets done')
