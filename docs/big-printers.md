# Big printers

Life-size statues and full-size builds.

[Back to the README](../README.md)

**On this page:**

- [Delta printers and life-size statues](#delta-printers-and-life-size-statues)
- [Big-printer parts (Delta XL and Large-Format)](#big-printer-parts-delta-xl-and-large-format)
- [Large-Format Printer (1:1)](#large-format-printer-11)
- [Large-Format gantry as a multiblock](#large-format-gantry-as-a-multiblock)

## Delta printers and life-size statues

Two Kossel-style delta printers: three towers, a carriage on each, and six parallel arms that swing
the hot end over a round fixed bed. The carriage heights come from real delta inverse kinematics.

| Printer | Footprint | Height | Statues up to | Bed | Recipe |
| --- | --- | --- | --- | --- | --- |
| **Delta** | 1x1 | 4 blocks | 2 blocks tall, 0.9 wide | round | Industrial printer, 0.1 mm nozzle, eye of ender, 6 steel |
| **Delta XL** | 3x3 | 5 blocks | 3 blocks tall, 2.7 wide | round | Delta, Prismatic Shard, diamond, 2 iron blocks, 4 steel |

* **Built-in AMS and Colour Mixer:** both Deltas have a 4-spool AMS mounted on top of the frame and
  a CMYKW Colour Mixer in the effector; neither can be removed. On the XL the frame is turned so its
  back is a flat side between two towers. The AMS sits on the top rail along that edge, and the
  monitor is mounted on the front tower at eye level. Load cyan, magenta, yellow and white
  into the four AMS slots (T1-T4) on the printer screen. You can watch the spools turn in the open
  enclosure, with an LED in each spool's colour and a feed tube from each down to the head. A regular
  AMS beside the machine adds T5-T8 (black, spares).
* **No waste with a mixer:** any printer with a Colour Mixer (fitted or built in) meters each colour
  straight into the mixing chamber, so it lays no purge lines and makes no scrap. The slicer's waste
  estimate shows 0 g. In the built-in AMS, only the spools feeding the current blend turn.
* **Delta XL monitor:** a screen on the front of the XL with **three ports** for Flash Drives or
  floppies, which you can see plugged in. On the printer's **Monitor** tab, every file on every port
  is listed (U = USB, F = floppy). Pick one and press Print, or double-click it, to load it without
  a computer. Its own colours are mixed by the built-in mixer, and statues keep their life size.
* **0.1 mm Micro Nozzle** (a 0.2 mm nozzle, a diamond and an amethyst shard; there's a hardened
  version too): **64 detail**, which only the Deltas can use (other printers cap it at their own
  maximum). It runs at 0.25x speed and lasts 40,000 voxels.
* **Placing:** the whole frame must be clear. The frame is solid but invisible. Click any part of it
  to open the printer (glue, the scraper and the mixer work on it too). Breaking any part breaks the
  printer.
* **Power and AMS:** cables (ours, or other mods' through Team Reborn Energy) and generators can
  connect to **any block of the frame**, and an AMS can touch any side of the bottom of the frame.
* **Life-size statues:** in the Area Scanner, switch to **Entity HD** (needs the Entity Scan
  Upgrade). It captures one mob or player in the area at 64³, at full size, in a 1-, 2- or 3-block
  cube depending on how big it is. Use ◀ ▶ to choose which one. The scan goes to a Flash Drive
  (G-code can't hold its size). On the computer it opens at full detail and only sends to a printer
  that can hold it: a Delta for statues up to 2 blocks (players, zombies, villagers, skeletons), a
  Delta XL for up to 3 (endermen, iron golems, horses). It also needs the 0.1 mm nozzle.
* The finished statue places at **full size**. Clear the space above it; the hitbox stays on its base
  block. It uses scale³ times the plastic per voxel, and grinds back into that much plastic.

## Big-printer parts (Delta XL and Large-Format)

The big machines can't use the desktop hot end, and the gantry can't use desktop nozzles:

| Printer | Nozzle | Hot end |
|---|---|---|
| Desktop printers and the Delta | any desktop nozzle | Hot End |
| **Delta XL** | any desktop nozzle | **High-Flow Hotend** (volcano heater, ducted cooling) |
| **Large-Format gantry** | **Gantry Nozzle (2.0 mm)** or Hardened Gantry Nozzle | **Gantry Hotend** |

The wrong part simply won't go in the slot. The XL and gantry kits come with the right ones.

**Printed parts.** Two of the ingredients have to be printed. PrintCraft puts their files in your
`gcode` folder (rewritten whenever they're missing): `Part - Fan Duct.gcode` and
`Part - Gantry Bracket.gcode`. Print one and it comes off the bed as the part item, as long as:
* it's printed mostly in **ABS, PETG or Carbon** (PLA or TPU would soften next to a hot end: you just
  get a model), and
* it has no shape-changing defects (layer shift, sagging overhangs, blobs or under-extrusion).

| Item | Recipe |
|---|---|
| Reinforced Alloy | 4 Hardened Steel Ingots round a Netherite Scrap |
| High-Flow Hotend | Printed Fan Duct, 2 copper ingots, a Hot End, a Reinforced Alloy |
| Gantry Hotend | 2 Printed Gantry Brackets, a Printed Fan Duct, 3 Reinforced Alloy, a High-Flow Hotend |
| Gantry Nozzle | a Printed Gantry Bracket, 2 Hardened Steel Ingots, a 0.8 mm nozzle, a Reinforced Alloy |
| Hardened Gantry Nozzle | 3 Hardened Steel Ingots round a Gantry Nozzle, and a diamond |

On the machines you can see them: the XL's head has the volcano block in its red sock, a big finned
sink with a fan and an orange printed duct; the gantry's head has a printed mount bracket, finned sink
and fan, a tall socked heater and a stepped 2 mm brass nozzle, glowing when hot.

## Large-Format Printer (1:1)

**Custom build zone.** Instead of the standard area in front of the controller, mark out your own:
place four **Gantry Feet** at the corners of a rectangle (same height, anywhere within 24 blocks of
the printer), then **sneak + right-click any of the feet** (empty hand or holding feet). It finds the
other three, the nearest Large-Format printer takes that zone, and prints the biggest square that fits
between them (up to 64 across, centred, starting at the feet's height). The size button on the
printer goes back to the standard area. Can't be changed mid-print.

**When it finishes, the build is packed up.** The gantry lays its blocks layer by layer (pausing a
moment between layers so each one sets), then lifts the finished build off its area into a
**Printed Structure** item in the output slot. If the slot is full it waits, build still standing,
until you empty it.

**Placing a Printed Structure:** hold it and look at a block to see a see-through ghost of exactly
where it will go, with a box round it. It stands on the block you point at, front row nearest you,
centred left to right. Right-click to set it down.
* Blocks in the way are **broken and drop** like you mined them (orange outlines in the preview).
* **Chests, shulker boxes, furnaces, machines and any other block entity, and unbreakable blocks,
  are left as they are** (blue outlines): the structure just leaves those bits out.
* In creative nothing drops and the item isn't used up.

**Gantry Monitor** (`IGI / IRI / F`: iron, glass pane, redstone, a Flash Drive): right-click (or
sneak + right-click) the printer controller with it and the monitor **rises up out of the printer**
on its pole, facing you. It needs the space above the controller. It's a real thing you can touch:
* **right-click** it: the printer's screen, on the **Monitor** tab;
* **sneak + right-click a port** (the three slots along the bottom of the screen) with a Flash Drive
  or floppy to plug it in there; **sneak + right-click the cradle** on the right with a pocket
  computer or a PrintCraft Phone to dock it;
* **sneak + right-click with an empty hand** on a port or the cradle to take out what's in it;
* **break it** (or press **Take off** on the Monitor tab) and it drops, with anything plugged in.

The Monitor tab has the same three ports and the dock, and the screen shows the job's progress.

**The monitor's control screen.** Right-click the Gantry Monitor (no sneaking) for its own screen:
* **Four camera feeds** of the build as it grows (FRONT, SIDE, TOP and a slow ORBIT), each with the
  nozzle shown over the block it's laying, a REC light and the time of day. **Click a feed** to fill
  the screen with it, click again for all four.
* The job, a progress bar, the layer, an ETA and the nozzle temperature.
* **Start / Resume, Pause, Cancel** (asks first), **speed**, **supports**, and **Printer settings...**
  for the printer's full screen (filament, parts, files, ports and dock).

**Wireless adapter and side screen.** Sneak + right-click the monitor with a **CC:Tweaked wireless
modem** (or ender modem), or with a **PrintCraft Antenna** if you don't have CC:Tweaked
(`  R / I / GQG`: redstone, iron, gold nuggets, quartz). It sits on top of the monitor and lights up a
small **side screen** (20 x 8 characters, ComputerCraft's 16 colours) to the left of it.
* Out of the box the side screen is a **live dashboard**: printer, state, job, a progress bar,
  percentage, layer, temperature and power.
* **With a CC modem** the monitor listens on channel **7310** (change it on the control screen; sneak
  to step by 100). Any computer with a wireless modem can use the built-in `printcraft.screen` module:
  ```lua
  local screen = require("printcraft.screen")
  local old = term.redirect(screen.wrap())   -- draw on the side screen like an advanced monitor
  print("Base power: OK")
  term.redirect(old)
  screen.status()          -- the printer's status table (or nil if it didn't answer)
  screen.control("pause")  -- "start", "pause", "resume", "cancel"
  screen.reset()           -- back to the dashboard
  ```
  Pass a printer name, `screen.wrap("Greg")`, when several share a channel. An ender modem reaches it
  from any distance and dimension; a normal one within 64 blocks.
* **Phone notes** (works with either adapter): the PrintCraft Phone gets a note box; what you send
  scrolls up the side screen with your name.
* **Dashboard** on the control screen hands the side screen back to the dashboard; **Remove** takes the
  adapter off. Taking the monitor off drops the adapter too.

**PrintCraft Phone** (`IGI / IRI / IAI`: iron, glass pane, redstone, gold nugget): a remote that
needs no other mods. Dock it in a printer's monitor (a Gantry Monitor or the Delta XL's) to pair it,
then **right-click it anywhere** for a little handset screen: the printer's state, job, progress bar,
nozzle and bed temperatures and its last message, with **Start**, **Pause** and **Cancel** (asks
first). It updates twice a second and works while the printer's chunk is loaded.

**Pocket computers (CC:Tweaked).** Put a pocket computer in the dock and it's **paired** with the
printer: a pocket with no upgrade gets a **Printer Link** fitted (or craft one: a pocket computer
with a Printer Link item, `E / GRG / Q`). Take it with you:
* **`printcraft` opens by itself** when the paired pocket starts up: the same layout as the
  PrintCraft Phone (state, job, progress bar, temperatures, messages) with clickable **Start**,
  **Pause**, **Cancel** (asks first) and **Note** buttons, or keys S / P / C / N / Q. Quit to get the
  shell; make a file `.printcraft_noautorun` on the pocket to stop it opening by itself;
* or script it: `local link = peripheral.find("printcraft_link")` gives `getStatus()`, `start()`,
  `pause()`, `resume()`, `cancel()`, `setSpeed()`, `loadGcode()`, `getPrinter()`, `isConnected()`.
* It works anywhere while the printer's chunk is loaded. Dock it in another printer to re-pair it.
  The `printcraft` program also works on a normal computer placed next to a printer.

**Look:** aluminium posts with T-slots, base plates and caps; steel linear rails on extrusions with a
motor at each end; a dark bridge beam riding yellow rail carriages; a drag chain following the bridge;
and a status light (green printing, yellow paused, red failed, blue finished).

Blocks it lays show real print texture: layer lines and a seam on the sides, perimeter loops and
diagonal top-skin lines on top, in the finish of the filament (glossy, brushed metal, glitter, carbon...).

Crafted from an Industrial printer, steel, iron blocks, glass and a comparator, or ordered as a
kit. It builds models **in the world at one block per voxel**, out of Printed Blocks. Each block
has the filament's colour and the material's surface finish.

* **Build area:** a cube of 8, 12, 16 or 32 blocks (change it with ↔ on the Device tab). It sits in
  front of the controller, centred on it, starting at its height.
* **Gantry Feet:** four of them (crafted from steel and an iron block) must stand at the area's
  corners. Missing ones show as red ghost outlines. The gantry draws itself between them: posts,
  side rails, a travelling bridge, a carriage and a Z column carrying the hot end over each block
  as it's laid.
* It uses the normal printer systems: power, temperatures, up to 2 AMS units, the Colour Mixer,
  remote control from the computer, and filament. Each block takes 15 g.
* It pauses with "Something is in the way" if a non-replaceable block sits in the build area.
  Stopping a build leaves what's been built so far.
* A 1:1 area scan printed on a large printer with the same area size reproduces the structure at
  full size, in plastic. Breaking a Printed Block drops plastic scrap.

## Large-Format gantry as a multiblock

The gantry works like a Create schematic:

* Hold Gantry Feet near a Large-Format Printer and see-through, pulsing ghost feet appear wherever a
  foot is missing. Orange outlines mean the spot is blocked.
* Right-click the printer with Gantry Feet in hand to place every missing foot in one go (one item
  each, free in creative).
