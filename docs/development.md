# Development

Building, configuring and porting PrintCraft.

[Back to the README](../README.md)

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
