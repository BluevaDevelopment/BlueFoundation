package net.blueva.foundation.schematic;

import net.blueva.foundation.worlds.Worlds;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One paste in progress. Work is split per chunk and in three passes: air and solid blocks,
 * then the blocks that may hang from them, then block entities.
 */
final class SchematicPaster {

    private static final Object UNSUPPORTED = new Object();
    private static final int DATA_COST = 16;

    private final Schematic schematic;
    private final PasteOptions options;
    private final World world;
    private final int originX;
    private final int originY;
    private final int originZ;
    private final BlockPlacer placer = BlockPlacer.create();
    private final BlockShapes shapes;
    private final DataRestorer restorer;
    private final WorldBiomes worldBiomes = new WorldBiomes();
    private final Map<PaletteEntry, Object> handles = new HashMap<PaletteEntry, Object>();
    private final List<Unit> units = new ArrayList<Unit>();
    private final PasteResult result = new PasteResult();
    private int unit;
    private int cursor;

    private static final class Unit {
        int pass;
        int fromX;
        int toX;
        int fromZ;
        int toZ;
        List<SchematicBlockEntity> blockEntities;
        List<SchematicEntity> entities;
    }

    SchematicPaster(Schematic schematic, Location target, PasteOptions options) {
        this.schematic = schematic;
        this.options = options;
        this.world = target.getWorld();
        this.originX = target.getBlockX() + schematic.offsetX();
        this.originY = target.getBlockY() + schematic.offsetY();
        this.originZ = target.getBlockZ() + schematic.offsetZ();
        this.shapes = new BlockShapes(schematic, placer);
        this.restorer = DataRestorer.create(placer.flattened());
        split();
    }

    private void split() {
        Map<Long, List<SchematicBlockEntity>> entities = new HashMap<Long, List<SchematicBlockEntity>>();
        if (options.blockEntities()) {
            for (SchematicBlockEntity entity : schematic.blockEntities()) {
                Long key = chunkKey((originX + entity.x()) >> 4, (originZ + entity.z()) >> 4);
                if (!entities.containsKey(key)) {
                    entities.put(key, new ArrayList<SchematicBlockEntity>());
                }
                entities.get(key).add(entity);
            }
        }
        Map<Long, List<SchematicEntity>> spawns = new HashMap<Long, List<SchematicEntity>>();
        if (options.entities()) {
            for (SchematicEntity entity : schematic.entities()) {
                Long key = chunkKey((int) Math.floor(originX + entity.x()) >> 4,
                        (int) Math.floor(originZ + entity.z()) >> 4);
                if (!spawns.containsKey(key)) {
                    spawns.put(key, new ArrayList<SchematicEntity>());
                }
                spawns.get(key).add(entity);
            }
        }
        for (int pass = 0; pass < 4; pass++) {
            for (int chunkX = originX >> 4; chunkX <= (originX + schematic.width() - 1) >> 4; chunkX++) {
                for (int chunkZ = originZ >> 4; chunkZ <= (originZ + schematic.length() - 1) >> 4; chunkZ++) {
                    Unit next = new Unit();
                    next.pass = pass;
                    next.fromX = Math.max(0, (chunkX << 4) - originX);
                    next.toX = Math.min(schematic.width(), (chunkX << 4) + 16 - originX);
                    next.fromZ = Math.max(0, (chunkZ << 4) - originZ);
                    next.toZ = Math.min(schematic.length(), (chunkZ << 4) + 16 - originZ);
                    next.blockEntities = entities.get(chunkKey(chunkX, chunkZ));
                    next.entities = spawns.get(chunkKey(chunkX, chunkZ));
                    if (pass < 2 || (pass == 2 ? next.blockEntities != null : next.entities != null)) {
                        units.add(next);
                    }
                }
            }
        }
    }

