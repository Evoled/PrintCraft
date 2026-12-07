# Compatibility

Other mods, shaders and rendering.

[Back to the README](../README.md)

**On this page:**

- [Mod compatibility](#mod-compatibility)
- [Compatibility (shaders, Sodium, Create)](#compatibility-shaders-sodium-create)
- [Shader materials (LabPBR)](#shader-materials-labpbr)

## Mod compatibility

PrintCraft uses the shared (`c:`) item tags that most Fabric mods use, so modded materials work
in its recipes:

* **Steel:** any ingot in `c:ingots/steel` (or the older `c:steel_ingots`) works anywhere a
  Hardened Steel Ingot is needed. Steel from Tech Reborn, Modern Industrialization, Industrial
  Revolution, Ad Astra, Mythic Metals, Oritech, Galacticraft, GregTech, Create: TFMG and others is
  also listed directly, in case a mod doesn't tag it. The list lives in the
  `printcraft:steel_ingots` tag, which a datapack can extend.
* **Steel dust** from any of those mods (`c:dusts/steel`, or `printcraft:steel_dusts`) smelts into a
  Hardened Steel Ingot in a blast furnace, just like Steel Blend.
* **Going the other way:** PrintCraft's Hardened Steel Ingot is tagged `c:ingots/steel` and Steel
  Blend is tagged `c:dusts/steel`, so other mods accept them as steel.
* **Common materials:** every recipe takes tags instead of exact vanilla items: iron, gold and copper
  ingots, iron and gold nuggets, redstone, diamond, quartz, amethyst, lapis, prismarine, glass and
  glass panes, string, slime balls, sticks, blaze rods, chests, barrels, sugar cane, and any coal
  (charcoal works too).
* **Recipe viewers** (REI, EMI, JEI) show every crafting and blasting recipe automatically.
* **ComputerCraft:** a printer peripheral, plus floppy disks written by the 3D scanner.
* **Team Reborn Energy:** printers take power from other mods' generators and cables, and
  PrintCraft's generators can power other mods' machines (Tech Reborn, Modern Industrialization,
  Energized Power and others).

## Compatibility (shaders, Sodium, Create)

PrintCraft is written to sit quietly alongside rendering mods:
* **No mixins.** It doesn't patch Minecraft's renderer, so nothing it does can clash with Sodium,
  Iris, OptiFine (via OptiFabric), Create/Flywheel, Entity Culling and the like.
* **Only vanilla render types** (entity cutout / translucent, lines, text), with proper normals, so
  shader packs light and shade printers, prints and statues like any other entity, including the
  shadow pass. Animations run on real time, so a shader's second (shadow) pass doesn't speed them up.
* **Big things are never culled away:** printers, gantries, deltas and life-size statues tell the
  game (and Sodium / Entity Culling) to draw them even when their block is off-screen.
* The **structure ghost** draws into its own batch and finishes it straight away, so it can't leave
  buffers half-done for other mods.
* **Create:** the Large-Format printer, both deltas, their frame blocks, the Gantry Monitor and gantry
  feet are tagged `create:non_movable`, so contraptions won't tear a multiblock printer apart.
  Desktop printers, machines and prints can still be moved.

## Shader materials (LabPBR)

Every PrintCraft block texture, the print-finish texture and the metal items ship with LabPBR 1.3
`_n` (normal + AO) and `_s` (specular) maps. Shader packs that read LabPBR on Iris or OptiFine (BSL,
Complementary, SEUS PTGI, Bliss, Rethinking Voxels…) pick them up automatically; without shaders they
do nothing.
* **Steel and machine hardware** read as real metal (iron), scanner and solar frames as aluminium,
  cable strands and trim as copper, nozzles as brass.
* **Plastic, paint and powder-coat** stay non-metal with a soft sheen; rubber cables and feet are rough.
* **Glass and screens** are glossy, and **screens, status LEDs, heaters and generator fires glow**.
* **Prints follow their filament:** PETG is glossy, PLA has a satin sheen, Metal-fill is metallic in its
  own colour, TPU is rubbery-matte, Mineral glitters, Carbon and ABS are dull.
* Seams, screws and panel lines get normal-map depth.
* **Printers and machines drawn in 3D** (frames, rails, gantries, heads) pick their material from the
  part's colour: light greys are bare metal, near-black is powder-coat/rubber, coloured parts are paint,
  and lit lamps, LEDs and screens glow.

**Light from screens:**
* **Machines give off real light:** printers level 5 on standby and 10 while heating, printing or
  paused; workstation 8, laptop 6, Gantry Monitor 9, scanners 7-9. Machines already in a world are
  re-lit once when their chunk loads, so old builds pick up the new levels. This is ordinary block light,
  so it works with or without shaders, and shader packs show it as a soft glow on nearby blocks.
* **The PrintCraft Phone in your hand** (Iris or Oculus, with a shader pack that does handheld lighting,
  e.g. Complementary's Dynamic Handheld Lighting): the screen gives a faint glow on you and what's right
  beside you (level 3-4). **Flashlight:** with the phone in your main hand press **F** (swap hands; it
  won't swap while holding the phone) or the rebindable **Phone flashlight** key (Controls > PrintCraft,
  default **L**) to switch a bright warm-white light (level 15) on or off; the flash on the back of the
  phone lights up too. Shader handheld light shines all round you - it can't be aimed like a real beam.
  Without Iris the flash still lights up on the model. (CC pocket computers are CC:Tweaked's item and
  can't do this.)

**Real beams with Veil (optional):** install [Veil](https://modrinth.com/mod/veil) 4.5.2+ and the phone's
flashlight becomes a real spot light: a cone that shines where you look and lights what it hits, and the
screen casts a small blue glow back onto your hand and face. Other players' phones light up too. With
an Iris shader pack also install **VILC** ([YM!] Veil Iris Lights Compat) and **YM Duct Tape**, which
draw Veil's lights inside the shader pack (VILC needs Iris 1.8.14-beta.1+ and Sodium 0.8.12+). PrintCraft's
slabs, cables and machines that aren't full blocks are tagged `#ymvilc:non_occluding`, so VILC's shadows don't
black out their tops. Without
Veil nothing changes. The dev client loads all of them; turn Veil off with `use_veil=false`.

**Turn on LabPBR in your shader pack**, or it ignores mod materials and uses its own guesses:
* **Complementary:** RP Support → **LabPBR** (POM optional).
* **BSL:** Material → Material Format **LabPBR**, Advanced Materials **On**.
* **Bliss / Photon / others:** look for "Resource pack support", "Material format" or "PBR" and pick LabPBR.

**Testing in the dev client:** `runClient` loads Iris and Sodium (dev only, never bundled). Put a
shader pack zip in `run/shaderpacks`, then pick it under Options → Video Settings → Shader Packs.
Set `use_iris=false` in `gradle.properties` to test without them.
