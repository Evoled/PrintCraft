# PrintCraft

[![Build](https://github.com/Evoled/printcraft/actions/workflows/build.yml/badge.svg)](https://github.com/Evoled/printcraft/actions/workflows/build.yml)
![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-62B47A)
![Fabric](https://img.shields.io/badge/loader-Fabric-DBD0B4)
![License: MIT](https://img.shields.io/badge/license-MIT-blue)
[![Release](https://img.shields.io/github/v/release/Evoled/printcraft?include_prereleases)](https://github.com/Evoled/printcraft/releases)

**Working 3D printers for Minecraft.** Slice a model in your real slicer (Cura, PrusaSlicer, OrcaSlicer,
Bambu Studio), load the G-code, feed the printer filament and power, and watch the head lay it down
layer by layer. The result is a print you can hold, place, or build with, from a desk ornament to a
full-size house.

## Features

| | |
|---|---|
| **Printers** | Basic, Pro, Industrial, Tool Changer, Delta, Delta XL and the Large-Format gantry, each faster, bigger and hotter than the last |
| **Real G-code** | Upload files from your PC, a flash drive or CC:Tweaked; slice in-game on the Slicer Workstation or Laptop |
| **Filament** | PLA, PETG, ABS, TPU, metal, gem and carbon fill, any colour, glow-in-the-dark; up to 8 colours with the AMS, any colour with the Colour Mixer |
| **Things go wrong** | Wet filament, bad adhesion, stringing, layer shifts, spaghetti, worn nozzles, and supports to prevent sagging overhangs |
| **Scanning** | Scan items, mobs and players, or whole areas, and print them back as models, life-size statues or full-size builds |
| **Big builds** | The Large-Format gantry prints real blocks in the world, packs the result into a placeable structure, and has a monitor, cameras and phone control |
| **Glow and UV** | Glow-in-the-dark prints that charge in daylight, a UV flashlight and UV lamp, plus phosphor and rare-earth ores |
| **Power** | Generators, solar panels, batteries and cables; works with Team Reborn Energy |
| **Export** | Send any model out as 3MF, STL or OBJ for a real printer |
| **Compatibility** | CC:Tweaked peripherals and pocket computers, shader packs (LabPBR materials), Sodium, Iris, Veil, JEI, Create |

## Getting started

1. Install [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api) for Minecraft 1.21.1.
2. Put the PrintCraft jar in `mods/`. CC:Tweaked, Team Reborn Energy, Iris, Veil and JEI are all optional.
3. In game, craft the **PrintCraft Manual** (a book + any filament spool). It walks you through your first
   printer, and its **Crafting Recipes** chapter shows how to make everything.

## Documentation

| Page | Covers |
|---|---|
| [Printing](docs/printing.md) | Ordering a printer, getting G-code in, slicing, the printer screen, temperatures, levelling, supports, failures |
| [Printers, nozzles and filament](docs/printers-and-parts.md) | Printer tiers, nozzles, wear, filaments and fills, drying, AMS, Colour Mixer, creative items |
| [Big printers](docs/big-printers.md) | Delta statues, the Large-Format gantry, its parts, monitor and phone |
| [Scanning](docs/scanning.md) | 3D Scanner, Area Scanner, replicas |
| [Power, recycling and automation](docs/power-and-automation.md) | Generators, cables, batteries, recycling, hoppers and comparators |
| [Glow-in-the-dark, UV and ores](docs/glow-uv-ores.md) | Glow filament, UV flashlight and lamp, phosphor and rare-earth ores |
| [Compatibility](docs/compatibility.md) | Mod tags, CC:Tweaked, Team Reborn Energy, shaders and LabPBR, Veil, Create |
| [Development](docs/development.md) | Config file, code layout and porting notes |

## Building

Requires **JDK 21**.

```
gradlew build        # the jar lands in build/libs/
gradlew runClient    # a dev client to test in
```

The dev client also loads CC:Tweaked, Team Reborn Energy, Iris + Sodium, Veil + VILC and JEI for testing
(never bundled in the jar). Switch any off in `gradle.properties` (`use_iris`, `use_veil`, `use_jei`); put
shader packs in `run/shaderpacks`. Every push is built by GitHub Actions, with the jar attached to the run.

**Releasing:** push a version tag (`git tag v0.2.0 && git push origin v0.2.0`) and GitHub Actions builds
`printcraft-0.2.0.jar` and publishes it as a GitHub Release with generated notes. Tags with `-beta`, `-alpha`
or `-rc` become pre-releases.
Texture and data generators live in [`tools/`](tools/README.md).

## Roadmap

- Real-scale mode (mm-accurate build volume instead of fit-to-volume)
- JEI pages for filament infusion and the machines
- NeoForge port, then Minecraft 26.1.x

## License

[MIT](LICENSE)
