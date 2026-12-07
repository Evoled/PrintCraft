# Scanning

Copying items, mobs and whole areas into printable models.

[Back to the README](../README.md)

**On this page:**

- [3D Scanner](#3d-scanner)
- [Area Scanner](#area-scanner)
- [Replicas](#replicas)

## 3D Scanner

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

## Area Scanner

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

## Replicas

Scan an item, vanilla or modded, and print the scan (scanner → USB → computer → printer). It comes
out as a **replica**: it looks exactly like the real item, with the same model in hand, inventory and
frames, and the same name. It does nothing: no mining, no extra damage, no recipes. A TPU replica
squeaks when right-clicked or used to hit someone. Replicas grind back into pellets.
