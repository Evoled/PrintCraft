# Asset tools

Python 3 + Pillow scripts that generate PrintCraft's textures, models and data. Run from the project
root with the resources folder as the argument, e.g.

```
python tools/gen_pbr.py src/main/resources
```

| Script | Makes |
|---|---|
| `gen_pbr.py` | LabPBR `_n` / `_s` maps for every block texture, the print finishes and metal items (shader packs) |
| `gen_glow_uv.py` | Ores, glow powder, rare earth, UV LED / flashlight / lamp: textures, models, loot, tags, world generation, recipes |
| `gen_phone3d.py` | The 3D PrintCraft Phone model and its textures |
| `panel_textures.py`, `enhance_textures.py` | Machine panel textures |
| `gen_floor_cable.py` | Floor cable bundle models |
| `gen_printed_block.py`, `gen_big_parts.py` | Printed block textures, big-printer part item textures |

Re-run `gen_pbr.py` after changing any texture.
