# Printing

Getting models into a printer, running prints, and what can go wrong.

[Back to the README](../README.md)

**On this page:**

- [Ordering a printer](#ordering-a-printer)
- [Getting G-code into the printer](#getting-g-code-into-the-printer)
- [Slicer Workstation and Laptop](#slicer-workstation-and-laptop)
- [The laptop](#the-laptop)
- [Filament mapping (Remap)](#filament-mapping-remap)
- [The printer screen](#the-printer-screen)
- [Temperatures and adhesion](#temperatures-and-adhesion)
- [Bed levelling](#bed-levelling)
- [Supports](#supports)
- [Things that go wrong](#things-that-go-wrong)
- [Stopping a print](#stopping-a-print)
- [When a print finishes](#when-a-print-finishes)
- [Glue Stick](#glue-stick)
- [Placing prints](#placing-prints)
- [Sample shapes](#sample-shapes)
- [PrintCraft Manual](#printcraft-manual)

## Ordering a printer

Crafting a printer gives you a shipping box. Right-click it to unbox the printer plus a starter
kit: nozzles, a hotend, a build plate, spools and a power source (solar panels for the Basic, a
generator for the others). The tool changer comes with four colours. The AMS comes boxed with
four colours of PLA too.

## Getting G-code into the printer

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

## Slicer Workstation and Laptop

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

## The laptop

The laptop slicer is a little underpowered. Very, very rarely (about 1 in 4,000 actions) it runs out
of memory and blue-screens, then restarts (closes). Nothing is lost.

## Filament mapping (Remap)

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

## The printer screen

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

## Temperatures and adhesion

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

## Bed levelling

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

## Supports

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

## Things that go wrong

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

## Stopping a print

Pressing Stop part-way through a print gives you the half-finished part as a printed model, named
`<name> (partial)`. It goes in the output slot, or drops if the slot is full. Place it like any
model, or shred it in the Grinder to get the plastic back. The bed plate takes 1 point of wear.

## When a print finishes

The head homes and parks, and on bed-slinger printers the bed slides forward to present the part.
The finished part stays on the bed (you can see it) until you take it off. A new print won't start
until the bed is clear. You can take it off three ways:

* take it from the output slot;
* sneak and right-click the printer with an empty hand. **This can fail** if the part is stuck:
  Textured PEI lets go 90% of the time, Smooth PEI 70%, Engineering 60% and the Cool Plate 50%.
  Glue makes it 15% harder, and a bed above 45 °C halves the chance, so let it cool;
* right-click the printer with a **Plate Scraper** (an iron ingot, an iron nugget and a stick).
  It always works.

## Glue Stick

Slime ball, paper and a stick make a Glue Stick (24 uses). Right-click a printer that has a plate to
apply a coat. It lasts **3 prints** (a failed print uses it up too) and adds 20% to first-layer
adhesion, so prints detach much less often. The Device tab shows `+glue xN` next to adhesion.

The hand-levelled **Basic and Pro** have a 10% first-layer penalty, so glue helps them most. They
suggest glue when heating with a poor plate/filament match, and after a detached print.

## Placing prints

Printed models and life-size statues **turn to face you** when you place them (16 directions, like a
sign). Sneak + right-click one with an empty hand to turn it another step.

## Sample shapes

The first time you open a printer, sample G-code files are written to the gcode folder. They are
real, layer-by-layer G-code, and some use colour changes:

* Single colour: cube, cylinder, pyramid, cone, sphere, torus, vase, gear.
* Two colour: heart, house, two-tone tower.
* Four colour: rainbow cube, quad cylinder.

Delete `.printcraft_samples_v1` in the folder to get them back. From CC:Tweaked, run
`print3d samples` to list them and `print3d sample house --wait` to print one.

## PrintCraft Manual

A book and any spool make the **PrintCraft Manual**. Right-click it for a chaptered guide to every
feature: chapter list on the left, pages on the right, item icons with tooltips. Turn pages with the
arrows, the scroll wheel or A/D. It reopens where you left off.

The content lives in `assets/printcraft/guide/en_us.json` (a `<language>.json` next to it
translates it). Each chapter has a title, an icon and pages. Each page has item ids and text, where
lines starting with `# ` are headings and lines starting with `- ` are bullets. New features get a
page there as they're added.
