# Power, recycling and automation

Keeping printers running.

[Back to the README](../README.md)

**On this page:**

- [Power](#power)
- [Floor cables](#floor-cables)
- [Batteries](#batteries)
- [Waste and recycling](#waste-and-recycling)
- [Automation](#automation)

## Power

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

## Floor cables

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

## Batteries

A **Battery** (4 copper ingots, 2 blocks of redstone, 2 iron ingots: `CRC / IRI / CRC`) stores
**1 ME**. It charges from generators, solar panels and cables, and feeds printers and machines on its
cable run (up to 2 kE/t each way), so solar printing keeps going at night. Batteries never feed each
other, so a bank of them doesn't shuffle energy back and forth. The front shows 0-4 charge bars
(green, yellow, red), right-click shows the exact charge, and a comparator reads it. A Battery keeps
its charge when you break it, and works with Team Reborn Energy cables.

## Waste and recycling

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

## Automation

Hoppers can insert spools and fuel from the top or sides, and pull printed models and empty spools
from the bottom. A comparator reads print progress (0 when idle, 1 to 14 while printing, 15 when
the output is ready).
