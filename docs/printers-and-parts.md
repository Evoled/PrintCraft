# Printers, nozzles and filament

The printer tiers, their parts and the filaments they print.

[Back to the README](../README.md)

**On this page:**

- [Printers](#printers)
- [Nozzles (detail)](#nozzles-detail)
- [Hardened steel nozzles](#hardened-steel-nozzles)
- [Wear](#wear)
- [Filament](#filament)
- [Filled filaments and finishes](#filled-filaments-and-finishes)
- [Drying filament](#drying-filament)
- [AMS and colours (up to 8)](#ams-and-colours-up-to-8)
- [Colour Mixer and Prismatic Shards](#colour-mixer-and-prismatic-shards)
- [Creative items](#creative-items)

## Printers

| Tier | Style | Max detail | Speed (voxels/s, 0.4 mm) | Max nozzle temp | Multi-colour |
|---|---|---|---|---|---|
| Basic | Cantilever: single arm, moving bed | 16³ | 15 | 240 °C (no ABS) | – |
| Pro | Bed-slinger: two Z towers, moving bed | 24³ | 40 | 280 °C | – |
| Industrial | Enclosed CoreXY: glass panels, bed lowers | 32³ | 100 | 350 °C | AMS |
| Tool Changer | Open CoreXY with a head dock | 24³ | 50 | 300 °C | 4 physical heads |

Printers face you when placed. Bed-slingers move the bed back and forth under the nozzle, and
CoreXY printers move the head and lower the bed one layer at a time.

## Nozzles (detail)

A printer needs a nozzle in its nozzle slot (next to the fuel slot). It can only be swapped while
the printer is idle. Detail is set by the nozzle and capped by the printer:

| Nozzle | Detail | Speed |
|---|---|---|
| 0.2 mm | 32³ | 0.5x |
| 0.4 mm | 16³ | 1.0x |
| 0.6 mm | 12³ | 1.6x |
| 0.8 mm | 8³ | 2.4x |

A G-code file is sliced at the detail of the nozzle installed when you load it. If you change the
nozzle afterwards, load the file again.

Recipes: 0.4 = copper ingot + iron nugget (makes 2). 0.6 = 2 copper + iron nugget (makes 2).
0.8 = 2 copper (makes 2). 0.2 = copper + iron nugget + amethyst shard.

* The nozzle has to heat to the filament's temperature before printing starts. Heat comes from
  furnace fuel (coal, charcoal, blaze rods, lava buckets and so on) in the fuel slot. Higher tiers
  heat faster but burn more fuel.
* **AMS unit:** place it touching a Pro or Industrial printer. AMS slot N feeds tool `TN` from the
  G-code. Each colour change takes swap time and purges a little filament, like the real thing.
* **Tool Changer:** has its own 4 spool slots, one per head. Heads swap quickly and nothing is
  purged. You can see the docked heads along the back rail.
* With no AMS and no tool changer, every tool prints from the single spool.

## Hardened steel nozzles

Craft 3 iron ingots, coal and flint into Steel Blend, then smelt it in a **blast furnace** to get a
Hardened Steel Ingot. Surround a brass nozzle with 3 ingots and a blaze powder (` S / SNS / B `) to
make a hardened nozzle of the same size. It prints the same detail at the same speed, but:

* it lasts 6 times longer;
* it takes no extra wear from running too hot or from wet filament (brass wears twice as fast with
  either).

## Wear

* Nozzles wear with every voxel printed, faster when run too hot, at higher speed modes or with
  very wet filament.
* The hotend wears while hot (about one hour of heating).
* Build plates wear with every print.
* When a nozzle or hotend wears out, the print pauses until you fit a new one.
* Filament absorbs moisture over time, carried or loaded in an open printer (the enclosed printer
  is slower). Damp filament wastes plastic and sticks worse.

## Filament

PLA (205 °C), PETG (240 °C), ABS (250 °C) and TPU (225 °C, prints at half speed). Every spool holds
1000 g, shown on the durability bar. Dye a spool in the crafting grid like leather armour. The model
takes its colours from the spools it actually used. An empty spool can be refilled by crafting it
with more material.

Recipes: empty spool = planks in a plus shape around a stick (makes 2).
PLA = spool + 3 sugar cane + bone meal. PETG = spool + 2 glass panes + slime ball + coal.
ABS = spool + 2 coal + slime ball + magma cream. TPU = spool + 2 slime balls + 2 string.

## Filled filaments and finishes

Put a plain spool in the crafting grid with 1-4 of the same filler:

| Filler | Makes |
| --- | --- |
| any ingot, vanilla or modded (`c:ingots`) | **Metal-fill PLA** |
| any gem or dust (`c:gems`, `c:dusts`) | **Gem-fill PLA** |
| carbon fibre (blast string; Tech Reborn's etc. also work) | **Carbon-fibre PETG** |

The spool keeps its grams and moisture, tints towards the filler (more filler, stronger tint) and
is named after it. Filled filaments are **abrasive**: they wear brass nozzles 5x faster (hardened
steel is unaffected).

Printed models show their material on the surface:

* PLA: faint layer lines
* PETG: glossy
* ABS: matte
* TPU: rubbery
* Metal: brushed metal
* Gem: sparkle
* Carbon fibre: twill weave

## Drying filament

* **AMS:** slowly dries the spools it's feeding (1% every 10 seconds, no power needed). The spools
  are visible through its glass lid, and the one feeding the printer turns. A light on the front
  shows green when it's connected to an Industrial printer and red when it's next to a printer
  that can't use it.
* **Filament Dryer (1 spool) and Filament Dryer (4 spool):** heat to each material's drying
  temperature (PLA 50 °C, PETG 65 °C, ABS 80 °C, TPU 55 °C) and remove 1% every 2 seconds. The
  4-spool dryer draws 16 E/t and the single draws 6 E/t. A hopper underneath pulls spools out once
  they're fully dry.

## AMS and colours (up to 8)

| Printer | AMS units | Filaments |
|---|---|---|
| Basic | – | 1 spool |
| Pro | 1 | T1-T4 |
| Industrial | 2 | T1-T4 from the first AMS, T5-T8 from the second |
| Tool Changer | 2 | AMS first: AMS1 = T1-T4, AMS2 = T5-T8, each fed into head (T mod 4). Tools not covered by an AMS use the heads' own spools. |

An AMS has to touch the printer. On the Pro and Industrial, each filament swap purges about 1.5 g
(1 g on the Industrial) into scrap of that colour. On the Tool Changer, switching heads is free; only
reloading a head with a different filament (for example T1 then T5 on head 1) purges.

## Colour Mixer and Prismatic Shards

**Prismatic Shard:** a rare crystal. It appears in ancient city, end city, bastion and ominous trial
vault loot, or you can craft it from an Echo Shard, 2 amethyst shards, 2 prismarine crystals and a
diamond (pattern `APA / PEP / ADA`). The 3D Scanner and the Colour Mixer both need one.

**Colour Mixer:** right-click any AMS-capable printer (Pro, Industrial or Tool Changer) to fit a
mixing chamber beside the hot end. Sneak and right-click the printer with an empty hand to take it
off. Breaking the printer drops it.

* **Required colours:** the mixer only blends cyan, magenta, yellow and white (plus black if you load
  it), and only from the AMS. All four must be loaded in the AMS before MIX can be used. Other colours
  in the AMS still print normally. The printer's Filament tab shows a C/M/Y/W checklist, and a job
  that blends without them stops with a "Mixer needs cyan, magenta, yellow & white" warning.
* In the slicer's mapping panel every row gets a **MIX** chip showing the blend the mixer can make
  from what's loaded. Choose it and that colour is blended from several spools at once. Load cyan,
  magenta, yellow and white for the widest range.
* Blending works like paint: cyan and yellow make green, red and white make pink.
* Every spool in a blend is used up in proportion. Changing to or from a blended colour flushes the
  chamber, which costs a normal purge.
* With a mixer fitted, Auto match blends any colour no single spool matches well.
* The attachment animates: the rotor in the window spins, the four inlets pump in their filament
  colours, and the LED ring glows the colour being mixed.
* The Devices tab shows a MIX badge on printers that have one.

## Creative items

These are only in the creative menu (no recipes):

* **Creative spools (Any Colour)**: one per material (PLA, PETG, ABS, TPU...), white in the hand.
  They never run out, never get wet, and have an enchanted shimmer. They **count as every colour**:
  * on their own, a tool loaded with one prints whatever colour the model wants for that tool, so
    four creative spools print four exact colours (the slicer computer maps the model's colours onto
    them, worst-matched first);
  * in a Colour Mixer's feeds, one creative spool counts as cyan, magenta, yellow, white and black at
    once: the mixer is ready and every blend comes out exactly the target colour.
  So one creative spool per material is all you need.
* **Creative Battery:** always full; powers everything on its cable run.
