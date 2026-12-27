# Vein survey atlas · 1.21.1 NeoForge

The two lossless sheets in this folder are the editable masters for 13 new textures. Original art was requested with GPT Image 2. The image service returned PNGs without a verifiable model revision. The sheets were made from text. No image or texture from a modpack was used. Exact prompts are [ore faces](ore-faces.txt) and [field kit](field-kit.txt).

| Source · top-left origin | Layout | SHA-256 |
| --- | --- | --- |
| [ore-faces.png](ore-faces.png) | 1254 × 1254, 2 × 2, opaque, cells 627 × 627 | `16742c688b8234c4326d424237286aa00778c1da89ddf5c6e1de07cf2b4ae603` |
| [field-kit.png](field-kit.png) | 1254 × 1254, 3 × 3, transparent, cells 418 × 418 | `7f89ca878bf42fc5feb234d426b1d371ea27171c017faa13c427fea24961c88e` |

## UV layout and drawing brief

Each cell uses its full UV square. For column `x` and row `y`, the top-left source pixel is `(x × cell size, y × cell size)`. No gutters are removed. The mineral faces use the same face on all six sides, with the full square sampled from 0 to 16. Each item uses a single layer. Only the lens and file use the vanilla handheld transform.

| Sheet | Row | Left | Middle | Right |
| --- | --- | --- | --- | --- |
| Ore | 0 | `dawn_opal_ore`, peach and mint on gray stone | | `deepslate_dawn_opal_ore`, same flecks in blue-gray slate |
| Ore | 1 | `ember_silver_ore`, silver seams in dark red netherrack | | `star_tide_ore`, aqua and violet clusters in ivory end stone |
| Kit | 0 | `dawn_opal`, rosy iridescent cabochon | `raw_ember_silver`, dark ore crust and copper seams | `ember_silver_ingot`, pale metal and a warm bevel |
| Kit | 1 | `star_tide_crystal`, violet to mint | `vein_lens`, turquoise glass, pink heart and wood handle | `rose_wayfinder`, red needle and tassel |
| Kit | 2 | `ember_honing_file`, orange serrations and wine grip | `star_tide_shuttle`, violet cap and turquoise thread | `aurora_geode`, hollow rim with three crystal colors |

## Replacement and checks

Keep the other cells unchanged when replacing an icon. Archive the revised artwork and exact prompt. Preserve the alpha gutter on the kit and fill every ore face to its edges. Check the lens and file point up and right, with the grip at lower left. Record new source hashes here.

Run at the repository root with the local Java toolchain. The [packer](../../tools/art/PackVeinAtlas.java) samples the nearest source pixel at each texel center. It preserves the original colors and alpha. The block outputs are 64 × 64, the items 128 × 128.

```powershell
java tools/art/PackVeinAtlas.java
.\gradlew.bat -p 1.21.1NeoForge build
py -3.14 -B -X utf8 tools/art/texture_inventory.py
$release = Get-Content -Raw -LiteralPath docs/RELEASE_1211.json | ConvertFrom-Json
py -3.14 -B -X utf8 tools/art/texture_inventory.py --check --jar "1.21.1NeoForge/build/libs/$($release.file)"
```

For an unreleased build pass its actual JAR path. Compare the [per-file record](../../docs/textures/survey.md), verify adjacent ores underground and view all nine icons in the hotbar, journal and quest windows. The acceptance scenes are documented in [ORE_SURVEY](../../docs/ORE_SURVEY.md).