    private static Long chunkKey(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** A block inside the chunk the next call will work on. */
    Location nextLocation() {
        Unit next = units.get(unit);
        return new Location(world, originX + next.fromX, originY, originZ + next.fromZ);
    }

    PasteResult result() {
        return result;
    }

    /** Works through at most {@code budget} positions and returns whether the paste is complete. */
    boolean run(int budget, boolean singleChunk) throws ReflectiveOperationException {
        int minY = Worlds.getMinHeight(world);
        int maxY = world.getMaxHeight();
        while (unit < units.size()) {
            Unit current = units.get(unit);
            int size = current.pass == 2 ? current.blockEntities.size()
                    : current.pass == 3 ? current.entities.size()
                    : (current.toX - current.fromX) * (current.toZ - current.fromZ) * schematic.height();
            while (cursor < size) {
                if (budget <= 0) {
                    return false;
                }
                if (current.pass == 2) {
                    restore(current.blockEntities.get(cursor++), minY, maxY);
                    budget -= DATA_COST;
                } else if (current.pass == 3) {
                    spawn(current.entities.get(cursor++), minY, maxY);
                    budget -= DATA_COST;
                } else {
                    place(current, cursor++, minY, maxY);
                    budget--;
                }
            }
            unit++;
            cursor = 0;
            if (singleChunk) {
                break;
            }
        }
        return unit >= units.size();
    }

    private void place(Unit current, int position, int minY, int maxY) throws ReflectiveOperationException {
        int spanX = current.toX - current.fromX;
        int spanZ = current.toZ - current.fromZ;
        int x = current.fromX + position % spanX;
        int z = current.fromZ + position / spanX % spanZ;
        int y = position / (spanX * spanZ);

        if (current.pass == 0) {
            biome(x, y, z, minY, maxY);
        }
        PaletteEntry entry = schematic.entryAt(x, y, z);
        boolean air = entry.isAir();
        if (air && options.ignoreAir()) {
            return;
        }
        if (entry.state.name().equals("structure_void")) {
            return;
        }
        if (entry.legacyId >= 0 && placer.flattened()) {
            entry = shapes.shape(entry, x, y, z);
        }
        Object handle = handle(entry);
        boolean later = handle != UNSUPPORTED && !air && !isSolid(placer.material(handle));
        if (later != (current.pass == 1)) {
            return;
        }
        int worldY = originY + y;
        if (worldY < minY || worldY >= maxY) {
            result.outsideWorld++;
        } else if (handle == UNSUPPORTED) {
            result.unsupported++;
            result.unsupportedStates.add(entry.state.isAir()
                    ? "legacy " + entry.legacyId + ":" + entry.legacyData : entry.state.toString());
        } else {
            placer.place(world.getBlockAt(originX + x, worldY, originZ + z), handle, options.physics());
            result.placed++;
        }
    }

    private static boolean isSolid(Material material) {
        return material != null && material.isSolid();
    }

    private Object handle(PaletteEntry entry) {
        Object handle = handles.get(entry);
        if (handle == null) {
            handle = placer.resolve(entry);
            if (handle == null) {
                handle = UNSUPPORTED;
            }
            handles.put(entry, handle);
        }
        return handle;
    }

    // Biomes are stored in cells of four blocks.
    private void biome(int x, int y, int z, int minY, int maxY) throws ReflectiveOperationException {
        SchematicBiomes biomes = schematic.biomes();
        if (!options.biomes() || biomes == null) {
            return;
        }
        boolean column = !worldBiomes.threeDimensional();
        int worldY = originY + y;
        if (worldY < minY || worldY >= maxY || (column ? y != 0 : y % 4 != 0 && y != schematic.height() - 1)) {
            return;
        }
        String key = biomes.at(x, y, z, schematic.width(), schematic.length());
        if (!worldBiomes.set(world, originX + x, worldY, originZ + z, key)) {
            result.failedData++;
        }
    }

    private void restore(SchematicBlockEntity entity, int minY, int maxY) {
        int worldY = originY + entity.y();
        if (entity.x() < 0 || entity.y() < 0 || entity.z() < 0 || entity.x() >= schematic.width()
                || entity.y() >= schematic.height() || entity.z() >= schematic.length()
                || worldY < minY || worldY >= maxY) {
            return;
        }
        Block block = world.getBlockAt(originX + entity.x(), worldY, originZ + entity.z());
        PaletteEntry entry = schematic.entryAt(entity.x(), entity.y(), entity.z());
        Object handle = handle(entry);
        // Data only belongs to the block it was saved with.
        if (handle == UNSUPPORTED || !placer.holds(block, handle)) {
            return;
        }
        try {
            restorer.restore(block, entity, entry.state, schematic.dataVersion());
        } catch (Exception rejected) {
            fail(rejected);
        }
    }

    private void spawn(SchematicEntity entity, int minY, int maxY) {
        double worldY = originY + entity.y();
        if (worldY < minY || worldY >= maxY) {
            return;
        }
        Location at = new Location(world, originX + entity.x(), worldY, originZ + entity.z());
        try {
            if (restorer.restore(at, entity, new int[]{originX, originY, originZ}, schematic.dataVersion())) {
                result.entities++;
            } else {
                result.failedData++;
            }
        } catch (Exception rejected) {
            fail(rejected);
        }
    }

    // One bad entry must not stop the paste; the first cause is kept for diagnosis.
    private void fail(Exception cause) {
        result.failedData++;
        if (result.firstFailure == null) {
            result.firstFailure = cause;
        }
    }
}
