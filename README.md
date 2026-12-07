# PrintCraft

[![Build](https://github.com/Evoled/PrintCraft/actions/workflows/build.yml/badge.svg)](https://github.com/Evoled/PrintCraft/actions/workflows/build.yml)

Working 3D printers for Minecraft Java (Fabric 1.21.1). Load real G-code from your slicer, feed the
printer filament and fuel, watch the head lay the model down layer by layer, and get a printed model
you can hold or place.

## Building

Requires JDK 21.

```
gradlew build            (Windows: gradlew.bat build)
```

The jar lands in `build/libs/printcraft-0.1.0.jar`. Drop it in `mods/` along with Fabric API.
CC:Tweaked is optional.

To test in a dev client:

```
gradlew runClient
```

The dev client also loads, for testing only (never bundled in the jar): CC:Tweaked, Team Reborn
Energy, Iris + Sodium (put a shader pack in `run/shaderpacks`), Veil + VILC (real flashlight beams)
and JEI. Each can be switched off in `gradle.properties` (`use_iris`, `use_veil`, `use_jei`).

Every push to GitHub is built by GitHub Actions; the jar is attached to the run as an artifact.
Texture and data generators live in `tools/` (see `tools/README.md`).

## How it works

### Getting G-code into the printer

**Folder + picker:** put sliced files in `.minecraft/gcode/` (the **Folder** button opens it).
These formats work:

* `.gcode`, `.gco`, `.g` from any slicer: Cura, PrusaSlicer, OrcaSlicer, Bambu Studio, SuperSlicer.
* `.gcode.3mf` sliced-plate exports from Bambu Studio and OrcaSlicer. The mod reads the G-code inside the archive.

Click a file to select it, then click **Load** (or click the file again). Your client slices the file
locally into voxels and uploads only the compact voxel model, so even 50 MB of G-code is fine in
multiplayer.

**CC:Tweaked floppy disk:** put a computer next to the printer and a disk drive with a floppy next to
the computer.

```
print3d disk/benchy.gcode --wait
```

Floppy files live on your PC at `saves/<world>/computercraft/disk/<id>/`, so you can copy G-code
straight onto a disk. Real G-code is usually bigger than the default floppy size (125 KB). Raise
`floppy_space_limit` in `config/computercraft-server.toml` (for example to `20000000`).

`print3d` ships as a built-in program. If your CC version doesn't pick it up, copy
`src/main/resources/data/computercraft/lua/rom/programs/print3d.lua` onto the computer.

Peripheral `printcraft_printer` methods: `loadGcode(name, text)`, `isLoading()`, `getMessage()`,
`start()`, `pause()`, `resume()`, `cancel()`, `unload()`, `getStatus()`, `getInfo()`, `getSpools()`,
`getTemperature()`, `getTier()`.

### Slicer Workstation and Laptop

Place a Slicer Workstation (monitor and tower) or a Laptop near your printers. Both open the same
slicer screen:

* Open any file from the gcode folder. It's sliced at the detail of the selected printer's nozzle.
* Right-drag orbits the model, scrolling zooms, and left-click uses the selected tool:
  * **Brush:** paint voxels. Drag to keep painting; − and + change the brush size.
  * **Fill:** recolour a connected region of one colour.
  * **Layer↑:** recolour everything from that layer up, like a colour change at a layer.
* **Edit the model** (with a Pro printer or better selected; the Basic's detail is too coarse):
  * **+ Add** builds voxels onto the surface you click (or onto the build plate).
  * **− Remove** carves voxels away (drag to keep carving).
  * **■ Shape** places a cube, sphere or cylinder; click it again to switch shapes. − and + set the
    size. Edits can be undone, and Save keeps them.
* Keys 1-8 pick T1-T8, Ctrl+Z undoes, and Reset restores the G-code's own colours.
* Swatches show the real spools the selected printer can reach, including every slot of its AMS
  units. Empty slots are greyed out, and you're warned if you paint with a colour that has no
  filament loaded.
* The footer shows grams per colour, the number of colour changes, expected waste and time.
* Messages and warnings show in a banner across the top of the preview, wrapped so they're never
  cut off: orange needs attention, red can't print, green is done.
* **Send to printer** loads the painted model into any printer within 32 blocks. The `<` and `>`
  buttons step through printers in range; clicking the printer name opens the Devices tab.
* **USB:** right-click the computer with a Flash Drive to plug it in. Its scan shows at the top of
  the file list as `USB: <name>` and opens resampled to the selected printer's detail, with the
  scanned colours shown next to the model name. **Eject** gives the drive back.

**Storage on disk (our own folders, like ComputerCraft's):** computers and Flash Drives keep their
files as real files in the world save:

```
saves/<world>/printcraft/computers/<id>/   a Slicer Workstation's or Laptop's files
saves/<world>/printcraft/drives/<id>/      a Flash Drive's files
```

* Models are saved as **PrintCraft G-code** (`<name>.gcode`): real G-code that prints the model, with
  the complete PrintCraft model packed into comment lines at the top:

  ```
  ; Zombie - saved by PrintCraft
  ; detail 64, life-size 2 blocks, needs 64 detail
  ; colours T0=#3E7A3A T1=#2B4C9A T2=#5A3B1F
  ; PRINTCRAFT_MODEL_BEGIN v1
  ; PCM H4sIAAAAAAAA/+3dB3gU1RqA4dmEJBAIhN5...
  ; PRINTCRAFT_MODEL_END
  G90
  ...
  ```

  Anything that only reads G-code (CC:Tweaked's `print3d`, Orca/Cura previews, a real printer) skips
  the comments and sees a normal print. PrintCraft reads the block and gets the model back exactly:
  every colour, full 64 detail, materials, life-size scale and scanned-from item. Because of that,
  floppies can now hold life-size statues too.
* Set `drive_format = "pcm"` in the config to save the older PrintCraft-only `.pcm` files instead
  (compressed NBT, much smaller, nothing else can open them). Both kinds always load, and saving a
  file again replaces it in the current format.
* Copy any other `.gcode` / `.gco` / `.g` file into one of those folders and it shows up in the slicer
  (and on the XL's monitor), sliced at 32 detail. PrintCraft G-code in your `.minecraft/gcode` folder
  opens with full detail too.
* Every Flash Drive gets a number (`Drive #7` in its tooltip) the first time it's used; every
  computer gets one the first time it saves. A broken computer's item keeps its number, so its
  files come back when you place it again.
* Drives and computers from earlier versions move their files onto disk automatically the first
  time they're used.

**Export Module (real slicers):** craft an Export Module (`GRG / CFC / GQG`: gold nuggets, redstone,
comparators, a Flash Drive, quartz) and right-click a Slicer Workstation or Laptop with it:

| Format | What you get | Opens in |
|---|---|---|
| **3MF** | one object with a part per colour, each tagged with its colour | Bambu Studio, OrcaSlicer, PrusaSlicer, Cura |
| **STL** | binary, outside surface, one colour | anything |
| **OBJ** | `.obj` + `.mtl`, colours as materials | Blender, most slicers and 3D tools |

* An **Export** button appears next to **Send to printer**. It opens a window that walks you through it:
  1. pick a file type (3MF is marked as the best choice; each card says what it's for),
  2. pick a size (25-256 mm across the widest side; the real W x D x H is shown),
  3. choose where to save it:
     * **Game folder**: `.minecraft/printcraft_exports/`, ready to drag into your slicer,
     * **This PC**: the computer's own storage (`saves/<world>/printcraft/computers/<id>/`),
     * **Flash Drive**: the plugged-in drive (`saves/<world>/printcraft/drives/<id>/`), so the file
       travels with the drive item,
  4. press Export. **Open folder** opens the chosen place (in single player; on a server, PC and drive
     folders live on the server).
* Exports on the PC or a drive sit next to its saved `.gcode` files and don't count toward its file
  limit. Floppies only hold G-code, so they can't take exports. It exports what the viewport shows,
  your edits and colour mapping included, stood upright (Minecraft's up becomes Z) and sitting on the bed.
* In Bambu Studio / Orca, select each part in the object list and give it a filament.
* Meshes are watertight: each colour part is a closed solid. The Export Module drops back out if
  the computer is broken.

**Network (MAC addresses):** every printer, computer, laptop and scanner gets a **unique MAC address**
(`02:3A:91:C4:7E:10`) and a name (`DeltaXL-7E10`, `Laptop-1C2B`) when it's placed. No two devices
ever share one, and a re-placed device gets a new one.

* The Delta XL has a **Network** tab; computers have a **Network** button on their Devices tab. Edit
  the name, type a MAC (it must be free), or press **New MAC** for a fresh one.
* The computer's Devices list shows each printer by its network name, with its MAC.
* Hover any other printer's or scanner's title to see its name and MAC.

**Floppies as USB drives** (with CC:Tweaked): right-click the **Slicer Workstation** with a floppy
to plug it into the USB port. Its G-code files are listed as `Floppy:` (orange) and open like USB
files; saving to "USB" writes G-code onto the floppy. The **laptop** has no floppy slot (it says
so), but both the PC and the laptop list the files on a floppy in a **Disk Drive next to them** as
`Disk:`. ↻ re-reads floppies after you've changed files from a CC computer. Floppy files can't be
deleted from the slicer; use `rm` on a CC computer.

**Files and storage**, like a ComputerCraft computer:

* The file list shows the plugged-in USB drive's files first (`USB:`, blue), then files saved on this
  computer (`PC:`, green), then the G-code folder.
* **Save** stores the model you're working on, painted and remapped, with its colours, under any
  name. It can go to:
  * **This PC:** the computer's own storage, up to 24 files. The computer keeps its files when you
    break and replace it, like a labelled CC computer.
  * **USB drive:** up to 8 files per Flash Drive. Scans add to a drive instead of overwriting it.
  * **Floppy (CC):** with CC:Tweaked installed and a Disk Drive with a floppy next to the computer,
    the model is written to the floppy as a `.gcode` file.
* **Delete** removes the selected PC or USB file (press twice to confirm). **Copy** moves a file
  between the drive and the computer.
* **Colour Mixer check:** whenever a USB drive is plugged in, or a USB or PC file is opened, the
  computer reports whether the selected printer has a Colour Mixer and whether its AMS has
  cyan/magenta/yellow/white loaded. If it doesn't have one, it tells you which printer in range does.
  A `MIX ✓` or `MIX !` badge next to Tools shows the same thing at a glance.

**Devices tab** (press Tab to switch): lists every printer within 32 blocks, nearest first, with
its tier, coordinates and distance, state and progress, nozzle and bed temperatures, detail level,
loaded filament colours (the active one underlined) and current job. Hover a row for the printer's
last message. Click a row to select it, or double-click to select it and go back to slicing. The
buttons below start, pause, stop or auto-level the selected printer remotely. The list refreshes
itself every 2 seconds.

Multi-colour needs an AMS (Pro and up) or the Tool Changer.

Feed tubes are drawn as smooth, continuous PTFE tubes with fittings at each end, tinted by the
filament inside them.

### 3D Scanner

A powered platform with a scan head. It turns things in the world into printable files:

The desktop scanner only scans what's **on top of it**:

* **Item mode:** put any item or block in the scan slot, **or place a block on top of the scanner**
  (leave the slot empty). A placed block is captured as it stands: stair facing, slab half, and
  grass or leaf tint from the biome. Blocks keep their real shape and are coloured from their
  texture. Other items become a thick cut-out of their sprite.
* **Mob mode** needs an **Entity Scan Upgrade** (spyglass, ender pearl, 2 redstone and 4 gold
  nuggets: `GSG / RER / GRG`). Right-click the scanner with it to fit it; until then the Mob button
  is locked. Stand a mob or player on the platform. Its model is captured in its current pose,
  **sampled texel by texel from its skin**, so faces, eyes, clothing and armour trim come through,
  and the colours are kept in finer steps than before.
* The screen shows a live 3D preview you can drag to rotate, plus up to 8 suggested filament colours.
* Crafting it needs a Prismatic Shard. A scan takes 4 seconds and 2,400 E (the platform spins and a laser sweeps up and down).
* **Output:**
  * **With CC:Tweaked installed:** you get a floppy disk, either the one in the Media slot or a new
    one, with a real `<name>.gcode` file on it. Put it in a disk drive and run
    `print3d disk/<name>.gcode`.
  * **Without CC:Tweaked, or with a Flash Drive in the Media slot:** you get a Flash Drive holding
    the scan. Plug it into a Slicer Workstation or Laptop.
* Scans are 32×32×32 and are resampled to the target printer's detail.

### Filament mapping (Remap)

The Remap button on the slicer opens a filament mapping panel, like a desktop slicer's:

* Each colour in the model (scanned colours, or the G-code's T1-T8) has a row showing how much of the
  model it covers, then the printer's filament slots in their real colours. Click a slot to print
  that colour with it. Several colours can share one slot. Empty slots have a red underline.
* Click a row's colour swatch to pick the colour you actually want (16 dye colours).
* **Auto match** picks the closest loaded filament for every colour. Opening a USB scan does this
  automatically and opens the panel.
* Hand painting is kept when you remap. Undo also undoes a remap, and Reset clears painting but
  keeps the mapping.
* **Send** won't send a job that uses an empty slot. It opens the mapping instead.

### Colour Mixer and Prismatic Shards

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

### Area Scanner

Structures are scanned by a separate block, the **Area Scanner**: a lidar tower (3D Scanner,
Prismatic Shard, 2 observers, 4 iron ingots and a block of redstone: `OSO / IPI / IRI`). It has its
own wide console screen.

* **Scan Markers** (a redstone torch, an amethyst shard and 2 iron nuggets make 2): place two at
  opposite corners of a build, within 48 blocks of the scanner. They draw a red laser box with a
  sweeping scan line.
* **Linking**, any of these:
  * place a marker near an Area Scanner that still needs one: it links itself;
  * press **Auto-link** on the console: the two markers nearest the scanner link (✕ unlinks both);
  * right-click the scanner while holding a Scan Marker (same as Auto-link);
  * right-click a marker with an empty hand, then right-click the scanner.
* **Console:** a big lidar view of the box. Drag to orbit (yaw and pitch), scroll to zoom,
  right-click to reset. The right panel shows marker A and B (green when they're still there),
  detail, live rate, whether entities are captured, and the media and output slots.
* **Live:** the view rescans the box Fast (0.5 s), Normal (1 s), Slow (3 s) or Paused. A red LIVE
  dot shows how long ago it last updated. Voxels that changed since the last pass flash cyan, and the
  stats show `Δ +added −removed ~recoloured`, plus block, mob and voxel counts, the colours and the
  nozzle needed.
* **Entities:** fit an **Entity Scan Upgrade** (right-click the Area Scanner with it) to capture mobs
  and players standing in the area, in their current pose.
* **Players:** the desktop scanner's Mob mode (with the upgrade) scans players: stand on the
  platform yourself, or have a friend stand there. Downloaded skins are captured.
* Pick a detail:
  * **1:1** (one voxel per block, up to 32 blocks a side): for printing back at full size on the
    Large-Format Printer.
  * **2×** (up to 16 a side): slabs, stairs and fences keep their shape.
  * **4×** (up to 8 a side): fine detail.
* The detail rounds up to a nozzle size, and the scan **requires** that nozzle: the screen shows,
  e.g., "12×6×9 → 0.2 mm". The computer won't send it to a printer with a coarser nozzle (or a
  large printer with a smaller build area).

### Filled filaments and finishes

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

### Replicas

Scan an item, vanilla or modded, and print the scan (scanner → USB → computer → printer). It comes
out as a **replica**: it looks exactly like the real item, with the same model in hand, inventory and
frames, and the same name. It does nothing: no mining, no extra damage, no recipes. A TPU replica
squeaks when right-clicked or used to hit someone. Replicas grind back into pellets.

### Large-Format Printer (1:1)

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

### Placing prints

Printed models and life-size statues **turn to face you** when you place them (16 directions, like a
sign). Sneak + right-click one with an empty hand to turn it another step.

### Big-printer parts (Delta XL and Large-Format)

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

### Delta printers and life-size statues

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

### Large-Format gantry as a multiblock

The gantry works like a Create schematic:

* Hold Gantry Feet near a Large-Format Printer and see-through, pulsing ghost feet appear wherever a
  foot is missing. Orange outlines mean the spot is blocked.
* Right-click the printer with Gantry Feet in hand to place every missing foot in one go (one item
  each, free in creative).

### When a print finishes

The head homes and parks, and on bed-slinger printers the bed slides forward to present the part.
The finished part stays on the bed (you can see it) until you take it off. A new print won't start
until the bed is clear. You can take it off three ways:

* take it from the output slot;
* sneak and right-click the printer with an empty hand. **This can fail** if the part is stuck:
  Textured PEI lets go 90% of the time, Smooth PEI 70%, Engineering 60% and the Cool Plate 50%.
  Glue makes it 15% harder, and a bed above 45 °C halves the chance, so let it cool;
* right-click the printer with a **Plate Scraper** (an iron ingot, an iron nugget and a stick).
  It always works.

### Glue Stick

Slime ball, paper and a stick make a Glue Stick (24 uses). Right-click a printer that has a plate to
apply a coat. It lasts **3 prints** (a failed print uses it up too) and adds 20% to first-layer
adhesion, so prints detach much less often. The Device tab shows `+glue xN` next to adhesion.

The hand-levelled **Basic and Pro** have a 10% first-layer penalty, so glue helps them most. They
suggest glue when heating with a poor plate/filament match, and after a detached print.

### Things that go wrong

Problems show on the printer while it prints, and on the finished part:

| Problem | Cause | Result |
| --- | --- | --- |
| Stringing | wet filament (over 60%), printing too hot, or a nozzle under 30% | thin hairs of plastic between parts of the model |
| Blobs | a nozzle under 15% | lumps stuck to the surface |
| Under-extrusion | a nozzle under 8% | holes in the surface |
| Layer shift | Ludicrous speed (3% a layer), or an unsupported overhang curling up into the nozzle | everything above one layer slides sideways |
| Sagging overhangs | steep overhangs printed with supports off | overhangs drop a layer or leave gaps |
| **Spaghetti** | nobody within 24 blocks (0.6% a layer), or a dying nozzle | the print breaks loose and the bed fills with a tangle of plastic |

* Prints carry their defects: the tooltip lists them, and the shape changes are real.
* After spaghetti, scrape the bed (or sneak and click) to get the plastic back as scrap. A print that
  detaches from the bed leaves a tangle too.
* The **Industrial** and **Tool Changer** have a camera that spots spaghetti starting and **pauses**
  the print instead.
* While mixing, every AMS spool feeding the blend turns, at a speed matching its share.

### Supports

A voxel is an **overhang** when nothing is under it or under any of its four side neighbours: it's
steeper than 45 degrees and would be printed onto thin air.

* **Supports off** (the default): each layer with overhangs can make them **sag** (they drop a layer
  or don't stick) and can make an edge **curl up and catch the nozzle**, causing a **layer shift**.
  Bigger overhangs mean bigger chances. The slicer computer warns you when a model has overhangs and
  the selected printer's supports are off.
* **Supports on** (the **Supports** button next to Tools on the slicer computer, or **Supports: ON** in
  the printer's Files tab; both change the same printer setting): every overhang gets a column of
  support under it, down to the plate or the model below. Support is printed **sparse**, so a voxel of
  it takes 35% of the filament and 40% of the time of a solid one. It's in the same filament and shows
  on the bed in a washed-out colour. Overhangs then print cleanly and never cause layer shifts.
* When the print finishes, the supports **snap off** and go out the waste chute as plastic scrap
  (recycle it like purge waste). The part you take off has no supports.
* The slicer computer's footer shows what supports add (`+38g supports`, plus the extra time), and
  the printer's Files tab shows `+N% for supports` for the loaded job.
* Supports can't be switched on or off mid-print, and the Large-Format printer doesn't use them
  (it builds in the world).

### Stopping a print

Pressing Stop part-way through a print gives you the half-finished part as a printed model, named
`<name> (partial)`. It goes in the output slot, or drops if the slot is full. Place it like any
model, or shred it in the Grinder to get the plastic back. The bed plate takes 1 point of wear.

### Waste and recycling

* The Basic, Pro and Industrial printers lay a purge line at the start of every print, and the AMS
  purges when it changes colour. The waste drops out of the back of the printer as Plastic Scrap
  in that filament's colour and material. It goes straight into a chest, hopper or barrel placed
  directly behind the printer; otherwise it drops out of the back, or onto the top of the printer if
  the back is blocked. The Maintenance tab shows the total waste in grams.
* The Tool Changer primes in its dock and produces no waste.
* A failed print gives you scrap in each colour that had been printed.
* **Plastic Grinder:** turns scrap into pellets (5 g each). It also shreds unwanted printed models
  into pellets of their main colour.
* **Filament Extruder:** melts pellets of one material and winds them onto an empty spool. Mixed
  colours blend into an average colour. The spool pops out at 1000 g, or press Cut to take a
  partial spool.

### The laptop

The laptop slicer is a little underpowered. Very, very rarely (about 1 in 4,000 actions) it runs out
of memory and blue-screens, then restarts (closes). Nothing is lost.

### PrintCraft Manual

A book and any spool make the **PrintCraft Manual**. Right-click it for a chaptered guide to every
feature: chapter list on the left, pages on the right, item icons with tooltips. Turn pages with the
arrows, the scroll wheel or A/D. It reopens where you left off.

The content lives in `assets/printcraft/guide/en_us.json` (a `<language>.json` next to it
translates it). Each chapter has a title, an icon and pages. Each page has item ids and text, where
lines starting with `# ` are headings and lines starting with `- ` are bullets. New features get a
page there as they're added.

### Sample shapes

The first time you open a printer, sample G-code files are written to the gcode folder. They are
real, layer-by-layer G-code, and some use colour changes:

* Single colour: cube, cylinder, pyramid, cone, sphere, torus, vase, gear.
* Two colour: heart, house, two-tone tower.
* Four colour: rainbow cube, quad cylinder.

Delete `.printcraft_samples_v1` in the folder to get them back. From CC:Tweaked, run
`print3d samples` to list them and `print3d sample house --wait` to print one.

### Ordering a printer

Crafting a printer gives you a shipping box. Right-click it to unbox the printer plus a starter
kit: nozzles, a hotend, a build plate, spools and a power source (solar panels for the Basic, a
generator for the others). The tool changer comes with four colours. The AMS comes boxed with
four colours of PLA too.

### The printer screen

The screen has four tabs, laid out like a desktop printer app's device page (there are no axis or
jog controls):

* **Device:** a live view of the part as it prints (a grey preview before printing starts), job
  name, layer count, time left, and Start/Pause/Stop. It also has nozzle and bed temperatures with
  -/+ buttons (pressing + while idle pre-heats), chamber temperature on the enclosed printer, a
  speed mode selector (Silent, Standard, Sport, Ludicrous), the expected first-layer adhesion, bed
  level status, and a strip showing the loaded filament colours.
* **Files:** the G-code picker.
* **Filament:** a card for each spool showing nozzle and bed temperature ranges, grams left and
  moisture, plus "Use recommended temps".
* **Maintenance:** bed levelling, plus nozzle, hotend and plate health.

Machine slots (filament, plate, nozzle, hotend, output) and the power bar sit below the tabs, so
they're reachable from any tab.

### Temperatures and adhesion

Each filament has a nozzle and bed temperature window:

| Filament | Nozzle | Bed |
|---|---|---|
| PLA | 190-230 °C | 45-65 °C |
| PETG | 230-260 °C | 65-85 °C |
| ABS | 245-280 °C | 90-110 °C (prefers an enclosure) |
| TPU | 210-240 °C | 30-60 °C |

Start uses the recommended temperatures unless you've already pre-heated to your own. You can
change temperatures mid-print:

* A nozzle below the minimum stalls the print.
* A nozzle above the maximum strings (wastes filament) and wears the nozzle faster.

During the first layers, the print can detach from the bed and you get plastic scrap. The chance
depends on:

* the plate type for that material,
* bed temperature,
* bed levelling,
* wet filament,
* ABS on an open-frame printer,
* the speed mode.

Spools visibly empty as you print: the filament on the printer's spools and inside the AMS shrinks
towards the hub, and the item icon drops through four fill levels. When a spool runs dry mid-print
you hear a click, then a repeating two-tone alarm until you load more filament.

| Plate | Best for |
|---|---|
| Cool Plate | PLA, TPU |
| Textured PEI | PETG, and good for everything |
| Smooth PEI | PLA |
| Engineering Plate | ABS |

### Bed levelling

* **Basic and Pro:** level the bed by hand with a paper test on the Maintenance tab:
  1. Click a corner on the bed diagram. The print head drives to that corner in the world and lowers
     onto a sheet of paper.
  2. The paper-drag gauge shows how the paper feels: Loose (blue), Good (green) or Tight (red).
  3. Turn that corner's knob with Loosen and Tighten. Shift-click or the scroll wheel turns it in fine
     0.01 mm steps. The dial on each corner rotates as you turn it, and the bed colour shows the tilt.
  4. Repeat for all four corners, then press Park.

  A new printer arrives out of level, and the bed drifts a little after every print.
* **Industrial and Tool Changer:** they probe the bed and apply a mesh automatically before each
  print. You can turn that off or run it on demand. You can watch it happen: the head taps a 4×4
  grid, each touch flashes green, and the probed points stay marked.

Every printer reads the loaded spool's profile: Start sets the nozzle and bed to the filament's
recommended temperatures, and they switch automatically when a different material comes up
mid-print.

### AMS and colours (up to 8)

| Printer | AMS units | Filaments |
|---|---|---|
| Basic | – | 1 spool |
| Pro | 1 | T1-T4 |
| Industrial | 2 | T1-T4 from the first AMS, T5-T8 from the second |
| Tool Changer | 2 | AMS first: AMS1 = T1-T4, AMS2 = T5-T8, each fed into head (T mod 4). Tools not covered by an AMS use the heads' own spools. |

An AMS has to touch the printer. On the Pro and Industrial, each filament swap purges about 1.5 g
(1 g on the Industrial) into scrap of that colour. On the Tool Changer, switching heads is free; only
reloading a head with a different filament (for example T1 then T5 on head 1) purges.

### Wear

* Nozzles wear with every voxel printed, faster when run too hot, at higher speed modes or with
  very wet filament.
* The hotend wears while hot (about one hour of heating).
* Build plates wear with every print.
* When a nozzle or hotend wears out, the print pauses until you fit a new one.
* Filament absorbs moisture over time, carried or loaded in an open printer (the enclosed printer
  is slower). Damp filament wastes plastic and sticks worse.

### Drying filament

* **AMS:** slowly dries the spools it's feeding (1% every 10 seconds, no power needed). The spools
  are visible through its glass lid, and the one feeding the printer turns. A light on the front
  shows green when it's connected to an Industrial printer and red when it's next to a printer
  that can't use it.
* **Filament Dryer (1 spool) and Filament Dryer (4 spool):** heat to each material's drying
  temperature (PLA 50 °C, PETG 65 °C, ABS 80 °C, TPU 55 °C) and remove 1% every 2 seconds. The
  4-spool dryer draws 16 E/t and the single draws 6 E/t. A hopper underneath pulls spools out once
  they're fully dry.

### Floor cables

**Floor Cable Bundles** (3 power cables and a string make 3) stick to whatever surface you click:
floors, walls and ceilings. They're part of the same power network as the boxed Power Cable, and
you can walk through them.

* A run follows its surface, curves round corners and knots up at junctions and dead ends.
* **Outside edges:** a run on top of a block joins a run on its side by draping an elbow over the
  edge. The same goes for wall-to-wall corners and the underside.
* **Inside corners:** where a floor run meets a wall run (or a wall meets a ceiling), the bundle
  climbs the corner to join them. If a bundle already lies against a wall, click that wall with
  another bundle and the existing one turns up the wall (one bundle per block space, so this is how
  you go up from the floor in the same spot).
* Under a boxed cable or a machine it sends a **stem** straight up into it. A bundle stuck to a
  machine connects to it directly.
* It's deliberately messy: straight pieces pick randomly from wraps of yellow tape, zip ties, kinks,
  crossovers, a stray blue wire peeling off and frayed copper ends, and the jackets are scuffed and
  dusty.
* It pops off if the block it's stuck to is removed. Craft one back into a Power Cable any time.

### Power

Printers run on electricity (E). Heaters and motors draw power. If a printer runs out, it switches
off and waits ("charging…") until it has stored enough to run steadily (about 15 seconds' worth,
at least 5 kE) before heating again, instead of flickering on and off.

* **Combustion Generator:** burns furnace fuel for 40 E/t and feeds all adjacent blocks.
* **Solar Panel:** up to 12 E/t in daylight with open sky.
* **Power Cable:** connects generators and panels to printers and dryers at a distance. A cable
  run shares power out to every machine on it. Recipe: 3 black wool, 3 copper, 3 black wool
  (makes 12).
* **Team Reborn Energy:** if installed, cables and generators from Tech Reborn, Modern
  Industrialization, Energized Power and similar mods can power printers too.

A Basic printer heating up draws about 37 E/t and about 13 E/t while holding temperature. So two
solar panels can run it in the daytime once it's warm, but it heats slowly from empty.

### Printers

| Tier | Style | Max detail | Speed (voxels/s, 0.4 mm) | Max nozzle temp | Multi-colour |
|---|---|---|---|---|---|
| Basic | Cantilever: single arm, moving bed | 16³ | 15 | 240 °C (no ABS) | – |
| Pro | Bed-slinger: two Z towers, moving bed | 24³ | 40 | 280 °C | – |
| Industrial | Enclosed CoreXY: glass panels, bed lowers | 32³ | 100 | 350 °C | AMS |
| Tool Changer | Open CoreXY with a head dock | 24³ | 50 | 300 °C | 4 physical heads |

Printers face you when placed. Bed-slingers move the bed back and forth under the nozzle, and
CoreXY printers move the head and lower the bed one layer at a time.

### Nozzles (detail)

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

### Hardened steel nozzles

Craft 3 iron ingots, coal and flint into Steel Blend, then smelt it in a **blast furnace** to get a
Hardened Steel Ingot. Surround a brass nozzle with 3 ingots and a blaze powder (` S / SNS / B `) to
make a hardened nozzle of the same size. It prints the same detail at the same speed, but:

* it lasts 6 times longer;
* it takes no extra wear from running too hot or from wet filament (brass wears twice as fast with
  either).

### Filament

PLA (205 °C), PETG (240 °C), ABS (250 °C) and TPU (225 °C, prints at half speed). Every spool holds
1000 g, shown on the durability bar. Dye a spool in the crafting grid like leather armour. The model
takes its colours from the spools it actually used. An empty spool can be refilled by crafting it
with more material.

Recipes: empty spool = planks in a plus shape around a stick (makes 2).
PLA = spool + 3 sugar cane + bone meal. PETG = spool + 2 glass panes + slime ball + coal.
ABS = spool + 2 coal + slime ball + magma cream. TPU = spool + 2 slime balls + 2 string.

### Automation

Hoppers can insert spools and fuel from the top or sides, and pull printed models and empty spools
from the bottom. A comparator reads print progress (0 when idle, 1 to 14 while printing, 15 when
the output is ready).

## Configuration

`config/printcraft.toml` is created on first launch, with a comment on every setting. Change a value
and restart; delete a line to get its default back.

| Setting | Default | What it does |
| --- | --- | --- |
| `log_banner` | `true` | the ASCII banner in the log at startup |
| `require_power` | `true` | `false` = printers run without electricity |
| `print_speed` | `1.0` | multiplies every printer's speed |
| `print_defects` | `true` | stringing, blobs, under-extrusion, layer shifts |
| `spaghetti` | `true` | prints can turn to spaghetti |
| `unattended_spaghetti_chance` | `0.006` | chance per layer with nobody nearby |
| `unattended_range` | `24` | how close a player must be to count as watching |
| `purge_waste` | `true` | `false` = no purge lines or colour-change scrap |
| `filament_moisture` | `true` | filament gets wet over time |
| `part_wear` | `true` | nozzles, hotends and plates wear out |
| `drive_format` | `"gcode"` | how computers and drives save: `gcode` (PrintCraft G-code) or `pcm` |
| `prismatic_shard_loot` | `true` | Prismatic Shards in structure loot |
| `laptop_crash_odds` | `4000` | laptop blue screen, 1 in N actions; `0` = never |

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

## Batteries

A **Battery** (4 copper ingots, 2 blocks of redstone, 2 iron ingots: `CRC / IRI / CRC`) stores
**1 ME**. It charges from generators, solar panels and cables, and feeds printers and machines on its
cable run (up to 2 kE/t each way), so solar printing keeps going at night. Batteries never feed each
other, so a bank of them doesn't shuffle energy back and forth. The front shows 0-4 charge bars
(green, yellow, red), right-click shows the exact charge, and a comparator reads it. A Battery keeps
its charge when you break it, and works with Team Reborn Energy cables.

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

## Code layout (for porting)

```
core/      Pure Java: G-code parser, voxelizer, print planner. No Minecraft imports.
common/    Vanilla-only Minecraft code: blocks, block entities, items, menus, payloads.
client/    Vanilla-only client code: renderers, screens, uploader.
compat/cc/ CC:Tweaked peripheral (shared API on both loaders).
fabric/    Everything Fabric-specific: registration, networking, item renderer hook, CC lookup.
```

Porting to NeoForge or Forge means rewriting only `fabric/`:

* DeferredRegister instead of `Registry.register`.
* `RegisterPayloadHandlersEvent` instead of the Fabric networking calls.
* `IClientItemExtensions` instead of `BuiltinItemRendererRegistry`.
* `PeripheralCapability` instead of `PeripheralLookup`.

The code uses Mojang mappings, so moving up to 26.1.x is mostly renames
(for example, `ResourceLocation` becomes `Identifier`).

## Roadmap

* Large-format printer that builds full-size block structures (houses) in the world from G-code.
* Real-scale mode: mm-accurate build volume instead of fit-to-volume scaling.
* Energy API support (Team Reborn Energy / NeoForge energy) as an alternative to fuel.
* Port to 26.1.2 and NeoForge.

## Glow-in-the-dark filament, UV lights and ores

* **Glow filament:** any spool (PLA, PETG, ABS, TPU, metal/gem/carbon fill) + 1-4 **Glow Powder** (or glow
  ink sacs) in a crafting grid. Same material and colour, a touch paler. Prints made with it soak up light
  and glow in the dark, fading over several minutes: daylight under open sky charges fully, torches and
  lamps nearby part-way, UV light instantly. Works for placed prints, full-size printed blocks (they give
  off a little real light), prints held in either hand and prints dropped on the ground; in a chest they
  just fade. Per tool, so a two-colour print can glow in one colour only.
* **UV Flashlight:** right-click (or F / L while held) to switch on; charges every glow print it points at,
  glow items on the ground and the print in your other hand. Veil gives it a real violet beam.
* **UV Lamp:** a blacklight tube for any face. While on (right-click; redstone turns it off) it charges
  glow prints, printed blocks and dropped glow items up to 7 blocks in front of it, and the glow prints
  players carry in its light.
* **Phosphor Ore** (stone/deepslate, y -32 to 80, faintly luminous, stone pickaxe): 2-4 Phosphor Crystals
  -> Glow Powder. **Rare Earth Ore** (bottom of the world to y 24, mostly deepslate, iron pickaxe): Raw Rare
  Earth -> smelt/blast -> Rare Earth Ingot -> UV LEDs. Both carry the usual `c:ores/...`, `c:raw_materials/...`,
  `c:ingots/...` tags, so other mods' processing works on them.
* **Recipes** are all in the guide book (Crafting Recipes chapter, generated from the game's recipe list;
  click any item to jump to how it's made) and in JEI.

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

### Shader materials (LabPBR)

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
