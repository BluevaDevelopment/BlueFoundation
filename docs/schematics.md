# Schematics

**Available on:** Bukkit ✅ (1.8 to current, incl. Folia) · Velocity ❌ · BungeeCord ❌ · Hytale ❌

Reads and pastes schematic files without WorldEdit or any other plugin. Both formats are detected
from the file contents:

| Format | Extension | Blocks |
|---|---|---|
| Sponge, versions 1 to 3 | `.schem` | Block states |
| MCEdit | `.schematic` | Numeric ids and data values |

## Loading

Loading touches no Bukkit state, so it can run off the main thread. Keep the result: it is
immutable and can be pasted any number of times.

```java
BlueFoundation.Schematics.loadAsync(plugin, plugin.getDataFolder().toPath().resolve("lobby.schem"))
        .thenAccept(schematic -> { /* ... */ });

Schematic schematic = BlueFoundation.Schematics.load(path); // blocking, throws IOException
```

```java
schematic.width();            // also height(), length()
schematic.offsetX();          // also offsetY(), offsetZ()
schematic.blockAt(0, 0, 0);   // "minecraft:oak_stairs[facing=east,...]"
schematic.blockEntities();    // raw data, positions relative to the minimum corner
```

## Pasting

```java
schematic.paste(plugin, location, new PasteOptions().ignoreAir(true))
        .thenAccept(result -> plugin.getLogger().info("Placed " + result.placed()));
```

The scheduled paste spreads the work over several ticks and runs on the region threads under Folia.
`paste(location, options)` without a plugin does everything at once and must be called from the
thread that owns the area; keep it for small schematics.

The minimum corner of the schematic lands at the location plus the file's offset, which matches
where WorldEdit would put it. The future completes on a server thread.

| Option | Default | Effect |
|---|---|---|
| `ignoreAir` | `false` | Keep the existing blocks where the schematic has air |
| `physics` | `false` | Apply block physics while placing |
| `blockEntities` | `true` | Restore sign text and container items |
| `blocksPerTick` | `5000` | Budget of each tick of a scheduled paste |

`PasteResult` reports `placed()`, `unsupported()` with `unsupportedStates()`, `outsideWorld()` and
`skippedItems()`.

## Across versions

Either format can be pasted on either side of the 1.13 flattening.

- **Blocks the server does not have** are left untouched and reported. Properties it does not know
  are dropped and the block is still placed.
- **Renamed blocks**, such as `grass` and `short_grass`, are translated both ways.
- **`.schematic` on 1.13+**: doors, double plants, beds, banners, flower pots and skulls are
  rebuilt, and fences, panes, walls, stair corners and double chests are joined again.
- **`.schem` on 1.8 to 1.12**: bed and banner colours and flower pot contents are lost, and heads
  other than skeleton skulls are reported as unsupported.

## Limits

- Entities and biomes are not pasted.
- Block entities other than signs and containers are placed empty.
- Item enchantments, names and other extras are kept only when the file and the server share the
  item format: before 1.13, 1.13 to 1.20.4, or 1.20.5 and newer. Items renamed by the flattening
  are skipped.
- Schematics cannot be saved or rotated.
- The largest accepted volume is 134,217,728 blocks.
