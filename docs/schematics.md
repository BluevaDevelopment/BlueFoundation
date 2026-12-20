# Schematics

**Available on:** Bukkit ✅ (1.8 to current, incl. Folia) · Velocity ❌ · BungeeCord ❌ · Hytale ❌

Reads, pastes, copies and saves schematic files without WorldEdit or any other plugin. Both formats are detected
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
schematic.entities();         // same, for entities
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
| `blockEntities` | `true` | Restore block data: containers, signs, heads, banners, spawners, command blocks and so on |
| `entities` | `false` | Spawn the entities of the schematic |
| `biomes` | `false` | Apply the biomes of the schematic |
| `blocksPerTick` | `5000` | Budget of each tick of a scheduled paste |

`PasteResult` reports `placed()`, `unsupported()` with `unsupportedStates()`, `outsideWorld()`,
`entities()` and `failedData()` with `firstFailure()`.

## Rotating

`rotate` returns a new schematic turned clockwise around the paste target. Block states, block data,
entities and biomes turn with it.

```java
schematic.rotate(90).paste(plugin, location);
```

## Copying and saving

```java
BlueFoundation.Schematics.capture(plugin, cornerA, cornerB, player.getLocation())
        .thenAccept(copy -> {
            try {
                copy.save(plugin.getDataFolder().toPath().resolve("house.schem"));
            } catch (IOException exception) {
                plugin.getLogger().warning("Could not save house.schem: " + exception.getMessage());
            }
        });
```

`capture` takes the blocks, block data, entities (players excluded) and biomes of the box, over
several ticks. The third location is the origin: pasting the copy there restores the original place.
Biomes are copied as one per column.

`save` writes Sponge version 2, or MCEdit when the file name ends in `.schematic`. The numeric format
has no biomes, and blocks without a numeric id become air.

## Across versions

Either format can be pasted on either side of the 1.13 flattening.

- **Blocks the server does not have** are left untouched and reported. Properties it does not know
  are dropped and the block is still placed.
- **Renamed blocks**, such as `grass` and `short_grass`, are translated both ways.
- **`.schematic` on 1.13+**: doors, double plants, beds, banners, flower pots and skulls are
  rebuilt, and fences, panes, walls, stair corners and double chests are joined again.
- **`.schem` on 1.8 to 1.12**: properties with no numeric equivalent are lost.
- **Block data and entities from older versions** are upgraded by the server's own converter.
- **Block data and entities from newer versions** are converted back for the common cases: item
  names, enchantments and damage, signs, heads, banners, spawners, equipment and hanging entities.
  Newer features the server does not have are lost.

## Limits

- Restoring block data and entities relies on server internals before 1.17. A rejected entry is
  counted in `failedData()` and the rest of the paste continues.
- The first time a server upgrades old data it can pause for several seconds, most noticeably on
  1.17.
- Entities that land in a chunk the server has not finished loading may be counted as spawned
  without being checked.
- Biomes follow height from 1.15; before that there is one per column. Recent servers blend biomes
  at their borders.
- The largest accepted volume is 134,217,728 blocks.
